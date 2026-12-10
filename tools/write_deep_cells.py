"""Write individual blocks directly into a stopped world's chunk sections, at any height.

The map patch pipeline covers y -128..319; the GeoFront cavern lies far below that. Each
touched region file is copied to the output folder first, each cell's prior state is
checked, and the rewritten chunks are compared with those copies: every planned cell must
hold its new state and no other block may differ.
Rows: [x, y, z, before, after] with block states written as name[prop=value,...], optionally a sixth item
giving the new block its block entity: {"id": "trafficcraft:colored_block_entity", "color": n} for road paint, or
{"id": "mtr:<block>", "snbt": "{...}"} for an MTR station fitting (PIDS boards, station name signs) with its data, or
{"id": "movingelevators:elevator_tile|button_tile|display_tile", "snbt": "{...}"} for a lift controller or cabin panel, or
{"id": "projectseele:nerv_staff_gate", "snbt": "{}"} for the lower half of a NERV staff gate lane.
"""
import argparse
from collections import Counter, defaultdict
import io
import json
import math
import os
from pathlib import Path
import shutil
import zlib

import nbtlib
import numpy as np

from install_r53_carrier_trays import stopped_world

REGION = 'dimensions/projectseele/geofront/region'
# --staff-floor: the whole blocks a post's floor may be changed between (the R66 command deck)
STAFF_FLOOR = {'minecraft:white_concrete', 'projectseele:clear_glass', 'projectseele:nerv_floor_panel', 'projectseele:deck_grating'}
# R65 item 42: the old glass stair shaft (x -191..-175, z 81..97) and two floating slabs stand partly in city lift
# spaces (original96/66 lowered, raised and hatch; original96/2 raised). These 528 cells, written out as (x, z, y from,
# y to) columns, are the only ones there that may be cleared, and only from these blocks (--item42-city-lift-obstructions).
ITEM42_COLUMNS = (
    (-179, 91, -8, -8), (-179, 91, 8, 8), (-179, 97, -8, 22), (-179, 97, 80, 85), (-178, 91, -7, -7), (-178, 91, 9, 9),
    (-178, 97, -8, 22), (-178, 97, 80, 85), (-177, 97, -8, 22), (-177, 97, 80, 85), (-176, 97, -8, 22),
    (-176, 97, 80, 85), (-175, 91, -8, 22), (-175, 91, 80, 85), (-175, 92, -8, 22), (-175, 92, 80, 85),
    (-175, 93, -8, 22), (-175, 93, 80, 85), (-175, 94, -8, 22), (-175, 94, 80, 85), (-175, 95, -8, 22),
    (-175, 95, 80, 85), (-175, 96, -8, 22), (-175, 96, 80, 85), (-175, 97, -8, 22), (-175, 97, 80, 85),
    (-162, 93, 82, 82), (-162, 94, 82, 82), (-162, 95, 82, 82), (-161, 93, 82, 82), (-161, 94, 82, 82),
    (-161, 95, 82, 82), (-139, 139, 83, 83), (-139, 140, 83, 83), (-139, 141, 83, 83), (-138, 139, 83, 83),
    (-138, 140, 83, 83), (-138, 141, 83, 83), (-137, 139, 83, 83), (-137, 140, 83, 83), (-137, 141, 83, 83),
    (-136, 139, 83, 83), (-136, 140, 83, 83), (-136, 141, 83, 83), (-135, 139, 83, 83), (-135, 140, 83, 83),
    (-135, 141, 83, 83), (-134, 139, 83, 83), (-134, 140, 83, 83), (-134, 141, 83, 83), (-133, 137, 84, 84),
    (-133, 139, 83, 83), (-133, 140, 83, 83), (-133, 141, 83, 83), (-132, 137, 84, 84), (-132, 139, 83, 83),
    (-132, 140, 83, 83), (-132, 141, 83, 83), (-131, 131, 83, 83), (-131, 132, 83, 83), (-131, 133, 83, 83),
    (-131, 134, 83, 83), (-131, 135, 83, 83), (-131, 136, 83, 83), (-131, 137, 83, 84), (-131, 138, 83, 83),
    (-131, 139, 83, 83), (-131, 140, 83, 83), (-131, 141, 83, 83), (-131, 142, 83, 83), (-131, 143, 83, 83),
    (-131, 144, 83, 83), (-131, 145, 83, 83), (-131, 146, 83, 83), (-131, 147, 83, 83), (-131, 148, 83, 83),
    (-131, 149, 83, 83), (-130, 131, 83, 83), (-130, 132, 83, 83), (-130, 133, 83, 83), (-130, 134, 83, 83),
    (-130, 135, 83, 83), (-130, 136, 83, 83), (-130, 137, 83, 83), (-130, 138, 83, 83), (-130, 139, 83, 83),
    (-130, 140, 83, 83), (-130, 141, 83, 83), (-130, 142, 83, 83), (-130, 143, 83, 83), (-130, 144, 83, 83),
    (-130, 145, 83, 83), (-130, 146, 83, 83), (-130, 147, 83, 83), (-130, 148, 83, 83), (-130, 149, 83, 83),
    (-129, 131, 83, 83), (-129, 132, 83, 83), (-129, 133, 83, 83), (-129, 134, 83, 83), (-129, 135, 83, 83),
    (-129, 136, 83, 83), (-129, 137, 83, 84), (-129, 138, 83, 83), (-129, 139, 83, 83), (-129, 140, 83, 83),
    (-129, 141, 83, 83), (-129, 142, 83, 83), (-129, 143, 83, 83), (-129, 144, 83, 83), (-129, 145, 83, 83),
    (-129, 146, 83, 83), (-129, 147, 83, 83), (-129, 148, 83, 83), (-129, 149, 83, 83), (-128, 137, 84, 84),
    (-128, 139, 83, 83), (-128, 140, 83, 83), (-128, 141, 83, 83), (-127, 137, 84, 84), (-127, 139, 83, 83),
    (-127, 140, 83, 83), (-127, 141, 83, 83), (-126, 139, 83, 83), (-126, 140, 83, 83), (-126, 141, 83, 83),
    (-125, 139, 83, 83), (-125, 140, 83, 83), (-125, 141, 83, 83), (-124, 139, 83, 83), (-124, 140, 83, 83),
    (-124, 141, 83, 83), (-123, 139, 83, 83), (-123, 140, 83, 83), (-123, 141, 83, 83), (-122, 139, 83, 83),
    (-122, 140, 83, 83), (-122, 141, 83, 83), (-121, 139, 83, 83), (-121, 140, 83, 83), (-121, 141, 83, 83),
)
ITEM42_CELLS = frozenset((x, y, z) for x, z, y0, y1 in ITEM42_COLUMNS for y in range(y0, y1 + 1))
ITEM42_BLOCKS = {'minecraft:' + n for n in ('light_gray_concrete', 'gray_stained_glass', 'polished_deepslate', 'iron_bars',
                                            'smooth_stone', 'oak_stairs', 'stone_brick_stairs')}


