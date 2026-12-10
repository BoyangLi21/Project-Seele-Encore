"""Close the light gaps round the three street launch exits of Tokyo-3 (owner 2026-12-09: the edges leak light).

Each exit's road plates close a 31 x 31 opening flush with the lawn (LaunchSurfacingTimelineR66, closed top y 81).
Round them the street had left the shaft open in two places, so daylight fell in and the shaft's glow showed out:
  * the seam between the plates' closed edge (15.5 from the hatch centre) and the fixed frame (hatch_frame of
    tv_facilities_r16.json, 16.3 across x and 16.55 across z): the barrier ring at y 80 under it is invisible and
    y 79 below that was open shaft;
  * outside the frame (17.4 / 17.15): cells of y 80 beyond the barrier square stood open over the shaft.
The seal fills y 79 under the barrier ring (the edge of the 33 x 33 barrier square, 16 from the centre) and the cells
of y 80 outside that square, out to 19 from the centre, that stand open over the shaft. None of these cells moves or
is owned by machinery; the opening, the barrier square and the rails stay as they are, and the carrier (29 wide) and
the EVA (17 wide) rise inside the opening. Opening, the road plates now slide under the frame into closed street, the
pocket beside the opening (LaunchSurfacingTimelineR66.strip). Where the frame stands over a cell of y 80 (frame top
y 81.02) the cell takes a bottom slab, so that no block face lies 0.02 under the frame's top.

    python tools/plan_r66_launch_rim_seal.py --world <save> --out <rows.json>

writes the rows for write_deep_cells.py --launch-rim-seal and reads nothing but the world.
"""
import argparse
import json
from pathlib import Path

RING = 16                       # cell offset of the barrier square's edge: half the 31 opening plus half a cell
BAND = 19                       # how far out from the centre y 80 is sealed: the shaft below reaches 18.5
FRAME_OUTER = (17.4, 17.15)     # hatch_frame outer half extents across x and z
FRAME_INNER = (16.3, 16.55)
SEAL_Y = 79
STREET_Y = 80
FULL = 'minecraft:black_concrete'
SLAB = 'projectseele:road_asphalt_slab[type=bottom,waterlogged=false]'
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}


def exits(world):
    """(centre x, centre z, opening x, opening z) of the street exit hatches: the SILO gates at street height."""
    owner = json.loads((Path(world) / 'ROOT_MECHANICAL_OWNER.json').read_bytes())
    found = [(g['frame']['position'][0], g['frame']['position'][2], g['silo_hatch']['opening_x'], g['silo_hatch']['opening_z'])
             for g in owner['gates'] if g.get('kind') == 'SILO' and abs(g['frame']['position'][1] - 80.02) < .1]
    if len(found) != 3 or any((ox, oz) != (31, 31) for _, _, ox, oz in found):
        raise SystemExit(f'Expected three 31 x 31 street exit hatches in the launch authority, found {found}')
    return found


def under_frame(dx, dz):
    """Whether the cell whose west/north corner lies dx, dz from the hatch centre has the fixed frame over part of it."""
    ox, oz = FRAME_OUTER
    ix, iz = FRAME_INNER
    x0, x1, z0, z1 = dx, dx + 1, dz, dz + 1
    if x1 <= -ox or x0 >= ox or z1 <= -oz or z0 >= oz:
        return False
    return not (x0 >= -ix and x1 <= ix and z0 >= -iz and z1 <= iz)


def expected(x, y, z, hatches):
    """The block the seal puts at a cell, or None for a cell the seal never touches."""
    for hx, hz, _, _ in hatches:
        cx, cz = abs(x + .5 - hx), abs(z + .5 - hz)
        if y == SEAL_Y and max(cx, cz) == RING:
            return FULL
        if y == STREET_Y and RING < max(cx, cz) <= BAND:
            return SLAB if under_frame(x - hx, z - hz) else FULL
    return None


def seal_refusal(rows, mechanical, hatches):
    """The first row the --launch-rim-seal switch does not allow, as a message; None if all pass."""
    for x, y, z, before, after in rows:
        if expected(x, y, z, hatches) != after:
            return f'{(x, y, z)}: not a cell of the street exit rim seal, or not its block ({before} -> {after})'
        if before not in AIR:
            return f'{(x, y, z)}: the rim seal only fills open cells ({before} -> {after})'
        if (x, y, z) in mechanical:
            return f'{(x, y, z)}: a machinery-owned cell'
    return None


def plan(world):
    import sys
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    from query_blocks import read_box
    from map_pipeline.launch_protection import load as launch_protection
    hatches = exits(world)
    mechanical = {tuple(box[:3]) for name, box in launch_protection(Path(world)).boxes if name == 'mechanical-cell'}
    rows = []
    for hx, hz, _, _ in hatches:
        lo = (int(hx - BAND) - 1, SEAL_Y, int(hz - BAND) - 1)
        hi = (int(hx + BAND) + 1, STREET_Y, int(hz + BAND) + 1)
        cells = read_box(Path(world), 'projectseele:geofront', lo, hi)
        for (x, y, z), before in sorted(cells.items()):
            after = expected(x, y, z, hatches)
            if after is None or before not in AIR or (x, y, z) in mechanical:
                continue
            # y 80 only where it stands open over the shaft; grooves over the street's concrete stay.
            if y == STREET_Y and cells.get((x, SEAL_Y, z)) not in AIR:
                continue
            rows.append([x, y, z, before, after])
    refusal = seal_refusal(rows, mechanical, hatches)
    if refusal:
        raise SystemExit(refusal)
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('--world', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    a = parser.parse_args()
    rows = plan(a.world)
    a.out.write_text(json.dumps(rows))
    print(f'{len(rows)} rows -> {a.out}')


if __name__ == '__main__':
    main()
