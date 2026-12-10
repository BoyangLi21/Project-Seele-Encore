"""The Lance of Longinus in a Unit's hands, from captured takes: a stance, a thrust, a sweep and the gaits.

python lance_mocap.py <dir of baked takes> <out.json> [--sheets <dir>] [--body <eva_body_r44.json>] [--only name]

The takes are baked joint positions (motion3/mixamo_fbx_bake.py). As in run_retarget.py the EVA's limbs take the
directions of the performer's at the EVA's own lengths, through the hinges body.py solves; the trunk takes the
performer's lean and twist whole (the pelvis across the hip joints, the chest across the roots of the collar bones,
which unlike the shoulder joints do not move with the arms).

The stance, the thrust and the sweep are from one family of takes, a long gun with a bayonet held as a spear is: the
right hand near the butt, the left half an arm ahead of it. Each frame also carries the line the lance lies on,
through the EVA's own two wrists as the limbs' directions leave them: where the right hand holds it, which way it
points, and how far ahead the left hand is. The game lays the lance on that line and closes both fists on it
(EvaLanceHoldR66), so the hands are on the shaft whatever the proportions made of the arms.

The gaits are from takes of a two-handed sword (the library has no walk with a spear): they give the legs, the hips
and the chest, and the lance rides on the chest where the stance has it.

The output goes into the private asset pack as assets/projectseele/motion/eva_lance_hold_r66.json, never into the
repository: it is made from licensed captures. Without it the lance is held as before.
"""
import argparse
import json
import math
import os
import sys

import numpy as np
from PIL import ImageDraw

import body as B
import gait_clip as G
import rig as R
import run_retarget as RR
import scene as S

# name, take, kind, source frames (first, last; 30 a second), frames written, seconds in the game, extra
#   pose: one frame of the take held, breathing; strike: played once; gait: one loop, in place
CLIPS = [
    ('lance_stance_r66', 'Bayonet_Stab', 'pose', (0, 0), 61, 3.0, {}),
    ('lance_thrust_r66', 'Bayonet_Stab', 'strike', (6, 62), 57, 0.85, {'contact': 30, 'to_the_middle': True}),
    ('lance_sweep_r66', 'Slash_Advance', 'strike', (2, 62), 61, 1.5, {'contact': 23}),
    ('lance_walk_r66', 'Great_Sword_Walk', 'gait', None, 61, 1.4, {'like': 'walk', 'swing': .8}),
    ('lance_run_r66', 'Great_Sword_Run_2', 'gait', None, 49, .6, {'like': 'run', 'swing': 1.0}),
    ('lance_back_r66', 'Great_Sword_Walk_2', 'gait', None, 61, 1.3, {'like': '-walk', 'swing': .8}),
]
BODY = os.environ.get('SEELE_BODY', 'F:/eva/.claude/fable-work/client/projectseele-local-maps/eva_body_r44.json')
IDENT = np.array([1.0, 0, 0, 0])
unit = RR.unit
HELD, GRIP = 68.0, 5.5
# The knuckles the faces of the performer's hands are read from.
RR.MAPS['mixamo'] = dict(RR.MAPS['mixamo'], ix_l='LeftHandIndex1', pk_l='LeftHandPinky1', ix_r='RightHandIndex1', pk_r='RightHandPinky1')


def read(path, turn=0.0):
    """A take's joints by this tool's names, x the performer's left, y up, z forward, and its rate; turned about the
    vertical by `turn` radians (to the performer's right)."""
    P, rate = RR.load(path, 'mixamo')
    o = P['hips'][0].copy()
    o[1] = 0
    c, s = math.cos(turn), math.sin(turn)
    spin = np.array([[c, 0, -s], [0, 1, 0], [s, 0, c]])
    return {k: (v - o) @ spin.T for k, v in P.items()}, rate


def aim_of(path, frames):
    """How far to the performer's left of straight ahead a take's weapon points over some frames (radians)."""
    P, rate = RR.load(path, 'mixamo')
    d = (P['wr_l'][frames[0]:frames[1] + 1] - P['wr_r'][frames[0]:frames[1] + 1]).mean(0)
    return math.atan2(d[0], d[2])


