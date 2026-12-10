#version 150

// R65 GeoFront far view: one instance per cavity block face; the corners come from gl_VertexID (a strip of four).
// Base is the face's corner on its own plane (blocks from the cell origin), Extent its size along the face's axes:
// X faces (y, z), Y faces (x, z), Z faces (x, y). Looks holds per block state and face the sprite's rectangle in the
// block atlas, then the colour and 1 when the face is drawn with its texture, then the sprite's mean colour and the
// block's own light (0 to 1), or 2 for leaves, then the biome tint the face takes (0 none, 1 grass, 2 foliage).
// Lit = 1 under the shader pack with the cavern sun: the face takes the pack's own light for an open cavity block
// (CavernLightR66; mainLighting.glsl), so it meets the real chunks in their colour at any hour:
//   sqrt(shade^2 * (direct^2 + block + MinLight) + Bounce * (1 + 0.24/0.54 x))
//   direct = SunLight * (1 + 0.75 nx^2) * max(n.SunVector + 0.4, 0) * 0.714
//   block  = (x^8 * BlockCurve.x + x * BlockCurve.y)^2.25 * (0.1775, 0.108, 0.0775), x the block's own light
// and no direct light on leaves (the pack ties theirs to sky light, and the cavity has none). Lit = 0: fixed factors.
// A water surface lies half a block low: just under the real one, which is drawn over it.
in vec3 Base;
in vec2 Extent;
in int Face;
in int Look;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 Camera;
uniform vec3 CellOrigin;
uniform samplerBuffer Looks;
uniform float Lit;
uniform vec3 SunVector;
uniform vec3 SunLight;
uniform vec3 Bounce;
uniform vec3 MinLight;
uniform vec2 BlockCurve;

out vec2 tile;
flat out vec4 rect;
flat out vec4 colour;
flat out vec3 meanTexel;
flat out float tintKind;
// the squared light without the sun, and the sun's squared share (the fragment fades it out under the cavity floor)
flat out vec3 baseLight;
flat out vec3 sunLight;
out vec3 relative;
// half a block behind the face: a point inside the block the face belongs to (blocks from the mesh's origin)
out vec3 owner;

void main() {
    vec2 c = vec2(gl_VertexID & 1, gl_VertexID >> 1);
    vec3 p = Base + CellOrigin;
    int axis = Face / 2;
    vec2 t;
    if (axis == 0) {
        p.y += c.x * Extent.x;
        p.z += c.y * Extent.y;
        t = vec2(c.y * Extent.y, (1.0 - c.x) * Extent.x);
    } else if (axis == 1) {
        p.x += c.x * Extent.x;
        p.z += c.y * Extent.y;
        t = vec2(c.x * Extent.x, c.y * Extent.y);
    } else {
        p.x += c.x * Extent.x;
        p.y += c.y * Extent.y;
        t = vec2(c.x * Extent.x, (1.0 - c.y) * Extent.y);
    }
    vec4 look = texelFetch(Looks, Look * 4 + 1);
    if (Face == 3 && look.a > 0.25 && look.a < 0.75) p.y -= 0.5;
    gl_Position = ProjMat * ModelViewMat * vec4(p, 1.0);
    tile = t;
    rect = texelFetch(Looks, Look * 4);
    vec4 mean = texelFetch(Looks, Look * 4 + 2);
    meanTexel = mean.rgb;
    tintKind = texelFetch(Looks, Look * 4 + 3).r;
    if (Lit > 0.5) {
        vec3 n = vec3(0.0);
        n[axis] = (Face & 1) == 1 ? 1.0 : -1.0;
        float shade = (0.75 + 0.25 * n.y) * (1.0 - 0.1 * n.x * n.x) * (1.0 + 0.075 * abs(n.z));
        bool leaves = mean.a > 1.5;
        vec3 direct = leaves ? vec3(0.0)
            : SunLight * ((1.0 + 0.75 * n.x * n.x) * max(dot(n, SunVector) + 0.4, 0.0) * 0.714);
        float lamp = leaves ? 0.0 : mean.a;
        float lamp2 = lamp * lamp, lamp8 = lamp2 * lamp2 * lamp2 * lamp2;
        vec3 block = pow(lamp8 * BlockCurve.x + lamp * BlockCurve.y, 2.25) * vec3(0.1775, 0.108, 0.0775);
        colour = look;
        baseLight = shade * shade * (MinLight + block) + Bounce * (1.0 + 0.4444444 * lamp);
        sunLight = shade * shade * direct * direct;
    } else {
        float shade = Face == 3 ? 1.0 : Face == 2 ? 0.55 : axis == 0 ? 0.8 : 0.68;
        colour = vec4(look.rgb * shade, look.a);
        baseLight = vec3(1.0);
        sunLight = vec3(0.0);
    }
    relative = p - Camera;
    vec3 inward = vec3(0.0);
    inward[axis] = (Face & 1) == 1 ? -0.5 : 0.5;
    owner = p + inward;
}
