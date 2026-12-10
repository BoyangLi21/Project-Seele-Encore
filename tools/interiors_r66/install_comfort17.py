"""Plan the reviewed C17 and ward 102 against a named saved world; never writes to that world."""

import argparse
import gzip
import json
from pathlib import Path

from plan import AIR, REG, Plan, World, emit, m
from canon_homes import door
from comfort17_game_layout import (
    ORIGIN,
    doors,
    fixtures,
    home_beds,
    ordinary_fixtures,
    light_cells,
    dwelling_entries,
)
from comfort17_landing import prepare, LIFT_ID
from revision import bed
import ward102

HERE = Path(__file__).resolve().parent
STRUCT = "projectseele:comfort17_structure[tile={}]"
BATCH = "b915_comfort17"  # 908 the building; 911/912 the 12-10 repairs; 914 the joined Katsuragi flat; 915 its oven


def clearance(p):
    # Existing C17, the reviewed footprint and the adjacent apartment authorised at (-34,167,807).
    # Include its rooftop water tank and gutters. The parking pad and street lamps are outside these boxes.
    p.box(-68, 133, 766, -17, 180, 784, AIR)
    p.box(-67, 133, 785, -18, 178, 803, AIR)
    p.box(-42, 133, 791, -17, 169, 811, AIR)
    # The former apartment's remaining platform becomes a short lawn behind the new rear patio.
    p.box(-42, 132, 804, -17, 132, 811, m("grass_block[snowy=false]"))
    for x in range(-67, -17):
        for z in range(767, 804):
            p.put(x, 132, z, m("smooth_stone"))
            # Underpin only where the original grade drops below the slab.
            for y in range(131, 119, -1):
                if p.world.get(x, y, z) not in (AIR, "minecraft:cave_air", "minecraft:water"):
                    break
                p.put(x, y, z, m("stone"))
    for x in range(-44, -37):
        for z in range(763, 769):
            p.put(x, 132, z, m("polished_andesite"))
            p.box(x, 133, z, x, 135, z, AIR)
    # Elevators formerly projected one block below the lowest slab.
    p.box(-43, 131, 769, -37, 131, 775, m("stone"))


def building(p):
    clearance(p)
    tiles = json.loads(gzip.decompress((HERE / "comfort17_placement.json.gz").read_bytes()))
    anchors = {}
    for x, y, z, index in tiles:
        if index:
            anchors[x, y, z] = index
        p.put(x, y, z, STRUCT.format(index))
    for pos, facing, kind in doors():
        x, y, z = pos
        for dy, state in enumerate(
            door("birch_door", facing, "right" if pos == (-41, 133, 768) else "left")
        ):
            p.put(x, y + dy, z, kind + state[state.index("[") :])
    for pos, kind, direction in fixtures():
        p.prop(*pos, kind, direction)
    for pos, kind, direction in home_beds():
        bed(p, *pos, kind, direction)
    for pos, kind, direction in ordinary_fixtures():
        if kind == "bed":
            p.futon(*pos, direction)
        else:
            p.prop(*pos, kind, direction)
    # The fine model of the stove opens this working oven in the slab cell under the east burner. It draws nothing:
    # a vanilla furnace there showed through the kitchen floor and hung below the ceiling of the flat underneath.
    p.put(-34, 166, 777, "projectseele:comfort17_furnace[facing=north,lit=false]")
    p.tags[-34, 166, 777] = {"id": "projectseele:comfort17_furnace", "snbt": "{}"}
    for pos in light_cells():
        if p.cells.get(pos, AIR) == AIR:
            p.put(*pos, m("light[level=11,waterlogged=false]"))
    binding = prepare(p)
    # All mesh anchors must survive furniture, door and lift installation, including after clipping.
    for pos, index in anchors.items():
        if p.cells[pos] != STRUCT.format(index):
            raise ValueError(("overwritten model anchor", pos, index, p.cells[pos]))
    assert len(list(dwelling_entries())) == 110
    return binding


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("world", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    world = World(args.world / REG)
    c, w = Plan(world), Plan(world)
    binding = building(c)
    ward102.build(w)
    emit({BATCH: c, "ward102_check": w}, args.output)
    public = json.loads((args.world / "public_lifts_r65.json").read_text("utf-8-sig"))
    found = [i for i, m in enumerate(public["lifts"]) if m["id"] == LIFT_ID]
    assert len(found) == 1, found
    public["lifts"][found[0]] = binding
    (args.output / BATCH / "public_lifts_r65.json").write_text(
        json.dumps(public, ensure_ascii=False, indent=1) + "\n", "utf8"
    )


if __name__ == "__main__":
    main()
