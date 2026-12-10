"""Lossless codec for Xaero World Map 1.47 raw region files (region.xaero, save version 6.8).

Pixels keep their palette references by value (raw NBT bytes of the block state, raw UTF of the biome), so a
re-encoded region decodes to the same tiles; unchanged tiles stay value-identical.
Pixel order inside a tile follows MapSaveLoad: for x in 0..15, for z in 0..15 (index = x*16+z).
Pixel tuple: (params_without_palette_flags, state_nbt|None, extra_bytes, overlays, biome_utf|None)
overlay: (params_without_new_flag, state_nbt|None)
"""
import io, struct, zipfile
from pathlib import Path

U4 = struct.Struct('>I')
HEADER = bytes.fromhex('ff00060008')


def _skip_nbt_payload(b, p, t):
    if t in (1,): return p + 1
    if t == 2: return p + 2
    if t in (3, 5): return p + 4
    if t in (4, 6): return p + 8
    if t == 7: return p + 4 + struct.unpack_from('>i', b, p)[0]
    if t == 8: return p + 2 + struct.unpack_from('>H', b, p)[0]
    if t == 9:
        et, n = struct.unpack_from('>bi', b, p); p += 5
        for _ in range(n): p = _skip_nbt_payload(b, p, et)
        return p
    if t == 10:
        while True:
            et = b[p]; p += 1
            if et == 0: return p
            p += 2 + struct.unpack_from('>H', b, p)[0]
            p = _skip_nbt_payload(b, p, et)
    if t == 11: return p + 4 + 4 * struct.unpack_from('>i', b, p)[0]
    if t == 12: return p + 4 + 8 * struct.unpack_from('>i', b, p)[0]
    raise ValueError(t)


def skip_named_nbt(b, p):
    t = b[p]; p += 1
    if t == 0: return p
    p += 2 + struct.unpack_from('>H', b, p)[0]
    return _skip_nbt_payload(b, p, t)


def read_raw(path):
    with zipfile.ZipFile(path) as z:
        return z.read('region.xaero')


def decode(data):
    if data[:5] != HEADER:
        raise ValueError('unexpected Xaero region header ' + data[:5].hex())
    p = 5; n = len(data)
    pal = []; bio = []; tiles = {}; groups = []
    def ref_state(newflag):
        nonlocal p
        if newflag:
            q = skip_named_nbt(data, p); v = data[p:q]; p = q; pal.append(v); return v
        i = U4.unpack_from(data, p)[0]; p += 4; return pal[i]
    def ref_bio(newflag):
        nonlocal p
        if newflag:
            q = p + 2 + struct.unpack_from('>H', data, p)[0]; v = data[p:q]; p = q; bio.append(v); return v
        i = U4.unpack_from(data, p)[0]; p += 4; return bio[i]
    def px(v):
        nonlocal p
        a = ref_state(v & 0x200000) if v & 1 else None
        ne = bool(v & 64) + bool(v & 0x1000000)
        extra = data[p:p + ne]; p += ne
        over = ()
        if v & 2:
            cnt = data[p]; p += 1; ol = []
            for _ in range(cnt):
                m = U4.unpack_from(data, p)[0]; p += 4
                s = ref_state(m & 0x400) if m & 1 else None
                ol.append((m & ~0x400, s))
            over = tuple(ol)
        b = ref_bio(v & 0x400000) if v & 0x100000 else None
        return (v & ~0x600000, a, extra, over, b)
    while p < n:
        k = data[p]; p += 1; groups.append(k)
        for i in range(4):
            for j in range(4):
                val = U4.unpack_from(data, p)[0]; p += 4
                if val == 0xffffffff:
                    continue
                idx = ((k >> 4) * 4 + i, (k & 15) * 4 + j)  # tile (chunk) coordinate inside the region
                pixels = [px(val)]
                for _ in range(255):
                    v = U4.unpack_from(data, p)[0]; p += 4
                    pixels.append(px(v))
                tail = data[p:p + 6]; p += 6
                tiles[idx] = (pixels, tail)
    return groups, tiles


def encode(groups, tiles):
    f = io.BytesIO(); f.write(HEADER); pal = {}; bs = {}
    def ref(value, p, flag):
        if value is None: return 0, b''
        if value in p: return 0, U4.pack(p[value])
        p[value] = len(p); return flag, value
    for k in groups:
        f.write(bytes([k]))
        for i in range(4):
            for j in range(4):
                item = tiles.get(((k >> 4) * 4 + i, (k & 15) * 4 + j))
                if item is None:
                    f.write(b'\xff' * 4); continue
                pixels, tail = item
                for v, a, ext, ov, b in pixels:
                    flag, state = ref(a, pal, 0x200000)
                    bf, biob = ref(b, bs, 0x400000)
                    f.write(U4.pack(v | flag | bf) + state + ext)
                    if v & 2:
                        f.write(bytes([len(ov)]))
                        for m, s in ov:
                            fl, st = ref(s, pal, 0x400); f.write(U4.pack(m | fl) + st)
                    f.write(biob)
                f.write(tail)
    return f.getvalue()


def write_zip(path, data):
    path = Path(path); path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + '.tmp')
    with zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        z.writestr('region.xaero', data)
    tmp.replace(path)
    if read_raw(path) != data:
        raise ValueError('raw readback mismatch ' + str(path))


def height_of(v, extra):
    if v & 64:
        return extra[0]
    hb = (v >> 12) & 0xFF | ((v >> 25) & 0xF) << 8
    return hb - 4096 if hb >= 2048 else hb


def top_height_of(v, extra):
    if v & 0x1000000:
        return extra[-1]  # Xaero keeps one unsigned byte (in.read())
    return height_of(v, extra)


def light_of(v):
    return (v >> 8) & 15


def nbt_state_string(b):
    """Block state NBT bytes (named compound) -> 'ns:id[k=v,...]'."""
    import sys
    sys.path.insert(0, str(Path(__file__).parent))
    from rb_world import parse_nbt, state_string
    return state_string(parse_nbt(b))


def state_nbt(state):
    """'ns:id[k=v,...]' -> Xaero/NbtUtils compound bytes (Name, then Properties)."""
    name, _, rest = state.partition('[')
    def s(t):
        e = t.encode('utf-8'); return struct.pack('>H', len(e)) + e
    out = b'\x0a\x00\x00' + b'\x08' + s('Name') + s(name)
    if rest:
        out += b'\x0a' + s('Properties')
        for kv in rest[:-1].split(','):
            k, v = kv.split('=', 1); out += b'\x08' + s(k) + s(v)
        out += b'\x00'
    return out + b'\x00'
