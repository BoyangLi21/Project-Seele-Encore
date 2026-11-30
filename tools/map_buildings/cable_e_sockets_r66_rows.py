"""Phase E (umbilical R66): rows for working street sockets at the A3 power buildings of Tokyo-3. Reads only.

usage: make_socket_rows.py WORLD OUT_DIR

Each socket stands on the lot ring in front of its A3 tower's south face (the face with the socket panel and the
entrance), just east of the entrance path and directly under the panel's east frame column: (cx+4, 81, cz+11), with
a 3 x 3 yellow/black hazard pad let into the lawn under it (y 80, cx+3..cx+5, cz+10..cz+12). It is outside the
tower's footprint (cz+9 is the last footprint row), so it is not city lift cargo: it stays put while the towers
travel and is the same socket in the raised and the lowered city. Nothing stands higher than the socket itself, so
the line of sight from a Unit's chest reaches its open top from any side.

The socket row carries its block entity ({"id": "projectseele:umbilical_pylon", "snbt": "{}"}), the same NBT the
existing sockets hold: without it the loaded-socket index never learns of the socket. write_deep_cells.py takes that
id only once 'projectseele:umbilical_pylon' is added to its PROJECT_ENTITIES.

Writes socket_rows.json (towers 20, 38, 46), socket_rows_t29_optional.json (the lot of tower 29, which R66 option C
turned into a twin tower without the panel) and yashima_cover_be_rows.json (the block entity the Yashima cover
socket lacks; before and after are the same block).
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools/map_buildings')
from tokyo3_plates_r66 import World  # noqa: E402

SOCKET = 'projectseele:umbilical_pylon'
ENTITY = {'id': SOCKET, 'snbt': '{}'}
YELLOW, BLACK = 'minecraft:yellow_concrete', 'minecraft:black_concrete'
A3 = {20: (-50, 180), 38: (70, 140), 46: (110, 340)}
T29 = {29: (-10, 300)}
YASHIMA_COVER = (-1210, 187, -1420)


def site_rows(w, cx, cz):
    sx, sz = cx + 4, cz + 11
    rows = []
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            x, z = sx + dx, sz + dz
            rows.append([x, 80, z, w.state(x, 80, z), YELLOW if (x + z) % 2 == 0 else BLACK])
    rows.append([sx, 81, sz, w.state(sx, 81, sz), SOCKET, ENTITY])
    return rows


def main():
    world, out = Path(sys.argv[1]), Path(sys.argv[2])
    w = World(world)
    out.mkdir(parents=True, exist_ok=True)
    main_rows = [r for t, (cx, cz) in sorted(A3.items()) for r in site_rows(w, cx, cz)]
    t29 = [r for t, (cx, cz) in T29.items() for r in site_rows(w, cx, cz)]
    x, y, z = YASHIMA_COVER
    cover = [[x, y, z, w.state(x, y, z), SOCKET, ENTITY]]
    (out / 'socket_rows.json').write_text(json.dumps(main_rows), 'utf8')
    (out / 'socket_rows_t29_optional.json').write_text(json.dumps(t29), 'utf8')
    (out / 'yashima_cover_be_rows.json').write_text(json.dumps(cover), 'utf8')
    print(json.dumps(dict(socket_rows=len(main_rows), t29_rows=len(t29), yashima_cover_rows=len(cover),
                          sockets={t: [cx + 4, 81, cz + 11] for t, (cx, cz) in {**A3, **T29}.items()})))


if __name__ == '__main__':
    main()
