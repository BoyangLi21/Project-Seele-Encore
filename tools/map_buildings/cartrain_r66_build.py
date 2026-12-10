"""R66 car train, route A: block-change rows (for tools/write_deep_cells.py) for the episode-1 car train, plus the
car_train_r66.json the platform code reads from the world root. Read-only: it reads a stopped world and writes rows,
summaries and previews to OUT_DIR; it never writes the world.

Parts (disjoint cells, so the row files can be written in any order):
  1_tunnel          open cut from the surface hall, portal headwall, rock tunnel lined in nerv_shaft_panel with lit
                    strips, gray concrete bed and iron rails, down to where the tube leaves the rock
  2_breakout        concrete frame around the opening in the cavern ceiling skin (layers ceiling .. ceiling + 2)
  3_open_track      iron girder bed with rails and iron-bar railings across the cavern, chain hangers from the
                    ceiling, then light grey concrete piers from the floor
  4_surface_station hall over the surface flat, forecourt flush with the winding road at its front
  4_surface_road    9-wide road from the ring road's west junction to the hall's side entrance
  5_floor_station   raised hall over the floor flat (it bridges the trunk road at its uphill end), apron, piers
  5_floor_ramp      hairpin ramp road from the apron down to the trunk road
  6_buttons         a stone button on a post beside where the deck stops, at each station

Why the numbers differ from the survey (survey: rail 86, incline s 60..710, floor rail -459.4):
  * The 20-tall envelope near the top of the incline reaches the Tokyo-3 street curb at (-314, 80, 399)
    (s 88.8, b -7.0): with roof lining the incline may start no later than s 59.85 for a rail top of 83.
  * The trunk road (top -459) crosses the track at s 684..706; with the incline pinned by that curb the rail is
    already below -455 there, so the floor flat has to start before the crossing at rail -451 (bed underside
    -453 = 6 clear) and bridges the road. Floor station: s 696.2..770 (exit unchanged), floor 10 above ground.
  * Surface rail 83 instead of 86 puts the station floor (rail + 2 = 85) flush with the winding road's asphalt
    that the survey's entrance stands on, so cars drive straight in.

usage: cartrain_r66_build.py WORLD OUT_DIR
"""
import argparse, json, math, sys, time
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent))
import cartrain_r66_geom as G  # noqa: E402
from cartrain_r66_geom import (columns, sb, xz, rail, env_cells, K_AIR, K_NAT, K_FLUID, K_SOFT, K_BUILT, K_LIGHT,  # noqa: E402
                               BAND, ENV_HALF)
from tokyo3_plates_r66 import protected_cells  # noqa: E402
from geofront_roads_r66 import ROUTES  # noqa: E402

G.set_sp(59.8)
AIR = 'minecraft:air'
STONE, DIRT = 'minecraft:stone', 'minecraft:dirt'
GRAY, LGRAY = 'minecraft:gray_concrete', 'minecraft:light_gray_concrete'
RED, WHITE, YELLOW = 'minecraft:red_concrete', 'minecraft:white_concrete', 'minecraft:yellow_concrete'
IRON, BARS = 'minecraft:iron_block', 'minecraft:iron_bars'
CHAIN = 'minecraft:chain[axis=y,waterlogged=false]'
DEEP = 'minecraft:polished_deepslate'
LANTERN, GLASS = 'minecraft:sea_lantern', 'minecraft:light_gray_stained_glass'
ASPHALT = 'trafficcraft:asphalt'
PANEL, STRIP = 'projectseele:nerv_shaft_panel', 'projectseele:nerv_strip_light[lit=true]'
HAZARD, POST = 'projectseele:nerv_hazard_paving', 'projectseele:nerv_wall_panel'
SKIN_OK = {'projectseele:nerv_structural_panel', 'minecraft:black_concrete', 'minecraft:gray_concrete'}
GRAVITY = ('minecraft:sand', 'minecraft:red_sand', 'minecraft:gravel', 'minecraft:suspicious_sand',
           'minecraft:suspicious_gravel')
ROADISH = ('asphalt', 'concrete', 'smooth_quartz', 'polished_andesite', 'terracotta', 'smooth_stone')

HALL0 = 10.0                       # surface hall front (the winding road's south-east edge is at s 5..9)
FLOOR_S, ROOF_S = G.Y_TOP + 1, G.Y_TOP + 14       # 84 (top 85) / 97
FLOOR_B, ROOF_B = G.Y_BOT + 1, G.Y_BOT + 14       # -450 (top -449) / -437
APRON = 10.0
HALLB0 = G.S_B + 6.5               # floor hall roof starts where the tall envelope has dropped below it
WALL_IN, WALL_OUT = 9.3, 9.3 + BAND
TUBE_OUT = ENV_HALF + BAND         # tunnel wall / railing band 7 .. 8.42
LIGHT_EVERY = 5.0                  # wall light strips every 5 horizontal (6.5 along the slope)
HANGER_EVERY, PIER_EVERY = 16.0, 24.0
PROT = set()                       # protected cells, filled in main()
ROAD_HALF = 4.5


def cname(n): return n.split('[', 1)[0]


class Plan:
    def __init__(self, reader):
        self.r = reader; self.cells = {}; self.notes = defaultdict(list)

    def put(self, x, y, z, part, after, prio=5, mode='must'):
        k = (x, y, z); cur = self.cells.get(k)
        if cur is None or prio >= cur[2]: self.cells[k] = (part, after, prio, mode)

    def clear(self, x, y, z, part, prio=4, mode='clear'):
        self.put(x, y, z, part, AIR, prio, mode)


def ground_top(R, x, z, y_hi, y_lo, skip_fluid=False, prot=None):
    """Highest solid (not air, light or foliage; not water with skip_fluid; not a protected cell with prot) y in
    y_lo..y_hi, its category, or (None, None)."""
    ids, cats = R.column(x, z)
    if ids is None: return None, None
    skip = (K_AIR, K_LIGHT, K_SOFT, K_FLUID) if skip_fluid else (K_AIR, K_LIGHT, K_SOFT)
    for y in range(y_hi, y_lo - 1, -1):
        c = cats[y - G.Y0W]
        if c in skip or (prot and (x, y, z) in prot): continue
        return y, c
    return None, None


def ceil_y(R, x, z, y_from=60, y_to=-100):
    """Underside of the cavern ceiling under the city: one above the first air cell going down from y_from. (Going up
    from the cavern would stop inside the inverted buildings that hang from the ceiling near the surface station.)"""
    ids, cats = R.column(x, z)
    if ids is None: return None
    for y in range(y_from, y_to, -1):
        if cats[y - G.Y0W] in (K_AIR, K_LIGHT): return y + 1
    return None


def solid(R, x, y, z):
    """The original cell is rock, ground or something built (not air, light, foliage or water)."""
    return R.cat(x, y, z) not in (K_AIR, K_LIGHT, K_SOFT, K_FLUID)


