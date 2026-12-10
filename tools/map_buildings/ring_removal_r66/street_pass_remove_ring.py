"""Take the batch 765 ring road out of the giants' street-pass list (world root street_pass_r64.json).

Removes exactly the 55,652 cells 765 added (formal_writes/rows765/ring_pass.json) and its "extra" note, and keeps
everything else in the order it has: the 30,062 cells listed before 765, the 4,205 that 777 appended, and anything a
later batch adds. 765 also added three block names (polished_andesite, white_concrete, trafficcraft:asphalt); they go
too, which puts the list's names back to the pre-765 ones plus 777's two period fixture names. Pass
--keep-765-block-names to leave them (21 old kiosk cells at x 145..165, z 285..297 hold white concrete: listed since
before 765 but solid until 765 added the name, passable since).

Without --apply nothing in the world is touched: the new list is written to OUT/street_pass_r64.after.json and
compared. With --apply (world stopped) the current file is first copied to --backup, then replaced in one move.

usage: street_pass_remove_ring.py [--world W] [--apply --backup DIR] [--keep-765-block-names]
"""
import argparse, hashlib, json, os, shutil, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from ringlib import FW, OUT, RING_PASS, WORLD  # noqa: E402

FILE = 'street_pass_r64.json'
NAMES_765 = ('minecraft:polished_andesite', 'minecraft:white_concrete', 'trafficcraft:asphalt')
NOTE_765 = 'R66 ring road (batch 765)'
BEFORE_765 = FW / '765' / 'street_pass_r64.before765.json'


def triples(flat):
    return [tuple(flat[i:i + 3]) for i in range(0, len(flat), 3)]


def build(current, keep_names):
    ring = set(map(tuple, json.loads(RING_PASS.read_text('utf8'))))
    if len(ring) != 55652:
        raise SystemExit(f'ring_pass.json holds {len(ring)} cells, expected 55652')
    cells = triples(current['cells'])
    missing = ring - set(cells)
    if missing:
        raise SystemExit(f'{len(missing)} ring cells are not in the current list (already removed?), nothing done')
    keep = [c for c in cells if c not in ring]
    new = dict(current)
    new['cells'] = [v for c in keep for v in c]
    new['count'] = len(keep)
    extra = [e for e in current.get('extra', []) if NOTE_765 not in str(e.get('note', ''))]
    if len(extra) != len(current.get('extra', [])) - 1:
        raise SystemExit('expected exactly one extra entry for the batch 765 ring road')
    new['extra'] = extra
    if not keep_names:
        new['blocks'] = [b for b in current['blocks'] if b not in NAMES_765]
    return new, len(cells), len(keep)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--world', type=Path, default=WORLD)
    ap.add_argument('--apply', action='store_true')
    ap.add_argument('--backup', type=Path, help='folder for the copy of the current file (required with --apply)')
    ap.add_argument('--keep-765-block-names', action='store_true')
    a = ap.parse_args()
    path = a.world / FILE
    raw = path.read_bytes()
    current = json.loads(raw)
    if json.dumps(current, separators=(',', ':'), ensure_ascii=False).encode('utf8') != raw:
        raise SystemExit('the current file is not in the compact form this script writes back; look before changing it')
    new, before, after = build(current, a.keep_765_block_names)
    out = json.dumps(new, separators=(',', ':'), ensure_ascii=False).encode('utf8')

    # Cross-check against the pre-765 file: the new list is the pre-765 list plus what came later (777 and on).
    old = json.loads(BEFORE_765.read_text('utf8'))
    old_cells, new_cells = set(triples(old['cells'])), set(triples(new['cells']))
    later = new_cells - old_cells
    report = dict(current_md5=hashlib.md5(raw).hexdigest(), current_cells=before, new_cells=after, removed=before - after,
                  pre765_cells_kept=len(old_cells & new_cells), pre765_cells_missing=len(old_cells - new_cells),
                  added_after_765_kept=len(later), blocks_removed=[b for b in current['blocks'] if b not in new['blocks']],
                  blocks=new['blocks'], extra=new['extra'], new_md5=hashlib.md5(out).hexdigest())
    print(json.dumps(report, indent=1, ensure_ascii=False))
    if report['pre765_cells_missing']:
        raise SystemExit('a cell listed before 765 would be lost; nothing written')

    if not a.apply:
        target = OUT / 'street_pass_r64.after.json'
        target.write_bytes(out)
        print(f'dry run: candidate written to {target}; the world is untouched')
        return
    if not a.backup:
        raise SystemExit('--apply needs --backup DIR')
    sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
    from install_r53_carrier_trays import stopped_world
    with stopped_world(a.world):
        a.backup.mkdir(parents=True, exist_ok=True)
        saved = a.backup / 'street_pass_r64.before_ring_removal.json'
        if saved.exists():
            raise SystemExit(f'{saved} exists; pick a fresh backup folder')
        shutil.copy2(path, saved)
        if saved.read_bytes() != raw:
            raise SystemExit('backup copy differs from the file read; nothing written')
        swap = path.with_name(FILE + '.swap')
        swap.write_bytes(out)
        os.replace(swap, path)
        if path.read_bytes() != out:
            raise SystemExit('read-back of the new list differs')
    print(f'applied: {path} ({after} cells), previous file in {saved}')


if __name__ == '__main__':
    main()
