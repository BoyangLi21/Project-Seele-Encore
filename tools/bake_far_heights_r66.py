"""Surface height map for the sun's shadow in the far view (FarShadowR66.java), from the owner's world.

One value is a height that a fifth of its 4 by 4 columns reach over (1.5 blocks a step from y -92), trees and
buildings included. The mean let the low sun through every wood; with this one the lit part of woods, streets and hills
is on average within 6 % of block-exact shadows from noon to dusk.

The heights come from Xaero's map cache, then from the region files' own height maps, then from the terrain Distant
Horizons itself draws (its 4-block level), and where none of them has anything from the generator's terrain
(data/projectseele/worldgen/hakone_surface.bin.gz), which is not what stands there along the old world's edge; outside of
all four it is sea. Everything is only read; no game may have the database open. Run it again when buildings or hills
change; small changes do not show.

  python tools/bake_far_heights_r66.py <xaero geofront folder> <geofront region folder> <DistantHorizons.sqlite>
"""
import gzip
import sqlite3
import struct
import sys
import zlib
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

from bake_surface_cover_r65 import material_ids, unpack
from xaero_cache_codec import Cache, unpack_heights

UNSET = -32768
CELL = 4
# The map's north-west corner and size in blocks, the lowest height it can hold and the step between two heights.
ORIGIN, SIZE, BASE, STEP = (-4096, -3072), (10240, 7680), -92, 1.5
FLOOR = -1344  # of the GeoFront dimension, which DH counts from
RESOURCES = Path(__file__).resolve().parents[1] / 'src/main/resources'
GENERATOR = RESOURCES / 'data/projectseele/worldgen/hakone_surface.bin.gz'
HEIGHTS = RESOURCES / 'assets/projectseele/city/far_heights_r66.bin.gz'


def xaero(folder, rx, rz):
    heights = np.full((512, 512), UNSET, np.int16)
    for path in (folder / 'cache_1').glob('%d_%d.xwmc*' % (rx, rz)):
        for key, tile in Cache.open(path).tiles.items():
            x, z = key // 16 * 64, key % 16 * 64
            heights[z:z + 64, x:x + 64] = unpack_heights(tile.top_heights)
    return heights


