"""Move only the saved Comfort 17 elevator group after batch 908 has installed the new controller blocks."""

import argparse
import copy
import json
import os
import shutil
import sys
from pathlib import Path

import nbtlib

from comfort17_landing import CX, CZ, LIFT_ID, prepare
from comfort17_layout import TOP_FLOOR, floor_z
from comfort17_game_layout import ORIGIN
from plan import REG, Plan, World

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from install_r53_carrier_trays import stopped_world
from write_deep_cells import read_chunk

OLD = "-43;772"
NEW = f"{CX + 3};{CZ}"
FLOORS = [ORIGIN[1] + floor_z(k) for k in range(1, TOP_FLOOR + 1)]


def native_entities(world):
    region = world / REG
    positions = {(CX + 3, y, CZ) for y in FLOORS} | {
        (CX + 2, FLOORS[0] + offset, CZ) for offset in (1, 2)
    }
    result = {}
    for cx, cz in {(x >> 4, z >> 4) for x, y, z in positions}:
        buf = (region / f"r.{cx >> 5}.{cz >> 5}.mca").read_bytes()
        _, _, _, chunk = read_chunk(buf, cx, cz)
        for tag in chunk.get("block_entities", []):
            pos = tuple(int(tag[axis]) for axis in ("x", "y", "z"))
            if pos in positions:
                result[pos] = tag
    return result


def merge_public_directory(world, backup, blocks):
    path = world / "public_lifts_r65.json"
    directory = json.loads(path.read_text("utf-8-sig"))
    indices = [i for i, lift in enumerate(directory["lifts"]) if lift["id"] == LIFT_ID]
    if len(indices) != 1:
        raise ValueError("Expected exactly one public Comfort 17 lift.")
    index = indices[0]
    binding = json.loads(json.dumps(prepare(Plan(blocks))))
    if directory["lifts"][index] == binding:
        return
    controllers = {
        (int(f["controller"][0]), int(f["controller"][2])) for f in directory["lifts"][index]["floors"]
    }
    if controllers not in ({(-43, 772)}, {(CX + 3, CZ)}):
        raise ValueError("Unknown public elevator at the Comfort 17 identity.")
    backup.mkdir(parents=True, exist_ok=True)
    dest = backup / "before-comfort17-public_lifts_r65.json"
    if not dest.exists():
        shutil.copy2(path, dest)
    directory["lifts"][index] = binding
    tmp = path.with_suffix(".c17.tmp")
    try:
        tmp.write_text(json.dumps(directory, ensure_ascii=False, indent=1) + "\n", "utf8")
        if json.loads(tmp.read_text("utf8")) != directory:
            raise ValueError("Public lift readback failed.")
        os.replace(tmp, path)
    finally:
        tmp.unlink(missing_ok=True)


def migrate(world, backup):
    datafile = world / "dimensions/projectseele/geofront/data/capabilities.dat"
    with stopped_world(world):
        blocks = World(world / REG)
        controllers = native_entities(world)
        for y in FLOORS:
            if blocks.get(CX + 3, y, CZ) != "movingelevators:elevator_block[facing=west]":
                raise ValueError(f"Install batch 908 first. The east controller at Y {y} is missing.")
            controller = controllers.get((CX + 3, y, CZ))
            if controller is None or int(controller["data"]["facing"]) != 1:
                raise ValueError(f"Repair the native west-facing controller tag at Y {y} first.")
        root = nbtlib.load(datafile)
        groups = root["data"]["movingelevators:elevator_groups"]
        if OLD in groups:
            if not set(map(int, groups[OLD]["group"]["floors"])).issubset(range(133, 175, 3)):
                raise ValueError("Unexpected floors at the old Comfort 17 controller.")
        if NEW in groups:
            new = groups[NEW]
            if set(map(int, new["group"]["floors"])) != set(FLOORS):
                raise ValueError("Unexpected floors at the new east controller.")
            if OLD not in groups and int(new["pos"]["facing"]) == 1:
                merge_public_directory(world, backup, blocks)
                print("The twelve-stop west-facing elevator is already registered.")
                return
        for key, x, z in ((OLD, -43, 772), (NEW, CX + 3, CZ)):
            if key in groups:
                entry = groups[key]
                if (
                    int(entry["pos"]["x"]) != x
                    or int(entry["pos"]["z"]) != z
                    or int(entry["group"]["isMoving"])
                ):
                    raise ValueError(f"Unexpected position or moving car at {key}.")
        # Re-registration is only valid with the empty new car at its installation floor.
        if not all(
            blocks.get(x, FLOORS[0] - 1, z) == "minecraft:polished_deepslate"
            for x in range(CX - 2, CX + 3)
            for z in range(CZ - 2, CZ + 3)
        ):
            raise ValueError("Park the car at the lobby before the cold migration.")
        template = groups.get(NEW, groups.get(OLD))
        if template is None:
            raise ValueError("Missing the existing Comfort 17 group.")
        original_others = {k: v.snbt() for k, v in groups.items() if k not in (OLD, NEW)}
        new = copy.deepcopy(template)
        new["pos"].update(x=nbtlib.Int(CX + 3), z=nbtlib.Int(CZ), facing=nbtlib.Int(1))
        group = new["group"]
        group.update(
            cageSideOffset=nbtlib.Int(0),
            cageDepthOffset=nbtlib.Int(0),
            cageHeightOffset=nbtlib.Int(-1),
            cageSizeX=nbtlib.Int(5),
            cageSizeY=nbtlib.Int(6),
            cageSizeZ=nbtlib.Int(5),
            floors=nbtlib.IntArray(FLOORS),
            speed=nbtlib.Double(0),
            isMoving=nbtlib.Byte(0),
        )
        labels = [str(controllers[CX + 3, y, CZ]["data"]["name"]) for y in FLOORS]
        group["floorData"] = nbtlib.List[nbtlib.Compound](
            [
                nbtlib.Compound(
                    {
                        "color": nbtlib.Int(3),
                        "name": nbtlib.String(label),
                        "isCageAvailable": nbtlib.Byte(i == 0),
                    }
                )
                for i, label in enumerate(labels)
            ]
        )
        groups.pop(OLD, None)
        groups[NEW] = new
        backup.mkdir(parents=True, exist_ok=True)
        dest = backup / "before-comfort17-capabilities.dat"
        if dest.exists():
            raise FileExistsError(dest)
        shutil.copy2(datafile, dest)
        tmp = datafile.with_suffix(".c17.tmp")
        try:
            root.save(tmp, gzipped=root.gzipped, byteorder=root.byteorder)
            check = nbtlib.load(tmp)["data"]["movingelevators:elevator_groups"]
            if {k: v.snbt() for k, v in check.items() if k != NEW} != original_others or check[
                NEW
            ].snbt() != new.snbt():
                raise ValueError("Elevator readback failed.")
            os.replace(tmp, datafile)
        finally:
            tmp.unlink(missing_ok=True)
        merge_public_directory(world, backup, blocks)
        print(
            f"Retired {OLD} and installed {NEW}; 12 stops, {len(original_others)} other groups verified."
        )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("world", type=Path)
    parser.add_argument("backup", type=Path)
    args = parser.parse_args()
    migrate(args.world, args.backup)
