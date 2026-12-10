#version 150

// A far face gives way where the real chunk renderer has its block's section (NativeSectionsR66): the section is
// meshed and inside Embeddium's own distance rule. Elsewhere it is drawn, and the resolved depth selects the surface.
// Textures repeat once per block, using the unwrapped tiling coordinate to choose the mip level.
uniform sampler2D Sampler0;
uniform float NearCut;
// one texel a section, 1 where the real renderer has it; SectionOrigin is the section at the first texel
uniform sampler3D NativeSections;
uniform ivec3 SectionOrigin;
// the mesh origin's block, and the camera as Embeddium splits it: whole blocks (toward zero) and the rest
uniform ivec3 MeshOrigin;
uniform ivec3 CameraBlock;
uniform vec3 CameraFraction;
// the real renderer's reach in blocks, and how far above the camera the cavity's roof is kept (0: no further)
uniform float NativeRange;
uniform float NativeUp;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform float Light;
// 1: the pack's cavern light (the vertex shader's baseLight and sunLight)
uniform float Lit;
// rgb: the lake's colour under a shader pack; a = 1 to use it (water faces carry colour alpha 0.5), a = 2 to shade the
// water as the pack shades the real water beside it, from rgb as the deep water's own colour; a = 3 the same under a
// pack that keeps most of the sun off the cavity's water (tools/shader_cavern_water_r66.py)
uniform vec4 Water;
// seconds, for the drift of the water's pattern
uniform float WaterTime;
// the real scene's depth, 1 where nothing solid is drawn
uniform sampler2D SceneDepth;
// The world's stored biomes, a 4 x 4 column a texel from BiomeOrigin (block x, z): the lowest and highest block of the
// column's run of another biome, that biome's tint, the column's own. Grass and leaves take the tint of the biome
// they stand in, as the real chunks do, blended between columns.
uniform isampler2D BiomeColumns;
uniform ivec2 BiomeOrigin;
uniform vec3 GrassTints[16];
uniform vec3 FoliageTints[16];

in vec2 tile;
flat in vec4 rect;
flat in vec4 colour;
flat in vec3 meanTexel;
flat in float tintKind;
flat in vec3 baseLight;
flat in vec3 sunLight;
in vec3 relative;
in vec3 owner;

out vec4 fragColor;

// the lake floor's gravel and the basin's black concrete, between them
const vec3 BED = vec3(0.25);

// OcclusionCuller.isWithinRenderDistance (Embeddium 0.3.31) with GeoFrontVerticalVisibilityR44's upward rule: the
// nearest point of the section to the camera's whole block, less the camera's fraction; a cylinder, not a box.
bool nativeSection(ivec3 section) {
    ivec3 low = section * 16 - CameraBlock;
    vec3 d = vec3(clamp(ivec3(0), low, low + 16)) - CameraFraction;
    if (d.x * d.x + d.z * d.z >= NativeRange * NativeRange) return false;
    if (abs(d.y) >= NativeRange && !(d.y > 0.0 && d.y < NativeUp)) return false;
    ivec3 texel = section - SectionOrigin;
    if (any(lessThan(texel, ivec3(0))) || any(greaterThanEqual(texel, textureSize(NativeSections, 0)))) return false;
    return texelFetch(NativeSections, texel, 0).r > 0.5;
}

vec3 columnTint(ivec2 column, int y) {
    ivec4 c = texelFetch(BiomeColumns, clamp(column, ivec2(0), textureSize(BiomeColumns, 0) - 1), 0);
    int biome = clamp(y >= c.r && y <= c.g ? c.b : c.a, 0, 15);
    return tintKind > 1.5 ? FoliageTints[biome] : GrassTints[biome];
}

// block: a point inside the block, in world blocks
vec3 biomeTint(vec3 block) {
    vec2 p = (block.xz - vec2(BiomeOrigin)) * 0.25 - 0.5;
    ivec2 i = ivec2(floor(p));
    vec2 f = p - floor(p);
    int y = int(floor(block.y));
    return mix(mix(columnTint(i, y), columnTint(i + ivec2(1, 0), y), f.x),
               mix(columnTint(i + ivec2(0, 1), y), columnTint(i + ivec2(1, 1), y), f.x), f.y);
}