def is_rail(b): return abs(abs(b) - 2.0) <= 0.705


def chevron(a, y): return RED if (int(math.floor(a)) + y) // 2 % 2 == 0 else WHITE


# ------------------------------------------------------------------ parts

def plan_surface_station(P, R):
    part = '4_surface_station'
    for x, z, s, b in columns(HALL0, G.S_P, WALL_OUT):
        ab = abs(b); gt, _ = ground_top(R, x, z, 120, 60, skip_fluid=True)
        gt = gt if gt is not None else FLOOR_S - 1
        in_pit = ab < ENV_HALF and s > G.PIT0 - 0.3
        wall = ab >= WALL_IN
        endwall = s >= G.S_P - BAND and ab >= ENV_HALF
        side_open = b < 0 and wall and 11.0 <= s <= 21.5
        for y in range(min(gt + 1, FLOOR_S - 3), FLOOR_S - 3 + 1 if in_pit else FLOOR_S):
            P.put(x, y, z, part, STONE, 2, 'fill')                       # foundation, dams the stream under the hall
        if in_pit:
            bed = G.Y_TOP - 2
            for y in range(gt + 1 if gt < bed else bed, bed): P.put(x, y, z, part, STONE, 2, 'fill')
            P.put(x, bed, z, part, GRAY)
            if is_rail(b): P.put(x, bed + 1, z, part, IRON)
            else: P.clear(x, bed + 1, z, part)
            lo, hi = env_cells(s)
            for y in range(lo, ROOF_S): P.clear(x, y, z, part, 10 if y <= hi else 4)
        else:
            forecourt = s <= G.PIT0 - 0.3 and not wall
            pit_end = forecourt and s >= G.PIT0 - 0.3 - BAND and ab < ENV_HALF + BAND
            pit_side = not forecourt and not wall and ab < ENV_HALF + BAND
            if forecourt: top = HAZARD if pit_end else ASPHALT
            elif wall: top = ASPHALT if side_open else LGRAY
            else: top = HAZARD if pit_side else LGRAY
            P.put(x, FLOOR_S, z, part, top)
            if pit_side or pit_end:
                for y in range(G.Y_TOP - 2, FLOOR_S): P.put(x, y, z, part, GRAY)    # pit side / end face
            else:
                for y in range(FLOOR_S - 3, FLOOR_S): P.put(x, y, z, part, STONE, 2, 'fill')
            for y in range(FLOOR_S + 1, ROOF_S):
                if side_open:
                    if y <= FLOOR_S + 8: P.clear(x, y, z, part)
                    else: P.put(x, y, z, part, LGRAY)
                elif wall or endwall:
                    glass = wall and not endwall and FLOOR_S + 4 <= y <= FLOOR_S + 7 and (s - HALL0) % 8.0 > 1.5
                    P.put(x, y, z, part, GLASS if glass else LGRAY)
                else:
                    P.clear(x, y, z, part)
        lamp = (s - HALL0) % 6.0 < 0.71 and (ab < 0.71 or abs(ab - 5.0) < 0.71)
        P.put(x, ROOF_S, z, part, LANTERN if lamp and not wall else GRAY)
        for y in range(ROOF_S + 1, ROOF_S + 22): P.clear(x, y, z, part, 1, 'soft')     # trees above the roof
    for x, z, s, b in columns(HALL0, G.S_P, WALL_OUT + 2.0, WALL_OUT):          # trees hugging the walls
        for y in range(FLOOR_S - 2, ROOF_S + 12): P.clear(x, y, z, part, 1, 'soft')
    # forecourt carried forward to the winding road's edge (road cells are left as they are)
    def roadish(x, z):
        return any(k in R.get(x, y, z) for y in (FLOOR_S, FLOOR_S + 1) for k in ('asphalt', 'concrete'))
    for x, z, s, b in columns(-4.0, HALL0, WALL_IN):
        st = R.get(x, FLOOR_S, z)
        if R.cat(x, FLOOR_S, z) not in (K_NAT, K_SOFT, K_AIR) or roadish(x, z): continue
        # only between the winding road's south-east edge and the hall, never beyond the road
        behind = False
        for k in range(1, 13):
            px, pz = xz(s - k, b)
            if roadish(int(math.floor(px)), int(math.floor(pz))): behind = True; break
        if not behind: continue
        if any(R.cat(x, y, z) == K_BUILT for y in range(FLOOR_S + 1, FLOOR_S + 4)): continue
        P.put(x, FLOOR_S, z, part, ASPHALT, 3, 'opt')
        for y in range(FLOOR_S - 3, FLOOR_S): P.put(x, y, z, part, STONE, 2, 'fill')
        for y in range(FLOOR_S + 1, FLOOR_S + 7): P.clear(x, y, z, part, 3, 'opt')


def road_cells(P, R, part, pts, d_of_arc, clip=None, wet_ok=True):
    """A 9-wide road along dense samples pts (x, z, arc): asphalt, white edges, yellow centre dashes; parapets and a
    stone embankment with light grey faces where it stands more than one above the ground; 5 clear above."""
    x0, z0 = int(pts[:, 0].min()) - 7, int(pts[:, 1].min()) - 7
    x1, z1 = int(pts[:, 0].max()) + 7, int(pts[:, 1].max()) + 7
    xs, zs = np.meshgrid(np.arange(x0, x1 + 1), np.arange(z0, z1 + 1), indexing='ij')
    cx, cz = xs.ravel() + 0.5, zs.ravel() + 0.5
    out = []
    for i in range(0, len(cx), 4096):
        d2 = (cx[i:i + 4096, None] - pts[None, :, 0]) ** 2 + (cz[i:i + 4096, None] - pts[None, :, 1]) ** 2
        j = d2.argmin(1); out += list(zip(np.sqrt(d2[np.arange(len(j)), j]), pts[j, 2], j))
    n_end = len(pts) - 1
    for (x, z), (d, arc, j) in zip(zip(xs.ravel(), zs.ravel()), out):
        if d > ROAD_HALF + 1.0: continue
        # cells beyond either end of the centre line are not road
        if j == 0 or j == n_end:
            ex, ez = pts[j, 0], pts[j, 1]; k = 1 if j == 0 else n_end - 1
            tx, tz = pts[j, 0] - pts[k, 0], pts[j, 1] - pts[k, 1]
            if (x + 0.5 - ex) * tx + (z + 0.5 - ez) * tz > 0.05: continue
        x, z = int(x), int(z)
        if clip and clip(x, z): continue
        D = d_of_arc(arc)
        gt, gc = ground_top(R, x, z, D + 12, D - 40)
        gt = gt if gt is not None else D - 1
        raised = D > gt + 1
        if d > ROAD_HALF:
            if not raised: continue
            P.put(x, D, z, part, LGRAY); P.put(x, D + 1, z, part, LGRAY)
            for y in range(gt + 1, D): P.put(x, y, z, part, LGRAY, 3, 'fill' if wet_ok else 'fill_dry')
            for y in range(D + 2, D + 6): P.clear(x, y, z, part, 3)
            continue
        mark = YELLOW if d < 0.5 and arc % 6.0 < 4.0 else WHITE if d > ROAD_HALF - 1.0 else ASPHALT
        P.put(x, D, z, part, mark)
        for y in range(gt + 1, D): P.put(x, y, z, part, STONE if raised else DIRT, 3, 'fill' if wet_ok else 'fill_dry')
        for y in range(D + 1, D + 6): P.clear(x, y, z, part, 3)