def stretch(P, first, last, count):
    """Frames first..last of a take at `count` even times, joined by Catmull-Rom curves."""
    t = np.linspace(first, last, count)
    i = np.clip(np.floor(t).astype(int), first, max(first, last - 1))
    u = (t - i)[:, None]
    out = {}
    for k, v in P.items():
        g = lambda j: v[np.clip(j, first, last)]
        p0, p1, p2, p3 = g(i - 1), g(i), g(i + 1), g(i + 2)
        out[k] = .5 * (2 * p1 + (p2 - p0) * u + (2 * p0 - 5 * p1 + 4 * p2 - p3) * u * u + (3 * p1 - p0 - 3 * p2 + p3) * u * u * u)
    return out


class Retarget:
    def __init__(self, actors):
        self.actors = actors
        self.rig = actors.eva_rig
        self.solver = B.EvaBody(self.rig)
        self.world = R.entity_matrix([0, 0, 0], 0, S.SCALE)
        self.unworld = np.linalg.inv(self.world)
        limbs = self.solver.limbs
        self.thigh = float(np.linalg.norm(limbs['leg_l'].a)) * S.SCALE
        self.shin = float(np.linalg.norm(limbs['leg_l'].b)) * S.SCALE
        self.arm_u = float(np.linalg.norm(limbs['arm_l'].a)) * S.SCALE
        self.arm_f = float(np.linalg.norm(limbs['arm_l'].b)) * S.SCALE
        self.root_q = B.mat_rot(self.rig.fk({b: IDENT.copy() for b in self.rig.pivot}, {}, self.world)['root'])
        self.sole = RR.Sole(actors)
        self.swing = 1.0

    def pose(self, Q, f, lift, scale, floor, hip_mean, breath=0.0, elbows=None):
        rig, pv, solver = self.rig, self.rig.pivot, self.solver
        rot = {b: IDENT.copy() for b in rig.pivot}
        pos = {}
        hip = .5 * (Q['hp_l'][f] + Q['hp_r'][f])
        pelvis = RR.body_rotation(Q['hp_l'][f] - Q['hp_r'][f], Q['spine'][f] - Q['hips'][f])
        chest = RR.body_rotation(Q['cl_l'][f] - Q['cl_r'][f], Q['neck'][f] - Q['chest'][f])
        if breath:
            # The chest fills: it tips back a little about its own side axis.
            chest = R.qmul(chest, R.qx(math.radians(.9 * breath)))
        # The head: level and on the line the body faces, whatever the turned chest does under it.
        fwd = R.qmat(chest) @ np.array([0, 0, -1.0])
        pitch = math.degrees(math.atan2(-fwd[1], np.hypot(fwd[0], fwd[2])))
        head = B.body_q(0, min(14.0, .2 * pitch), 0, math.degrees(math.atan2(fwd[0], fwd[2])) * .12)
        neck = R.qslerp(chest, head, .5)
        rot['torso_lower'] = R.qmul(R.qconj(self.root_q), pelvis)
        rot['torso_upper'] = R.qmul(R.qconj(pelvis), chest)
        rot['neck'] = R.qmul(R.qconj(chest), neck)
        rot['head'] = R.qmul(R.qconj(neck), head)
        m = rig.fk(rot, {'root': np.zeros(3)}, self.world)
        here = (B.point(m['leg_l'], pv['leg_l']) + B.point(m['leg_r'], pv['leg_r'])) / 2
        offset = (hip - hip_mean) * scale
        target = np.array([offset[0], (hip[1] - floor) * scale + lift - .12 * breath, offset[2]])
        pos['root'] = (target - here) / S.SCALE
        for s in 'lr':
            m = rig.fk(rot, pos, self.world)
            start = B.point(m['torso_lower'], pv['leg_' + s])
            du = unit(Q['kn_' + s][f] - Q['hp_' + s][f])
            dv = unit(Q['an_' + s][f] - Q['kn_' + s][f])
            if self.swing != 1.0:
                # A shorter swing of the whole leg about where it hangs on average; the knee keeps its captured bend.
                mid = self.hang[s]
                turn = np.cross(mid, du)
                n = np.linalg.norm(turn)
                if n > 1e-6:
                    less = R.qaxis(turn / n, (self.swing - 1) * math.atan2(n, float(mid @ du)))
                    du = R.qmat(less) @ du
                    dv = R.qmat(less) @ dv
            ankle = start + self.thigh * du + self.shin * dv
            qu, ql, qw, ang, err = solver.limbs['leg_' + s].solve(start, ankle, du - dv, B.mat_rot(m['torso_lower']))
            rot['leg_' + s], rot['shin_' + s] = qu, ql
            pos['shin_' + s] = R.Rig.hinge_offset(ql, pv['shin_' + s], solver.knee[s])
            q_shin = R.qmul(qw, ql)
            # The foot keeps the performer's heading (a weapon stance turns the rear foot well out) and its pitch
            # from that performer's own flat, taken about the foot's level side axis.
            toe = unit(Q['to_' + s][f] - Q['an_' + s][f])
            yaw = self.heading[s][f]
            level = np.array([math.sin(yaw), 0.0, math.cos(yaw)])
            pitch = math.atan2(toe[1], float(toe @ level)) - math.radians(self.flat[s])
            toe = math.cos(pitch) * level + math.sin(pitch) * RR.UP
            side = np.cross(RR.UP, level)
            rot['ankle_' + s] = IDENT.copy()
            rot['foot_' + s] = R.qmul(R.qconj(q_shin), RR.body_rotation(side, np.cross(toe, side)))
        wrists = {}
        for s in 'lr':
            m = rig.fk(rot, pos, self.world)
            start = B.point(m['clavicle_' + s], pv['arm_' + s])
            du = unit(Q['el_' + s][f] - Q['sh_' + s][f])
            dv = unit(Q['wr_' + s][f] - Q['el_' + s][f])
            wrists[s] = start + self.arm_u * du + self.arm_f * dv
            # Which way the elbow stands off the line from the shoulder to the wrist: the performer's, turned about
            # that line by `elbows` where his would put the Unit's arm inside its own chest (clear_arms).
            reach = unit(wrists[s] - start)
            round_arm = R.qmat(R.qaxis(reach, elbows[s])) if elbows and elbows.get(s) else np.eye(3)
            off = round_arm @ (self.arm_u * du)
            wrists['elbow_' + s] = unit(off - (off @ reach) * reach)
            qu, ql, qw, ang, err = solver.limbs['arm_' + s].solve(start, wrists[s], round_arm @ (du - dv), B.mat_rot(m['clavicle_' + s]))
            rot['arm_' + s], rot['forearm_' + s] = qu, ql
            pos['forearm_' + s] = R.Rig.hinge_offset(ql, pv['forearm_' + s], solver.elbow[s])
        m = rig.fk(rot, pos, self.world)
        return rot, pos, m, wrists, B.mat_rot(m['torso_upper'])

    def prepare(self, Q, count, loop):
        """What a clip's frames share: the size, the floor, each foot's flat and heading."""
        self.hang = {s: unit(unit(Q['kn_' + s] - Q['hp_' + s]).mean(0)) for s in 'lr'}
        leg_s = float(np.mean([np.linalg.norm(Q['hp_' + s] - Q['kn_' + s], axis=1).mean() + np.linalg.norm(Q['kn_' + s] - Q['an_' + s], axis=1).mean() for s in 'lr']))
        scale = (self.thigh + self.shin) / leg_s
        floor = min(Q['to_l'][:, 1].min(), Q['to_r'][:, 1].min(), Q['an_l'][:, 1].min(), Q['an_r'][:, 1].min())
        self.flat, self.heading = {}, {}
        for s in 'lr':
            v = unit(Q['to_' + s] - Q['an_' + s])
            pitch = np.degrees(np.arctan2(v[:, 1], np.hypot(v[:, 0], v[:, 2])))
            low = np.argsort(Q['an_' + s][:, 1])[:max(3, count // 8)]
            self.flat[s] = float(np.median(pitch[low]))
            # Where the foot points, read where it lies flat enough to tell and carried between.
            told = (np.hypot(v[:, 0], v[:, 2]) > .6) & (v[:, 2] > 0)
            if not told.any():
                told[:] = True
            at = np.flatnonzero(told)
            yaw = np.arctan2(v[at, 0], v[at, 2])
            every = np.interp(np.arange(count), at, yaw, period=count) if loop else np.interp(np.arange(count), at, yaw)
            if loop:
                kernel = np.array([1, 2, 3, 2, 1.0]) / 9
                every = sum(w * np.roll(every, k - 2) for k, w in enumerate(kernel))
            self.heading[s] = every
        hip = .5 * (Q['hp_l'] + Q['hp_r'])
        return scale, floor, hip.mean(0) if loop else hip[0]


def line(rt, wrists):
    """The lance's line in the pose's space: {the right hand's place, its direction, how far ahead the left hand is}."""
    g, to = wrists['r'], wrists['l'] - wrists['r']
    far = float(np.linalg.norm(to))
    d = to / far
    gp = (rt.unworld @ np.r_[g, 1.0])[:3]
    dp = rt.unworld[:3, :3] @ d
    return gp, dp / np.linalg.norm(dp), far


JOINT = 4.0       # blocks round a shoulder's pivot that are its cap, in the chest's socket whatever the arm does
INSIDE = .02      # the share of an arm's points inside the chest or its pylon that is let stand


def winding(P, T):
    """Generalized winding number of the triangles T (m,3,3) about each point of P (n,3): 1 inside a closed shell."""
    out = np.zeros(len(P))
    for i in range(0, len(P), 96):
        q = P[i:i + 96, None, :]
        a, b, c = T[None, :, 0, :] - q, T[None, :, 1, :] - q, T[None, :, 2, :] - q
        la, lb, lc = np.linalg.norm(a, axis=2), np.linalg.norm(b, axis=2), np.linalg.norm(c, axis=2)
        num = np.einsum('nmk,nmk->nm', a, np.cross(b, c))
        den = la * lb * lc + np.einsum('nmk,nmk->nm', a, b) * lc + np.einsum('nmk,nmk->nm', b, c) * la + np.einsum('nmk,nmk->nm', c, a) * lb
        out[i:i + 96] = (2 * np.arctan2(num, den)).sum(1) / (4 * np.pi)
    return np.abs(out)


class Clear:
    """How much of an arm is inside the chest or its own shoulder pylon, on the meshes: of points taken over the upper
    arm (beyond the shoulder's cap) and the forearm, the share the chest's or the pylon's mesh is wound round. Points
    that are inside in the bind pose are not counted."""

    def __init__(self, rt):
        self.rest = {name: tris for name, tris, col in rt.actors.eva_mesh.parts}
        rig = rt.rig
        bind = rig.fk({b: IDENT.copy() for b in rig.pivot}, {}, rt.world)
        self.pts, self.counted = {}, {}
        for s in 'lr':
            for part in ('arm_' + s, 'forearm_' + s):
                t = self.rest[part]
                q = np.concatenate([t.reshape(-1, 3), t.mean(1)])
                q = q[::max(1, len(q) // 300)]
                if part.startswith('arm_'):
                    q = q[np.linalg.norm(q - rig.pivot[part], axis=1) * S.SCALE > JOINT]
                self.pts[part] = q
                self.counted[part] = self.wound(bind, part, s) < .5

    def wound(self, m, part, s):
        P = self.pts[part] @ m[part][:3, :3].T + m[part][:3, 3]
        w = np.zeros(len(P))
        for body in ('torso_upper', 'pylon_' + s):
            if body not in self.rest:
                continue
            # in the body's own space, where its mesh is at rest; only the points within its bounds can be inside
            back = np.linalg.inv(m[body])
            L = P @ back[:3, :3].T + back[:3, 3]
            T = self.rest[body]
            lo, hi = T.reshape(-1, 3).min(0), T.reshape(-1, 3).max(0)
            near = np.all((L >= lo) & (L <= hi), axis=1)
            if near.any():
                w[near] = np.maximum(w[near], winding(L[near], T))
        return w

    def share(self, m, s):
        return max(float(((self.wound(m, part, s) > .5) & self.counted[part]).mean()) for part in ('arm_' + s, 'forearm_' + s))


def clear_arms(rt, clear, Q, frames_at, lift, scale, floor, hip_mean, name):
    """For each frame of a clip and each arm, how far its elbow is turned about the line from the shoulder to the
    wrist (radians) so that the arm is out of the chest: nothing where the performer's own elbow leaves it out; else
    the least turn that does, the way the frame before went first; then spread over the frames beside it."""
    n = len(frames_at)
    turns = {s: np.zeros(n) for s in 'lr'}
    steps = [math.radians(a) for a in range(10, 130, 10)]
    for s in 'lr':
        before, last = [], 1.0
        for i, (f, breath) in enumerate(frames_at):
            def at(angle):
                return clear.share(rt.pose(Q, f, float(lift[f]), scale, floor, hip_mean, breath, elbows={s: angle})[2], s)
            was = at(0.0)
            before.append(was)
            if was <= INSIDE:
                continue
            best = (was, 0.0)
            for a in steps:
                found = False
                for sign in (last, -last):
                    got = at(sign * a)
                    if got < best[0]:
                        best = (got, sign * a)
                    if got <= INSIDE:
                        found = True
                        break
                if found:
                    break
            turns[s][i] = best[1]
            last = 1.0 if best[1] >= 0 else -1.0
        t = turns[s]
        if np.any(t):
            wide = np.array([max(t[max(0, i - 3):i + 4], key=abs) for i in range(n)])
            kernel = np.array([1, 2, 3, 2, 1.0]) / 9
            turns[s] = np.convolve(np.pad(wide, 2, mode='edge'), kernel, mode='valid')
        after = before if not np.any(turns[s]) else [
            clear.share(rt.pose(Q, f, float(lift[f]), scale, floor, hip_mean, breath, elbows={s: float(turns[s][i])})[2], s) for i, (f, breath) in enumerate(frames_at)]
        print('  %s arm_%s inside the chest or its pylon: as performed most %.0f%% (frame %d), in %d frames; elbow turned by up to %.0f degrees over %d frames; now most %.0f%% (frame %d)' % (
            name, s, 100 * max(before), int(np.argmax(before)), sum(b > INSIDE for b in before), math.degrees(np.abs(turns[s]).max()),
            int(np.count_nonzero(np.abs(turns[s]) > 1e-3)), 100 * max(after), int(np.argmax(after))))
    return turns


def backs(Q, f):
    """Which way the backs of the performer's hands face in a frame: square to the palm, from the wrist and the first
    knuckles of the index and the little finger."""
    out = {}
    for s, sign in (('l', 1.0), ('r', -1.0)):
        out[s] = sign * unit(np.cross(Q['ix_' + s][f] - Q['wr_' + s][f], Q['pk_' + s][f] - Q['wr_' + s][f]))
    return out


def to_the_middle(lines, peak):
    """For each line of a thrust, how far the lance is turned about the right hand (radians, to the left) to bring
    its point onto the line the Unit faces along.

    The performer thrusts beside his body: retargeted, the lance runs level with the way the Unit faces but some
    seventeen blocks to its right, and its point passes that far to the right of what the Unit faces. A spear is
    thrust at what is ahead: each line is turned about the vertical through the right hand's place, to the left,
    by as much of the angle that puts the point of frame `peak` on the middle line as the point has by then gone
    forward of where it began."""
    reach = (HELD - GRIP) / S.SCALE

    def turned(d, angle):
        c, sn = math.cos(angle), math.sin(angle)
        return np.array([d[0] * c + d[2] * sn, d[1], -d[0] * sn + d[2] * c])
    g, d, far = lines[peak]
    lo, hi = 0.0, math.radians(45)
    for _ in range(40):
        mid = (lo + hi) / 2
        if (g + reach * turned(d, mid))[0] > 0:
            lo = mid
        else:
            hi = mid
    most = (lo + hi) / 2
    # (the point's own way forward: the rear hand itself goes back about the chassis as the chest turns)
    ahead = np.array([-(l[0] + reach * l[1])[2] for l in lines])
    share = np.clip((ahead - ahead[0]) / max(1e-6, ahead[peak] - ahead[0]), 0, 1)
    share = share * share * (3 - 2 * share)
    kernel = np.array([1, 2, 3, 2, 1.0]) / 9
    share = np.convolve(np.pad(share, 2, mode='edge'), kernel, mode='valid')
    turns = [most * float(w) for w in share]
    tip = lines[peak][0] + reach * turned(lines[peak][1], turns[peak])
    was = g + reach * d
    print('  the thrust is turned to the middle by up to %.1f degrees: its point at its farthest was %.1f blocks to the right of the middle line, %.1f ahead; now %.1f to the right, %.1f ahead' % (
        math.degrees(most), was[0] * S.SCALE, -was[2] * S.SCALE, tip[0] * S.SCALE, -tip[2] * S.SCALE))
    return turns


def left_down(lows):
    n = len(lows)
    mask = lows[:, 0] - lows[:, 0].min() < 2.0
    ang = np.arange(n)[mask] / n * 2 * math.pi
    return (math.atan2(np.sin(ang).mean(), np.cos(ang).mean()) / (2 * math.pi)) % 1.0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('takes')
    ap.add_argument('out')
    ap.add_argument('--sheets', default='')
    ap.add_argument('--body', default=BODY)
    ap.add_argument('--only', default='')
    a = ap.parse_args()
    actors = S.Actors()
    rt = Retarget(actors)
    clear = Clear(rt)
    data = json.load(open(a.body, encoding='utf8'))
    block = data['stance_clips_by_rig']['1']
    bones = block['bones']
    old = block['clips']['idle']['frames'][0]
    doc = {'bones': bones, 'source': 'Adobe Mixamo captures retargeted for private use (tools/finale/lance_mocap.py); not for redistribution as data',
           'held_blocks': HELD, 'grip_from_butt_blocks': GRIP, 'takes': {}, 'clips': {}}
    carried = None       # the stance's line in its own chest's frame, for the gaits
    # The performer stabs along the line of a turned stance, 24 degrees to the left of where the take faces. The
    # game's strikes go where the Unit faces: the whole family of takes is turned so that the thrust does.
    aim = aim_of(os.path.join(a.takes, 'Bayonet_Stab.npz'), (33, 38))
    print('the thrust points %.1f degrees left of ahead in its take: the stance, the thrust and the sweep are turned by that' % math.degrees(aim))
    for name, source, kind, span, count, seconds, extra in CLIPS:
        P, rate = read(os.path.join(a.takes, source + '.npz'), aim if kind != 'gait' else 0.0)
        loop = kind != 'strike'
        rt.swing = extra.get('swing', 1.0)
        if kind == 'pose':
            N = 1
            Q = {k: v[span[0]:span[0] + 1] for k, v in P.items()}
        elif kind == 'strike':
            N = count
            Q = stretch(P, span[0], span[1], N)
        else:
            N = count - 1
            Q, travel = RR.resample(P, 0, len(P['hips']) - 1, N)
        scale, floor, hip_mean = rt.prepare(Q, N, kind == 'gait')
        walked = kind == 'gait' and 'run' not in name
        lows = np.array([[rt.sole.low(rt.pose(Q, f, 0.0, scale, floor, hip_mean)[2], s) for s in 'lr'] for f in range(N)])
        if walked:
            under = lows.min(1)
            kernel = np.array([1, 2, 3, 2, 1.0]) / 9
            lift = -sum(w * np.roll(under, k - 2) for k, w in enumerate(kernel))
        elif kind == 'strike':
            # A strike begins and ends standing: the height that stands its first frame is kept through it, and the
            # lunge's own drop of the hips stays (the forward foot comes down where the limbs put it).
            lift = np.full(N, -float(lows[0].min()))
        else:
            lift = np.full(N, -float(lows.min()))
        if kind == 'pose':
            frames_at = [(0, math.sin(2 * math.pi * i / (count - 1))) for i in range(count)]
        else:
            frames_at = [(f, 0.0) for f in range(N)]
        if kind == 'gait':
            posed = [rt.pose(Q, f, float(lift[f]), scale, floor, hip_mean, breath) for f, breath in frames_at]
        else:
            # (a gait's arms are not used: the chest carries the stance's)
            if kind == 'pose':
                # (one frame held: what clears it clears them all)
                one = clear_arms(rt, clear, Q, frames_at[:1], lift, scale, floor, hip_mean, name)
                turns = {s: np.full(len(frames_at), one[s][0]) for s in 'lr'}
            else:
                turns = clear_arms(rt, clear, Q, frames_at, lift, scale, floor, hip_mean, name)
            posed = [rt.pose(Q, f, float(lift[f]), scale, floor, hip_mean, breath, elbows={s: float(turns[s][i]) for s in 'lr'}) for i, (f, breath) in enumerate(frames_at)]
        shift = 0
        if kind == 'gait':
            like = extra['like']
            base = block['clips'][like.lstrip('-')]
            n = len(base['frames']) - 1
            ref = np.array([[rt.sole.low(rt.rig.fk(*G.frame_pose(bones, base, f), rt.world), s) for s in 'lr'] for f in range(n)])
            mine = np.array([[rt.sole.low(p[2], s) for s in 'lr'] for p in posed])
            want = left_down(ref) if not like.startswith('-') else (1 - left_down(ref)) % 1.0
            shift = int(round((left_down(mine) - want) * N)) % N
            posed = [posed[(i + shift) % N] for i in range(N)] + [posed[shift % N]]
        # the lance's line
        if kind == 'gait':
            lines = []
            for rot, pos, m, wrists, chest in posed:
                c = m['torso_upper']
                g = (c @ np.r_[carried[0], 1.0])[:3]
                d = c[:3, :3] @ carried[1]
                d /= np.linalg.norm(d)
                gp = (rt.unworld @ np.r_[g, 1.0])[:3]
                dp = rt.unworld[:3, :3] @ d
                lines.append((gp, dp / np.linalg.norm(dp), carried[2]))
        else:
            lines = [line(rt, p[3]) for p in posed]
            middle = [0.0] * len(lines)
            if extra.get('to_the_middle'):
                middle = to_the_middle(lines, int(round((extra['contact'] - span[0]) / (span[1] - span[0]) * (N - 1))))
            # The backs of the hands as the performer has them on his own weapon, in the pose's space.
            faced = [backs(Q, f) for f, breath in frames_at]
            faces = [[unit(rt.unworld[:3, :3] @ b[s]) for s in 'rl'] for b in faced]
            if kind == 'pose':
                # held still while the chest breathes under it
                lines = [lines[0]] * len(lines)
                faces = [faces[0]] * len(faces)
                rot, pos, m, wrists, chest = posed[0]
                inv = np.linalg.inv(m['torso_upper'])
                gw, dw = wrists['r'], unit(wrists['l'] - wrists['r'])
                carried = ((inv @ np.r_[gw, 1.0])[:3], inv[:3, :3] @ dw, lines[0][2])
                # With the chest go the faces of the two hands and the way each elbow stands off its arm.
                carried_arms = {'back_r': unit(inv[:3, :3] @ faced[0]['r']), 'back_l': unit(inv[:3, :3] @ faced[0]['l']),
                                'elbow_r': unit(inv[:3, :3] @ wrists['elbow_r']), 'elbow_l': unit(inv[:3, :3] @ wrists['elbow_l'])}
                # Where the stance stands and holds, for what leads into it (the draw out of Lilith ends in it):
                # the lance's line and the two ankles, in the pose's space.
                pv = rt.rig.pivot
                ankle = lambda side: (rt.unworld @ np.r_[B.point(m['foot_' + side], pv['foot_' + side]), 1.0])[:3]
                doc['stance'] = {'grip': [round(float(x), 5) for x in lines[0][0]], 'along': [round(float(x), 5) for x in lines[0][1]],
                                 'ankle_l': [round(float(x), 5) for x in ankle('l')], 'ankle_r': [round(float(x), 5) for x in ankle('r')]}
        frames = []
        for rot, pos, m, wrists, chest in posed:
            p = pos['root']
            row = {'root_m': [round(float(x), 6) for x in np.array([-p[0], p[1], p[2]]) * 16 / 112], 'rotation_wxyz': [], 'bone_position_xyz': {}}
            for i, n in enumerate(bones):
                row['rotation_wxyz'].append([round(float(x), 6) for x in R.baked_to_clip(R.qnorm(rot[n]))] if n in RR.BONES else old['rotation_wxyz'][i])
            for n in ('forearm_l', 'forearm_r', 'shin_l', 'shin_r'):
                t = pos[n]
                row['bone_position_xyz'][n] = [round(float(x), 4) for x in (-t[0] * 16, t[1] * 16, t[2] * 16)]
            frames.append(row)
        clip = {'duration_seconds': seconds, 'loop': loop, 'frames': frames,
                'lance': [[round(float(x), 5) for x in (*g, *d, far)] for g, d, far in lines]}
        if kind == 'strike':
            # each row: the line through the two wrists (7), the backs of the right and the left hand, and the turn
            # to the middle line. (In the game the lance lies through the two palms of the clip's own arms, turned
            # by that; the line is where it begins from.)
            clip['lance'] = [row + [round(float(x), 5) for x in (*face[0], *face[1], turn)] for row, face, turn in zip(clip['lance'], faces, middle)]
        if 'contact' in extra:
            clip['contact_phase'] = round((extra['contact'] - span[0]) / (span[1] - span[0]), 4)
        doc['clips'][name] = clip
        doc['takes'][name] = {'take': source, 'kind': kind, 'source_frames': list(span) if span else 'all', 'leg_swing': rt.swing}
        fast = (0.0, '', 0)
        for i in range(1, len(posed)):
            for b in ('leg_l', 'leg_r', 'shin_l', 'shin_r', 'arm_l', 'arm_r', 'forearm_l', 'forearm_r', 'foot_l', 'foot_r', 'torso_upper'):
                d = abs(float(np.dot(B.mat_rot(posed[i][2][b]), B.mat_rot(posed[i - 1][2][b]))))
                fast = max(fast, (2 * math.degrees(math.acos(min(1, d))), b, i))
        soles = np.array([[rt.sole.low(p[2], s) for s in 'lr'] for p in posed]).min(1)
        far = [l[2] for l in lines]
        up = [math.degrees(math.asin(max(-1, min(1, l[1][1])))) for l in lines]
        print('%-17s from %-18s %d frames for %.2f s, soles lowest %.2f..%.2f, hands %.1f..%.1f blocks apart, lance %.0f..%.0f degrees up, fastest bone %.1f deg/frame (%s, frame %d)%s' % (
            name, source, len(frames), seconds, soles.min(), soles.max(), min(far), max(far), min(up), max(up), fast[0], fast[1], fast[2],
            ', turned %d frames' % shift if shift else ''))
        if a.sheets and (not a.only or a.only in name):
            os.makedirs(a.sheets, exist_ok=True)
            size = (360, 360)
            cams = [('side', R.Camera(np.array([-150.0, 40, 10]), np.array([0, 32, 14]), 36, size)),
                    ('front', R.Camera(np.array([0.0, 44, 170]), np.array([0, 32, 10]), 34, size)),
                    ('above', R.Camera(np.array([-40.0, 190, 10.0]), np.array([0, 20, 14]), 34, size, up=(0, 0, 1)))]
            steps = 4 if kind == 'pose' else 8
            images = []
            for view, cam in cams:
                for k in range(steps):
                    i = k * (len(posed) - 1) // max(1, steps - 1) if kind == 'strike' else k * (len(posed) - 1) // steps
                    rot, pos, m, wrists, chest = posed[i]
                    im = R.render(cam, [actors.eva_mesh.triangles(m, np.eye(4))], label='%s %s f%d' % (name, view, i), ground=(-90, 90, -90, 90))
                    g, d, far_ = lines[i]
                    gw = (rt.world @ np.r_[g, 1.0])[:3]
                    dw = rt.world[:3, :3] @ d
                    dw /= np.linalg.norm(dw)
                    ends = np.array([gw - dw * GRIP, gw + dw * (HELD - GRIP), gw, gw + dw * far_])
                    px = cam.project(cam.to_camera(ends), im.size[0] / size[0])
                    dr = ImageDraw.Draw(im)
                    dr.line([tuple(px[0]), tuple(px[1])], fill=(170, 20, 30), width=max(3, im.size[0] // 160))
                    for q in (px[2], px[3]):
                        dr.ellipse([q[0] - 5, q[1] - 5, q[0] + 5, q[1] + 5], outline=(255, 230, 60), width=2)
                    images.append(im)
            R.sheet(images, steps).save(os.path.join(a.sheets, name + '.png'))
    doc['carry'] = {'bone': 'torso_upper', 'grip': [round(float(x), 5) for x in carried[0]], 'along': [round(float(x), 5) for x in carried[1]], 'left_hand_ahead_blocks': round(carried[2], 3)}
    doc['carry'].update({k: [round(float(x), 5) for x in v] for k, v in carried_arms.items()})
    if not a.only:
        json.dump(doc, open(a.out, 'w', encoding='utf8'), separators=(',', ':'))
        print('wrote', a.out, os.path.getsize(a.out), 'bytes;', ', '.join(doc['clips']))


if __name__ == '__main__':
    main()
