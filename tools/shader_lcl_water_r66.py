"""LCL as the shader pack's water (R66): the pack shades projectseele:lcl with its own water material, tinted LCL.

The SEELE adaptation of Complementary already names LCL in shaders/block.properties (block.32001) and gives it the
water material in gbuffers_water and lib/materials/specificMaterials/translucents/water.glsl (colour from the
fluid's vertex tint, a denser depth fog). Two gaps remain:

- With the pack's Integrated PBR profile (RP_MODE 1, the pack default) gbuffers_water takes its materials from
  lib/materials/materialHandling/translucentMaterials.glsl, where 32001 falls into the ice branch: LCL is then shaded
  as a sheet of ice, without the water's waves and fog. This routes 32001 to the water material there too.
- The depth fog of LCL is the water's times a density (4.0 in the review pack). --density sets it; DENSITY (8.0, as
  the client's default hangarLclDensity, which sets the colour of the wet bays' LCL in the same unit) is what the
  friends' pack ships with (tools/package_r60.py). Of what lies d blocks behind the surface, 1 - 0.75 exp(-0.075
  density d) is hidden: 5 light, 8 medium, 12 thick.

The wet bays' LCL surface is drawn by the mod (HangarLclSurface) with the pack's id for projectseele:lcl, so it goes
through the same water program as every LCL and water block. Every other entry of the archive stays byte for byte.

  python tools/shader_lcl_water_r66.py <pack.zip> <out.zip> [--density 8.0]
"""
import hashlib
import re
import sys
import zipfile

MATERIALS = 'shaders/lib/materials/materialHandling/translucentMaterials.glsl'
WATER = 'shaders/lib/materials/specificMaterials/translucents/water.glsl'
BLOCKS = 'shaders/block.properties'
NOTE = 'SEELE_LOCAL_PRIVATE_ADAPTATION.txt'
ROUTE_OLD = 'if (mat == 32000) { // Water'
ROUTE_NEW = 'if (mat == 32000 || mat == 32001) { // Water and Project SEELE LCL'
FOG = re.compile(r'(if \(mat == 32001\) lViewPosDifM \*= )([0-9.]+)(;)')
DENSITY = 8.0


def patch_materials(text):
    if ROUTE_NEW in text:
        return text
    if text.count(ROUTE_OLD) != 1:
        raise ValueError('Expected one water branch in %s, found %d' % (MATERIALS, text.count(ROUTE_OLD)))
    return text.replace(ROUTE_OLD, ROUTE_NEW)


def patch_water(text, density):
    found = FOG.findall(text)
    if len(found) != 1:
        raise ValueError('Expected one LCL fog multiplier in %s, found %d' % (WATER, len(found)))
    if density is None:
        return text
    return FOG.sub(lambda m: m.group(1) + ('%.6f' % density) + m.group(3), text)


def check_blocks(text):
    if not re.search(r'(?m)^block\.32001\s*=.*\bprojectseele:lcl\b', text):
        raise ValueError('The pack does not give projectseele:lcl the id 32001; patch it with the SEELE adaptation first')


def main():
    args = sys.argv[1:]
    density = None
    if '--density' in args:
        at = args.index('--density')
        density = float(args[at + 1])
        del args[at:at + 2]
    source, target = args
    changed = []
    with zipfile.ZipFile(source) as zin:
        names = set(zin.namelist())
        for member in (MATERIALS, WATER, BLOCKS):
            if member not in names:
                raise ValueError('Missing ' + member)
        check_blocks(zin.read(BLOCKS).decode('utf8'))
        with zipfile.ZipFile(target, 'w') as zout:
            for info in zin.infolist():
                data = zin.read(info)
                if info.filename in (MATERIALS, WATER, NOTE):
                    text = data.decode('utf8')
                    if info.filename == MATERIALS:
                        patched = patch_materials(text)
                    elif info.filename == WATER:
                        patched = patch_water(text, density)
                    else:
                        line = 'R66: LCL takes the water material in every PBR profile (tools/shader_lcl_water_r66.py).'
                        patched = text if line in text else text.rstrip('\r\n') + '\n' + line + '\n'
                        if density is not None:
                            fog = 'R66: LCL depth fog density '
                            kept = [x for x in patched.splitlines() if not x.startswith(fog)]
                            patched = '\n'.join(kept + [fog + '%g (--density).' % density]) + '\n'
                    if patched != text:
                        data = patched.encode('utf8')
                        changed.append(info.filename)
                zout.writestr(info, data)
            zout.comment = zin.comment
    digest = lambda path: hashlib.sha256(open(path, 'rb').read()).hexdigest()
    print('source', digest(source))
    print('output', digest(target))
    print('changed', changed or 'nothing (already patched)')


if __name__ == '__main__':
    main()