float lattice(vec2 cell) {
    vec3 p = fract(vec3(cell.xyx) * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

float cloud(vec2 at) {
    vec2 i = floor(at), f = fract(at);
    f *= f * (3.0 - 2.0 * f);
    return mix(mix(lattice(i), lattice(i + vec2(1.0, 0.0)), f.x),
               mix(lattice(i + vec2(0.0, 1.0)), lattice(i + vec2(1.0, 1.0)), f.x), f.y);
}

// The light a water surface sends up, as the pack mixes it on the real lake: the deep water's own colour in the cavity's
// light, drifting lighter and darker; the cavity's haze mirrored in it, the more the flatter it is seen; a little bed.
vec3 farWater(vec3 lit) {
    float down = max(-normalize(relative).y, 0.02), graze = 1.0 - down;
    vec2 at = owner.xz + vec2(MeshOrigin.xz), drift = vec2(WaterTime * 0.6, 0.0);
    float footprint = max(length(dFdx(at)), length(dFdy(at)));
    float mottle = (cloud((at + drift) / 13.0) - 0.5) * (1.0 - smoothstep(4.0, 13.0, footprint))
        + 0.5 * (cloud((at * 1.1 - drift).yx / 5.0) - 0.5) * (1.0 - smoothstep(1.5, 5.0, footprint));
    vec3 haze = FogColor.rgb * mix(1.05, 0.95, smoothstep(0.05, 1.0, down));
    vec3 water = mix(pow(Water.rgb, vec3(1.0 + 0.25 * mottle)) * lit, haze, 0.15 + 0.85 * graze * graze * graze);
    float murk = 0.98 * (1.0 - 0.75 * exp(-1.5 / down));
    return mix(BED * sqrt(baseLight), water, mix(murk, 1.0, graze * graze * graze * graze));
}

void main() {
    // Inside NearCut no cell is drawn whole; past it the far face leaves only what the real renderer draws.
    if (length(relative) < NearCut) discard;
    bool isWater = colour.a > 0.25 && colour.a < 0.75;
    // Seen from above, water stays under the real water where no real floor shows through it: the pack fades that
    // water out over the last tenth of the render distance, and the far lake has to stand behind it.
    if (nativeSection((ivec3(floor(owner)) + MeshOrigin) >> 4)
            && !(isWater && Water.a > 1.5 && relative.y < 0.0 && texelFetch(SceneDepth, ivec2(gl_FragCoord.xy), 0).r >= 1.0)) discard;
    vec3 c;
    // The pack's cavern sun reaches down to the cavity floor's level and no further (mainLighting.glsl).
    float sun = smoothstep(-546.0, -530.0, owner.y + float(MeshOrigin.y));
    // Where the pack keeps most of the sun off the water (Water.a 3), it leaves it 0.29 of the sun's light, squared here.
    float share = isWater && Water.a > 2.5 ? 0.0841 : 1.0;
    vec3 lit = Lit > 0.5 ? sqrt(baseLight + sunLight * (sun * sun * share)) : vec3(1.0);
    if (tintKind > 0.5) lit *= biomeTint(owner + vec3(MeshOrigin));
    if (isWater) {
        c = Water.a > 1.5 ? farWater(lit) : Water.a > 0.5 ? Water.rgb : colour.rgb;
    } else if (colour.a < 0.25) {
        c = colour.rgb * lit;
    } else {
        vec2 size = rect.zw - rect.xy;
        vec2 dx = dFdx(tile), dy = dFdy(tile);
        float footprint = max(length(dx), length(dy));
        // At a one-block pixel footprint the last atlas mip borders adjacent sprites. Converge on the actual
        // sprite's opaque texel mean and retain the baked silhouette as its cutout detail becomes subpixel.
        float meanWeight = smoothstep(0.25, 1.0, footprint);
        vec4 texel = textureGrad(Sampler0, rect.xy + fract(tile) * size, dx * size, dy * size);
        if (mix(texel.a, 1.0, meanWeight) < 0.1) discard;
        c = mix(texel.rgb, meanTexel, meanWeight) * colour.rgb * lit;
    }
    c *= Light;
    float fog = smoothstep(FogStart, FogEnd, length(relative));
    fragColor = vec4(mix(c, FogColor.rgb, fog * FogColor.a), 1.0);
}
