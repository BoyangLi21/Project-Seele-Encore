"""Shader pack (R66): real chunks above ground fade into the far terrain, and its lamps look like the near ones.

The real chunks ended in a hard edge at the render distance. Owner, 2026-12-07: "远景和近景差距过大，缝隙过大", the
pack may change.

  * Real chunks fade out over the last eighth of the render distance where Distant Horizons has drawn something behind
    them; where it has not, they stay.
  * Lit windows and lamps in Distant Horizons shine as the real ones do; they were white where those are orange, and lit
    the wall around them as brightly.

The GeoFront cavity is left as it is. tools/package_r60.py applies it to the shipped pack. Standalone (prints both SHA-256
and the changed paths):

  python tools/shader_near_far_r66.py <pack.zip> <out.zip>
"""
import hashlib
import sys
import zipfile

MARKER = 'SEELE R66 near far'
TERRAIN = 'shaders/program/gbuffers_terrain.glsl'
WATER = 'shaders/program/gbuffers_water.glsl'
FAR = 'shaders/program/dh_terrain.glsl'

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
    terrain, water = read(TERRAIN), read(WATER)
    return {
        TERRAIN: replace(terrain, (TERRAIN_ANCHOR, TERRAIN_ANCHOR.replace('    int sub', FADE + '\n    int sub'))),
        WATER: replace(water, (WATER_ANCHOR, FADE + '\n' + WATER_ANCHOR)),
        FAR: replace(distant, (LAMP_OLD, LAMP_NEW), (LAMPLIGHT_OLD, LAMPLIGHT_NEW)),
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
