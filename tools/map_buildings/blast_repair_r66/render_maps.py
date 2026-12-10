"""Top-down damage maps of each blast area: the world now, the world after the restore rows, and the cells restored per
column (all three rows files). Reads only. Writes damage_area<N>.png next to this script."""
import hashlib, json, sys
from collections import Counter, defaultdict
from pathlib import Path

from PIL import Image, ImageDraw

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools/map_buildings')
from tokyo3_plates_r66 import World  # noqa: E402

WORLD = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
HERE = Path('D:/eva-r66-test/blast_repair')
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}
COLOURS = {
    'grass_block': (96, 150, 60), 'dirt': (130, 95, 60), 'stone': (125, 125, 125), 'smooth_stone': (165, 165, 165),
    'light_gray_concrete': (150, 150, 145), 'gray_concrete': (70, 75, 80), 'white_concrete': (225, 228, 228),
    'asphalt': (45, 45, 48), 'asphalt_pattern_1': (60, 60, 64), 'water': (50, 90, 200), 'oak_leaves': (60, 120, 40),
    'birch_leaves': (110, 150, 70), 'spruce_leaves': (40, 90, 50), 'dark_oak_leaves': (40, 100, 30),
    'glass': (190, 220, 230), 'light_blue_stained_glass': (120, 170, 220), 'light_gray_stained_glass': (180, 180, 180),
    'gray_stained_glass': (90, 90, 95), 'smooth_quartz': (235, 230, 225), 'quartz_block': (235, 230, 225),
    'polished_andesite': (135, 138, 135), 'calcite': (220, 222, 220), 'yellow_concrete': (240, 175, 20),
}


def colour(state):
    name = state.split('[', 1)[0].split(':', 1)[-1]
    if name in COLOURS:
        return COLOURS[name]
    h = hashlib.md5(name.encode()).digest()
    return (80 + h[0] % 150, 80 + h[1] % 150, 80 + h[2] % 150)


def top(world_state, x, z, y0, y1):
    for y in range(y1, y0 - 1, -1):
        s = world_state(x, y, z)
        if s not in AIR:
            return y, s
    return None, None


def main():
    rows = []
    for name in ('restore_rows.json', 'restore_rows_city_lift.json', 'restore_rows_chests.json'):
        rows += json.loads((HERE / name).read_text('utf8'))
    areas = json.loads((HERE / 'areas.json').read_text('utf8'))['areas']
    cur = World(WORLD)
    after = {tuple(r[:3]): r[4] for r in rows}
    state_now = cur.state
    state_after = lambda x, y, z: after.get((x, y, z)) or cur.state(x, y, z)
    for a in areas:
        if not a['rows']:
            continue
        b = a['bbox']; pad = 10
        x0, x1, z0, z1 = b['x'][0] - pad, b['x'][1] + pad, b['z'][0] - pad, b['z'][1] + pad
        y0, y1 = 60, max(140, b['y'][1] + 20)
        per_col = Counter((r[0], r[2]) for r in rows if x0 <= r[0] <= x1 and z0 <= r[2] <= z1)
        S = 8; w, h = (x1 - x0 + 1) * S, (z1 - z0 + 1) * S
        panels = []
        for label, fn in (('now (after the fights)', state_now), ('after the restore rows', state_after)):
            img = Image.new('RGB', (w, h), (0, 0, 0)); d = ImageDraw.Draw(img)
            for x in range(x0, x1 + 1):
                for z in range(z0, z1 + 1):
                    y, s = top(fn, x, z, y0, y1)
                    if s is None:
                        continue
                    c = colour(s); k = 0.55 + 0.45 * min(1, max(0, (y - 70) / 40))
                    d.rectangle([(x - x0) * S, (z - z0) * S, (x - x0 + 1) * S - 1, (z - z0 + 1) * S - 1],
                                fill=tuple(int(v * k) for v in c))
            panels.append((label, img))
        img = Image.new('RGB', (w, h), (20, 20, 24)); d = ImageDraw.Draw(img)
        peak = max(per_col.values())
        for (x, z), n in per_col.items():
            t = n / peak
            d.rectangle([(x - x0) * S, (z - z0) * S, (x - x0 + 1) * S - 1, (z - z0 + 1) * S - 1],
                        fill=(int(120 + 135 * t), int(40 + 80 * (1 - t)), 40))
        panels.append((f'cells restored per column (max {peak})', img))
        gap, head = 12, 40
        out = Image.new('RGB', (w * 3 + gap * 4, h + head + 30), (245, 245, 245)); d = ImageDraw.Draw(out)
        d.text((gap, 6), f'Blast area {a["area"]}: x {b["x"][0]}..{b["x"][1]}, z {b["z"][0]}..{b["z"][1]}, y {b["y"][0]}..{b["y"][1]}  '
                         f'({a["rows"]} rows incl. city lift + chests); north up, 1 px block = {S} px', fill=(0, 0, 0))
        for i, (label, p) in enumerate(panels):
            ox = gap + i * (w + gap)
            out.paste(p, (ox, head))
            d.text((ox, head - 14), label, fill=(0, 0, 0))
            for x in range(x0 - x0 % 16 + 16, x1 + 1, 16):
                d.line([(ox + (x - x0) * S, head), (ox + (x - x0) * S, head + h)], fill=(255, 255, 255), width=1)
                d.text((ox + (x - x0) * S + 2, head + h + 4), str(x), fill=(0, 0, 0))
            for z in range(z0 - z0 % 16 + 16, z1 + 1, 16):
                d.line([(ox, head + (z - z0) * S), (ox + w, head + (z - z0) * S)], fill=(255, 255, 255), width=1)
                d.text((ox + 2, head + (z - z0) * S + 2), str(z), fill=(255, 255, 255))
        path = HERE / f'damage_area{a["area"]}.png'
        out.save(path)
        print(path, out.size)


if __name__ == '__main__':
    main()