def plan_surface_road(P, R):
    part = '4_surface_road'
    A = (-319.0, 330.5)
    D_ = xz(16.25, -WALL_IN)
    t = (330.5 - D_[1]) / UXc
    B = (D_[0] + UZc * (-t), 330.5)
    pts = G.arc_line(G.smooth([A, B, D_], 20.0))
    L = pts[-1, 2]
    d_of = lambda arc: int(round(81 + (FLOOR_S - 81) * min(1.0, arc / L)))
    road_cells(P, R, part, pts, d_of, clip=lambda x, z: x > -319, wet_ok=False)
    P.notes['surface_road'] = dict(points=[[round(p[0], 1), round(p[1], 1)] for p in (A, B, D_)], length=round(float(L), 1),
                                   deck_from=81, deck_to=FLOOR_S, grade=f'1 in {L / (FLOOR_S - 81):.1f}')
    return pts


UXc, UZc = G.UX, G.UZ


def plan_tunnel(P, R, portal):
    part = '1_tunnel'
    for x, z, s, b in columns(G.S_P, 175.0, TUBE_OUT):
        ab = abs(b); lo, hi = env_cells(s); ry = lo
        inrock = (lambda y, x=x, z=z: R.cat(x, y, z) not in (K_AIR, K_LIGHT))   # line the tube only where it is in the rock
        gt, _ = ground_top(R, x, z, 87, -20, prot=PROT)
        gt = gt if gt is not None else hi
        covered = s >= portal
        inner = ab < ENV_HALF
        if inner:
            if inrock(ry - 2): P.put(x, ry - 2, z, part, GRAY)
            if inrock(ry - 1):
                if is_rail(b): P.put(x, ry - 1, z, part, IRON)
                else: P.clear(x, ry - 1, z, part)
            for y in range(ry, hi + 1):
                if inrock(y): P.clear(x, y, z, part, 10)
            if covered:
                if inrock(hi + 1) and hi + 1 < gt: P.put(x, hi + 1, z, part, PANEL)
                if s < portal + BAND:                                        # headwall face above the mouth
                    for y in range(hi + 2, gt + 1): P.put(x, y, z, part, chevron(b, y), 5, 'opt')
            else:
                for y in range(hi + 1, gt + 1): P.clear(x, y, z, part, 6)
                for y in range(max(gt + 1, hi + 1), 100): P.clear(x, y, z, part, 1, 'soft')
        else:
            top = hi + 1 if covered else gt
            light = (s - G.S_P) % LIGHT_EVERY < 1.0
            for y in range(ry - 2, top + 1):
                if not inrock(y): continue
                if covered and light and ry + 4 <= y <= ry + 6: st = STRIP
                elif not covered and s >= portal - 4.0 and y >= ry: st = chevron(s, y)
                elif covered and s < portal + 3.0 and ry <= y <= hi: st = chevron(s, y)
                else: st = PANEL if covered else GRAY
                P.put(x, y, z, part, st, 5, 'must' if y <= hi else 'opt')
            if covered and s < portal + BAND:
                for y in range(hi + 2, gt + 1): P.put(x, y, z, part, chevron(b, y), 5, 'opt')
            if not covered and gt + 1 < 100 and gt >= ry:
                P.put(x, gt + 1, z, part, BARS, 3, 'opt')                    # fence along the top of the cut


def find_portal(R):
    """First s from which every tube column's roof lies under the ground (and so the covered tunnel starts)."""
    last_open = G.S_P
    for x, z, s, b in columns(G.S_P, 140.0, TUBE_OUT):
        lo, hi = env_cells(s)
        gt, _ = ground_top(R, x, z, 87, -20, prot=PROT)
        if gt is None or hi + 1 >= gt: last_open = max(last_open, s)
    return math.ceil(last_open + 0.5)


