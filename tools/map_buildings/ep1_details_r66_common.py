"""Shared read-only helpers for the R66 episode-1 detail lists (pyramid outline, launch stripes, level numerals).

Reads a stopped copy of the world; never writes it. Box reads return ids[y, z, x] with a palette, plus the block
entity positions of every chunk touched, so no row is ever planned on a block that carries one.
"""
import io
import json
import math
import zlib
from pathlib import Path

import nbtlib
import numpy as np

REGION = 'dimensions/projectseele/geofront/region'
AIRISH = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:light'}


def state_name(entry):
    name = str(entry['Name'])
    props = entry.get('Properties')
    if not props:
        return name
    return name + '[' + ','.join(f'{k}={props[k]}' for k in sorted(props)) + ']'


def decode(bs):
    pal = bs['palette']
    data = bs.get('data')
    if data is None or len(pal) == 1:
        return np.zeros(4096, np.int64), pal
    bits = max(4, (len(pal) - 1).bit_length())
    per = 64 // bits
    words = np.array(data, dtype=np.int64).astype(np.uint64)
    at = np.arange(4096)
    return ((words[at // per] >> ((at % per) * bits).astype(np.uint64)) & np.uint64((1 << bits) - 1)).astype(np.int64), pal


def chunks_in(world, x0, x1, z0, z1):
    """Yield (cx, cz, root) for every generated chunk overlapping the box."""
    for rx in range(x0 >> 9, (x1 >> 9) + 1):
        for rz in range(z0 >> 9, (z1 >> 9) + 1):
            p = Path(world) / REGION / f'r.{rx}.{rz}.mca'
            if not p.exists():
                continue
            buf = p.read_bytes()
            for cx in range(max(x0 >> 4, rx * 32), min(x1 >> 4, rx * 32 + 31) + 1):
                for cz in range(max(z0 >> 4, rz * 32), min(z1 >> 4, rz * 32 + 31) + 1):
                    i = 4 * ((cx & 31) + (cz & 31) * 32)
                    loc = int.from_bytes(buf[i:i + 3], 'big')
                    if not loc:
                        continue
                    n = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big')
                    yield cx, cz, nbtlib.File.parse(io.BytesIO(zlib.decompress(buf[loc * 4096 + 5:loc * 4096 + 4 + n])))


class Box:
    """An inclusive box of the world: ids[y, z, x] (uint16), palette list, block entity positions -> id."""
    def __init__(self, world, x0, x1, y0, y1, z0, z1):
        self.x0, self.y0, self.z0 = x0, y0, z0
        self.ids = np.zeros((y1 - y0 + 1, z1 - z0 + 1, x1 - x0 + 1), np.uint16)
        lookup = {'minecraft:air': 0}
        self.entities = {}
        for cx, cz, root in chunks_in(world, x0, x1, z0, z1):
            for e in root.get('block_entities', []):
                self.entities[(int(e['x']), int(e['y']), int(e['z']))] = str(e['id'])
            gx, gz = cx * 16, cz * 16
            ax0, ax1, az0, az1 = max(x0, gx), min(x1, gx + 15), max(z0, gz), min(z1, gz + 15)
            for sec in root['sections']:
                if 'block_states' not in sec:
                    continue
                sy = int(sec['Y']) * 16
                if sy + 15 < y0 or sy > y1:
                    continue
                idx, pal = decode(sec['block_states'])
                remap = np.array([lookup.setdefault(state_name(e), len(lookup)) for e in pal], np.uint16)
                cube = remap[idx].reshape(16, 16, 16)
                ay0, ay1 = max(y0, sy), min(y1, sy + 15)
                self.ids[ay0 - y0:ay1 - y0 + 1, az0 - z0:az1 - z0 + 1, ax0 - x0:ax1 - x0 + 1] = \
                    cube[ay0 - sy:ay1 - sy + 1, az0 - gz:az1 - gz + 1, ax0 - gx:ax1 - gx + 1]
        self.pal = [None] * len(lookup)
        for k, v in lookup.items():
            self.pal[v] = k
        self.names = np.array([p.split('[')[0] for p in self.pal])

    def state(self, x, y, z):
        return self.pal[self.ids[y - self.y0, z - self.z0, x - self.x0]]

    def inside(self, x, y, z):
        return (0 <= y - self.y0 < self.ids.shape[0] and 0 <= z - self.z0 < self.ids.shape[1]
                and 0 <= x - self.x0 < self.ids.shape[2])

    def mask(self, names):
        return np.isin(self.names, list(names))[self.ids]

    def air(self):
        return self.mask(AIRISH)


def protected(world):
    """Cells of the battlefield list, its permanent shelters' 9x9 columns at any height is not implied here, and
    the street-pass list (the same sets protected_cells() reads)."""
    from tokyo3_plates_r66 import protected_cells
    cells, shelters = protected_cells(world)
    return cells, shelters


def guards(world):
    """The writer's own guards (city lift, personnel lifts, launch volumes), loaded read-only."""
    from map_pipeline.city_protection import load as city_load
    from map_pipeline.lift_protection import load as lift_load
    from map_pipeline.launch_protection import load as launch_load
    return city_load(world), lift_load(world), launch_load(world)


def guard_hits(guard, positions):
    """Positions a guard would refuse (assert_positions raises on the first; test them in bulk via inside/one by one)."""
    if hasattr(guard, 'inside'):
        return set(guard.inside(positions))
    bad = set()
    for p in positions:
        try:
            guard.assert_positions([p])
        except Exception:
            bad.add(tuple(p))
    return bad
