"""Retire Unit-00's shield well in Tokyo-3's launch row (owner 2026-12-09): fill it in and make its ground a helipad.

The well (r47_equipment_vaults.json, "r47/shield_vault") is a shaft 29 by 29 from y 27 to y 79 in a shell of
structural panels, under a lid of barriers at y 80 framed by a ring of machine hazard blocks, with one armament
station entity at (154.5, 80, -35.5). From R66 the shield comes only from the Yashima summit rack, so the well goes:

    python tools/retire_shield_well.py rows   --world <save> --out <rows.json>
        Block rows for tools/write_deep_cells.py: the shaft filled with stone, and the lid and its frame turned into a
        31 by 31 helipad flush with the floor panels round it: grey concrete, a white edge with a green light every
        five blocks, a yellow touchdown circle and a white H. Reads only.

    python tools/retire_shield_well.py remove --world <save> --out <new backup folder>
        After the rows are written: removes the station entity and the well's entry in the equipment well record.
        The entities file and the record are copied to --out first.

`remove` refuses unless everything fits: the helipad is in place, exactly one armament station with the shield stands
at the centre, it is the well's recorded station, stowed, carries nothing on it, and no unit has the well's shield
on loan. The new jar also drops a retired well's station and record by itself (EquipmentVaultsR47), so a save
nobody runs this on is cleaned when the station's chunk loads.
"""
import argparse
import json
import math
import shutil
from collections import Counter
from pathlib import Path

import nbtlib

from install_r53_carrier_trays import stopped_world
from retire_rifle_station import Blocks, ENTITIES
from write_deep_cells import read_chunk, write_chunk

WELL = 'r47/shield_vault'
VAULTS_DATA = 'dimensions/projectseele/geofront/data/projectseele_equipment_vaults_r47.dat'
SORTIES_DATA = 'dimensions/projectseele/geofront/data/projectseele_armed_sorties_r48.dat'
STATION = 'projectseele:nerv_armament_station'
POSITION = (154.5, 80.0, -35.5)
SHIELD = 7
STOWED = 0
PAD_Y = 80
SHELL_X = range(139, 170)               # the shell and the lid's frame, 31 across
SHELL_Z = range(-51, -20)
SHAFT_Y = range(27, 80)                 # inside the shell, over the floor at y 26
LID = 'minecraft:barrier'
FRAME = 'projectseele:nerv_machine_hazard'
WALL = 'projectseele:nerv_structural_panel'
FLOOR = 'projectseele:nerv_floor_panel'
FILL = 'minecraft:stone'
FIELD = 'minecraft:gray_concrete'
WHITE = 'minecraft:white_concrete'
YELLOW = 'minecraft:yellow_concrete'
LIGHT = 'minecraft:verdant_froglight[axis=y]'
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}


def pad(i, j):
    """The helipad block at i, j (0..30 from the shell's north-west corner)."""
    edge = i in (0, 30) or j in (0, 30)
    if edge:
        return LIGHT if i % 5 == 0 and j % 5 == 0 else WHITE
    di, dj = abs(i - 15), abs(j - 15)
    # H: legs 3 wide along z, 13 long; crossbar 3 by 3 between them.
    if dj <= 6 and (2 <= di <= 4 or di <= 1 and dj <= 1):
        return WHITE
    if 9 <= math.hypot(di, dj) < 10:
        return YELLOW
    return FIELD


def cells():
    """(cell, expected before, after) for every row, in writing order."""
    for x in SHELL_X:
        for z in SHELL_Z:
            inner = x not in (SHELL_X[0], SHELL_X[-1]) and z not in (SHELL_Z[0], SHELL_Z[-1])
            for y in SHAFT_Y:
                if inner:
                    yield (x, y, z), AIR, FILL
            yield (x, PAD_Y, z), {LID} if inner else {FRAME}, pad(x - SHELL_X[0], z - SHELL_Z[0])