def plan_breakout(P, R):
    part = '2_breakout'
    cols = []
    for x, z, s, b in columns(100.0, 190.0, 10.3):
        lo, hi = env_cells(s); cy = ceil_y(R, x, z)
        if cy is None: continue
        cols.append((x, z, s, b, lo, hi, cy))
    hit = [s for x, z, s, b, lo, hi, cy in cols if abs(b) < TUBE_OUT and lo - 2 <= cy + 2 and hi + 1 >= cy]
    s0, s1 = min(hit) - 1.5, max(hit) + 1.5
    env = {(x, y, z) for x, z, s, b, lo, hi, cy in cols if abs(b) < ENV_HALF for y in range(lo, hi + 1)}
    for x, z, s, b, lo, hi, cy in cols:
        if not (s0 <= s <= s1): continue
        for y in range(cy, cy + 3):
            if (x, y, z) in env: continue
            if abs(b) < ENV_HALF and y == lo - 1 and is_rail(b): continue
            st = LGRAY
            if y == cy and any((x + dx, y, z + dz) in env for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                st = chevron(s + b, 0)
            P.put(x, y, z, part, st, 8)
    P.notes['breakout'] = dict(opening_s=[round(s0 + 1.5, 1), round(s1 - 1.5, 1)], frame_s=[round(s0, 1), round(s1, 1)],
                               ceiling_y=sorted(Counter(c[6] for c in cols).items()))
    return s0, s1


def plan_open_track(P, R, breakout_end, roads):
    part = '3_open_track'
    bed_cols = {}
    for x, z, s, b in columns(100.0, G.S_B, TUBE_OUT):
        lo, hi = env_cells(s); ry = lo
        if solid(R, x, ry - 2, z): continue                                # bed still in the rock: tunnel part
        ab = abs(b)
        P.put(x, ry - 2, z, part, IRON)
        bed_cols[(x, z)] = (s, b, ry)
        if ab < 5.0:
            g, gc = ground_top(R, x, z, ry - 4, -520)
            over_road = g is not None and (x, z) in roads
            if not (over_road and ry - 3 - (g + 1) < 6): P.put(x, ry - 3, z, part, DEEP, 5, 'opt')
        if ab < ENV_HALF:
            if is_rail(b): P.put(x, ry - 1, z, part, IRON)
            else: P.clear(x, ry - 1, z, part)
            for y in range(ry, hi + 1):
                if s >= 175.0 or not solid(R, x, y, z): P.clear(x, y, z, part, 10)   # rock cells: tunnel part
        else:
            P.put(x, ry - 1, z, part, BARS); P.put(x, ry, z, part, BARS)
    # tree canopy under and beside the low end of the track
    for x, z, s, b in columns(600.0, G.S_B, TUBE_OUT + 1.5):
        lo, hi = env_cells(s)
        for y in range(max(lo - 32, -470), lo + 3): P.clear(x, y, z, part, 1, 'soft')
    # supports
    supports = []
    s = math.ceil(breakout_end) + 4.0; mode = 'hanger'
    while s < G.S_B - 8:
        if mode == 'hanger':
            ok, info = hanger(P, R, part, s)
            supports.append(dict(kind='hanger', s=round(s, 1), **info))
            if info.get('hanger_len', 0) > info.get('pier_len', 1e9): mode = 'pier'; s += PIER_EVERY - HANGER_EVERY
            s += HANGER_EVERY
        else:
            done = None
            for ds in (0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6):
                ok, info = pier(P, R, part, s + ds, roads, dry=True)
                if ok: done = s + ds; break
            if done is None:
                supports.append(dict(kind='pier', s=round(s, 1), skipped=info.get('why')))
            else:
                ok, info = pier(P, R, part, done, roads, dry=False)
                supports.append(dict(kind='pier', s=round(done, 1), **info))
            s += PIER_EVERY
    P.notes['supports'] = supports
    return bed_cols


def side_cell(s, b0):
    x, z = xz(s, b0); return int(math.floor(x)), int(math.floor(z))


def hanger(P, R, part, s):
    info = {}
    for side in (-1, 1):
        x, z = side_cell(s, side * 7.7)
        ss, bb = sb(x, z); lo, hi = env_cells(ss); ry = lo
        cy = None
        for y in range(ry + 1, 120):
            c = R.cat(x, y, z)
            if c not in (K_AIR, K_LIGHT, K_SOFT): cy = y; break
        g, _ = ground_top(R, x, z, ry - 4, -520)
        info['hanger_len'] = (cy - ry) if cy else 999
        info['pier_len'] = (ry - g) if g is not None else 999
        top_state = R.get(x, cy, z) if cy else 'none'
        if cy is None or R.cat(x, cy, z) == K_BUILT and cname(top_state) not in SKIN_OK | {'minecraft:stone'}:
            info[f'side{side:+d}'] = f'no ceiling to hang from ({cname(top_state)})'; continue
        for y in range(ry - 1, cy): P.put(x, y, z, part, CHAIN, 6)
        info[f'side{side:+d}'] = [x, z, ry - 1, cy - 1, cname(top_state)]
    return True, info


def pier(P, R, part, s, roads, dry):
    """Two light grey concrete columns (b = +-4.5, about 2 x 2) from the ground to under the lower girder."""
    cells = []
    for b0 in (-4.5, 4.5):
        for x, z, ss, bb in columns(s - 1.0, s + 1.0, abs(b0) + 1.0, abs(b0) - 1.0):
            if (bb > 0) != (b0 > 0): continue
            lo, hi = env_cells(ss); top = lo - 3
            ids, cats = R.column(x, z)
            y = top; wet = False
            while y > -520:
                c = cats[y - G.Y0W]
                if c in (K_AIR, K_SOFT, K_LIGHT): y -= 1; continue
                if c == K_FLUID: wet = True; y -= 1; continue
                break
            c = cats[y - G.Y0W]; st = R.names[ids[y - G.Y0W]]
            if c == K_BUILT: return False, dict(why=f'lands on {cname(st)} at {x},{y},{z}')
            if any((x + dx, z + dz) in roads for dx in (-1, 0, 1) for dz in (-1, 0, 1)): return False, dict(why=f'road beside {x},{z}')
            if any(cats[yy - G.Y0W] == K_BUILT for yy in range(y + 1, top + 1)): return False, dict(why=f'built in column {x},{z}')
            cells.append((x, z, y, top))
    if not dry:
        for x, z, g, top in cells:
            for y in range(g + 1, top + 1): P.put(x, y, z, part, LGRAY, 6)
    return True, dict(columns=len(cells), height=max(t - g for x, z, g, t in cells) if cells else 0,
                      ground=sorted({g for x, z, g, t in cells}))


def plan_floor_station(P, R, roads):
    part = '5_floor_station'
    s_end = G.S_END + APRON
    for x, z, s, b in columns(G.S_B, s_end, WALL_OUT):
        ab = abs(b); in_pit = ab < ENV_HALF and s < G.S_END + 0.3
        apron = s >= G.S_END + 0.3
        hall = s >= HALLB0; wall = ab >= WALL_IN
        if in_pit:
            bed = G.Y_BOT - 2
            P.put(x, bed, z, part, GRAY)
            if is_rail(b): P.put(x, bed + 1, z, part, IRON)
            else: P.clear(x, bed + 1, z, part)
            lo, hi = env_cells(s)
            for y in range(lo, hi + 1): P.clear(x, y, z, part, 10)
            for y in range(hi + 1, ROOF_B if hall else hi + 12): P.clear(x, y, z, part, 4, 'clear' if hall else 'soft')
        else:
            pit_end = apron and not wall and s < G.S_END + 0.3 + BAND and ab < ENV_HALF + BAND
            pit_side = not apron and not wall and ab < ENV_HALF + BAND
            if apron and not wall: top = HAZARD if pit_end else ASPHALT
            elif wall: top = LGRAY
            else: top = HAZARD if pit_side else LGRAY
            P.put(x, FLOOR_B, z, part, top)
            P.put(x, FLOOR_B - 1, z, part, GRAY)
            if pit_side or pit_end: P.put(x, FLOOR_B - 2, z, part, GRAY)          # pit side / end face
            for y in range(FLOOR_B + 1, ROOF_B if hall else FLOOR_B + 12):
                if hall and wall:
                    glass = FLOOR_B + 4 <= y <= FLOOR_B + 7 and (s - HALLB0) % 8.0 > 1.5
                    P.put(x, y, z, part, GLASS if glass else LGRAY)
                elif hall and s < HALLB0 + BAND and ab >= ENV_HALF:
                    P.put(x, y, z, part, LGRAY)
                elif not hall and wall and y == FLOOR_B + 1:
                    P.put(x, y, z, part, BARS)
                else:
                    P.clear(x, y, z, part, 4, 'clear' if hall else 'soft')
        if hall:
            lamp = (s - HALLB0) % 6.0 < 0.71 and (ab < 0.71 or abs(ab - 5.0) < 0.71)
            P.put(x, ROOF_B, z, part, LANTERN if lamp and not wall else GRAY)
        # trees: everything soft from the ground up to above the roof goes
        for y in range(-470, FLOOR_B - (3 if in_pit else 1)): P.clear(x, y, z, part, 1, 'soft')
        for y in range(ROOF_B + 1, ROOF_B + 14): P.clear(x, y, z, part, 1, 'soft')
    for x, z, s, b in columns(G.S_B, s_end + 1.0, WALL_OUT + 2.5, WALL_OUT):    # trees hugging the walls
        for y in range(-468, ROOF_B + 12): P.clear(x, y, z, part, 1, 'soft')
    # piers under the raised station: every 8 along, under both side floors and the pit; never on or beside a road
    piers = []
    k = 0
    while True:
        s = G.S_B + 2.0 + 8.0 * k; k += 1
        if s > s_end - 1.5: break
        for b0, top in ((-8.4, FLOOR_B - 2), (0.0, G.Y_BOT - 3), (8.4, FLOOR_B - 2)):
            cells = []; why = None
            for x, z, ss, bb in columns(s - 0.9, s + 0.9, abs(b0) + 0.9 if b0 else 0.9, abs(b0) - 0.9 if b0 else None):
                if b0 and (bb > 0) != (b0 > 0): continue
                g, gc = ground_top(R, x, z, top, -520)
                if g is None or gc != K_NAT: why = f'ground {cname(R.get(x, g, z)) if g is not None else "none"}'; break
                if any((x + dx, z + dz) in roads for dx in (-1, 0, 1) for dz in (-1, 0, 1)): why = 'road'; break
                cells.append((x, z, g))
            if why or not cells:
                piers.append(dict(s=round(s, 1), b=b0, skipped=why)); continue
            for x, z, g in cells:
                for y in range(g + 1, top + 1): P.put(x, y, z, part, LGRAY, 6)
            piers.append(dict(s=round(s, 1), b=b0, cells=len(cells)))
    P.notes['floor_piers'] = piers


def plan_floor_ramp(P, R, trunk_pts):
    part = '5_floor_ramp'
    s0 = G.S_END + APRON
    pts_sb = [(s0, 0.0), (s0 + 4, 0.0)]
    for i in range(1, 37):
        a = -math.pi / 2 + math.pi * i / 36
        pts_sb.append((s0 + 4 + 13 * math.cos(a), 13 + 13 * math.sin(a)))
    pts_sb.append((700.0, 26.0))
    pts = G.arc_line([xz(s, b) for s, b in pts_sb])
    drop = FLOOR_B - (-460)
    L = 8.5 * drop
    d_of = lambda arc: int(round(FLOOR_B - drop * min(1.0, arc / L)))
    tp = np.array(trunk_pts)

    def trunk_d(x, z):
        return float(np.sqrt(((tp[:, 0] - x - 0.5) ** 2 + (tp[:, 1] - z - 0.5) ** 2).min()))

    def clip(x, z):
        s, b = sb(x, z)
        if s < 760 and trunk_d(x, z) < ROAD_HALF + 0.6: return True        # the trunk road itself
        # nothing west of the trunk road
        return s < 730 and b > 0 and (s - 695.1 - 0.74 * b) < -5.6
    road_cells(P, R, part, pts, d_of, clip=clip)
    P.notes['floor_ramp'] = dict(length=round(float(pts[-1, 2]), 1), descent=drop, grade=f'1 in {L / drop:.1f}',
                                 joins_trunk_near=[round(v, 1) for v in xz(714.3 + 5.6, 26.0)])


def plan_buttons(P, R):
    part = '6_buttons'
    out = {}
    for name, s_stop, side, y_floor_top in (('surface', G.PIT0 + 6.5, 1, FLOOR_S + 1), ('geofront', G.S_END - 6.5, -1, FLOOR_B + 1)):
        best = None
        for x, z, s, b in columns(s_stop - 1.0, s_stop + 1.0, ENV_HALF + 0.76, ENV_HALF):
            if (b > 0) != (side > 0): continue
            sc = abs(s - s_stop)
            if best is None or sc < best[0]: best = (sc, x, z, s, b)
        _, x, z, s, b = best
        dx = -1 if side > 0 else 1                                      # post on the far side from the pit
        facing = 'east' if side > 0 else 'west'
        y = y_floor_top + 1
        P.put(x + dx, y_floor_top, z, part, POST, 9); P.put(x + dx, y, z, part, POST, 9)
        P.put(x, y, z, part, f'minecraft:stone_button[face=wall,facing={facing},powered=false]', 9)
        out[name] = dict(button=[x, y, z], post=[x + dx, y_floor_top, z], s_cell=round(s, 2), b_cell=round(b, 2))
    P.notes['buttons'] = out
    return out


# ------------------------------------------------------------------ resolve

def road_mask(R, area):
    """Floor road columns: GeoFront road polylines (9 wide) plus asphalt / road paint tops near the floor."""
    from geofront_roads_r66 import line
    m = set()
    for poly in ROUTES.values():
        for x, z, px, pz in line(poly):
            for o in range(-5, 6):
                m.add((int(math.floor(x + px * o)), int(math.floor(z + pz * o))))
    return m


def resolve(P, R, prot, guards):
    rows, skipped, conflicts = defaultdict(list), [], []
    pos = list(P.cells.keys())
    guarded = {}
    for label, g in guards.items():
        for p in g.inside(pos): guarded.setdefault(p, label)
    for (x, y, z), (part, after, prio, mode) in sorted(P.cells.items()):
        before = R.get(x, y, z)
        if before == 'unknown':
            skipped.append([x, y, z, part, after, 'chunk not generated']); continue
        if before == after: continue
        c = R.cat(x, y, z)
        open_ = c in (K_AIR, K_SOFT, K_FLUID)
        if after == AIR and c == K_AIR: continue
        if mode == 'fill' and not open_: continue
        if mode == 'fill_dry' and c not in (K_AIR, K_SOFT): continue
        if mode == 'soft' and c != K_SOFT: continue
        why = None
        if (x, y, z) in prot: why = 'protected (battlefield / street-pass)'
        elif (x, y, z) in guarded: why = guarded[(x, y, z)]
        elif R.has_be(x, y, z): why = 'block entity'
        elif not R.has_section(x, y, z): why = 'section missing'
        elif c in (K_BUILT, K_LIGHT):
            if part == '2_breakout' and cname(before) in SKIN_OK: why = None
            else: why = f'built: {cname(before)}'
        if why:
            if mode == 'opt' and why.startswith('built'):
                skipped.append([x, y, z, part, after, 'kept (optional cell): ' + why, before]); continue
            skipped.append([x, y, z, part, after, why, before])
            if prio == 10: conflicts.append([x, y, z, before, why])
            continue
        rows[part].append([x, y, z, before, after])
    return rows, skipped, conflicts


def final_state(rows_by_cell, R, x, y, z):
    r = rows_by_cell.get((x, y, z))
    return r[4] if r else R.get(x, y, z)


def water_and_gravity(rows, R, prot):
    """Seal water that would flow into new air (replace it with stone) and gravity blocks over new air."""
    by = {(r[0], r[1], r[2]): r for part in rows for r in rows[part]}
    part_of = {(r[0], r[1], r[2]): part for part in rows for r in rows[part]}
    added = Counter(); refused = []
    for _ in range(6):
        new = []
        for (x, y, z), r in list(by.items()):
            if cname(r[4]) != AIR: continue
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, 1, 0)):
                k = (x + dx, y + dy, z + dz)
                st = final_state(by, R, *k)
                wet = cname(st) in ('minecraft:water', 'minecraft:lava', 'minecraft:bubble_column') or 'waterlogged=true' in st
                fall = dy == 1 and cname(st) in GRAVITY
                if (wet or fall) and k not in by:
                    if k in prot or R.has_be(*k): refused.append(list(k) + [st]); continue
                    new.append((k, part_of[(x, y, z)], st))
        if not new: break
        for k, part, st in new:
            if k in by: continue
            row = [k[0], k[1], k[2], st, STONE]; by[k] = row; part_of[k] = part; rows[part].append(row)
            added['water' if 'water' in st else 'gravity'] += 1
    return dict(added), refused


