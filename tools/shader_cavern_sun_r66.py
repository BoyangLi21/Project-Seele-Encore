"""Shader pack lighting for the GeoFront cavity (R66): the floor and the lake past the shadow map stand in the same noon.

The cavity keeps a fixed noon. Complementary lights a surface inside the shadow map's reach (about 147 blocks with the
pack's shadowDistance 160) from the shadow map, which holds the ground and the trees but not the roof 500 blocks up, so
the near floor and lake stand in full sun. Past that reach it falls back to the sky light to the eighth power, and the
cavity has no sky light: everything beyond about 147 blocks lost the sun. The owner saw a sharp ring around himself on
the lake and the floor (2026-12-02: near very sharp, far very poor).

This makes the fallback open sun while the camera is in the cavity with its far view up (the mod's own uniform
seeleCavernOwnsDepth, already in the pack) and the surface lies above the cavity floor and outside the authored halls
that the pack's own R38 fill already treats as interiors (the pyramid and the transfer hall). Inside the shadow map's
reach nothing changes. Only shaders/lib/lighting/mainLighting.glsl changes; every other entry of the archive stays
byte for byte. A pack without the mod's uniform gets 0 for it and is lit as before.

tools/package_r60.py applies it to the shipped pack under the pack's own file name. Standalone (prints both SHA-256
and the changed path):

  python tools/shader_cavern_sun_r66.py <pack.zip> <out.zip>
"""
import hashlib
import sys
import zipfile

MEMBER = 'shaders/lib/lighting/mainLighting.glsl'
MARKER = 'SEELE R66 cavern sun'
ANCHOR = '''    #ifdef OVERWORLD
        float skyLightShadowMult = pow2(pow2(lightmapY2));
    #else
        float skyLightShadowMult = 1.0;
    #endif
'''
ADDITION = '''    #ifdef SEELE_GEOFRONT
        // SEELE R66 cavern sun: past the shadow map the cavity floor and lake keep the noon sun (no sky light here).
        if (seeleCavernOwnsDepth != 0) {
            float seeleCavity = (1.0 - smoothstep(1868.0, 1900.0, length(cameraPosition.xz - vec2(32.0, 320.0))))
                * smoothstep(-530.0, -514.0, cameraPosition.y) * (1.0 - smoothstep(40.0, 56.0, cameraPosition.y));
            vec3 seeleAt = playerPos + cameraPosition;
            vec3 seeleHall = seeleAt - vec3(seeleHeadquartersX, seeleHeadquartersY, seeleHeadquartersZ);
            vec3 seeleHallIn = min(seeleHall - vec3(-100.0, -480.0, 175.0), vec3(175.0, -315.0, 430.0) - seeleHall);
            vec3 seeleTransferIn = min(seeleAt - vec3(-40.0, -455.0, -300.0), vec3(122.0, -350.0, -15.0) - seeleAt);
            float seeleIndoor = max(smoothstep(-6.0, 4.0, min(seeleHallIn.x, min(seeleHallIn.y, seeleHallIn.z))),
                smoothstep(-6.0, 4.0, min(seeleTransferIn.x, min(seeleTransferIn.y, seeleTransferIn.z))));
            skyLightShadowMult = mix(skyLightShadowMult, 1.0,
                seeleCavity * smoothstep(-546.0, -530.0, seeleAt.y) * (1.0 - seeleIndoor));
        }
    #endif
'''


def patch_text(text):
    """mainLighting.glsl with the cavity's open-sun fallback; unchanged if it is already there."""
    if MARKER in text:
        return text
    newline = '\r\n' if '\r\n' in text else '\n'
    anchor, addition = ANCHOR.replace('\n', newline), ADDITION.replace('\n', newline)
    if text.count(anchor) != 1:
        raise ValueError('Expected one sky-light shadow fallback in %s, found %d' % (MEMBER, text.count(anchor)))
    if 'uniform int seeleHeadquartersX;' not in text:
        raise ValueError('The pack lacks the R38 headquarters uniforms in ' + MEMBER)
    return text.replace(anchor, anchor + addition)


def main():
    source, target = sys.argv[1:3]
    changed = []
    with zipfile.ZipFile(source) as zin, zipfile.ZipFile(target, 'w') as zout:
        if 'uniform int seeleCavernOwnsDepth;' not in zin.read('shaders/lib/uniforms.glsl').decode('utf8'):
            raise ValueError('The pack lacks the seeleCavernOwnsDepth uniform (patch it with tools/package_r60.py first)')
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
