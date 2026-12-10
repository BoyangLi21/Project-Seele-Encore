"""Shader pack (R66): the far terrain above ground is lit like the near terrain, and real chunks fade into it.

The shadow map ends 147 blocks from the camera. Past it the pack lit everything by its sky light alone: at dusk and at
night hills, streets and woods lay in shade up to that line and in full sun behind it, at noon the sides of trees turned
from green to dark blue-green there, and all of it lay inside the real chunks. The real chunks themselves ended in a hard
edge at the render distance. Owner, 2026-12-07: "远景和近景差距过大，缝隙过大", the pack may change.

  * Past the shadow map the sun's shadow is looked up in a texture the mod keeps (FarShadowR66.java), for real chunks and
    Distant Horizons alike. Within the shadow map nothing changes but its last 32 blocks (16 before), over which the two
    are mixed. With an older mod there is no far shadow, as before.
  * The sides of leaves keep more light there, as they do in the shadow map.
  * Lit windows and lamps in Distant Horizons shine as the real ones do; they were white where those are orange, and lit
    the wall around them as brightly.
  * Real chunks fade out over the last eighth of the render distance where Distant Horizons has drawn something behind
    them; where it has not, they stay.

The GeoFront cavity is left as it is. tools/package_r60.py applies it to the shipped pack. Standalone (prints both SHA-256
and the changed paths):

  python tools/shader_near_far_r66.py <pack.zip> <out.zip>
"""
import hashlib
import sys
import zipfile

MARKER = 'SEELE R66 near far'
LIGHTING = 'shaders/lib/lighting/mainLighting.glsl'
TERRAIN = 'shaders/program/gbuffers_terrain.glsl'
WATER = 'shaders/program/gbuffers_water.glsl'
FAR = 'shaders/program/dh_terrain.glsl'
PROPERTIES = 'shaders/shaders.properties'

FUNCTION = '''//Lighting//
#if defined SEELE_GEOFRONT && (defined GBUFFERS_TERRAIN || defined GBUFFERS_WATER || defined DH_WATER)
    // SEELE R66 near far: the sun's shadow past the shadow map. The mod's texture (FarShadowR66) holds the height below
    // which a point lies in shadow, for 4096 blocks around the camera.
    #define SEELE_FAR_SHADOW
    uniform sampler2D seeleFarShade;
    uniform int seeleFarShadow;
    uniform float seeleFarShadowX, seeleFarShadowZ;

    float SeeleFarShadow(vec3 at, vec3 normal, float distance) {
        float coarse = 0.004 * max(distance - 200.0, 0.0); // far terrain
        at.xz += normal.xz * (5.5 + coarse); // a wall is not in the shade of its own pixels
        vec2 place = (at.xz - vec2(seeleFarShadowX, seeleFarShadowZ)) / 4096.0, edge = min(place, 1.0 - place);
        float shade = texture2D(seeleFarShade, place).r * 400.0 - 100.0;
        return mix(1.0, clamp((at.y + 0.8 + coarse - shade) / 1.5, 0.0, 1.0), clamp(min(edge.x, edge.y) * 16.0, 0.0, 1.0));
    }
#endif
'''
MIX_OLD = '''                    float shadowSmooth = 16.0;
                    if (shadowLength < shadowSmooth) {
                        float shadowMixer = max0(shadowLength / shadowSmooth);
'''
MIX_NEW = '''                    float shadowSmooth = 16.0;
                    #ifdef SEELE_FAR_SHADOW
                        bool seeleSurface = seeleFarShadow != 0 && seeleCavernOwnsDepth == 0;
                        if (seeleSurface) shadowSmooth = 32.0;
                    #endif
                    if (shadowLength < shadowSmooth) {
                        float shadowMixer = max0(shadowLength / shadowSmooth);
                        #ifdef SEELE_FAR_SHADOW
                            if (seeleSurface && skyLightShadowMult > 0.001)
                                skyLightShadowMult = min(skyLightShadowMult, SeeleFarShadow(playerPos + cameraPosition, worldGeoNormal, lViewPos));
                        #endif
'''
LEAF_OLD = '''                                else skyLightShadowMult *= mix(NdotL * 0.4999 + 0.5, 1.0, shadowMixerM);
'''
LEAF_NEW = '''                                #ifdef SEELE_FAR_SHADOW
                                    else if (seeleSurface) skyLightShadowMult *= mix(NdotL * 0.36 + 0.64, 1.0, shadowMixerM);
                                #endif
                                else skyLightShadowMult *= mix(NdotL * 0.4999 + 0.5, 1.0, shadowMixerM);
'''
FADE = '''    #if defined SEELE_GEOFRONT && defined DISTANT_HORIZONS
        // SEELE R66 near far: real chunks fade into Distant Horizons, only where it has something to show.
        float seeleEdge = max(length(playerPos.xz), abs(playerPos.y)) / far;
        if (seeleEdge > 0.84 && seeleCavernOwnsDepth == 0 && cameraPosition.y > -128.0
            && 1.0 - smoothstep(0.84, 0.96, seeleEdge) < dither
            && texelFetch(dhDepthTex1, ivec2(gl_FragCoord.xy), 0).r < 1.0) discard;
    #endif
'''
TERRAIN_ANCHOR = '''        dither = fract(dither + goldenRatio * mod(float(frameCounter), 3600.0));
    #endif

    int subsurfaceMode = 0;
'''
WATER_ANCHOR = '''    #ifdef LIGHT_COLOR_MULTS
        lightColorMult = GetLightColorMult();
    #endif
    #ifdef ATM_COLOR_MULTS
        atmColorMult = GetAtmColorMult();
        sqrtAtmColorMult = sqrt(atmColorMult);
'''
LAMP_OLD = '''    } else if (mat == DH_BLOCK_ILLUMINATED) {
        emission = 2.5;
'''
LAMP_NEW = '''    } else if (mat == DH_BLOCK_ILLUMINATED) {
        emission = 0.9; // SEELE R66 near far
'''
LAMPLIGHT_OLD = '''vec2 lmCoordM = lmCoord;
'''
LAMPLIGHT_NEW = '''vec2 lmCoordM = lmCoord * vec2(0.94, 1.0); // SEELE R66 near far: one light value a block, the lamp's own beside a lamp
'''
SETTING = '''
# SEELE R66 near far: the mod's shadow past the shadow map
customTexture.seeleFarShade=projectseele:far_shadow_r66
'''