def is_tree(n):
    n = cname(n); return n.endswith('_leaves') or n.endswith('_log') or n.endswith('_wood')


def floating_trees(rows, R, prot, limit=40000):
    """The forest leaves are persistent and never decay: every piece of tree (leaves / logs, face-connected) that the
    rows leave without a log standing on solid ground goes as a whole. Pieces still joined to a standing tree stay."""
    by = {(r[0], r[1], r[2]): r for part in rows for r in rows[part]}
    part_of = {(r[0], r[1], r[2]): part for part in rows for r in rows[part]}
    st = lambda k: by[k][4] if k in by else R.get(*k)
    seeds = []
    for k, r in by.items():
        if not is_tree(r[3]): continue
        for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            n = (k[0] + d[0], k[1] + d[1], k[2] + d[2])
            if n not in by and is_tree(R.get(*n)): seeds.append((n, part_of[k]))
    done, removed = set(), Counter()
    for seed, part in seeds:
        if seed in done: continue
        comp, stack, grounded = [], [seed], False
        done.add(seed)
        while stack and len(comp) < limit:
            c = stack.pop(); comp.append(c)
            if cname(st(c)).endswith(('_log', '_wood')):
                below = (c[0], c[1] - 1, c[2]); bs = st(below)
                if not is_tree(bs) and R.cat(*below) in (K_NAT, K_BUILT) and below not in by: grounded = True
                elif below in by and cname(by[below][4]) not in (AIR,) and not is_tree(by[below][4]): grounded = True
            for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                n = (c[0] + d[0], c[1] + d[1], c[2] + d[2])
                if n in done or not is_tree(st(n)): continue
                done.add(n); stack.append(n)
        if grounded or len(comp) >= limit: continue
        for c in comp:
            if c in by or c in prot or R.has_be(*c): continue
            row = [c[0], c[1], c[2], R.get(*c), AIR]; by[c] = row; rows[part].append(row); removed[part] += 1
    return dict(removed)


