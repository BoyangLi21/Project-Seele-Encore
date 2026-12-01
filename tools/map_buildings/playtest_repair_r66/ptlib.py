"""Readers shared by the playtest repair scripts (read only; never write a world).

Expected(): the formal world as it stood at 12-01 12:37 (after batch 784c), built per region exactly as pt_diff.py does
(snapshot + rows of later batches, plus yesterday's diff for the regions the morning play saved), with batch 785's rows
on top (already written at 00:09, so the main session's next batch starts from them).
Live(): the formal world now.
"""
import json, sys
from pathlib import Path

sys.path.insert(0, 'D:/eva-r66-test/ring_remove')
sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools/map_buildings')
sys.path.insert(0, 'D:/eva-r66-test/playtest_repair_20261202')
from ringlib import Regions  # noqa: E402
import pt_diff as P  # noqa: E402

WORLD = P.WORLD
REGION = P.REGION


class Expected:
    def __init__(self, with_785=True):
        self.snaps, self.over, self.be_over = {}, {}, {}
        self.with_785 = with_785
        self._785 = {}
        if with_785:
            for r in json.loads(P.ROWS['785'].read_text('utf8')):
                self._785[r[0], r[1], r[2]] = r[4]

    def _load(self, key):
        src = P.source_of(key)
        if src[2]:
            snap, batches, _, extra = src
            ov, be, _ = P.build_overlay(key, (batches, extra), True)
        else:
            snap, batches, _ = src
            ov, be, _ = P.build_overlay(key, batches, False)
        self.snaps[key] = Regions(snap)
        self.over[key] = ov
        self.be_over[key] = be

    def source(self, key):
        if key not in self.snaps:
            self._load(key)
        return self.snaps[key]

    def state(self, x, y, z):
        if (x, y, z) in self._785:
            return self._785[x, y, z]
        key = (x >> 9, z >> 9)
        if key not in self.snaps:
            self._load(key)
        s = self.over[key].get((x, y, z))
        return s if s is not None else self.snaps[key].state(x, y, z)

    def block_entity(self, x, y, z):
        """the expected block entity compound (from the snapshot), or None; 'overlay' when only an id is known"""
        key = (x >> 9, z >> 9)
        if key not in self.snaps:
            self._load(key)
        if (x, y, z) in self.be_over[key]:
            eid = self.be_over[key][x, y, z]
            snap_e = self.snaps[key].entity_at(x, y, z)
            if eid is None:
                return None
            if snap_e is not None and str(snap_e['id']) == eid and self.over[key].get((x, y, z)) == self.snaps[key].state(x, y, z):
                return snap_e
            return {'id': eid, '_overlay_only': True}
        return self.snaps[key].entity_at(x, y, z)


class Live(Regions):
    def __init__(self):
        super().__init__(WORLD / REGION)


def load_diffs():
    out = []
    for p in sorted((P.PARTS).glob('diff_*.json')):
        if p.name.endswith('_morning.json'):
            continue
        out += json.loads(p.read_text('utf8'))['diffs']
    return out
