"""Repair the two ends of the operating school shuttle and the surveyed school interior."""

from collections import Counter

import numpy as np

AIR = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}
INVISIBLE = AIR | {"minecraft:light", "minecraft:structure_void", "minecraft:water"}
DEBRIS = {
    "minecraft:moss_block", "minecraft:rooted_dirt", "minecraft:cobblestone",
    "minecraft:mossy_cobblestone", "minecraft:dark_prismarine_slab",
}


def school_fixtures(builder, blocks, palette, origin):
    """Only detached components wholly inside the campus survey are eligible."""
    from scipy import ndimage

    x0, y0, z0 = origin
    names = [s.partition("[")[0] for s in palette]
    occupied = np.asarray([s not in INVISIBLE for s in names])[blocks]
    labels, _ = ndimage.label(occupied)
    boundary = set(np.unique(np.concatenate([
        labels.take(i, axis=axis).ravel() for axis in range(3) for i in (0, -1)
    ])))
    counts = Counter()
    for index, bounds in enumerate(ndimage.find_objects(labels), 1):
        if index in boundary or bounds is None:
            continue
        mask = labels[bounds] == index
        materials = {names[i] for i in np.unique(blocks[bounds][mask])}
        debris = all(s in DEBRIS or s.endswith("_leaves") for s in materials)
        for y, z, x in np.argwhere(mask):
            x = int(x + bounds[2].start + x0)
            y = int(y + bounds[0].start + y0)
            z = int(z + bounds[1].start + z0)
            if debris:
                builder.put(x, y, z, "air")
                counts["detached_debris_removed"] += 1
            elif materials == {"minecraft:polished_andesite_stairs"}:
                if builder.get(x, y - 1, z) in AIR:
                    builder.put(x, y - 1, z, "polished_andesite")
                    counts["stair_soffits"] += 1
            elif materials <= {"minecraft:sea_lantern", "minecraft:ochre_froglight"}:
                if builder.get(x, y + 1, z) in AIR and builder.get(x, y + 2, z) not in AIR:
                    builder.put(x, y + 1, z, "chain[axis=y,waterlogged=false]")
                    counts["pendants_supported"] += 1
            elif materials == {"projectseele:period_fixture"}:
                if "facing=east" in builder.get(x, y, z) and builder.get(x - 1, y + 2, z) not in AIR:
                    for yy in (y, y + 1):
                        if builder.get(x - 1, yy, z) in AIR:
                            builder.put(x - 1, yy, z, "smooth_quartz")
                    counts["clock_brackets"] += 1
    if "wall_sign" in builder.get(278, 81, -735) and builder.get(279, 80, -735) in AIR:
        builder.put(279, 80, -735, "light_gray_concrete")
        counts["pool_sign_posts"] += 1
    return counts


def shuttle_access(b):
    # Mark the crossing between the school pavement and the eastern stair landing.
    for x in range(253, 269):
        b.put(x, 72, -679, "yellow_terracotta")
    for z in (-678, -676, -674):
        for x in range(266, 271):
            b.put(x, 72, z, "white_concrete")
    for z in range(-673, -668):
        b.put(268, 72, z, "yellow_terracotta")

    # The school portal faces the gate; the central portal faces the concourse.
    for cx, y, cz, direction, number, destination in [
        (268, 72, -671, "north", "2", "東京３中央"),
        (-103, 80, -156, "east", "3", "第壱中学校前"),
    ]:
        dx, dz = (1, 0) if direction == "north" else (0, 1)
        for offset in range(-2, 3):
            x, z = cx + offset * dx, cz + offset * dz
            if abs(offset) == 2:
                for yy in range(y + 1, y + 5):
                    b.put(x, yy, z, "polished_deepslate" if yy != y + 3 else "sea_lantern")
            b.put(x, y + 5, z, "cyan_concrete")
        for side, sx, sz in ([("north", 0, -1), ("south", 0, 1)] if direction == "north"
                             else [("east", 1, 0), ("west", -1, 0)]):
            b.sign(cx + sx, y + 5, cz + sz, side, "S　学園線", destination + " 行", number + " 番ホーム", "School Shuttle")

    # The train reads platform blocks alongside its doors. Keep the existing subfloor sensors
    # and give the passenger-facing edge the same platform surface along the full stopping zone.
    for x, y, start, end in [(252, 60, -668, -630), (-113, 75, -190, -154)]:
        for z in range(start, end + 1):
            if b.get(x, y - 1, z).startswith("mtr:platform["):
                b.put(x, y, z, "mtr:platform[door_type=none,facing=west,side=0]")
                if b.get(x + 1, y, z) == "minecraft:smooth_stone":
                    b.put(x + 1, y, z, "yellow_concrete")