def connect_bars(rows, R):
    by = {(r[0], r[1], r[2]): r for part in rows for r in rows[part]}
    for (x, y, z), r in by.items():
        if cname(r[4]) != BARS: continue
        props = {}
        for name, dx, dz in (('east', 1, 0), ('west', -1, 0), ('south', 0, 1), ('north', 0, -1)):
            k = (x + dx, y, z + dz); st = final_state(by, R, *k); n = cname(st)
            solid = n not in (AIR, 'minecraft:cave_air', 'minecraft:chain', 'minecraft:water') and 'button' not in n
            if k not in by and R.cat(*k) in (K_SOFT, K_FLUID, K_AIR, K_LIGHT): solid = False
            props[name] = 'true' if solid else 'false'
        r[4] = f'{BARS}[east={props["east"]},north={props["north"]},south={props["south"]},waterlogged=false,west={props["west"]}]'


# ------------------------------------------------------------------ previews

COL = {AIR: None, STONE: (125, 125, 125), DIRT: (120, 85, 55), GRAY: (75, 80, 85), LGRAY: (165, 165, 160), IRON: (220, 220, 225),
       BARS: (180, 180, 190), CHAIN: (120, 120, 140), DEEP: (55, 55, 60), LANTERN: (200, 240, 255), GLASS: (170, 200, 220),
       ASPHALT: (40, 40, 45), PANEL: (60, 70, 95), STRIP: (255, 250, 200), HAZARD: (230, 190, 40), POST: (150, 160, 175),
       RED: (200, 40, 40), WHITE: (240, 240, 240), YELLOW: (240, 200, 40)}


def colour(st):
    n = cname(st)
    for k, v in COL.items():
        if cname(k) == n: return v
    return (255, 0, 255) if 'button' in n else (150, 150, 150)


