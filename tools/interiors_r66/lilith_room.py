"""Plans batch 907 (owner 2026-12-10): Rei's room on the Lilith level (First Laboratory copy, origin -25,-1231,194) gets
Codex's new 402 furnishing (batches 901 + 905 final states, origin -191,102,514), without the kitchen, the
commander's broken glasses, blood or socks. Before-states are read from the formal world."""
import json, sys
sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools/interiors_r66'); sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
from plan import REG, World
from pathlib import Path
FW = Path('D:/eva-r66-test/formal_writes'); OUT = FW / 'b907_rei_lab_room'
W = Path(sys.argv[1] if len(sys.argv) > 1 else 'F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
world = World(W / REG)
A = (-191, 102, 514); L = (-25, -1231, 194)
final = {}
for d in ('b901_rei402', 'b905_rei_interior'):
    for r in json.load(open(FW / d / 'rows.json')):
        final[(r[0] - A[0], r[1] - A[1], r[2] - A[2])] = (r[4], r[5] if len(r) > 5 else None)
FLOOR = 'projectseele:residential_fixture[facing=north,kind=slab_floor]'
swap = {
    (0, 1, 0): ('minecraft:air', 'kitchen sink'),
    (1, 1, 0): ('minecraft:air', 'kitchen hob'),
    (1, 0, 0): (FLOOR, 'furnace under the hob -> plain floor'),
    (1, 1, 5): (None, 'commander glasses -> chest without them'),
    (0, 1, 1): (None, 'bandage box -> same box without the blood patch'),
    (4, 2, 5): ('minecraft:air', 'laundry hanger with socks'),
}
rows = []; notes = []
for rel, (after, be) in sorted(final.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
    if rel in swap:
        new, why = swap[rel]
        after = new if new else after.replace('kind=glasses', 'kind=dresser').replace('kind=bandages', 'kind=lab_bandages'); be = None; notes.append([list(rel), why, after])
    if after.startswith('projectseele:steel_cot['):
        after = after.replace('projectseele:steel_cot[', 'projectseele:lab_cot[')
    pos = (L[0] + rel[0], L[1] + rel[1], L[2] + rel[2])
    before = world.get(*pos)
    if before == after:
        continue
    rows.append([*pos, before, after] + ([be] if be else []))
(OUT / 'rows.json').write_text(json.dumps(rows), 'utf8')
(OUT / 'signs.json').write_text('[]', 'utf8')
(OUT / 'entities.json').write_text('[]', 'utf8')
(OUT / 'summary.json').write_text(json.dumps(dict(batch=907, rows=len(rows), swapped=notes,
    after=sorted({r[4].split('[')[0] + ('[kind=' + r[4].split('kind=')[1].split(',')[0].rstrip(']') + ']' if 'kind=' in r[4] else '') for r in rows})), indent=1, ensure_ascii=False), 'utf8')
print(len(rows), 'rows'); [print(n) for n in notes]
