"""Shader pack far leaves (R66): Distant Horizons' leaves take the brightness of the same trees as real chunks.

Measured 2026-12-04 at noon, same camera, render distance 18 against 6, 112-272 blocks out: DH's leaves stood brighter
than the same leaves as real chunks by 2-11 % red, 6-14 % green, 2-9 % blue; concrete and terracotta matched within 2 %
and town lawns within 5 %. The owner agreed on 12-05 to take the far leaves down by about a tenth. This multiplies the
albedo of DH_BLOCK_LEAVES in the pack's DH terrain program by FACTOR, after the pack's own leaf material (whose
smoothness and highlight read the undarkened colour, so the sheen stays) and before the lighting. Grass, the real
chunks' leaves and every other DH material are untouched. Only shaders/program/dh_terrain.glsl changes; every other
entry of the archive stays byte for byte.

tools/package_r60.py applies it to the shipped pack under the pack's own file name. Standalone (prints both SHA-256
and the changed path):

  python tools/shader_far_leaves_r66.py <pack.zip> <out.zip>
"""
import hashlib
import sys
import zipfile

MEMBER = 'shaders/program/dh_terrain.glsl'
MARKER = 'SEELE R66 far leaves'
FACTOR = (0.925, 0.90, 0.94)
ANCHOR = '''    if (mat == DH_BLOCK_LEAVES) {
        #include "/lib/materials/specificMaterials/terrain/leaves.glsl"
'''
ADDITION = '''        // SEELE R66 far leaves: DH's leaves stood about a tenth brighter than the same trees as real chunks.
        color.rgb *= vec3(%.3f, %.3f, %.3f);
''' % FACTOR


def patch_text(text):
    """dh_terrain.glsl with the far leaves darkened; unchanged if it is already there."""
    if MARKER in text:
        return text
    newline = '\r\n' if '\r\n' in text else '\n'
    anchor, addition = ANCHOR.replace('\n', newline), ADDITION.replace('\n', newline)
    if text.count(anchor) != 1:
        raise ValueError('Expected one DH leaves material in %s, found %d' % (MEMBER, text.count(anchor)))
    return text.replace(anchor, anchor + addition)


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