def previews(rows, out, cache_dir, rail_pts):
    import matplotlib; matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    ctx = None
    if cache_dir and (cache_dir / 'surf.npy').exists():
        ctx = {k: np.load(cache_dir / f'{k}.npy') for k in ('surf', 'floor_solid', 'ceil')}
    X0c, Z0c = -1024, -512
    for part, rs in sorted(rows.items()):
        if not rs: continue
        a = np.array([[r[0], r[1], r[2]] for r in rs])
        x0, z0 = a[:, 0].min() - 6, a[:, 2].min() - 6; x1, z1 = a[:, 0].max() + 6, a[:, 2].max() + 6
        W, H = x1 - x0 + 1, z1 - z0 + 1
        img = np.full((H, W, 3), 25, np.uint8); top = np.full((H, W), -9999)
        if ctx is not None:
            sl = (slice(z0 - Z0c, z1 - Z0c + 1), slice(x0 - X0c, x1 - X0c + 1))
            sh = ctx['surf'][sl] if part.startswith(('4', '1')) else ctx['floor_solid'][sl]
            if sh.shape == (H, W):
                v = np.clip((sh - (sh[sh > -9000].min() if (sh > -9000).any() else 0)) / 40.0, 0, 1)
                img[:] = (np.stack([v, v, v], -1) * 60 + 30).astype(np.uint8)
        cut = {'4_surface_station': ROOF_S - 1, '5_floor_station': ROOF_B - 1}.get(part, 10 ** 6)
        solid_col = {(r[0], r[2]) for r in rs if colour(r[4]) is not None and r[1] <= cut}
        for x, y, z, before, after in rs:
            c = colour(after)
            if y > cut: continue
            if c is None:
                if (x, z) in solid_col: continue
                c = (90, 30, 30)                                             # cleared cell
            if y >= top[z - z0, x - x0]: top[z - z0, x - x0] = y; img[z - z0, x - x0] = c
        sc = max(1, int(900 / max(W, H)))
        fig, axes = plt.subplots(1, 2, figsize=(16, 8), dpi=100)
        axes[0].imshow(np.kron(img, np.ones((sc, sc, 1), np.uint8)), extent=(x0, x1 + 1, z1 + 1, z0), interpolation='nearest')
        axes[0].set_title(f'{part}: top-down, highest placed block' + (f' below y {cut + 1} (roof left off)' if cut < 10 ** 6 else '')
                          + ' (dark red = only cleared)', fontsize=9)
        axes[0].set_xlabel('x'); axes[0].set_ylabel('z')
        if rail_pts:
            axes[0].plot([p[0] for p in rail_pts], [p[2] for p in rail_pts], color='#ff00ff', lw=0.8, alpha=0.7)
            axes[0].set_xlim(x0, x1 + 1); axes[0].set_ylim(z1 + 1, z0)
        # side profile: s vs y, nearest-to-viewer (most negative b) cell wins
        S = []; Y = []; C = []; Bv = []
        for x, y, z, before, after in rs:
            s, b = sb(x, z); c = colour(after)
            S.append(s); Y.append(y); Bv.append(b); C.append((90, 30, 30) if c is None else c)
        S = np.array(S); Y = np.array(Y); Bv = np.array(Bv); C = np.array(C) / 255.0
        order = np.argsort(-Bv)
        axes[1].scatter(S[order], Y[order], c=C[order], s=2, marker='s', linewidths=0)
        ss = np.linspace(S.min() - 5, S.max() + 5, 400)
        axes[1].plot(ss, [rail(v) for v in ss], color='#ff00ff', lw=0.6)
        axes[1].set_title(f'{part}: side profile (s along the track, y), {len(rs)} rows', fontsize=9)
        axes[1].set_xlabel('s (horizontal distance from the surface entrance)'); axes[1].set_ylabel('y')
        if (S.max() - S.min()) < 4 * (Y.max() - Y.min() + 10): axes[1].set_aspect('equal')
        fig.tight_layout(); fig.savefig(out / f'preview_{part}.png'); plt.close(fig)


def overview(rows, out, cache_dir, extra):
    import matplotlib; matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    fig, ax = plt.subplots(figsize=(18, 7.5), dpi=110)
    if cache_dir and (cache_dir / 'surf.npy').exists():
        surf = np.load(cache_dir / 'surf.npy'); fs = np.load(cache_dir / 'floor_solid.npy'); ce = np.load(cache_dir / 'ceil.npy')
        ss = np.arange(-30, 800, 1.0); X0c, Z0c = -1024, -512
        pts = [xz(s) for s in ss]
        def col(a): return np.array([a[int(math.floor(z)) - Z0c, int(math.floor(x)) - X0c] for x, z in pts], float)
        su, fl, cl = col(surf), col(fs), col(ce)
        for arr in (su, fl, cl): arr[arr < -9000] = np.nan
        cav = (cl - fl) > 100
        ax.fill_between(ss, np.where(cav, cl, np.nan), su, color='#9a9a90', alpha=0.6, lw=0)
        ax.fill_between(ss, -520, np.where(cav, fl, su), color='#6b5b45', alpha=0.6, lw=0)
        ax.plot(ss, su, color='#3a7d2c', lw=1, label='ground surface')
        ax.plot(ss, np.where(cav, cl, np.nan), color='#c060c0', lw=1, label='cavern ceiling underside')
        ax.plot(ss, np.where(cav, fl, np.nan), color='#4a3218', lw=1, label='cavern floor (top solid)')
    for part, rs in sorted(rows.items()):
        S = [sb(r[0], r[2])[0] for r in rs if cname(r[4]) != AIR]; Y = [r[1] for r in rs if cname(r[4]) != AIR]
        ax.scatter(S, Y, s=1.2, label=part, marker='s', linewidths=0)
    ss = np.linspace(G.PIT0, G.S_END, 600)
    ax.plot(ss, [rail(v) for v in ss], color='k', lw=0.8, label='rail top')
    ax.plot(ss, [rail(v) + G.env_h(v) for v in ss], color='k', lw=0.5, ls='--', label='envelope top')
    for s_, lab in extra:
        ax.axvline(s_, color='k', lw=0.5, ls=':'); ax.text(s_ + 2, 60, lab, rotation=90, fontsize=7, va='top')
    ax.set_xlim(-30, 800); ax.set_ylim(-500, 130); ax.set_aspect('equal')
    ax.set_xlabel('s'); ax.set_ylabel('y'); ax.legend(fontsize=7, loc='lower left', markerscale=12)
    ax.set_title('Car train route A: side profile of all parts (true scale)', fontsize=10)
    fig.tight_layout(); fig.savefig(out / 'overview_profile.png'); plt.close(fig)


# ------------------------------------------------------------------ main

