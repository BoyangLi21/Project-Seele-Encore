"""Batch 823 helpers: dense read-only boxes of the formal save and of the pre-road backup.

Reads region files only, never writes them."""
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
from inspect_map_assets import decode_modern_section, palette_state, region_chunks  # noqa: E402

HERE = Path(__file__).resolve().parent
WORLD = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
REG = 'dimensions/projectseele/geofront/region'
FORMAL_RDIR = WORLD / REG
B800 = Path('D:/eva-r66-test/formal_writes/b800_ep2_lookout_road')
# region copy taken by write_deep_cells right before batch 800 went in: the forest as it was before the road
PREROAD_RDIR = B800 / 'out_formal'

# the box covers the whole switchback road, its lookout and a forest ring around them
X0, X1, Z0, Z1, Y0, Y1 = -480, -200, -380, -40, 60, 260

AIRS = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}
PLANTS = {'minecraft:' + n for n in (
    'grass', 'short_grass', 'tall_grass', 'fern', 'large_fern', 'dandelion', 'poppy', 'azure_bluet', 'oxeye_daisy',
    'cornflower', 'allium', 'blue_orchid', 'lily_of_the_valley', 'red_tulip', 'orange_tulip', 'white_tulip', 'pink_tulip',
    'dead_bush', 'sweet_berry_bush', 'sunflower', 'lilac', 'rose_bush', 'peony', 'brown_mushroom', 'red_mushroom',
    'pink_petals', 'moss_carpet')}
DOUBLE_PLANTS = {'minecraft:' + n for n in ('tall_grass', 'large_fern', 'sunflower', 'lilac', 'rose_bush', 'peony')}
# ground that grows a tree
GROUND = {'minecraft:grass_block', 'minecraft:dirt', 'minecraft:podzol', 'minecraft:coarse_dirt', 'minecraft:rooted_dirt'}
# blocks of the natural ground and of the forest; anything else counts as built
NATURAL = AIRS | PLANTS | GROUND | {'minecraft:' + n for n in (
    'stone', 'andesite', 'diorite', 'granite', 'tuff', 'gravel', 'sand', 'clay', 'deepslate', 'calcite', 'moss_block',
    'mud', 'coal_ore', 'iron_ore', 'copper_ore', 'gold_ore', 'lapis_ore',
    'redstone_ore', 'emerald_ore', 'diamond_ore', 'water', 'snow', 'vine', 'bamboo', 'azalea', 'flowering_azalea',
    'glow_lichen', 'smooth_basalt', 'dripstone_block', 'pointed_dripstone', 'amethyst_block', 'budding_amethyst',
    'lava', 'obsidian', 'bedrock', 'infested_stone')}


def base(state):
    return state.split('[', 1)[0] if state else None


def is_log(state):
    b = base(state) or ''
    return (b.endswith('_log') or b.endswith('_wood')) and not b.startswith('minecraft:stripped_')


def is_leaf(state):
    return (base(state) or '').endswith('_leaves')


def is_natural(state):
    b = base(state)
    return b in NATURAL or is_log(state) or is_leaf(state)


class Dense:
    """Exact states of a box: grid[y - y0, z - z0, x - x0] indexes self.names; -1 = chunk not saved."""

    def __init__(self, rdir, x0=X0, x1=X1, z0=Z0, z1=Z1, y0=Y0, y1=Y1):
        self.x0, self.x1, self.z0, self.z1, self.y0, self.y1 = x0, x1, z0, z1, y0, y1
        self.grid = np.full((y1 - y0 + 1, z1 - z0 + 1, x1 - x0 + 1), -1, np.int32)
        self.names, self.index = [], {}
        self.status = {}
        self.sections = {}             # (cx, cz) -> set of section Y present with blocks
        bounds = (x0 >> 4, x1 >> 4, z0 >> 4, z1 >> 4)
        regions = {(cx >> 5, cz >> 5) for cx in range(bounds[0], bounds[1] + 1) for cz in range(bounds[2], bounds[3] + 1)}
        air = self.code('minecraft:air')
        for rx, rz in sorted(regions):
            path = Path(rdir) / f'r.{rx}.{rz}.mca'
            if not path.exists() or path.stat().st_size < 8192:
                continue
            for cx, cz, chunk in region_chunks(path, bounds):
                self.status[cx, cz] = str(chunk.get('Status', '')).removeprefix('minecraft:')
                bx, bz = cx * 16, cz * 16
                xa, xb = max(bx, x0), min(bx + 15, x1)
                za, zb = max(bz, z0), min(bz + 15, z1)
                self.grid[:, za - z0:zb - z0 + 1, xa - x0:xb - x0 + 1] = air
                have = set()
                for section in chunk.get('sections', []):
                    by = int(section.get('Y', 0)) * 16
                    if 'block_states' in section:
                        have.add(by >> 4)
                    if by > y1 or by + 15 < y0:
                        continue
                    palette, ids = decode_modern_section(section)
                    if not palette:
                        continue
                    codes = np.array([self.code(palette_state(e)) for e in palette], np.int32)
                    block = codes[np.asarray(ids).reshape(16, 16, 16)]
                    ya, yb = max(by, y0), min(by + 15, y1)
                    self.grid[ya - y0:yb - y0 + 1, za - z0:zb - z0 + 1, xa - x0:xb - x0 + 1] = \
                        block[ya - by:yb - by + 1, za - bz:zb - bz + 1, xa - bx:xb - bx + 1]
                self.sections[cx, cz] = have

    def code(self, state):
        c = self.index.get(state)
        if c is None:
            c = self.index[state] = len(self.names)
            self.names.append(state)
        return c

    def state(self, x, y, z):
        if not (self.x0 <= x <= self.x1 and self.y0 <= y <= self.y1 and self.z0 <= z <= self.z1):
            return None
        c = self.grid[y - self.y0, z - self.z0, x - self.x0]
        return None if c < 0 else self.names[c]

    def mask(self, pred):
        ok = np.array([bool(pred(n)) for n in self.names] + [False], bool)
        return ok[self.grid]

    def save(self, path):
        np.savez_compressed(path, grid=self.grid, origin=np.array([self.x0, self.y0, self.z0]))
        Path(str(path) + '.json').write_text(json.dumps(dict(names=self.names, sections={f'{k[0]},{k[1]}': sorted(v) for k, v in self.sections.items()})), 'utf8')


class Box:
    """A saved Dense box."""

    def __init__(self, path):
        z = np.load(path)
        self.grid = z['grid']
        self.x0, self.y0, self.z0 = (int(v) for v in z['origin'])
        meta = json.loads(Path(str(path) + '.json').read_text('utf8'))
        self.names = meta['names']
        self.sections = {tuple(int(v) for v in k.split(',')): set(v) for k, v in meta['sections'].items()}
        self.index = {n: i for i, n in enumerate(self.names)}
        H, NZ, NX = self.grid.shape
        self.y1, self.z1, self.x1 = self.y0 + H - 1, self.z0 + NZ - 1, self.x0 + NX - 1

    state = Dense.state
    mask = Dense.mask
