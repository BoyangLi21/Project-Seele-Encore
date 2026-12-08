"""Batch 798: the work consoles of the hangar crew, on the walkway rails beside each EVA (owner, 2026-12-08).

The hall lies wholly inside the 32-block launch route reservations, so the writer refuses any cell there (see
plan_r66_dogma_doorway). write_deep_cells --hangar-consoles admits a row inside the reservation only when it puts a
hangar console into one of these eighteen air cells, right above a rail, and never on a mechanical cell. The EVA lanes
run at x -11.5, 30.5 and 72.5, each 17 wide: every console stands 8 or 9 blocks beside its lane.

  python tools/plan_r66_hangar_consoles.py ROWS.json
"""
import json
import sys

Y, ROWS_Z = -1013, (318, 324, 329)           # HangarCrewR66.CONSOLES
COLUMNS = {-29: 'east', 13: 'east', 55: 'east', 5: 'west', 47: 'west', 89: 'west'}


def console(x, y, z, before, after):
    return (y == Y and z in ROWS_Z and x in COLUMNS and before == 'minecraft:air'
            and after == f'projectseele:hangar_console[facing={COLUMNS[x]}]')


if __name__ == '__main__':
    rows = [[x, Y, z, 'minecraft:air', f'projectseele:hangar_console[facing={facing}]'] for z in ROWS_Z for x, facing in COLUMNS.items()]
    with open(sys.argv[1], 'w', encoding='utf8') as out:
        json.dump(rows, out)
    print(len(rows), 'rows')
