"""Bake the command room's battle-map terrain from the Hakone surface field (R66).

The NERV wireframe battle map and the live-broadcast camera both need the
lie of the land around a battle that can be 1,700 blocks from the viewer, far
outside any client's loaded chunks.  This reduces the worldgen surface field
(data/projectseele/worldgen/hakone_surface.bin.gz, 2-block step, heights in
1/16 block) to one sample per 16x16 block cell:

    int  magic 0x42543636 ('BT66')
    int  x0, z0          world corner of cell (0, 0)
    int  cell            16
    int  width, depth    cells
    short height[w*d]    shown surface in blocks: the water surface where a
                         cell is mostly water, the mean ground otherwise
    byte  water[w*d]     1 where most of the cell lies under water

Buildings are not in the field; the map is a terrain map and the camera checks
loaded chunks' own height maps on the server.

Run:  frpy.exe tools/bake_battle_terrain_r66.py
"""
import array
import gzip
import os
import struct
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SOURCE = os.path.join(ROOT, "src/main/resources/data/projectseele/worldgen/hakone_surface.bin.gz")
TARGET = os.path.join(ROOT, "src/main/resources/assets/projectseele/command/battle_terrain_r66.bin.gz")
CELL = 16
NO_WATER = -32768


def main():
    with gzip.open(SOURCE, "rb") as raw:
        magic, x0, z0, step, width, depth = struct.unpack(">iiiiii", raw.read(24))
        if magic != 0x484B3535:
            sys.exit("not a Hakone surface field")
        heights = array.array("h")
        heights.frombytes(raw.read(width * depth * 2))
        waters = array.array("h")
        waters.frombytes(raw.read(width * depth * 2))
    if sys.byteorder == "little":
        heights.byteswap()
        waters.byteswap()
    per = CELL // step
    cells_x, cells_z = width // per, depth // per
    shown = array.array("h", [0]) * (cells_x * cells_z)
    wet = bytearray(cells_x * cells_z)
    for cz in range(cells_z):
        for cx in range(cells_x):
            ground = 0.0
            wet_samples = 0
            water_sum = 0
            for dz in range(per):
                row = (cz * per + dz) * width + cx * per
                for dx in range(per):
                    g = heights[row + dx] / 16.0
                    w = waters[row + dx]
                    ground += g
                    if w != NO_WATER and w > g:
                        wet_samples += 1
                        water_sum += w
            count = per * per
            index = cz * cells_x + cx
            if wet_samples * 2 > count:
                wet[index] = 1
                shown[index] = int(round(water_sum / wet_samples))
            else:
                shown[index] = int(round(ground / count))
    if sys.byteorder == "little":
        shown.byteswap()
    os.makedirs(os.path.dirname(TARGET), exist_ok=True)
    payload = struct.pack(">iiiiii", 0x42543636, x0, z0, CELL, cells_x, cells_z) + shown.tobytes() + bytes(wet)
    with gzip.GzipFile(TARGET, "wb", mtime=0) as out:
        out.write(payload)
    print("baked", cells_x, "x", cells_z, "cells from", x0, z0, "->", os.path.getsize(TARGET), "bytes")


if __name__ == "__main__":
    main()
