"""Bake a Mixamo binary FBX take to joint world transforms without Blender.

python mixamo_fbx_bake.py --in <file.fbx|dir|list.txt> --out <dir> [--rate 30]

Writes what blender/bake_fbx.py writes (one .npz per take: names, pos (F,J,3) metres, rot (F,J,3,3), rate; Y-up,
right-handed, the axes of the FBX itself; "mixamorig:" prefixes stripped), for machines with no Blender. It reads only
what a Mixamo take holds: LimbNode models with Lcl Translation / Lcl Rotation / Lcl Scaling, PreRotation and
PostRotation, Euler orders, and one animation layer of per-axis curves, sampled linearly between keys (Mixamo keys
every frame). Rotation and scaling pivots and offsets are refused rather than ignored. The source files are only read.
"""
import argparse
import math
import os
import re
import sys

import numpy as np

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
import fbx_binary as F

TICKS = 46186158000.0
ORDERS = ['XYZ', 'XZY', 'YZX', 'YXZ', 'ZXY', 'ZYX']


def clean(name):
    return re.sub(r'^mixamorig\d*:', '', name)


def axis(a, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    if a == 'X':
        return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
    if a == 'Y':
        return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


def euler(v, order='XYZ'):
    """FBX Euler angles (degrees): order XYZ turns about X first, then Y, then Z."""
    m = np.eye(3)
    for a in order:
        m = axis(a, v['XYZ'.index(a)]) @ m
    return m


def props(node):
    out = {}
    p70 = node.child('Properties70')
    if p70 is not None:
        for p in p70.children_named('P'):
            out[p.properties[0]] = p.properties[4:]
    return out


def name_of(node):
    return str(node.properties[1]).split('\x00')[0]


def bake(path, rate):
    version, nodes = F.parse(open(path, 'rb').read())
    top = {n.name: n for n in nodes}
    objects, links = top['Objects'], top['Connections']
    models, curve_nodes, curves, stacks = {}, {}, {}, []
    for n in objects.children:
        uid = n.properties[0]
        if n.name == 'Model':
            models[uid] = n
        elif n.name == 'AnimationCurveNode':
            curve_nodes[uid] = n
        elif n.name == 'AnimationCurve':
            curves[uid] = n
        elif n.name == 'AnimationStack':
            stacks.append(n)
    parent, drives, feeds = {}, {}, {}
    for c in links.children_named('C'):
        kind, child, to = c.properties[0], c.properties[1], c.properties[2]
        if kind == 'OO' and child in models and to in models:
            parent[child] = to
        elif kind == 'OP' and child in curve_nodes and to in models:
            drives[child] = (to, c.properties[3])
        elif kind == 'OP' and child in curves and to in curve_nodes:
            feeds[child] = (to, c.properties[3])
    # parents before children, otherwise in file order
    order, seen = [], set()

    def visit(uid):
        if uid in seen:
            return
        if uid in parent:
            visit(parent[uid])
        seen.add(uid)
        order.append(uid)
    for uid in models:
        visit(uid)
    span = None
    for s in stacks:
        p = props(s)
        if 'LocalStop' in p:
            span = [p.get('LocalStart', [0])[0] / TICKS, p['LocalStop'][0] / TICKS]
    static, anim = {}, {}
    for uid, m in models.items():
        p = props(m)
        for bad in ('RotationOffset', 'RotationPivot', 'ScalingOffset', 'ScalingPivot'):
            if bad in p and any(abs(x) > 1e-9 for x in p[bad]):
                raise SystemExit('%s: %s has %s %s' % (path, name_of(m), bad, p[bad]))
        active = bool(p.get('RotationActive', [0])[0])
        static[uid] = dict(T=np.array(p.get('Lcl Translation', (0, 0, 0)), float),
                           R=np.array(p.get('Lcl Rotation', (0, 0, 0)), float),
                           S=np.array(p.get('Lcl Scaling', (1, 1, 1)), float),
                           pre=euler(p['PreRotation']) if active and 'PreRotation' in p else np.eye(3),
                           post=euler(p['PostRotation']) if active and 'PostRotation' in p else np.eye(3),
                           order=ORDERS[int(p.get('RotationOrder', [0])[0])] if active else 'XYZ')
    last = 0.0
    for cuid, (nuid, channel) in feeds.items():
        if nuid not in drives:
            continue
        muid, prop = drives[nuid]
        key = {'Lcl Translation': 'T', 'Lcl Rotation': 'R', 'Lcl Scaling': 'S'}.get(prop)
        if key is None or not channel.startswith('d|'):
            continue
        c = curves[cuid]
        t = np.array(c.child('KeyTime').properties[0], float) / TICKS
        v = np.array(c.child('KeyValueFloat').properties[0], float)
        anim.setdefault(muid, {})[(key, 'XYZ'.index(channel[2]))] = (t, v)
        last = max(last, float(t[-1]))
    if span is None:
        span = [0.0, last]
    count = int(round((span[1] - span[0]) * rate)) + 1
    times = span[0] + np.arange(count) / rate
    names = [clean(name_of(models[uid])) for uid in order]
    index = {uid: i for i, uid in enumerate(order)}
    pos = np.zeros((count, len(order), 3))
    rot = np.zeros((count, len(order), 3, 3))
    values = {}
    for uid in order:
        s = static[uid]
        v = {k: np.repeat(s[k][None], count, 0) for k in 'TRS'}
        for (key, ax), (t, y) in anim.get(uid, {}).items():
            v[key][:, ax] = np.interp(times, t, y)
        values[uid] = v
    for f in range(count):
        world = {}
        for uid in order:
            s, v = static[uid], values[uid]
            m = np.eye(4)
            m[:3, :3] = s['pre'] @ euler(v['R'][f], s['order']) @ np.linalg.inv(s['post']) @ np.diag(v['S'][f])
            m[:3, 3] = v['T'][f]
            w = world[parent[uid]] @ m if uid in parent else m
            world[uid] = w
            i = index[uid]
            pos[f, i] = w[:3, 3] / 100.0
            r = w[:3, :3]
            rot[f, i] = r / np.linalg.norm(r, axis=0, keepdims=True)
    return names, pos, rot


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--in', dest='src', required=True)
    ap.add_argument('--out', required=True)
    ap.add_argument('--rate', type=float, default=30.0)
    a = ap.parse_args()
    if os.path.isdir(a.src):
        files = sorted(os.path.join(a.src, f) for f in os.listdir(a.src) if f.lower().endswith('.fbx'))
    elif a.src.lower().endswith('.txt'):
        files = [line.strip() for line in open(a.src, encoding='utf8') if line.strip()]
    else:
        files = [a.src]
    os.makedirs(a.out, exist_ok=True)
    for path in files:
        names, pos, rot = bake(path, a.rate)
        base = re.sub(r'[^A-Za-z0-9_.-]+', '_', os.path.splitext(os.path.basename(path))[0])
        np.savez_compressed(os.path.join(a.out, base + '.npz'), names=np.array(names), pos=pos, rot=rot, rate=a.rate)
        print('BAKED', base, pos.shape[0], 'frames', a.rate, 'fps', len(names), 'joints')


if __name__ == '__main__':
    main()
