"""Shared readers for the batch 765 ring road removal (read only; never writes a world)."""
import io, json, math, struct, zlib
from pathlib import Path

import nbtlib
import numpy as np

WORLD = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
REGION = 'dimensions/projectseele/geofront/region'
FW = Path('D:/eva-r66-test/formal_writes')
OUT = Path('D:/eva-r66-test/ring_remove')
RING_ROWS = FW / 'rows765' / 'ring_rows.json'          # MD5 220dfb9b6c85c0a0c14a609ade55be90 (row 765)
RING_PASS = FW / 'rows765' / 'ring_pass.json'
RING_MD5 = '220dfb9b6c85c0a0c14a609ade55be90'

# Region snapshots in time order: each backup folder holds region files as they were before that batch.
# The label of a snapshot names the batch that ran right after it (changes between snapshot k and k+1 belong to
# batch label[k] or to play in the game between the two writes).
CHAIN = {
    (-1, -1): ['765', '766', 'b768_launch_stripes', 'b770_shaft_walls_black', 'b782_danger_elevator', 'current'],
    (-1, 0): ['765', '766', 'b767_pyramid_edges', 'b770_shaft_walls_black', 'b771_car_train', 'b772_ring_parapet_opening',
              'b775_cage_lighting', 'b776_hq_block_codes', 'b780_umbilical_sockets', 'current'],
    (0, -1): ['765', '766', 'b768_launch_stripes', 'b770_shaft_walls_black', 'b782_danger_elevator', 'current'],
    (0, 0): ['765', '766', 'b767_pyramid_edges', 'b769_hq_numerals', 'b770_shaft_walls_black', 'b773_pyramid_escalators_to_stairs',
             'b775_cage_lighting', 'b776_hq_block_codes', 'b780_umbilical_sockets', 'current'],
}
# What ran between a snapshot and the next one in the same region.
INTERVAL = {
    (-1, -1): ['765', '766-767', '768-769', '770-781', '782+play'],
    (-1, 0): ['765', '766', '767-769', '770', '771', '772-774', '775', '776-779', '780-782+play'],
    (0, -1): ['765', '766-767', '768-769', '770-781', '782+play'],
    (0, 0): ['765', '766', '767-768', '769', '770-772', '773-774', '775', '776-779', '780-782+play'],
}


def state_name(entry):
    name = str(entry['Name'])
    props = entry.get('Properties')
    if not props:
        return name
    return name + '[' + ','.join(f'{k}={props[k]}' for k in sorted(props)) + ']'


def base(state):
    return state.split('[', 1)[0]


class Regions:
    """Block states and block entities of a folder of .mca files, decoded a section at a time."""
    def __init__(self, folder):
        self.folder = Path(folder); self.bufs = {}; self.chunks = {}; self.sections = {}

    def _buf(self, rx, rz):
        if (rx, rz) not in self.bufs:
            p = self.folder / f'r.{rx}.{rz}.mca'
            self.bufs[rx, rz] = p.read_bytes() if p.exists() else None
        return self.bufs[rx, rz]

    def has(self, rx, rz):
        return self._buf(rx, rz) is not None

    def chunk(self, cx, cz):
        key = (cx, cz)
        if key not in self.chunks:
            buf = self._buf(cx >> 5, cz >> 5); root = None
            if buf is not None:
                i = 4 * ((cx & 31) + (cz & 31) * 32)
                loc = int.from_bytes(buf[i:i + 3], 'big')
                if loc:
                    n = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big'); comp = buf[loc * 4096 + 4]
                    data = bytes(buf[loc * 4096 + 5:loc * 4096 + 4 + n])
                    root = nbtlib.File.parse(io.BytesIO(zlib.decompress(data) if comp == 2 else data))
            self.chunks[key] = root
        return self.chunks[key]

    def section(self, cx, cz, sy):
        key = (cx, cz, sy)
        if key not in self.sections:
            root = self.chunk(cx, cz); out = None
            if root is not None:
                for s in root.get('sections', []):
                    if int(s['Y']) == sy and 'block_states' in s:
                        bs = s['block_states']; pal = [state_name(p) for p in bs['palette']]
                        data = bs.get('data')
                        if data is None or len(pal) == 1:
                            ids = np.zeros(4096, np.int64)
                        else:
                            bits = max(4, math.ceil(math.log2(len(pal)))); per = 64 // bits
                            words = np.array(data, dtype=np.int64).astype(np.uint64); at = np.arange(4096)
                            ids = ((words[at // per] >> ((at % per) * bits).astype(np.uint64)) & np.uint64((1 << bits) - 1)).astype(np.int64)
                        out = (ids, pal)
            self.sections[key] = out
        return self.sections[key]

    def names(self, cx, cz, sy):
        """The section as a 4096 array of state strings (index (y&15)<<8 | (z&15)<<4 | (x&15)), or None."""
        s = self.section(cx, cz, sy)
        if s is None:
            return None
        return np.array(s[1], dtype=object)[s[0]]

    def state(self, x, y, z):
        s = self.section(x >> 4, z >> 4, y >> 4)
        if s is None:
            return 'minecraft:air'
        return s[1][s[0][((y & 15) << 8) | ((z & 15) << 4) | (x & 15)]]

    def entities(self, cx, cz):
        root = self.chunk(cx, cz)
        if root is None:
            return {}
        return {(int(e['x']), int(e['y']), int(e['z'])): e for e in root.get('block_entities', [])}

    def entity_at(self, x, y, z):
        return self.entities(x >> 4, z >> 4).get((x, y, z))


def snapshot(label):
    return Regions(WORLD / REGION if label == 'current' else FW / label)


def load_ring():
    import hashlib
    raw = RING_ROWS.read_bytes()
    if hashlib.md5(raw).hexdigest() != RING_MD5:
        raise SystemExit('ring_rows.json is not the batch 765 list')
    return json.loads(raw)