# R66 episode 1 street markings (DANGER / ELEVATOR, striped frame, red lamps) at the three surface launch exits
# (--allow-launch-street-paint). Inside the launch space only the street's top layer may change: y 80, the layer the
# closed hatch leaves lie flush with (LaunchSurfacingTimelineR66.HATCH_Y 80.02), from the lawn and paving found there
# to a marking block of the same shape (full block for full block, a bottom slab for a bottom slab).
STREET_PAINT_Y = 80
STREET_PAINT_FROM = {'minecraft:grass_block', 'minecraft:smooth_stone', 'minecraft:smooth_stone_slab',
                     'projectseele:nerv_structural_panel'}
STREET_PAINT_TO = {'minecraft:red_concrete', 'minecraft:black_concrete', 'minecraft:white_concrete', 'minecraft:yellow_concrete',
                   'projectseele:nerv_warning_beacon', 'projectseele:road_marking_slab', 'projectseele:road_asphalt_slab'}
# The road plates of each half slide sideways out to POCKET + one plate width (16.4 + 15.5 / 4) from the hatch centre
# (LaunchSurfacingTimelineR66.strip); along the seam they span the opening's half length.
STREET_PLATE_REACH = 16.4 + 15.5 / 4


def street_hatches(world):
    """(centre x, centre z, half length along z) of the street exit hatches: the SILO gates at street height."""
    from map_pipeline.launch_protection import read_json
    owner = read_json(Path(world) / 'ROOT_MECHANICAL_OWNER.json')
    hatches = [(g['frame']['position'][0], g['frame']['position'][2], g['silo_hatch']['opening_z'] / 2)
               for g in owner['gates'] if g.get('kind') == 'SILO' and abs(g['frame']['position'][1] - 80.02) < .1]
    if len(hatches) != 3:
        raise SystemExit(f'Expected the three street exit hatches in the launch authority, found {len(hatches)}')
    return hatches


def street_paint_refusal(rows, inside, mechanical, hatches):
    """The first row inside the launch space that the street paint switch does not allow, as a message; None if all pass."""
    def is_slab(state):
        return state.split('[')[0].endswith('_slab')

    for x, y, z, before, after in rows:
        if (x, y, z) not in inside:
            continue
        if y != STREET_PAINT_Y:
            return f'{(x, y, z)}: street paint changes only the street surface layer y {STREET_PAINT_Y}'
        if before.split('[')[0] not in STREET_PAINT_FROM or after.split('[')[0] not in STREET_PAINT_TO:
            return f'{(x, y, z)}: street paint must turn lawn or paving into a marking block ({before} -> {after})'
        if is_slab(before) != is_slab(after) or (is_slab(before) and not ('type=bottom' in before and 'type=bottom' in after)):
            return f'{(x, y, z)}: street paint keeps the block shape ({before} -> {after})'
        for hx, hz, half in hatches:
            if x + 1 > hx - STREET_PLATE_REACH and x < hx + STREET_PLATE_REACH and z + 1 > hz - half and z < hz + half:
                return f'{(x, y, z)}: on a street exit opening or the slots its road plates slide into'
        if any((x + dx, y + dy, z + dz) in mechanical for dx in (-1, 0, 1) for dy in (-1, 0, 1) for dz in (-1, 0, 1)):
            return f'{(x, y, z)}: on or next to a machinery-owned cell'
    return None