def replace(text, *pairs):
    newline = '\r\n' if '\r\n' in text else '\n'
    for old, new in pairs:
        old, new = old.replace('\n', newline), new.replace('\n', newline)
        if text.count(old) != 1:
            raise ValueError('Expected this once, found %d times: %s' % (text.count(old), old.strip().splitlines()[0]))
        text = text.replace(old, new)
    return text


def patch(read):
    """The changed members of the pack as {path: text}; read(path) gives one of its text members. Nothing if patched."""
    distant = read(FAR)
    if MARKER in distant:
        return {}
    terrain, water, lighting, properties = read(TERRAIN), read(WATER), read(LIGHTING), read(PROPERTIES)
    return {
        LIGHTING: replace(lighting, ('//Lighting//\n', FUNCTION), (MIX_OLD, MIX_NEW), (LEAF_OLD, LEAF_NEW)),
        TERRAIN: replace(terrain, (TERRAIN_ANCHOR, TERRAIN_ANCHOR.replace('    int sub', FADE + '\n    int sub'))),
        WATER: replace(water, (WATER_ANCHOR, FADE + '\n' + WATER_ANCHOR)),
        FAR: replace(distant, (LAMP_OLD, LAMP_NEW), (LAMPLIGHT_OLD, LAMPLIGHT_NEW)),
        PROPERTIES: properties.rstrip() + SETTING.replace('\n', '\r\n' if '\r\n' in properties else '\n'),
    }


def main():
    source, target = sys.argv[1:3]
    with zipfile.ZipFile(source) as zin, zipfile.ZipFile(target, 'w') as zout:
        changed = patch(lambda path: zin.read(path).decode('utf8'))
        for info in zin.infolist():
            zout.writestr(info, changed[info.filename].encode('utf8') if info.filename in changed else zin.read(info))
        zout.comment = zin.comment
    digest = lambda path: hashlib.sha256(open(path, 'rb').read()).hexdigest()
    print('source', digest(source))
    print('output', digest(target))
    print('changed', sorted(changed) or 'nothing (already patched)')


if __name__ == '__main__':
    main()
