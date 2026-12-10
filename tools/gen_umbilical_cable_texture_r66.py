"""R66 umbilical cable rib texture (original, drawn from code; no source images).

Writes src/main/resources/assets/projectseele/textures/entity/umbilical_cable_r66.png, a 1x16 strip read by
EvaUmbilicalCableRenderer along the cable (v), repeating every 1.5 blocks: black rubber with one darker groove and a
faint lit edge on the rib after it. Standard library only.

usage: gen_umbilical_cable_texture_r66.py [OUT.png]
"""
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'src/main/resources/assets/projectseele/textures/entity/umbilical_cable_r66.png'

RUBBER = (36, 36, 38)
GROOVE = (12, 12, 13)
GROOVE_EDGE = (22, 22, 23)
RIB_EDGE = (54, 54, 57)

# One rib period, top to bottom: the groove, its soft edges, the lit lip of the rib, then the rib's body.
ROWS = [GROOVE_EDGE, GROOVE, GROOVE, GROOVE_EDGE, RIB_EDGE, (46, 46, 48)] + [RUBBER] * 9 + [(30, 30, 32)]


def png(width, height, rows):
    raw = b''.join(b'\x00' + bytes(channel for pixel in row for channel in (*pixel, 255)) for row in rows)

    def chunk(kind, data):
        body = kind + data
        return struct.pack('>I', len(data)) + body + struct.pack('>I', zlib.crc32(body) & 0xFFFFFFFF)

    header = struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0)
    return b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', header) + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b'')


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    assert len(ROWS) == 16
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(png(1, 16, [[row] for row in ROWS]))
    print(out)


if __name__ == '__main__':
    main()
