"""Minimal read-only Anvil reader for the R66 delta re-bake (1.20.1 chunk format)."""
import struct, zlib, gzip, io, hashlib
from pathlib import Path
import numpy as np

MIN_Y = None  # filled per chunk from yPos


def region_chunks(path):
    """Yield (local_index, payload_bytes_compressed, kind) for every stored chunk."""
    data = Path(path).read_bytes()
    out = {}
    for i in range(1024):
        loc = struct.unpack_from('>I', data, i * 4)[0]
        off, sec = loc >> 8, loc & 255
        if off == 0 or sec == 0:
            continue
        if off * 4096 + 5 > len(data):
            raise ValueError(f'{path}: chunk {i} offset beyond file')
        length, kind = struct.unpack_from('>IB', data, off * 4096)
        payload = data[off * 4096 + 5: off * 4096 + 4 + length]
        if len(payload) != length - 1:
            raise ValueError(f'{path}: chunk {i} truncated')
        out[i] = (payload, kind)
    return out


def decompress(payload, kind):
    if kind == 2:
        return zlib.decompress(payload)
    if kind == 1:
        return gzip.decompress(payload)
    if kind == 3:
        return payload
    raise ValueError(f'compression {kind}')


# ---------------------------------------------------------------- tiny NBT parser (returns python objects)
class _R:
    __slots__ = ('b', 'p')

    def __init__(self, b):
        self.b = b; self.p = 0


def _payload(r, t):
    b = r.b
    if t == 1:
        v = struct.unpack_from('>b', b, r.p)[0]; r.p += 1; return v
    if t == 2:
        v = struct.unpack_from('>h', b, r.p)[0]; r.p += 2; return v
    if t == 3:
        v = struct.unpack_from('>i', b, r.p)[0]; r.p += 4; return v
    if t == 4:
        v = struct.unpack_from('>q', b, r.p)[0]; r.p += 8; return v
    if t == 5:
        v = struct.unpack_from('>f', b, r.p)[0]; r.p += 4; return v
    if t == 6:
        v = struct.unpack_from('>d', b, r.p)[0]; r.p += 8; return v
    if t == 7:
        n = struct.unpack_from('>i', b, r.p)[0]; r.p += 4; v = b[r.p:r.p + n]; r.p += n; return bytes(v)
    if t == 8:
        n = struct.unpack_from('>H', b, r.p)[0]; r.p += 2; v = b[r.p:r.p + n].decode('utf-8', 'surrogatepass'); r.p += n; return v
    if t == 9:
        et, n = struct.unpack_from('>bi', b, r.p); r.p += 5
        return [_payload(r, et) for _ in range(n)]
    if t == 10:
        d = {}
        while True:
            et = b[r.p]; r.p += 1
            if et == 0:
                return d
            n = struct.unpack_from('>H', b, r.p)[0]; r.p += 2
            name = b[r.p:r.p + n].decode('utf-8', 'surrogatepass'); r.p += n
            d[name] = _payload(r, et)
    if t == 11:
        n = struct.unpack_from('>i', b, r.p)[0]; r.p += 4
        v = np.frombuffer(b, '>i4', n, r.p); r.p += 4 * n; return v
    if t == 12:
        n = struct.unpack_from('>i', b, r.p)[0]; r.p += 4
        v = np.frombuffer(b, '>i8', n, r.p); r.p += 8 * n; return v
    raise ValueError(f'tag {t}')


def parse_nbt(raw):
    r = _R(raw)
    t = raw[0]; r.p = 1
    n = struct.unpack_from('>H', raw, r.p)[0]; r.p += 2 + n
    return _payload(r, t)


def state_string(entry):
    name = entry['Name']
    props = entry.get('Properties')
    if props:
        return name + '[' + ','.join(f'{k}={v}' for k, v in sorted(props.items())) + ']'
    return name


def unpack_indices(longs, palette_len, count):
    if palette_len <= 1 or longs is None:
        return np.zeros(count, np.int32)
    bits = max(4 if count == 4096 else 1, int(np.ceil(np.log2(palette_len))))
    per = 64 // bits
    words = np.asarray(longs).astype('>i8').view('>u8').astype(np.uint64)
    shifts = (np.arange(per, dtype=np.uint64) * np.uint64(bits))
    vals = ((words[:, None] >> shifts[None, :]) & np.uint64((1 << bits) - 1)).reshape(-1)[:count]
    return vals.astype(np.int32)


def nibbles(arr):
    a = np.frombuffer(arr, np.uint8)
    out = np.empty(4096, np.uint8)
    out[0::2] = a & 15
    out[1::2] = a >> 4
    return out.reshape(16, 16, 16)  # y, z, x


class Chunk:
    """Block states as palette ids per section, biomes, and light if stored."""

    def __init__(self, nbt, palette):
        self.nbt = nbt
        if 'Level' in nbt and 'sections' not in nbt: nbt = nbt['Level']
        self.cx = nbt.get('xPos'); self.cz = nbt.get('zPos')
        self.ymin_sec = nbt.get('yPos', -4)
        self.light_on = bool(nbt.get('isLightOn', 0))
        self.sections = {}
        self.biomes = {}
        self.blight = {}
        self.slight = {}
        for s in nbt.get('sections', []):
            sy = s['Y']
            bs = s.get('block_states')
            if bs:
                pal = [palette.id(state_string(e)) for e in bs['palette']]
                idx = unpack_indices(bs.get('data'), len(pal), 4096)
                self.sections[sy] = np.asarray(pal, np.int32)[idx].reshape(16, 16, 16)  # y, z, x
            bm = s.get('biomes')
            if bm:
                bpal = [palette.biome(b) for b in bm['palette']]
                bidx = unpack_indices(bm.get('data'), len(bpal), 64) if len(bpal) > 1 else np.zeros(64, np.int32)
                self.biomes[sy] = np.asarray(bpal, np.int32)[bidx].reshape(4, 4, 4)
            if 'BlockLight' in s:
                self.blight[sy] = nibbles(s['BlockLight'])
            if 'SkyLight' in s:
                self.slight[sy] = nibbles(s['SkyLight'])

    def block_hash(self):
        h = hashlib.sha1()
        for sy in sorted(self.sections):
            h.update(struct.pack('>i', sy)); h.update(self.sections[sy].tobytes())
        return h.hexdigest()


class Palette:
    """Global ids for block state strings and biome ids (shared across chunks)."""

    def __init__(self):
        self.states = ['minecraft:air']; self.sid = {'minecraft:air': 0}
        self.biomes = []; self.bid = {}

    def id(self, s):
        v = self.sid.get(s)
        if v is None:
            v = self.sid[s] = len(self.states); self.states.append(s)
        return v

    def biome(self, b):
        v = self.bid.get(b)
        if v is None:
            v = self.bid[b] = len(self.biomes); self.biomes.append(b)
        return v


def read_chunk(region_data, index, palette):
    payload, kind = region_data[index]
    return Chunk(parse_nbt(decompress(payload, kind)), palette)


def column_volume(chunk, ymin, ymax):
    """Return array [y, z, x] of global state ids for ymin..ymax-1 (missing sections = air)."""
    h = ymax - ymin
    vol = np.zeros((h, 16, 16), np.int32)
    for sy, arr in chunk.sections.items():
        y0 = sy * 16
        a, b = max(y0, ymin), min(y0 + 16, ymax)
        if a < b:
            vol[a - ymin:b - ymin] = arr[a - y0:b - y0]
    return vol