def region(folder, rx, rz):
    """WORLD_SURFACE of every saved chunk; chunks written offline have none until the game loads them."""
    heights = np.full((512, 512), UNSET, np.int16)
    path = folder / ('r.%d.%d.mca' % (rx, rz))
    data = path.read_bytes() if path.is_file() else b''
    for i in range(1024 if len(data) >= 8192 else 0):
        start = int.from_bytes(data[i * 4:i * 4 + 3], 'big') * 4096
        if not start or data[start + 4] != 2:
            continue
        raw = zlib.decompress(data[start + 5:start + 4 + int.from_bytes(data[start:start + 4], 'big')])
        at, floor = raw.find(b'\x0c\x00\x0dWORLD_SURFACE'), raw.find(b'\x03\x00\x04yPos')
        if at < 0 or floor < 0:
            continue
        count, = struct.unpack('>i', raw[at + 16:at + 20])
        bits = next(b for b in range(9, 13) if -(-256 // (64 // b)) == count)
        index, per = np.arange(256), 64 // bits
        words = np.frombuffer(raw, '>u8', count, at + 20).astype(np.uint64)
        tops = words[index // per] >> (index % per * bits).astype(np.uint64) & np.uint64((1 << bits) - 1)
        x, z = i % 32 * 16, i // 32 * 16
        heights[z:z + 16, x:x + 16] = tops.reshape(16, 16).astype(np.int32) + struct.unpack('>i', raw[floor + 7:floor + 11])[0] * 16 - 1
    return heights


def far_terrain(path, wanted):
    """The top of every 4-block column of Distant Horizons' second detail level, of the 256-block squares in wanted."""
    with sqlite3.connect(path.resolve().as_uri() + '?mode=ro&immutable=1', uri=True) as db:
        for sx, sz, data, names, mode in db.execute('SELECT PosX,PosZ,Data,Mapping,CompressionMode FROM FullData WHERE DetailLevel=2'):
            if (sx, sz) not in wanted or not data or not names:
                continue
            data, ids = unpack(data, mode), material_ids(unpack(names, mode), {})
            tops, at = np.full((64, 64), UNSET, np.int16), 0
            for column in range(4096):
                count, = struct.unpack_from('>H', data, at)
                for span in struct.unpack_from('>%dQ' % count, data, at + 2):
                    if ids[span & 0x7fffffff]:
                        tops[column % 64, column // 64] = (span >> 44 & 4095) + (span >> 32 & 4095) + FLOOR - 1
                        break
                at += 2 + count * 8
            yield sx, sz, tops.repeat(CELL, 0).repeat(CELL, 1)


def generator(x, z):
    data = gzip.open(GENERATOR).read()
    magic, x0, z0, step, width, depth = struct.unpack('>6i', data[:24])
    assert magic == 0x484B3535
    ground = np.frombuffer(data, '>i2', width * depth, 24).reshape(depth, width)
    water = np.frombuffer(data, '>i2', width * depth, 24 + width * depth * 2).reshape(depth, width)
    column, row = (x - x0) // step, (z - z0) // step
    inside = (column >= 0) & (column < width) & (row >= 0) & (row < depth)
    return np.where(inside, np.maximum(ground, water)[np.clip(row, 0, depth - 1), np.clip(column, 0, width - 1)] / 16, UNSET)


def main():
    maps, regions, far = map(Path, sys.argv[1:4])
    x0, z0 = ORIGIN
    top = np.full((SIZE[1], SIZE[0]), UNSET, np.float32)

    def read(tile):
        rx, rz = tile
        heights, saved = xaero(maps, rx, rz), region(regions, rx, rz)
        return rx * 512 - x0, rz * 512 - z0, np.where(heights == UNSET, saved, heights)

    tiles = [(rx, rz) for rx in range(x0 // 512, (x0 + SIZE[0]) // 512) for rz in range(z0 // 512, (z0 + SIZE[1]) // 512)]
    with ThreadPoolExecutor(6) as pool:
        for x, z, heights in pool.map(read, tiles):
            top[z:z + 512, x:x + 512] = heights
    missing = (top == UNSET).reshape(SIZE[1] // 256, 256, SIZE[0] // 256, 256).any((1, 3))
    wanted = {(x + x0 // 256, z + z0 // 256) for z, x in np.argwhere(missing)}
    before = int((top == UNSET).sum())
    for sx, sz, tops in far_terrain(far, wanted):
        part = top[sz * 256 - z0:sz * 256 - z0 + 256, sx * 256 - x0:sx * 256 - x0 + 256]
        part[part == UNSET] = tops[part == UNSET]
    print('from the far view', before - int((top == UNSET).sum()), 'of', top.size, 'columns')
    z, x = np.nonzero(top == UNSET)
    top[z, x] = generator(x + x0, z + z0)
    print('from the generator', len(x), 'of', top.size, 'columns; sea', int((top == UNSET).sum()))
    top = np.clip(top, -84, 290)  # open shafts, and columns that nothing knows
    cells = top.reshape(SIZE[1] // CELL, CELL, SIZE[0] // CELL, CELL).transpose(0, 2, 1, 3).reshape(SIZE[1] // CELL, SIZE[0] // CELL, -1)
    cells = np.sort(cells, -1)[..., CELL * CELL * 4 // 5]
    levels = np.clip(np.round((cells - BASE) / STEP), 0, 255).astype(np.uint8)
    changes = np.diff(levels, axis=1, prepend=np.uint8(0))  # along x, modulo 256
    header = struct.pack('>4i2f', x0 // CELL, z0 // CELL, levels.shape[1], levels.shape[0], BASE, STEP)
    HEIGHTS.write_bytes(gzip.compress(header + changes.tobytes(), 9, mtime=0))
    print(HEIGHTS, HEIGHTS.stat().st_size, 'bytes')


if __name__ == '__main__':
    main()
