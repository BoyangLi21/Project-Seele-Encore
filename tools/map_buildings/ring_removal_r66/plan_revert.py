"""Plan the removal of the R66 elevated ring road (formal batch 765). Reads only; never writes a world.

Inputs: the batch's own rows (formal_writes/rows765/ring_rows.json, MD5 220dfb9b...), the region backups each later
batch left in formal_writes/, and the formal world as it is on disk now.

Writes to D:/eva-r66-test/ring_remove/:
  revert_rows.json               every 765 cell that still holds what 765 wrote, back to its pre-765 state
  revert_rows_766_landing.json   the 143 cells batch 766 paved at the ring's north landing (they exist only for the
                                 ring), back to their pre-765 grass
  link_rows_771.json             ground-level link from the car train road (771) to the west perimeter road
  write_rows.json                the three above in one file, for one write
  touched_chunks.json            chunks the write touches, for the incremental far-view / minimap re-bake
  plan_report.json               counts, skips with the batch that changed them, support and adjacency findings
"""
import json, sys
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from ringlib import CHAIN, FW, INTERVAL, OUT, base, load_ring, snapshot  # noqa: E402

AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}
ASPHALT, WHITE, YELLOW = 'trafficcraft:asphalt', 'minecraft:white_concrete', 'minecraft:yellow_concrete'
NB6 = ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))
NB26 = [(dx, dy, dz) for dx in (-1, 0, 1) for dy in (-1, 0, 1) for dz in (-1, 0, 1) if (dx, dy, dz) != (0, 0, 0)]
# Blocks that stay put with nothing under them (no gravity, no attachment): leaves, logs, full terrain blocks hang
# fine in Minecraft. Plants, snow layers and falling blocks need the block below.
NEEDS_FLOOR = ('grass', 'fern', 'flower', 'dandelion', 'poppy', 'bush', 'sapling', 'snow', 'sand', 'gravel', 'azalea',
               'tulip', 'orchid', 'allium', 'bluet', 'daisy', 'cornflower', 'lily', 'rose', 'lilac', 'peony', 'mushroom')


def needs_floor(state):
    b = base(state)
    if b == 'minecraft:grass_block' or b.endswith('_leaves') or b.endswith('_log') or b == 'minecraft:snow_block':
        return False
    return any(k in b for k in NEEDS_FLOOR)