def item42_refusal(rows, inside):
    """The first row inside a city lift space that the item 42 switch does not allow, as a message; None if all pass."""
    for x, y, z, before, after in rows:
        if (x, y, z) not in inside:
            continue
        if (x, y, z) not in ITEM42_CELLS:
            return f'{(x, y, z)}: inside a city lift space and not one of the 528 listed cells'
        if before.split('[')[0] not in ITEM42_BLOCKS or after != 'minecraft:air':
            return f'{(x, y, z)}: a listed cell may only be cleared from an old shaft or scrap block ({before} -> {after})'
    return None


# Moving Elevators block entity -> its block. A lift's controllers, in-cabin button and display carry their links here.
MOVING_ELEVATOR_ENTITIES = {'movingelevators:elevator_tile': 'movingelevators:elevator_block',
                            'movingelevators:button_tile': 'movingelevators:button_block',
                            'movingelevators:display_tile': 'movingelevators:display_block'}


def state_name(entry):
    name = str(entry['Name'])
    props = entry.get('Properties')
    if not props:
        return name
    return name + '[' + ','.join(f'{k}={props[k]}' for k in sorted(props)) + ']'


def state_entry(state):
    name, _, rest = state.partition('[')
    entry = nbtlib.Compound({'Name': nbtlib.String(name)})
    if rest:
        entry['Properties'] = nbtlib.Compound({k: nbtlib.String(v) for k, v in (p.split('=') for p in rest[:-1].split(','))})
    return entry


def bits_for(count):
    if count > 256:
        raise ValueError('Palette too large for a section palette')
    return max(4, math.ceil(math.log2(count)))