def rows(world, out):
    blocks = Blocks(world)
    listed, found = [], Counter()
    for (x, y, z), expected, after in cells():
        state = blocks.state(x, y, z)
        found[state] += 1
        if state not in expected:
            raise SystemExit(f'The well is not what this tool fills: {state} at {(x, y, z)}')
        listed.append([x, y, z, state, after])
    walls = Counter(blocks.state(x, y, z) for y in SHAFT_Y for x in SHELL_X for z in SHELL_Z
                    if x in (SHELL_X[0], SHELL_X[-1]) or z in (SHELL_Z[0], SHELL_Z[-1]))
    ring = Counter(blocks.state(x, PAD_Y, z) for x in range(SHELL_X[0] - 1, SHELL_X[-1] + 2)
                   for z in range(SHELL_Z[0] - 1, SHELL_Z[-1] + 2) if x not in SHELL_X or z not in SHELL_Z)
    above = Counter(blocks.state(x, y, z) for x in SHELL_X for z in SHELL_Z for y in range(PAD_Y + 1, PAD_Y + 41))
    if set(walls) != {WALL} or set(ring) != {FLOOR} or set(above) - AIR:
        raise SystemExit(f'Unexpected surroundings: shell {dict(walls)}, ring round the pad {dict(ring)}, above {dict(above)}')
    if out.exists():
        raise SystemExit(f'{out} is already there')
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(listed), 'utf8')
    print(json.dumps({'rows': len(listed), 'before': dict(found), 'after': dict(Counter(r[4] for r in listed)), 'file': str(out)}))


def uuid_text(ints):
    return ''.join('%08x' % (int(v) & 0xFFFFFFFF) for v in ints)


def remove(world, out):
    record_file = world / VAULTS_DATA
    record = nbtlib.load(str(record_file))
    wells, loans = record['data']['Wells'], record['data']['Loans']
    if WELL not in wells:
        raise SystemExit('The well record has no shield well; nothing changed')
    if WELL in loans:
        raise SystemExit('A unit still has the well\'s shield on loan; nothing changed')
    recorded = uuid_text(wells[WELL])
    sorties_file = world / SORTIES_DATA
    if sorties_file.is_file():
        selections = nbtlib.load(str(sorties_file))['data'].get('Selections', [])
        if any(int(s.get('Payload', -1)) == SHIELD for s in selections):
            raise SystemExit('An armed sortie still waits on the shield well; nothing changed')
    cx, cz = math.floor(POSITION[0]) >> 4, math.floor(POSITION[2]) >> 4
    entities = world / ENTITIES / f'r.{cx >> 5}.{cz >> 5}.mca'
    with stopped_world(world):
        blocks = Blocks(world)
        unpaved = [cell for cell, _, after in cells() if cell[1] == PAD_Y and blocks.state(*cell) != after]
        if unpaved:
            raise SystemExit(f'{len(unpaved)} cells of the helipad are not in place yet, first {unpaved[0]}; write the rows first')
        buf = bytearray(entities.read_bytes())
        slot, loc, count, root = read_chunk(buf, cx, cz)
        found = [i for i, e in enumerate(root['Entities'])
                 if str(e['id']) == STATION and [float(v) for v in e['Pos']] == list(POSITION)]
        if len(found) != 1:
            raise SystemExit(f'{len(found)} armament stations stand at the well; nothing changed')
        station = root['Entities'][found[0]]
        if int(station.get('PayloadR47', -1)) != SHIELD or str(station.get('ForgeData', {}).get('R47Vault', '')) != WELL:
            raise SystemExit('The station there is not the shield well\'s; nothing changed')
        if uuid_text(station['UUID']) != recorded:
            raise SystemExit('The station there is not the one the well record names; nothing changed')
        if int(station['StationState']) != STOWED or float(station['LiftProgress']) != 0 or float(station['HatchProgress']) != 0:
            raise SystemExit('The station is not stowed; nothing changed')
        if 'Passengers' in station:
            raise SystemExit('Something rides the station; nothing changed')
        del root['Entities'][found[0]]
        write_chunk(buf, slot, loc, count, root)

        out.mkdir(parents=True, exist_ok=False)
        for source in (entities, record_file):
            target = out / source.relative_to(world)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, target)
        entities.write_bytes(buf)
        del wells[WELL]
        record.save(str(record_file), gzipped=True)
    print(json.dumps({'removed': STATION, 'uuid': recorded, 'position': list(POSITION), 'record': WELL, 'backup': str(out)}))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('step', choices=('rows', 'remove'))
    parser.add_argument('--world', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    a = parser.parse_args()
    (rows if a.step == 'rows' else remove)(a.world, a.out)


if __name__ == '__main__':
    main()