def main():
    rows = load_ring()
    ring = {(x, y, z): (b, a) for x, y, z, b, a in rows}
    snaps = {}

    def snap(label):
        if label not in snaps:
            snaps[label] = snapshot(label)
        return snaps[label]

    cur = snap('current')

    def changed_by(x, y, z, since):
        """Which interval first changed this cell away from `since` (the state 765 left)."""
        r = (x >> 9, z >> 9); chain = CHAIN[r]
        for k in range(2, len(chain)):
            if snap(chain[k]).state(x, y, z) != since:
                return INTERVAL[r][k - 1]
        return None

    # 1. Every 765 cell: still 765's state, back at the pre-765 state already, or changed by a later batch.
    revert, skipped = [], []
    for x, y, z, b, a in rows:
        now = cur.state(x, y, z)
        if now == a:
            revert.append([x, y, z, a, b])
        else:
            skipped.append(dict(pos=[x, y, z], before765=b, wrote765=a, now=now, changed_in=changed_by(x, y, z, a),
                                now_equals_before765=now == b))

    # 2. The 766 landing patch (rows766 holds it; ring_junction_fix.json is the same 143 rows).
    fix = {tuple(r[:3]): r for r in json.loads((FW / 'ring_junction_fix.json').read_text('utf8'))}
    landing, other_skips, nothing_to_do = [], [], []
    for s in skipped:
        p = tuple(s['pos'])
        if s['now_equals_before765']:
            nothing_to_do.append(s)                         # 772's parapet opening: already the pre-765 air
        elif p in fix and s['changed_in'] in ('766', '766-767') and s['now'] == fix[p][4] and fix[p][3] == s['wrote765']:
            landing.append([*p, s['now'], s['before765']])
        else:
            other_skips.append(s)

    # 3. The car train link: the 771 road ends at x -320 (deck y 81, z 326..334, centre z 330). Without the ring the
    # nearest street is the west perimeter road (kerb x -314, edge line x -313, lanes x -312..-308, deck y 80).
    # Five columns of road at the perimeter road's level close the gap, the kerb opens and the edge line breaks the way
    # the existing cross street at z 316..324 meets the road's east kerb. The road's own 1-block risers (y 81 -> 84)
    # stay; the step from its end (y 81) down to the link (y 80) is one more of the same.
    plan = {(r[0], r[1], r[2]): r[4] for r in revert + landing}

    def final(x, y, z):
        return plan.get((x, y, z)) or cur.state(x, y, z)

    link = []
    for z in range(326, 335):
        for x in range(-319, -314):
            # 771 pattern: white edges at |d| > 3.5, yellow centre dashes 4 on / 2 off continuing from x -320.
            mark = WHITE if z in (326, 334) else YELLOW if z == 330 and x >= -317 else ASPHALT
            link.append([x, 80, z, final(x, 80, z), mark])
        link.append([-314, 80, z, final(-314, 80, z), ASPHALT])      # kerb base -> road
        link.append([-314, 81, z, final(-314, 81, z), 'minecraft:air'])   # kerb top layer
        link.append([-313, 80, z, final(-313, 80, z), ASPHALT])      # edge line breaks at the junction
    link_expect = {'x-319..-315 y80': 'minecraft:grass_block[snowy=false]', '-314 y80': 'trafficcraft:concrete',
                   '-314 y81': 'trafficcraft:concrete_slope[layers=1,waterlogged=false]', '-313 y80': 'minecraft:yellow_terracotta'}
    bad_link = [r for r in link if r[3] != (link_expect['x-319..-315 y80'] if r[0] <= -315 else
                                            link_expect['-314 y80'] if r[0] == -314 and r[1] == 80 else
                                            link_expect['-314 y81'] if r[0] == -314 else link_expect['-313 y80'])]
    for r in link:
        plan[r[0], r[1], r[2]] = r[4]
    clearance = [(x, y, z, final(x, y, z)) for z in range(326, 335) for x in range(-319, -312) for y in range(81, 86)
                 if final(x, y, z) not in AIR]
    road_end = [(z, cur.state(-320, 81, z)) for z in range(326, 335)]

    # 4. Support and adjacency in the final state.
    pre = snap('765')
    post = snap('766')          # the world right after 765
    link_cells = {(r[0], r[1], r[2]) for r in link}
    restored_solid = [(x, y, z) for x, y, z, _, after in revert + landing if after not in AIR and (x, y, z) not in link_cells]
    # (a) a restored cell whose neighbours differ from the pre-765 world (a later batch or play changed them); the
    # planned link road is expected to differ and is counted apart
    neighbour_changed, beside_link = [], 0
    for x, y, z in restored_solid:
        for dx, dy, dz in NB6:
            q = (x + dx, y + dy, z + dz)
            if q in link_cells:
                beside_link += 1
                continue
            if final(*q) != pre.state(*q):
                neighbour_changed.append(dict(cell=[x, y, z], state=final(x, y, z), neighbour=list(q),
                                              neighbour_pre765=pre.state(*q), neighbour_final=final(*q)))
    # (b) restored plants / falling blocks with nothing below
    unsupported = [dict(cell=[x, y, z], state=final(x, y, z), below=final(x, y - 1, z)) for x, y, z in restored_solid
                   if needs_floor(final(x, y, z)) and final(x, y - 1, z) in AIR]
    # (c) any 765 deck material left after the rows (a fragment kept beside a later change would show here)
    left_over = [dict(pos=list(p), now=final(*p)) for p, (b, a) in ring.items() if a not in AIR and final(*p) == a]
    # (d) blocks a later batch placed resting on a 765 cell that the rows turn to air
    later_on_ring = []
    for p, (b, a) in ring.items():
        if a in AIR or plan.get(p) not in AIR:
            continue
        above = (p[0], p[1] + 1, p[2])
        if above not in ring and cur.state(*above) != post.state(*above) and cur.state(*above) not in AIR:
            later_on_ring.append(dict(cell=list(above), state=cur.state(*above), on=list(p)))
    # (e) restored solids touching cells a later batch changed (26-neighbourhood): trees growing back into 771's cut
    later_touch = Counter(); later_touch_cells = []
    for x, y, z in restored_solid:
        for dx, dy, dz in NB26:
            q = (x + dx, y + dy, z + dz)
            if q in ring:
                continue
            if cur.state(*q) != post.state(*q):
                later_touch[changed_by(*q, post.state(*q))] += 1
                later_touch_cells.append(dict(cell=[x, y, z], state=final(x, y, z), touches=list(q), touched_now=cur.state(*q),
                                              touched_after765=post.state(*q)))
                break
    # (f) trees: every restored non-persistent leaf still reaches a log within 6 through leaves (else it decays or
    # floats), and every restored log stands in a trunk column identical to the pre-765 one
    def log_distance(p):
        seen, queue = {p}, [(p, 0)]
        while queue:
            c, d = queue.pop(0)
            for dx, dy, dz in NB6:
                n = (c[0] + dx, c[1] + dy, c[2] + dz)
                if n in seen:
                    continue
                b = base(final(*n))
                if b.endswith('_log') or b.endswith('_wood'):
                    return d + 1
                if b.endswith('_leaves') and d + 1 < 6:
                    seen.add(n); queue.append((n, d + 1))
        return None
    leaves = [p for p in restored_solid if base(final(*p)).endswith('_leaves')]
    loose_leaves = [list(p) for p in leaves if 'persistent=true' not in final(*p) and log_distance(p) is None]
    logs = [p for p in restored_solid if base(final(*p)).endswith('_log')]
    trunk_changed = [list(p) for p in logs if any(final(p[0], y, p[2]) != pre.state(p[0], y, p[2]) for y in range(p[1] - 12, p[1] + 12))]
    # (g) block entities: none may sit under a row (the writer refuses), and no pre-765 state carried one
    ents_now = [list(p) for p in plan if cur.entity_at(*p) is not None]
    ents_pre = [list(p) for p in ring if pre.entity_at(*p) is not None]

    # Link rows are stated against the world after the revert. Where a link cell is also a 765 cell (the girder the
    # ring laid in the grass at x -318..-315, y 80) the one-write file goes straight from today's block to the road.
    merged = {(r[0], r[1], r[2]): list(r) for r in revert + landing}
    for x, y, z, before, after in link:
        if (x, y, z) in merged:
            merged[x, y, z][4] = after
        else:
            merged[x, y, z] = [x, y, z, before, after]
    write = [r for r in merged.values() if r[3] != r[4]]
    link_over_ring = sum(1 for r in link if (r[0], r[1], r[2]) in ring)
    dup = [p for p, n in Counter((r[0], r[1], r[2]) for r in write).items() if n > 1]
    if dup:
        raise SystemExit(f'{len(dup)} cells planned twice: {dup[:5]}')
    chunks = sorted({(r[0] >> 4, r[2] >> 4) for r in write})
    (OUT / 'touched_chunks.json').write_text(json.dumps(dict(
        note='chunks the ring removal writes (for the incremental far-view / minimap re-bake)', count=len(chunks),
        regions=sorted({(cx >> 5, cz >> 5) for cx, cz in chunks}), chunks=chunks)), 'utf8')
    for name, data in (('revert_rows.json', revert), ('revert_rows_766_landing.json', landing), ('link_rows_771.json', link),
                       ('write_rows.json', write)):
        (OUT / name).write_text(json.dumps(data), 'utf8')

    report = dict(
        ring_rows=len(rows), revert=len(revert), landing_766=len(landing), link_771=len(link), link_cells_also_765=link_over_ring,
        write_total=len(write), touched_chunks=len(chunks),
        skipped=len(skipped), skipped_already_pre765=[s['pos'] for s in nothing_to_do],
        skipped_already_pre765_changed_in=sorted({s['changed_in'] for s in nothing_to_do}),
        skipped_other=other_skips,
        revert_by_change=Counter(f"{base(r[3])} -> {base(r[4])}" for r in revert).most_common(),
        link_rows_with_unexpected_before=bad_link, link_clearance_blocked=clearance, road_end_771=road_end,
        restored_solid=len(restored_solid), neighbour_changed=neighbour_changed, neighbour_faces_on_link=beside_link,
        unsupported=unsupported, restored_leaves=len(leaves), leaves_without_log=loose_leaves, restored_logs=len(logs),
        logs_in_changed_trunk=trunk_changed,
        deck_left_over=left_over, later_blocks_resting_on_reverted_cells=later_on_ring,
        restored_touching_later_change=dict(by_batch=dict(later_touch), cells=later_touch_cells),
        block_entities_under_rows=ents_now, block_entities_pre765_on_ring=ents_pre)
    (OUT / 'plan_report.json').write_text(json.dumps(report, indent=1, ensure_ascii=False), 'utf8')
    brief = {k: (v if not isinstance(v, list) or len(v) < 8 else f'{len(v)} items') for k, v in report.items() if k != 'revert_by_change'}
    brief['restored_touching_later_change'] = dict(by_batch=dict(later_touch), cells=len(later_touch_cells))
    print(json.dumps(brief, indent=1, ensure_ascii=False, default=str))
    print('revert_by_change', report['revert_by_change'][:25])


if __name__ == '__main__':
    main()