def decode(states):
    """Section block ids as a flat array of 4096, and the palette as state strings."""
    palette = [state_name(p) for p in states['palette']]
    data = states.get('data')
    if data is None or len(palette) == 1:
        return np.zeros(4096, np.int64), palette
    bits = bits_for(len(palette))
    per = 64 // bits
    words = np.array(data, dtype=np.int64).astype(np.uint64)
    at = np.arange(4096)
    return ((words[at // per] >> ((at % per) * bits).astype(np.uint64)) & np.uint64((1 << bits) - 1)).astype(np.int64), palette


def encode(states, ids, palette):
    used, packed = np.unique(ids, return_inverse=True)
    names = [palette[i] for i in used.tolist()]
    states['palette'] = nbtlib.List[nbtlib.Compound]([state_entry(s) for s in names])
    if len(names) == 1:
        if 'data' in states:
            del states['data']
        return
    bits = bits_for(len(names))
    per = 64 // bits
    at = np.arange(4096)
    words = np.zeros(math.ceil(4096 / per), np.uint64)
    np.bitwise_or.at(words, at // per, packed.astype(np.uint64) << ((at % per) * bits).astype(np.uint64))
    states['data'] = nbtlib.LongArray(words.astype(np.int64))


def read_chunk(buf, cx, cz):
    i = 4 * ((cx & 31) + (cz & 31) * 32)
    loc, count = int.from_bytes(buf[i:i + 3], 'big'), buf[i + 3]
    if not loc:
        raise ValueError(f'Chunk {cx},{cz} is not generated')
    length = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big')
    if buf[loc * 4096 + 4] != 2:
        raise ValueError(f'Chunk {cx},{cz} is not zlib compressed')
    return i, loc, count, nbtlib.File.parse(io.BytesIO(zlib.decompress(bytes(buf[loc * 4096 + 5:loc * 4096 + 4 + length]))))


def write_chunk(buf, i, loc, count, root):
    raw = io.BytesIO()
    root.write(raw)
    data = zlib.compress(raw.getvalue())
    payload = (len(data) + 1).to_bytes(4, 'big') + b'\x02' + data
    payload += bytes(-len(payload) % 4096)
    need = len(payload) // 4096
    if need <= count:
        buf[loc * 4096:(loc + count) * 4096] = payload + bytes((count - need) * 4096)
    else:
        if len(buf) % 4096:
            buf.extend(bytes(-len(buf) % 4096))
        loc = len(buf) // 4096
        buf.extend(payload)
    buf[i:i + 3] = loc.to_bytes(3, 'big')
    buf[i + 3] = need


def clear_light(root):
    """Drop every stored light value so the game, with Starlight, relights the chunk when it loads."""
    for holder in (root, *root['sections']):
        for key in [k for k in holder if k in ('SkyLight', 'BlockLight') or k.startswith('starlight.')]:
            del holder[key]
    root['isLightOn'] = nbtlib.Byte(0)


def split_rows(rows, folder, limit=300000):
    """Write rows as batch-NNN.json files of at most limit cells, whole chunks at a time, by region."""
    chunks = defaultdict(list)
    for row in rows:
        chunks[row[0] >> 4, row[2] >> 4].append(row)
    batches, current = [], []
    for key in sorted(chunks, key=lambda c: (c[0] >> 5, c[1] >> 5, c)):
        if current and len(current) + len(chunks[key]) > limit:
            batches.append(current)
            current = []
        current += chunks[key]
    if current:
        batches.append(current)
    for number, batch in enumerate(batches):
        (Path(folder) / f'batch-{number:03d}.json').write_text(json.dumps(batch), 'utf8')
    return [len(batch) for batch in batches]


def sign_text(lines):
    """Four sign lines as the 1.20 text component strings."""
    lines = list(lines) + [''] * (4 - len(lines))
    if len(lines) != 4:
        raise ValueError('A sign side holds four lines')
    return nbtlib.List[nbtlib.String]([nbtlib.String(json.dumps({'text': t}, ensure_ascii=False)) for t in lines])


def sign_entity(sign, state):
    x, y, z = sign['pos']
    side = lambda key: nbtlib.Compound({'messages': sign_text(sign.get(key, [])), 'color': nbtlib.String(sign.get('color', 'black')),
                                        'has_glowing_text': nbtlib.Byte(1 if sign.get('glow') else 0)})
    return nbtlib.Compound({'id': nbtlib.String('minecraft:hanging_sign' if 'hanging_sign' in state else 'minecraft:sign'),
                            'x': nbtlib.Int(x), 'y': nbtlib.Int(y), 'z': nbtlib.Int(z), 'keepPacked': nbtlib.Byte(0),
                            'is_waxed': nbtlib.Byte(1), 'front_text': side('front'), 'back_text': side('back')})


def campfire_entity(x, y, z):
    """An empty lit campfire's block entity; without it the client never runs the campfire's particle tick, so no smoke."""
    zero = nbtlib.IntArray([0, 0, 0, 0])
    return nbtlib.Compound({'id': nbtlib.String('minecraft:campfire'), 'x': nbtlib.Int(x), 'y': nbtlib.Int(y), 'z': nbtlib.Int(z),
                            'keepPacked': nbtlib.Byte(0), 'Items': nbtlib.List[nbtlib.Compound](), 'CookingTimes': zero,
                            'CookingTotalTimes': nbtlib.IntArray([0, 0, 0, 0])})


def block_at(root, x, y, z):
    for s in root['sections']:
        if int(s['Y']) == y >> 4 and 'block_states' in s:
            ids, palette = decode(s['block_states'])
            return palette[ids[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)]]
    return 'minecraft:air'


def preflight(folder, grouped, allow_block_entities):
    """Check every row before anything is written: prior state, and no block entity under a row unless allowed."""
    problems = []
    for (rx, rz), chunks in sorted(grouped.items()):
        buf = (folder / f'r.{rx}.{rz}.mca').read_bytes()
        for (cx, cz), cells in chunks.items():
            root = read_chunk(buf, cx, cz)[3]
            entities = {(int(e['x']), int(e['y']), int(e['z'])): str(e['id']) for e in root.get('block_entities', [])}
            decoded = {}
            for s in root['sections']:
                if 'block_states' in s:
                    decoded[int(s['Y'])] = decode(s['block_states'])
            for x, y, z, before, _ in cells:
                if y >> 4 not in decoded:
                    problems.append(f'{x},{y},{z}: section {y >> 4} missing')
                    continue
                ids, palette = decoded[y >> 4]
                state = palette[ids[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)]]
                if state != before:
                    problems.append(f'{x},{y},{z} is {state}, expected {before}')
                if (x, y, z) in entities and not allow_block_entities:
                    problems.append(f'{x},{y},{z} holds a {entities[x, y, z]} block entity')
    if problems:
        raise SystemExit(f'Preflight refused {len(problems)} rows, nothing written:\n' + '\n'.join(problems[:20]))


# Project block entities a row may give (the block's own state machine, no data needed): the NERV staff gate's lower
# half ticks its lane from its block entity, so a gate written without one would never open. The Comfort 17 oven holds
# its furnace inventory in one.
PROJECT_ENTITIES = {'projectseele:nerv_staff_gate', 'projectseele:umbilical_pylon', 'projectseele:period_fixture',
                    'projectseele:comfort17_furnace'}
# These blocks use a different registry ID for the entity holding their renderer or display data.
FURNISHING_ENTITIES = {
    'minecraft:bed': {'minecraft:' + color + '_bed' for color in
                      'white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()},
    'minecraft:furnace': {'minecraft:furnace'},
    'minecraft:chest': {'minecraft:chest'},
    'minecraft:sign': {'minecraft:oak_wall_sign'},
    'projectseele:station_departure_board': {'projectseele:nerv_direction_panel'},
}


def apply(a):
    rows = json.loads(a.rows.read_text('utf8'))
    # A row may carry a sixth item, the block entity to give the new block: TrafficCraft paint or an MTR fitting.
    given = {(r[0], r[1], r[2]): r[5] for r in rows if len(r) > 5 and r[5]}
    for pos, e in given.items():
        if e.get('id') == 'trafficcraft:colored_block_entity':
            continue
        eid = str(e.get('id', ''))
        if not ((eid.startswith('mtr:') or eid in MOVING_ELEVATOR_ENTITIES or eid in PROJECT_ENTITIES or eid in FURNISHING_ENTITIES) and isinstance(e.get('snbt'), str)):
            raise SystemExit(f'{pos}: only trafficcraft:colored_block_entity, an mtr: entity, a Moving Elevators entity or '
                             f'{sorted(PROJECT_ENTITIES | FURNISHING_ENTITIES.keys())} with snbt can be given, not {e.get("id")}')
        row = next(r for r in rows if (r[0], r[1], r[2]) == pos)
        if row[4].split('[')[0] not in FURNISHING_ENTITIES.get(eid, {MOVING_ELEVATOR_ENTITIES.get(eid, eid)}):
            raise SystemExit(f'{pos}: entity {e["id"]} given for block {row[4]}')
        nbtlib.parse_nbt(e['snbt'])                     # refuse a malformed entity before anything is touched
    rows = [r[:5] for r in rows]
    signs = json.loads(a.signs.read_text('utf8')) if a.signs else []
    # A cell listed twice passes the preflight (both rows match the old world) and then fails halfway through the
    # write, after some region files were already replaced. Refuse it before anything is touched.
    for label, cells in (('rows', [(x, y, z) for x, y, z, _, _ in rows]), ('signs', [tuple(s['pos']) for s in signs])):
        repeated = sorted(pos for pos, n in Counter(cells).items() if n > 1)
        if repeated:
            raise SystemExit(f'{len(repeated)} cells appear more than once in the {label}, nothing written: '
                             + ', '.join(map(str, repeated[:20])))
    grouped = defaultdict(lambda: defaultdict(list))
    for x, y, z, before, after in rows:
        grouped[x >> 9, z >> 9][x >> 4, z >> 4].append((x, y, z, before, after))
    sign_chunks = defaultdict(list)
    for sign in signs:
        x, y, z = sign['pos']
        sign_chunks[x >> 4, z >> 4].append(sign)
        grouped[x >> 9, z >> 9][x >> 4, z >> 4]       # the chunk is visited even without block rows
    positions = [(x, y, z) for x, y, z, _, _ in rows] + [tuple(sign['pos']) for sign in signs]
    if not a.allow_city_lift:
        # The city lift compares its hatch cover and needs its travel space empty: refuse before any change.
        from map_pipeline.city_protection import load as city_protection
        city = city_protection(a.world)
        checked = positions
        if a.item42_city_lift_obstructions:
            # The old glass stair shaft and two floating slabs in city lift spaces: only the listed cells, only cleared.
            inside = city.inside(positions)
            refusal = item42_refusal(rows, inside)
            if refusal:
                raise SystemExit(refusal)
            if any(tuple(sign['pos']) in inside for sign in signs):
                raise SystemExit('a sign inside the city lift space')
            checked = [p for p in positions if p not in inside]
        city.assert_positions(checked)
    if not a.allow_lift_shaft:
        # A buried shaft is how a lift stops reaching a floor; doors and controllers count too.
        from map_pipeline.lift_protection import load as lift_protection
        lift_protection(a.world).assert_positions(positions)
    from map_pipeline.launch_protection import load as launch_protection
    launch = launch_protection(a.world, allow_air_shaft=a.allow_air_shaft, staff_floor=a.staff_floor)
    if a.staff_floor:
        # Under a member of staff one whole floor block may become another, nothing else.
        from map_pipeline.launch_protection import read_json
        under = {tuple(cell['position']) for member in read_json(a.world / 'ROOT_MECHANICAL_OWNER.json')['staff'] for cell in member['support']}
        for x, y, z, before, after in rows:
            if (x, y, z) in under and not (before in STAFF_FLOOR and after in STAFF_FLOOR):
                raise SystemExit(f'{(x, y, z)}: the floor under a member of staff may only change to another whole floor block ({before} -> {after})')
    if a.allow_launch_repaint:
        # Launch tunnel walls lie inside the launch space volumes. A repaint may change their colour only: wall block
        # to wall block, never air, a hatch seal or a guide rail anchor (whose exact state the rail renderer checks).
        from plan_launch_tunnel_skin import anchors as rail_anchors, PAINTABLE
        inside = launch.inside(positions)
        anchor_cells = rail_anchors(a.world)
        # R66 episode-1 hazard stripes (batch 768): yellow is a wall colour here too.
        allowed = PAINTABLE | {'projectseele:nerv_strip_light', 'projectseele:nerv_machine_edge', 'minecraft:yellow_concrete'}
        for x, y, z, before, after in rows:
            if (x, y, z) not in inside:
                continue
            if (x, y, z) in anchor_cells:
                raise SystemExit(f'{(x, y, z)}: guide rail anchor in the launch space, never repainted')
            if before.split('[')[0] not in allowed or after.split('[')[0] not in allowed:
                raise SystemExit(f'{(x, y, z)}: launch space repaint must stay wall block to wall block ({before} -> {after})')
        positions = [p for p in positions if p not in inside]
    if getattr(a, 'allow_launch_street_paint', False):
        # Street markings around the three surface exits lie inside the launch space volumes: only the street's top
        # layer, lawn or paving to a marking block of the same shape, never on an opening or a plate slot, never on or
        # next to a machinery-owned cell. Every row outside the launch space is checked as usual below.
        if a.allow_launch_repaint:
            raise SystemExit('--allow-launch-street-paint and --allow-launch-repaint are separate writes')
        if signs or given:
            raise SystemExit('--allow-launch-street-paint writes blocks only, no signs or block entities')
        inside = launch.inside(positions)
        mechanical = {tuple(box[:3]) for name, box in launch.boxes if name == 'mechanical-cell'}
        refusal = street_paint_refusal(rows, inside, mechanical, street_hatches(a.world))
        if refusal:
            raise SystemExit(refusal)
        positions = [p for p in positions if p not in inside]
    if getattr(a, 'bank2_exterior', False):
        from plan_r64_silo_exterior import on_facade, BLACK
        from query_blocks import AIR
        if signs or given or any(before not in AIR or after != BLACK or not on_facade(x,y,z)
                                 for x,y,z,before,after in rows):
            raise ValueError('This operation only adds exterior black cladding on the surveyed launch bank')
        # The broad 32-block route reservations include the outside of the
        # solid casing. All rows above are strictly on its four outside faces.
        positions = []
    if getattr(a, 'bank2_reclad', False):
        # R66 (owner 12-03): the same casing cells, black concrete to the dome's dark grey panel and nothing else.
        from plan_r64_silo_exterior import on_facade, BLACK
        from plan_r66_silo_reclad import PANEL
        if getattr(a, 'bank2_exterior', False):
            raise SystemExit('--bank2-reclad and --bank2-exterior are separate writes')
        if signs or given or any(before != BLACK or after != PANEL or not on_facade(x, y, z) for x, y, z, before, after in rows):
            raise SystemExit('--bank2-reclad only turns black casing cells of the launch bank into the structural panel')
        positions = []
    if getattr(a, 'dogma_hall_doorway', False):
        # The one approved opening in the hangar hall (inside the launch reservation): only cells of the declared
        # doorway, only opened, never a mechanical cell. Every other row is checked as usual below.
        from plan_r66_dogma_doorway import in_doorway
        from query_blocks import AIR
        mechanical = {tuple(box[:3]) for name, box in launch.boxes if name == 'mechanical-cell'}
        inside = launch.inside(positions)
        for x, y, z, before, after in rows:
            if (x, y, z) not in inside:
                continue
            if not in_doorway(x, y, z) or after not in AIR or before in AIR or (x, y, z) in mechanical:
                raise SystemExit(f'{(x, y, z)}: inside the launch reservation and not an opening of the declared hall doorway ({before} -> {after})')
        positions = [p for p in positions if p not in inside]
    if getattr(a, 'hangar_consoles', False):
        # The hangar crew's consoles on the walkway rails: nothing but those eighteen air cells, none of them mechanical.
        from plan_r66_hangar_consoles import console
        mechanical = {tuple(box[:3]) for name, box in launch.boxes if name == 'mechanical-cell'}
        if signs or given or any(not console(*row) or tuple(row[:3]) in mechanical for row in rows):
            raise SystemExit('--hangar-consoles only puts the declared hangar consoles into their air cells')
        positions = []
    if getattr(a, 'launch_rim_seal', False):
        # The seams round the three street exits (inside the launch reservation): only the declared seal cells, only
        # open cells filled with the seal's block, never a machinery-owned cell.
        from plan_r66_launch_rim_seal import exits as street_exits, seal_refusal
        mechanical = {tuple(box[:3]) for name, box in launch.boxes if name == 'mechanical-cell'}
        if signs or given:
            raise SystemExit('--launch-rim-seal writes blocks only, no signs or block entities')
        refusal = seal_refusal(rows, mechanical, street_exits(a.world))
        if refusal:
            raise SystemExit(refusal)
        positions = []
    launch.assert_positions(positions)
    folder = a.world / REGION
    if given:
        # Rows that bring their own paint replace marked blocks; any other replaced block entity goes with its block.
        a.allow_block_entities = True
    preflight(folder, grouped, a.allow_block_entities)
    a.out.mkdir(parents=True, exist_ok=False)
    changed = 0
    dropped = set()
    written_entities = 0
    with stopped_world(a.world):
        for (rx, rz), chunks in sorted(grouped.items()):
            path = folder / f'r.{rx}.{rz}.mca'
            shutil.copy2(path, a.out / path.name)
            buf = bytearray(path.read_bytes())
            for (cx, cz), cells in chunks.items():
                i, loc, count, root = read_chunk(buf, cx, cz)
                sections = {int(s['Y']): s for s in root['sections']}
                by_section = defaultdict(list)
                for cell in cells:
                    by_section[cell[1] >> 4].append(cell)
                for sy, part in by_section.items():
                    if sy not in sections:
                        raise ValueError(f'Section {sy} missing in chunk {cx},{cz}')
                    if 'block_states' not in sections[sy]:
                        raise ValueError(f'Section {sy} in chunk {cx},{cz} holds no blocks')
                    states = sections[sy]['block_states']
                    ids, palette = decode(states)
                    index = {s: n for n, s in enumerate(palette)}
                    for x, y, z, before, after in part:
                        at = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
                        if palette[ids[at]] != before:
                            raise ValueError(f'{x},{y},{z} is {palette[ids[at]]}, expected {before}')
                        if after not in index:
                            index[after] = len(palette)
                            palette.append(after)
                        ids[at] = index[after]
                        changed += 1
                    encode(states, ids, palette)
                if a.allow_block_entities:
                    # a replaced block takes its block entity with it (chest, sign, machine data)
                    gone = {(x, y, z) for x, y, z, before, after in cells if before.split('[')[0] != after.split('[')[0]}
                    entities = root.get('block_entities')
                    for e in list(entities or ()):
                        pos = (int(e['x']), int(e['y']), int(e['z']))
                        if pos in gone:
                            entities.remove(e)
                            dropped.add(pos)
                mine = [(x, y, z) for x, y, z, _, _ in cells if (x, y, z) in given]
                if mine:
                    entities = root.get('block_entities')
                    if entities is None or not len(entities):
                        root['block_entities'] = entities = nbtlib.List[nbtlib.Compound]()
                    for e in list(entities):
                        if (int(e['x']), int(e['y']), int(e['z'])) in given:
                            entities.remove(e)
                    for (x, y, z) in mine:
                        e = given[x, y, z]
                        if 'snbt' in e:
                            entity = nbtlib.parse_nbt(e['snbt'])
                            entity.update({'id': nbtlib.String(e['id']), 'x': nbtlib.Int(x), 'y': nbtlib.Int(y), 'z': nbtlib.Int(z),
                                           'keepPacked': nbtlib.Byte(0)})
                        else:
                            entity = nbtlib.Compound({'id': nbtlib.String(e['id']), 'x': nbtlib.Int(x), 'y': nbtlib.Int(y), 'z': nbtlib.Int(z),
                                                      'color': nbtlib.Int(int(e['color'])), 'keepPacked': nbtlib.Byte(0)})
                        entities.append(entity)
                        written_entities += 1
                for sign in sign_chunks.get((cx, cz), ()):
                    x, y, z = sign['pos']
                    state = block_at(root, x, y, z)
                    if not state.split('[')[0].endswith('sign'):
                        raise ValueError(f'{x},{y},{z} is {state}, not a sign')
                    entities = root.get('block_entities')
                    if entities is None or not len(entities):
                        # An empty list is saved with an End element type and refuses compounds.
                        root['block_entities'] = entities = nbtlib.List[nbtlib.Compound]()
                    for e in list(entities):
                        if (int(e['x']), int(e['y']), int(e['z'])) == (x, y, z):
                            if not str(e['id']).endswith('sign'):
                                raise ValueError(f'{x},{y},{z} holds a {e["id"]} block entity')
                            entities.remove(e)
                    entities.append(sign_entity(sign, state))
                if a.campfire_entities:
                    for x, y, z, _, after in cells:
                        if not after.split('[')[0].endswith('campfire'):
                            continue
                        entities = root.get('block_entities')
                        if entities is None or not len(entities):
                            root['block_entities'] = entities = nbtlib.List[nbtlib.Compound]()
                        for e in list(entities):
                            if (int(e['x']), int(e['y']), int(e['z'])) == (x, y, z):
                                entities.remove(e)
                        entities.append(campfire_entity(x, y, z))
                clear_light(root)
                if a.refresh_heightmaps and 'Heightmaps' in root:
                    # The game rebuilds missing heightmaps on load; stale ones keep rain and spawning at the old ground.
                    del root['Heightmaps']
                write_chunk(buf, i, loc, count, root)
            swap = path.with_name(path.name + '.swap')
            swap.write_bytes(buf)
            os.replace(swap, path)
        wrong = collateral = 0
        for (rx, rz), chunks in grouped.items():
            name = f'r.{rx}.{rz}.mca'
            buf = (folder / name).read_bytes()
            old = (a.out / name).read_bytes()
            for (cx, cz), cells in chunks.items():
                new_sections = {int(s['Y']): s for s in read_chunk(buf, cx, cz)[3]['sections']}
                old_sections = {int(s['Y']): s for s in read_chunk(old, cx, cz)[3]['sections']}
                planned = defaultdict(dict)
                for x, y, z, _, after in cells:
                    planned[y >> 4][((y & 15) << 8) | ((z & 15) << 4) | (x & 15)] = after
                new_entities = {(int(e['x']), int(e['y']), int(e['z'])): e for e in read_chunk(buf, cx, cz)[3].get('block_entities', [])}
                old_entities = {(int(e['x']), int(e['y']), int(e['z'])): e for e in read_chunk(old, cx, cz)[3].get('block_entities', [])}
                wanted = {tuple(sign['pos']): sign for sign in sign_chunks.get((cx, cz), ())}
                fires = {(x, y, z) for x, y, z, _, after in cells if a.campfire_entities and after.split('[')[0].endswith('campfire')}
                for pos in set(new_entities) | set(old_entities):
                    if pos in fires:
                        e = new_entities.get(pos)
                        if e is None or str(e['id']) != 'minecraft:campfire':
                            wrong += 1
                    elif pos in wanted:
                        e = new_entities.get(pos)
                        if e is None or [json.loads(str(m))['text'] for m in e['front_text']['messages']] != (list(wanted[pos].get('front', [])) + [''] * 4)[:4]:
                            wrong += 1
                    elif pos in given:
                        e = new_entities.get(pos)
                        if e is None or str(e['id']) != given[pos]['id']:
                            wrong += 1
                        elif 'snbt' in given[pos]:
                            # every field given must read back as given
                            if any(e.get(k) != v for k, v in nbtlib.parse_nbt(given[pos]['snbt']).items()):
                                wrong += 1
                        elif int(e['color']) != int(given[pos]['color']):
                            wrong += 1
                    elif pos in dropped:
                        if pos in new_entities:
                            wrong += 1
                    elif new_entities.get(pos) != old_entities.get(pos):
                        collateral += 1
                if set(new_sections) != set(old_sections):
                    raise SystemExit(f'Chunk {cx},{cz} changed its section list')
                for sy, section in new_sections.items():
                    if sy not in planned:
                        if section.get('block_states') != old_sections[sy].get('block_states'):
                            collateral += 4096
                        continue
                    new_ids, new_palette = decode(section['block_states'])
                    old_ids, old_palette = decode(old_sections[sy]['block_states'])
                    new_names = np.array(new_palette, dtype=object)[new_ids]
                    old_names = np.array(old_palette, dtype=object)[old_ids]
                    moved = set(np.nonzero(new_names != old_names)[0].tolist())
                    collateral += len(moved - set(planned[sy]))
                    wrong += sum(new_names[at] != after for at, after in planned[sy].items())
    if wrong or collateral:
        raise SystemExit(f'Readback: {wrong} of {changed} cells wrong, {collateral} cells changed outside the plan')
    (a.out / 'installation.json').write_text(json.dumps(dict(status='installed', cells=changed, signs=len(signs), dropped_block_entities=len(dropped), written_block_entities=written_entities, regions=len(grouped), readback_wrong=0, collateral=0), indent=1), 'utf8')
    print(json.dumps(dict(cells=changed, signs=len(signs), regions=len(grouped), readback_wrong=0, collateral=0, dropped_block_entities=len(dropped),
                          written_block_entities=written_entities)))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--world', type=Path, required=True)
    parser.add_argument('--rows', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--allow-city-lift', action='store_true', help='only to restore the hatch cover of the city lift itself')
    parser.add_argument('--signs', type=Path, help='JSON list of {pos, front, back, color, glow}: writes only those sign block entities')
    parser.add_argument('--allow-lift-shaft', action='store_true', help='only to clear the travel space of a lift itself')
    parser.add_argument('--allow-air-shaft', action='store_true',
                        help='only to clear the travel space of the remote air shaft itself or to rebuild its surface door')
    parser.add_argument('--allow-block-entities', action='store_true',
                        help='let rows replace blocks that carry a block entity (chests, signs, machines) and drop that entity; off by default')
    parser.add_argument('--campfire-entities', action='store_true', help='give every campfire a row places its (empty) block entity, so it smokes')
    parser.add_argument('--allow-launch-repaint', action='store_true',
                        help='launch tunnel walls: rows inside the launch space may only turn one wall block into another (no air, seals or rail anchors)')
    parser.add_argument('--allow-launch-street-paint', action='store_true',
                        help='street markings at the three surface exits: rows inside the launch space may only turn the lawn or paving '
                             'of the street layer y 80 into a marking block of the same shape, off the openings and plate slots, '
                             'never on or next to a machinery-owned cell')
    parser.add_argument('--staff-floor', action='store_true',
                        help="a new floor under the staff's posts: those cells may only turn from one whole floor block into another (STAFF_FLOOR)")
    parser.add_argument('--bank2-exterior', action='store_true', help='install the measured exterior cladding of the second launch bank')
    parser.add_argument('--bank2-reclad', action='store_true',
                        help='re-clad that casing: black concrete casing cells to projectseele:nerv_structural_panel only (plan_r66_silo_reclad)')
    parser.add_argument('--dogma-hall-doorway', action='store_true',
                        help='open the declared EVA doorway to the Central Dogma shaft in the hangar hall (plan_r66_dogma_doorway); nothing else in the launch reservation')
    parser.add_argument('--item42-city-lift-obstructions', action='store_true',
                        help='clear the old glass stair shaft and two floating slabs where they stand in city lift spaces (528 listed cells, listed blocks, to air only); every other cell of a city lift space is still refused')
    parser.add_argument('--hangar-consoles', action='store_true', help="install the hangar crew's eighteen rail consoles (plan_r66_hangar_consoles)")
    parser.add_argument('--launch-rim-seal', action='store_true',
                        help='close the light gaps round the three street launch exits (plan_r66_launch_rim_seal)')
    parser.add_argument('--refresh-heightmaps', action='store_true', help='drop the stored heightmaps of touched chunks, for terrain cut or raised')
    apply(parser.parse_args())