def main():
    ap = argparse.ArgumentParser(); ap.add_argument('world'); ap.add_argument('out')
    ap.add_argument('--cache', default='D:/eva-r66-test/cartrain_survey/cache')
    a = ap.parse_args(); out = Path(a.out); out.mkdir(parents=True, exist_ok=True); world = Path(a.world)
    t0 = time.time()
    R = G.Reader(world); prot, _ = protected_cells(world); PROT.update(prot)
    from map_pipeline.city_protection import load as city_load
    from map_pipeline.lift_protection import load as lift_load
    from map_pipeline.launch_protection import load as launch_load
    guards = {'city lift space': city_load(world), 'lift shaft/device': lift_load(world), 'launch space': launch_load(world)}
    P = Plan(R)
    roads = road_mask(R, None)
    portal = find_portal(R)
    plan_surface_station(P, R)
    plan_surface_road(P, R)
    plan_tunnel(P, R, portal)
    s0, s1 = plan_breakout(P, R)
    plan_open_track(P, R, s1, roads)
    plan_floor_station(P, R, roads)
    from geofront_roads_r66 import line
    trunk_pts = [(x, z) for x, z, _, _ in line(ROUTES['trunk'])]
    plan_floor_ramp(P, R, trunk_pts)
    buttons = plan_buttons(P, R)
    print(f'planned {len(P.cells)} cells in {time.time() - t0:.0f}s', flush=True)
    rows, skipped, conflicts = resolve(P, R, prot, guards)
    trees = floating_trees(rows, R, prot)
    sealed, refused = water_and_gravity(rows, R, prot)
    connect_bars(rows, R)
    # every cell once across all parts
    seen = Counter((r[0], r[1], r[2]) for p in rows for r in rows[p])
    dups = [k for k, v in seen.items() if v > 1]
    # road clearance over the trunk road under the bed / station
    clear_rep = trunk_clearance(rows, R, roads)
    mtr = mtr_check(world, rows)
    rail_pts = [[*xz(G.PIT0), float(G.Y_TOP)], [*xz(G.S_P), float(G.Y_TOP)], [*xz(G.S_B), float(G.Y_BOT)], [*xz(G.S_END), float(G.Y_BOT)]]
    rail_pts = [[round(p[0], 3), round(p[2], 3), round(p[1], 3)] for p in rail_pts]
    total = G.rail_len(G.S_END)
    ct = {'schema': 1, 'dimension': 'projectseele:geofront', 'rail': rail_pts,
          'deck': {'width': 11, 'length': 12, 'above_rail': 2.0}, 'speed': 10.0,
          'stations': [{'name': 'surface', 's': round(G.rail_len(G.PIT0 + 6.5), 3), 'button': buttons['surface']['button']},
                       {'name': 'geofront', 's': round(G.rail_len(G.S_END - 6.5), 3), 'button': buttons['geofront']['button']}]}
    (out / 'car_train_r66.json').write_text(json.dumps(ct, indent=1), 'utf8')
    allrows = []
    for part in sorted(rows):
        rows[part].sort(key=lambda r: (r[0], r[2], r[1]))
        (out / f'rows_{part}.json').write_text(json.dumps(rows[part]), 'utf8'); allrows += rows[part]
    (out / 'rows_all.json').write_text(json.dumps(allrows), 'utf8')
    (out / 'skipped.json').write_text(json.dumps(skipped, indent=0), 'utf8')
    # optional, NOT in the main rows: the ring road's west parapet across the junction (street-pass cells)
    opt = [[-318, 82, z, R.get(-318, 82, z), AIR] for z in range(326, 335)]
    (out / 'optional_ring_parapet_opening_STREET_PASS.json').write_text(json.dumps(opt), 'utf8')
    geom = dict(Y_TOP=G.Y_TOP, Y_BOT=G.Y_BOT, PIT0=G.PIT0, S_P=G.S_P, S_B=round(G.S_B, 2), S_END=G.S_END, portal_s=portal,
                surface_entrance=xz(0), pit_start=xz(G.PIT0), incline_start=xz(G.S_P), floor_station_start=xz(G.S_B),
                floor_station_exit=xz(G.S_END), rail_length_3d=round(total, 2), ride_s_at_10=round(total / 10, 1),
                hall_surface=dict(s=[HALL0, G.S_P], floor_top=FLOOR_S + 1, roof=ROOF_S),
                hall_floor=dict(s=[round(HALLB0, 1), G.S_END + APRON], floor_top=FLOOR_B + 1, roof=ROOF_B))
    geom = {k: ([round(v, 1) for v in val] if isinstance(val, tuple) else val) for k, val in geom.items()}
    summary = dict(geometry=geom, rows={p: len(v) for p, v in sorted(rows.items())}, rows_total=len(allrows),
                   by_block={p: dict(Counter(cname(r[4]) for r in v).most_common()) for p, v in sorted(rows.items())},
                   skipped=len(skipped), kept_optional=sum(1 for k in skipped if k[5].startswith('kept')), skipped_by_reason={p: dict(Counter(s[5] for s in skipped if s[3] == p).most_common())
                                                             for p in sorted({s[3] for s in skipped})},
                   envelope_conflicts=conflicts, floating_tree_pieces_removed=trees, sealed=sealed, seal_refused=refused, duplicates=len(dups),
                   trunk_clearance=clear_rep, mtr=mtr, notes=P.notes)
    (out / 'summary.json').write_text(json.dumps(summary, indent=1, default=lambda o: o.tolist() if hasattr(o, 'tolist') else str(o)), 'utf8')
    print(json.dumps({k: summary[k] for k in ('rows', 'rows_total', 'skipped', 'skipped_by_reason', 'floating_tree_pieces_removed', 'sealed', 'duplicates')}, indent=1))
    print('conflicts', len(conflicts), conflicts[:10]); print('clearance', clear_rep); print('mtr', mtr)
    previews(rows, out, Path(a.cache), [[p[0], p[1], p[2]] for p in rail_pts])
    overview(rows, out, Path(a.cache), [(G.PIT0, 'pit start'), (G.S_P, 'incline'), (portal, 'portal'), (s0 + 1.5, 'breakout'),
                                        (G.S_B, 'floor station'), (G.S_END, 'end')])
    print(f'done {time.time() - t0:.0f}s')


def trunk_clearance(rows, R, roads):
    """Least gap between our lowest structure and the road surface, over road columns."""
    lowest = {}
    for p in rows:
        for x, y, z, before, after in rows[p]:
            if cname(after) == AIR or (x, z) not in roads: continue
            if y > -400: continue
            lowest[(x, z)] = min(lowest.get((x, z), 999), y)
    worst = None
    for (x, z), y in lowest.items():
        g, gc = ground_top(R, x, z, y - 1, -520)
        if g is None: continue
        st = R.get(x, g, z)
        if not any(k in st for k in ('asphalt', 'concrete')): continue
        gap = y - (g + 1)
        if worst is None or gap < worst[0]: worst = (gap, [x, y, z], cname(st), g)
    n = sum(1 for _ in lowest)
    return dict(columns_over_road=n, least_clear_cells=worst[0] if worst else None, at=worst[1:] if worst else None)


def mtr_check(world, rows):
    try:
        from cartrain_survey_r66 import mtr_paths
        pts = mtr_paths(world)
    except Exception as e:  # noqa: BLE001
        return f'MTR rails unreadable: {e}'
    cells = {(r[0], r[1], r[2]) for p in rows for r in rows[p]}
    near = Counter()
    grid = defaultdict(list)
    for x, y, z in cells: grid[(x // 8, z // 8)].append((x, y, z))
    for x, z, y, mode in pts:
        for gx in (int(x) // 8 - 1, int(x) // 8, int(x) // 8 + 1):
            for gz in (int(z) // 8 - 1, int(z) // 8, int(z) // 8 + 1):
                for cx, cy, cz in grid.get((gx, gz), ()):
                    if abs(cx + 0.5 - x) < 3 and abs(cz + 0.5 - z) < 3 and abs(cy - y) < 5: near[mode] += 1
    # also: any MTR rail inside the route corridor at any height near the rail line
    corridor = 0
    for x, z, y, mode in pts:
        s, b = sb(x - 0.5, z - 0.5)
        if G.PIT0 - 5 <= s <= G.S_END + 20 and abs(b) < 12 and rail(s) - 6 <= y <= rail(s) + 24: corridor += 1
    return dict(rail_samples=len(pts), samples_within_3_of_a_row=dict(near), samples_in_corridor=corridor)


if __name__ == '__main__':
    main()
