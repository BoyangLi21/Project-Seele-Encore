"""Shader pack water in the GeoFront cavity (R66): one blue lake from the player's feet to the far shore.

The cavity keeps a fixed noon (tools/shader_cavern_sun_r66.py), and its water showed three lights at once. Past the
shadow map it stood in the sun, pale grey. Within it, it did so from the ground, but from a height the shadow map reaches
the roof, and the water lay in its shadow, dark blue. And where the box that stands for the pyramid's inside (the R38
fill) reaches over the basin beside it, it had the halls' light, dark blue with a straight edge. The owner saw two of
them in that basin (2026-12-07) and asked for the far water to look like the near water.

This gives the cavity's water one light while its far view is up: the cavity's own, with about a third of the sun's, near
the dark blue he sees at his feet. It mirrors the haze everywhere, and keeps its pattern, its see-through depth and the
reflections of what stands around it. LCL, the water above ground and everything but water are lit as before. Only
shaders/lib/lighting/mainLighting.glsl changes; every other entry of the archive stays byte for byte. The mod's far lake
follows the installed pack by itself (MARKER).

tools/package_r60.py applies it to the shipped pack under the pack's own file name. Standalone (prints both SHA-256
and the changed path):

  python tools/shader_cavern_water_r66.py <pack.zip> <out.zip>
"""
import hashlib
import sys
import zipfile

MEMBER = 'shaders/lib/lighting/mainLighting.glsl'
MARKER = 'SEELE R66 cavern water'
ANCHOR = '''    minLighting = max(minLighting, vec3(0.18, 0.20, 0.23) * seeleFill * (1.0 - lightmapYM));
'''
ADDITION = '''    #if defined SEELE_GEOFRONT && defined GBUFFERS_WATER
        // SEELE R66 cavern water: the lake has one light, near and far, under the roof's shadow or past the shadow map.
        if (mat == 32000 && seeleCavernOwnsDepth != 0) {
            float seeleLake = (1.0 - smoothstep(1868.0, 1900.0, length(cameraPosition.xz - vec2(32.0, 320.0))))
                * smoothstep(-530.0, -514.0, cameraPosition.y) * (1.0 - smoothstep(40.0, 56.0, cameraPosition.y));
            seeleFill *= 1.0 - seeleLake;
            // 0.58 a channel still mirrors the whole haze (skyLightFactor); half the light with it leaves 0.29 of the sun
            shadowMult = mix(shadowMult, vec3(0.58), seeleLake);
            lightColorM *= 1.0 - 0.5 * seeleLake;
        }
    #endif
'''


def patch_text(text):
    """mainLighting.glsl with one light for the cavity's water; unchanged if it is already there."""
    if MARKER in text:
        return text
    newline = '\r\n' if '\r\n' in text else '\n'
    anchor, addition = ANCHOR.replace('\n', newline), ADDITION.replace('\n', newline)
    if text.count(anchor) != 1:
        raise ValueError('Expected one R38 fill in %s, found %d' % (MEMBER, text.count(anchor)))
    return text.replace(anchor, addition + anchor)


def main():
    source, target = sys.argv[1:3]
    changed = []
    with zipfile.ZipFile(source) as zin, zipfile.ZipFile(target, 'w') as zout:
        for info in zin.infolist():
            data = zin.read(info)
            if info.filename == MEMBER:
                text = data.decode('utf8')
                patched = patch_text(text)
                if patched != text:
                    data = patched.encode('utf8'); changed.append(info.filename)
            zout.writestr(info, data)
        zout.comment = zin.comment
    digest = lambda path: hashlib.sha256(open(path, 'rb').read()).hexdigest()
    print('source', digest(source))
    print('output', digest(target))
    print('changed', changed or 'nothing (already patched)')


if __name__ == '__main__':
    main()
