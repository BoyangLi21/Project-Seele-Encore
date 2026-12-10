"""The first-battle execution, authored as key poses.

Stage frame: x side (Unit-01's left is +x), y up, z forward.  Unit-01 starts at
the origin facing +z; Sachiel faces it (heading 180).  Unit-01's feet are
placed by the ball of the foot (anchor 1), Sachiel's by the sole under the ankle.
The AT field panel the client draws stands at z=21, centre height 40.
"""
import math

import numpy as np

import anim
import body as B

FIELD_Z = 21.0
FIELD_Y = 40.0


def rot_y(v, h):
    a = math.radians(h)
    x, y, z = v
    return (x * math.cos(a) + z * math.sin(a), y, -x * math.sin(a) + z * math.cos(a))


class Actor:
    def __init__(self, defaults):
        self.rig = anim.Rig()
        for k, v in defaults.items():
            self.rig.ch(k, v)

    def key(self, t, ease='auto', **controls):
        for name, value in controls.items():
            if isinstance(value, tuple) and len(value) == 2 and isinstance(value[1], str):
                value, mode = value
                self.rig.ch(name).key(t, value, ease=mode)
            else:
                self.rig.ch(name).key(t, value, ease=ease)
        return self

    def sample(self, t):
        return self.rig.sample(t)


EVA_DEFAULTS = {
    'hip': (0, 35.0, 0), 'pelvis_rot': (0, 0, 0), 'chest': (0, 0, 0), 'head': (0, 0, 0),
    'shoulder_l': (0, 0), 'shoulder_r': (0, 0), 'jaw': 0.0,
    'foot_l': (4.8, 0, 2.7), 'foot_r': (-4.8, 0, 2.7), 'foot_l_rot': (0, 0, 0), 'foot_r_rot': (0, 0, 0),
    'foot_l_anchor': 1.0, 'foot_r_anchor': 1.0, 'knee_l': 8.0, 'knee_r': -8.0,
    'knee_l_down': 0.0, 'knee_r_down': 0.0,
    'hand_l': (8, 27, 3), 'hand_r': (-8, 27, 3),
    'elbow_l': (0.5, -0.3, -1.0), 'elbow_r': (-0.5, -0.3, -1.0),
    'wrist_l': (0, 0, 0), 'wrist_r': (0, 0, 0),
    'pound_l': (2.3, 2.6, -0.4), 'pound_r': (-2.3, 2.6, -0.4), 'pound_w': 0.0,
}

ANGEL_DEFAULTS = {
    'hip': (0, 34.0, 42.0), 'pelvis_rot': (180, 0, 0), 'chest': (0, 0, 0), 'head': (0, 0, 0),
    'foot_l': (-7.6, 0, 43.5), 'foot_r': (7.6, 0, 43.5), 'foot_l_rot': (180, 0, 0), 'foot_r_rot': (180, 0, 0),
    'knee_l': 190.0, 'knee_r': 170.0, 'knee_l_down': 0.0, 'knee_r_down': 0.0,
    'hand_l': (-17, 22, 40), 'hand_r': (17, 22, 40),
    'elbow_l': (-0.5, -0.2, 1.0), 'elbow_r': (0.5, -0.2, 1.0),
    'wrist_l': (0, 0, 0), 'wrist_r': (0, 0, 0),
    'break_r': 0.0, 'hug_w': 0.0,
}


SACH_Z = 52.0

# The embrace (16.3 to 18.8): where Unit-01 takes hold of the angel that has locked its arms round it. Each hand
# goes to one of the angel's upper arms, this share of the way from the angel's shoulder to its elbow, and its
# own joint stops this far short of that point (blocks): the angel's upper arms run from its shoulders on the
# ground ahead up past Unit-01's flanks, so the hands are down, out and a little ahead of their own shoulders, 60
# to 95% of an arm's length away, and the arms straighten as the trunk heaves up and fold as it is dragged down:
# it presses the angel's arms down to push itself free.
# Up to R65 the hands were sent to the angel's wrists, and those are clamped on Unit-01's own shoulders: 17 to 45%
# of an arm's length from their own shoulders (the left one behind its shoulder), arms folded shut, and as the
# trunk heaved under them each upper arm turned about its own length through half a turn and more (qa.py: 141
# frames over 100 degrees, up to 180; 144 degrees in one frame at 18.6). The owner saw it as the arms twisting
# while the angel shakes them.
EMBRACE_GRIP = 0.5
EMBRACE_BACK = 2.2
EMBRACE_HANDS = ((16.0, 19.0, 77.0), (-16.0, 19.0, 77.0))
EMBRACE_ELBOW = ((1.0, 0.2, -0.8), (-1.0, 0.2, -0.8))


def build():
    eva = Actor(EVA_DEFAULTS)
    ang = Actor(ANGEL_DEFAULTS)
    awakening(eva, ang)
    field(eva, ang)
    charge(eva, ang)
    wrench(eva, ang)
    flight(eva, ang)
    leap(eva, ang)
    pound(eva, ang)
    embrace(eva, ang)
    aftermath(eva, ang)
    return eva, ang


def step(actor, foot, t0, t1, p0, p1, h0, h1, lift=2.5, pitch0=0.0, roll=0.0):
    """One step: planted at p0 until t0, peels off upward, travels, drops vertically onto p1 at t1."""
    p0, p1 = np.asarray(p0, float), np.asarray(p1, float)
    d = t1 - t0
    up = np.array([0, 1.0, 0])
    ch = actor.rig.ch(foot)
    ch.key(t0, p0, ease='flat')
    ch.key(t0 + 0.14 * d, p0 + 0.03 * (p1 - p0) + up * lift * 0.4)
    ch.key(t0 + 0.42 * d, p0 + 0.42 * (p1 - p0) + up * lift)
    ch.key(t0 + 0.74 * d, p0 + 0.93 * (p1 - p0) + up * lift * 0.62)
    ch.key(t0 + 0.9 * d, p0 + 0.995 * (p1 - p0) + up * lift * 0.16)
    ch.key(t1, p1, ease='flat')
    r = actor.rig.ch(foot + '_rot')
    r.key(t0, (h0, pitch0, roll), ease='flat')
    r.key(t0 + 0.14 * d, (h0, min(pitch0, -14), roll))
    r.key(t0 + 0.42 * d, (h0 + (h1 - h0) * 0.4, -8, roll))
    r.key(t0 + 0.74 * d, (h0 + (h1 - h0) * 0.9, 4, roll))
    r.key(t1, (h1, 0, roll), ease='flat')


# --------------------------------------------------------------- 0.0 - 1.6
def awakening(eva, ang):
    stance = dict(foot_l=(5.4, 0, 4.0), foot_r=(-5.4, 0, 1.2), foot_l_rot=(8, 0, 0), foot_r_rot=(-8, 0, 0),
                  knee_l=12.0, knee_r=-12.0)
    eva.key(0.0, ease='flat', hip=(0, 35.0, 0.2), pelvis_rot=(0, 8, 0), chest=(0, 22, 0), head=(0, 30, 0),
            hand_l=(7.0, 27.0, 6.0), hand_r=(-7.0, 27.0, 6.0), elbow_l=(0.5, -0.2, -1.0), elbow_r=(-0.5, -0.2, -1.0),
            shoulder_l=(-3, 10), shoulder_r=(-3, 10), jaw=0.0, **stance)
    # a convulsion runs up the body before the scream
    eva.key(0.42, hip=(0, 33.9, 0.0), pelvis_rot=(0, 14, 0), chest=(0, 30, 0), head=(0, 18, 0),
            hand_l=(6.6, 25.6, 6.8), hand_r=(-6.6, 25.6, 6.8), shoulder_l=(6, 12), shoulder_r=(6, 12), jaw=6.0)
    # roar at the sky: chest thrown open, head back, arms hanging back with fists
    eva.key(0.88, hip=(0, 33.2, -1.0), pelvis_rot=(0, -2, 0), chest=(0, -24, 0), head=(0, -44, 0), jaw=46.0,
            hand_l=(18.5, 32.5, -3.0), hand_r=(-18.5, 32.5, -3.0), elbow_l=(0.5, -1.0, -0.6), elbow_r=(-0.5, -1.0, -0.6),
            shoulder_l=(10, -14), shoulder_r=(10, -14), wrist_l=(-34, 0, 0), wrist_r=(-34, 0, 0))
    eva.key(1.30, hip=(0, 33.0, -0.9), pelvis_rot=(0, -1, 0), chest=(0, -21, 0), head=(0, -40, 3), jaw=42.0,
            hand_l=(18.8, 32.0, -2.6), hand_r=(-18.6, 32.3, -2.8), shoulder_l=(9, -12), shoulder_r=(9, -12))
    # it finds the angel: head snaps level, hands come up, weight drops
    eva.key(1.62, hip=(0, 33.2, 0.4), pelvis_rot=(0, 14, 0), chest=(0, 8, 0), head=(0, -6, 0), jaw=12.0,
            hand_l=(8.0, 34.5, 9.0), hand_r=(-8.0, 34.5, 9.0), elbow_l=(0.8, -0.6, -0.3), elbow_r=(-0.8, -0.6, -0.3),
            shoulder_l=(2, 6), shoulder_r=(2, 6), wrist_l=(-12, 0, 0), wrist_r=(-12, 0, 0))
    sach = dict(foot_l=(-7.6, 0, SACH_Z + 1.5), foot_r=(7.6, 0, SACH_Z + 1.5))
    ang.key(0.0, hip=(0, 34.2, SACH_Z), pelvis_rot=(180, 4, 0), chest=(0, 6, 0), head=(0, 2, 0),
            hand_l=(-16, 21, SACH_Z - 2), hand_r=(16, 21, SACH_Z - 2), **sach)
    ang.key(0.9, hip=(0, 34.0, SACH_Z + 0.3), pelvis_rot=(180, 2, 0), chest=(0, 3, 0), head=(0, -4, 0),
            hand_l=(-17, 22, SACH_Z - 2.5), hand_r=(17, 22, SACH_Z - 2.5))


# --------------------------------------------------------------- 1.6 - 5.0
def field_x(t):
    """Half width of the tear the client draws at the field's centre height."""
    return 13.0 * anim.smooth((t - 3.0) / 2.0)


def field(eva, ang):
    zf = FIELD_Z - 0.6
    # lunge: the left foot drives forward as the hands hit the field
    step(eva, 'foot_l', 1.62, 1.98, (5.4, 0, 4.0), (5.8, 0, 8.0), 8, 6, lift=2.0)
    eva.key(1.62, foot_r=(-5.4, 0, 1.2), foot_r_rot=(-8, 0, 0))
    # the rear foot pushes back into a long brace
    step(eva, 'foot_r', 1.70, 2.06, (-5.4, 0, 1.2), (-6.0, 0, -11.5), -8, -10, lift=1.4)
    eva.key(2.3, foot_r_rot=(-10, -20, 0))
    contact_l, contact_r = (6.5, 43.0, zf), (-6.5, 43.0, zf)
    eva.key(1.98, hip=(0, 31.2, -1.6), pelvis_rot=(0, 22, 0), chest=(0, 12, 0), head=(0, -12, 0), jaw=22.0,
            hand_l=(contact_l, 'fast'), hand_r=(contact_r, 'fast'),
            elbow_l=(0.8, -0.7, -0.2), elbow_r=(-0.8, -0.7, -0.2), wrist_l=(-30, 0, 0), wrist_r=(-30, 0, 0))
    eva.key(2.2, hip=(0, 30.8, -2.4), pelvis_rot=(0, 23, 0), chest=(0, 13, 0), head=(0, -14, 0), jaw=16.0,
            hand_l=contact_l, hand_r=contact_r)
    # second pulse: sink back, then drive the shoulders in
    eva.key(2.5, hip=(0, 31.4, -3.4), pelvis_rot=(0, 19, 0), chest=(0, 9, 0), head=(0, -18, 0), jaw=10.0,
            hand_l=contact_l, hand_r=contact_r)
    eva.key(2.66, hip=(0, 30.4, -1.6), pelvis_rot=(0, 25, 0), chest=(0, 17, 0), head=(0, -6, 0), jaw=30.0,
            shoulder_l=(0, 12), shoulder_r=(0, 12))
    eva.key(2.95, hip=(0, 30.6, -2.0), pelvis_rot=(0, 24, 0), chest=(0, 15, 0), head=(0, -10, 0), jaw=18.0,
            hand_l=contact_l, hand_r=contact_r)
    # claws work to the seam at the centre
    seam_l, seam_r = (2.4, 41.5, zf), (-2.4, 41.5, zf)
    eva.key(3.45, hand_l=seam_l, hand_r=seam_r, elbow_l=(1.0, -0.4, 0.1), elbow_r=(-1.0, -0.4, 0.1),
            hip=(0, 30.6, -1.2), pelvis_rot=(0, 24, 0), chest=(0, 16, 0), head=(0, -8, 0),
            wrist_l=(-28, 12, 0), wrist_r=(-28, 12, 0), shoulder_l=(2, 16), shoulder_r=(2, 16))
    # the rear foot steps up square for the pull
    step(eva, 'foot_r', 3.48, 3.92, (-6.0, 0, -11.5), (-7.2, 0, 5.5), -10, -12, lift=2.4, pitch0=-20)
    eva.key(3.48, foot_l=(5.8, 0, 8.0))
    for t in (3.75, 4.0, 4.25, 4.5, 4.75):
        x = max(2.4, field_x(t) + 1.2)
        eva.key(t, hand_l=(x, 41.5, zf), hand_r=(-x, 41.5, zf))
    eva.key(3.75, hip=(0, 30.2, 0.4), pelvis_rot=(0, 20, 0), chest=(0, 10, 0), head=(0, -6, 0), jaw=22.0,
            shoulder_l=(4, 2), shoulder_r=(4, 2))
    eva.key(4.4, hip=(0, 29.8, 1.6), pelvis_rot=(0, 15, 0), chest=(0, 4, 0), head=(0, -12, 0), jaw=36.0,
            elbow_l=(0.6, -0.8, -0.6), elbow_r=(-0.6, -0.8, -0.6), shoulder_l=(6, -10), shoulder_r=(6, -10))
    eva.key(4.95, hip=(0, 31.0, 2.4), pelvis_rot=(0, 6, 0), chest=(0, -12, 0), head=(0, -24, 0), jaw=42.0,
            hand_l=(17.5, 42.0, 15.5), hand_r=(-17.5, 42.0, 15.5), shoulder_l=(9, -16), shoulder_r=(9, -16),
            wrist_l=(-30, 0, 0), wrist_r=(-30, 0, 0))
    # Sachiel flinches at the shove and steps back as its field fails
    ang.key(2.6, hip=(0, 34.0, SACH_Z + 0.3), pelvis_rot=(180, 2, 0), chest=(0, 3, 0), head=(0, -4, 0))
    ang.key(2.82, hip=(0, 34.1, SACH_Z + 1.0), pelvis_rot=(180, -4, 0), chest=(0, -6, 0), head=(0, -10, 0))
    ang.key(3.7, hip=(0, 33.9, SACH_Z + 0.8), pelvis_rot=(180, 0, 0), chest=(0, 0, 0), head=(0, -4, 0),
            hand_l=(-18, 24, SACH_Z - 3), hand_r=(18, 24, SACH_Z - 3))
    step(ang, 'foot_r', 4.05, 4.45, (7.6, 0, SACH_Z + 1.5), (8.4, 0, SACH_Z + 5.0), 180, 176, lift=1.8)
    ang.key(4.9, hip=(0, 33.2, SACH_Z + 2.6), pelvis_rot=(180, 8, 0), chest=(0, 10, 0), head=(0, 6, 0),
            hand_l=(-15, 34, SACH_Z - 5), hand_r=(15, 34, SACH_Z - 5), elbow_l=(-0.8, -0.5, 0.5), elbow_r=(0.8, -0.5, 0.5))


# =============================================================== the beats (R66)
# The owner, 2026-12-04: Sachiel's first blow was a pitiful slow motion; every blow of the scene is to have force.
# Each blow is now wound up, thrown in a few frames and met by a body that gives way under it, and the clip holds
# still on the hit for a moment (HITSTOPS). All later times in the game (sounds, dust, the core's cracks) are read
# from these through the clip's "beats_r66".
T_CATCH = 6.14      # Sachiel's left claw comes down into Unit-01's hands
T_SNAP = 7.58       # the forearm it holds breaks at the elbow
T_KICK = 8.18       # the push kick lands in the belly
T_SLAM = 8.84       # Sachiel's back hits the ground
T_OFF = 9.16        # Unit-01's feet leave the ground
T_LAND = 10.02      # its knees come down astride Sachiel
BLOWS = (10.10, 10.84, 11.36, 11.78, 12.16, 12.52, 13.78)   # the first as it lands, the last breaks the core
T_ROAR = 14.55
T_WRAP = 15.50      # Sachiel's arms are locked round it
DEATH = 18.6
# The owner, 2026-12-07: one more roar after the execution. Unit-01 has got up before the cross; it draws itself in,
# roars at the sky and lets go. What came after 22.8 comes AFTER seconds later, so it ends in the same pose.
T_LAST_ROAR = 23.30
LAST_ROAR_END = 24.45
AFTER = 1.7

# (time, held this long, caught up over this long): the scene stands still on a hit and springs out of it.
HITSTOPS = ((T_CATCH, 0.10, 0.22), (T_SNAP, 0.07, 0.20), (T_KICK, 0.09, 0.20), (T_SLAM, 0.07, 0.18),
            (BLOWS[0], 0.10, 0.20), (BLOWS[1], 0.06, 0.14), (BLOWS[2], 0.05, 0.12), (BLOWS[3], 0.05, 0.12),
            (BLOWS[4], 0.05, 0.12), (BLOWS[5], 0.05, 0.12), (BLOWS[6], 0.14, 0.30))


def warp(t):
    """Clip time -> the time the keys below are written in."""
    for at, held, caught in HITSTOPS:
        if at <= t < at + held:
            return at
        if at + held <= t < at + held + caught:
            u = (t - at - held) / caught
            k = caught / (held + caught)
            return at + (held + caught) * ((2 - k) * u + (k - 1) * u * u)
    return t


# --------------------------------------------------------------- 5.0 - 6.14 the charge and Sachiel's claw
# Sachiel gives ground as its field fails and rears with its left claw (the camera's side) drawn right back over
# its shoulder; it comes down in 0.18 s with a stamp of the left foot and the trunk thrown after it, the arm all but
# straight (28 of its 36 blocks) on the hands Unit-01 throws up as its second bound lands.
CATCH_HAND = (-3.5, 55.0, 25.5)


def charge(eva, ang):
    # coil low behind the torn field
    eva.key(5.3, hip=(0, 29.2, 1.8), pelvis_rot=(0, 30, 0), chest=(0, 16, 0), head=(0, -24, 0), jaw=20.0,
            hand_l=(9.5, 25.0, -4.0), hand_r=(-9.5, 25.0, -4.0), elbow_l=(0.5, 0.2, -1.0), elbow_r=(-0.5, 0.2, -1.0),
            shoulder_l=(2, -8), shoulder_r=(2, -8), wrist_l=(-10, 0, 0), wrist_r=(-10, 0, 0))
    eva.key(5.3, foot_l=(5.8, 0, 8.0), foot_r=(-7.2, 0, 5.5))
    step(eva, 'foot_r', 5.30, 5.64, (-7.2, 0, 5.5), (-6.6, 0, 13.5), -12, -8, lift=3.6)
    step(eva, 'foot_l', 5.60, 6.00, (5.8, 0, 8.0), (5.6, 0, 26.5), 6, 6, lift=4.2)
    eva.key(5.52, hip=(0, 31.6, 7.6), pelvis_rot=(0, 30, 0), chest=(0, 12, 0), head=(0, -24, 0),
            hand_l=(8.5, 31.0, 16.0), hand_r=(-9.5, 27.0, 2.0))
    eva.key(5.82, hip=(0, 32.6, 14.6), pelvis_rot=(0, 24, 0), chest=(0, 4, 0), head=(0, -30, 0), jaw=30.0,
            hand_l=(9.5, 34.0, 16.0), hand_r=(-8.0, 38.0, 22.0), elbow_l=(0.9, -0.5, -0.3), elbow_r=(-0.9, -0.5, -0.3))
    # the claw is coming: both hands thrown up over its head as the bound lands
    eva.key(6.02, hip=(0, 31.6, 17.9), pelvis_rot=(0, 16, 0), chest=(0, -6, 0), head=(-6, -34, 0), jaw=38.0,
            hand_l=((-5.4, 53.5, 25.6), 'fast'), hand_r=((-4.6, 50.5, 23.6), 'fast'),
            elbow_l=(0.6, -1.0, -0.2), elbow_r=(-1.0, -0.5, -0.1), shoulder_l=(10, 6), shoulder_r=(10, 6),
            wrist_l=(-34, 0, 0), wrist_r=(-34, 0, 0))
    eva.key(T_CATCH, hip=(0, 30.6, 19.0), pelvis_rot=(0, 12, 0), chest=(0, -8, 0), head=(-8, -28, 0), jaw=30.0)
    # Sachiel: two steps back as it rears
    step(ang, 'foot_l', 4.98, 5.30, (-7.6, 0, SACH_Z + 1.5), (-7.4, 0, SACH_Z + 9.5), 180, 184, lift=1.8)
    step(ang, 'foot_r', 5.28, 5.60, (8.4, 0, SACH_Z + 5.0), (8.6, 0, SACH_Z + 12.5), 176, 186, lift=1.8)
    ang.key(5.25, hip=(0.2, 33.8, SACH_Z + 5.6), pelvis_rot=(184, 2, 0), chest=(6, 2, 0), head=(-4, 0, 0),
            hand_l=(-18, 46, SACH_Z + 2), hand_r=(15, 33, SACH_Z - 4), elbow_l=(-0.9, -0.2, 0.5), elbow_r=(0.8, -0.5, 0.5))
    ang.key(5.62, hip=(0.6, 35.0, SACH_Z + 9.2), pelvis_rot=(190, -8, 3), chest=(18, -12, 0), head=(-10, -6, 0),
            hand_l=(-19, 80, SACH_Z + 12), hand_r=(14, 36, SACH_Z - 4), elbow_l=(-0.9, 0.2, 0.4))
    # the coil: right back, weight on the rear foot, for a quarter of a second
    ang.key(5.92, hip=(0.8, 34.6, SACH_Z + 10.4), pelvis_rot=(194, -14, 4), chest=(26, -18, 0), head=(-14, -10, 0),
            hand_l=(-17, 84, SACH_Z + 20), hand_r=(13, 38, SACH_Z - 5), ease='flat')
    ang.key(5.97, hip=(0.8, 34.7, SACH_Z + 10.5), hand_l=(-17, 84.4, SACH_Z + 20.6))
    # the blow: over the top and down, the left foot stamped in under it
    step(ang, 'foot_l', 5.97, 6.12, (-7.4, 0, SACH_Z + 9.5), (-7.2, 0, SACH_Z + 5.0), 184, 176, lift=2.2)
    ang.key(6.05, hand_l=(-15, 84, SACH_Z - 4), chest=(8, -6, 0), pelvis_rot=(186, -2, 2))
    ang.key(T_CATCH, hip=((-0.4, 33.0, SACH_Z + 9.4), 'fast'), pelvis_rot=((174, 9, -3), 'fast'), chest=((-18, 7, 0), 'fast'),
            head=(8, -6, 0), hand_l=(CATCH_HAND, 'fast'), elbow_l=(-0.7, 0.7, 0.2),
            hand_r=(18, 30, SACH_Z + 12), elbow_r=(0.8, 0.2, 0.6))


# --------------------------------------------------------------- 6.14 - 8.18 the catch, the break and the kick
def wrench(eva, ang):
    # (Unit-01's hands are on Sachiel's left forearm from the catch: see eva_contacts.)
    # the blow drives it down and back: both feet skid, the hips sink almost to the knees
    eva.key(T_CATCH, foot_l=(5.6, 0, 26.5), foot_r=(-6.6, 0, 13.5), foot_l_rot=(6, 0, 0), foot_r_rot=(-8, 0, 0), ease='fast')
    eva.key(6.40, foot_l=(5.6, 0, 24.7), foot_r=(-6.8, 0, 11.6), foot_l_rot=(6, 0, 0), foot_r_rot=(-10, 0, 0), ease='flat')
    eva.key(6.34, hip=(0, 27.2, 17.9), pelvis_rot=(0, 14, 0), chest=(0, -2, 0), head=(-8, -16, 0), jaw=34.0)
    eva.key(6.62, hip=(0, 24.4, 17.2), pelvis_rot=(0, 18, 0), chest=(0, 5, 0), head=(-10, -6, 0), jaw=22.0,
            knee_l=14.0, knee_r=-16.0)
    eva.key(6.90, hip=(0, 24.8, 17.3), pelvis_rot=(0, 17, 0), chest=(0, 3, 0), head=(-8, -10, 0), jaw=28.0, ease='flat')
    # it roars and heaves the claw back up
    eva.key(7.15, hip=((0, 33.0, 19.2), 'fast'), pelvis_rot=(0, 4, 0), chest=((0, -14, 0), 'fast'), head=(0, -32, 0), jaw=46.0,
            knee_l=8.0, knee_r=-10.0)
    # then turns under it and hauls it down across its body to the right hip, the arm stretched taut
    eva.key(7.32, hip=(-0.6, 31.0, 18.8), pelvis_rot=(-10, 2, -2), chest=(-16, -6, -3), head=(-6, -16, 0), jaw=40.0)
    eva.key(7.52, hip=(-1.4, 28.8, 17.6), pelvis_rot=(-20, 4, -4), chest=(-26, 8, -6), head=(-14, 2, 0), jaw=36.0)
    # the break: one jerk of the whole trunk
    eva.key(T_SNAP, hip=((-1.8, 27.8, 16.9), 'fast'), pelvis_rot=((-27, 6, -5), 'fast'), chest=((-40, 12, -8), 'fast'),
            head=(-18, 6, 0), jaw=44.0)
    eva.key(7.80, hip=(-1.0, 29.6, 18.6), pelvis_rot=(-14, 2, -2), chest=(-18, 4, -3), head=(-6, -4, 0), jaw=30.0)
    # chamber the left knee high, still holding the broken arm in the right hand, and drag the angel onto the kick
    eva.key(7.84, foot_l=(5.6, 0, 24.7), foot_l_rot=(6, 0, 0))
    eva.key(7.88, knee_l_down=0.0)
    eva.key(8.02, foot_l=(4.3, 13.3, 33.9), foot_l_rot=(4, 10, 0), knee_l=0.0, knee_l_down=1.0)
    eva.key(8.02, hip=(-0.6, 32.4, 18.2), pelvis_rot=(-8, -14, 0), chest=(-10, 4, 0), head=(-4, -4, 0), jaw=30.0)
    # the kick: flat-footed into the belly, knee still bent ...
    eva.key(T_KICK, foot_l=((2.0, 36.5, 45.2), 'fast'), foot_l_rot=(0, 72, 0), knee_l_down=3.0)
    eva.key(T_KICK, hip=((0.2, 33.4, 19.8), 'fast'), pelvis_rot=((-4, -24, 0), 'fast'), chest=(0, 10, 0), head=(0, 8, 0), jaw=40.0,
            hand_l=(13.0, 38.0, 19.0), elbow_l=(0.8, -0.6, -0.3))
    # ... and the leg driven straight through it
    eva.key(8.30, foot_l=((2.0, 37.5, 54.2), 'fast'), foot_l_rot=(0, 70, 0))
    eva.key(T_KICK + 0.05, hand_r=(-12.6, 29.5, 23.0), elbow_r=(-0.9, -0.3, -0.3))
    eva.key(8.30, hip=(0.4, 32.6, 21.2), pelvis_rot=(-2, -30, 0), chest=(0, 16, 0), head=(0, 12, 0),
            hand_l=(14.0, 40.0, 17.0), hand_r=(-14.0, 36.0, 15.0), elbow_r=(-0.8, -0.6, -0.3))
    eva.key(8.52, foot_l=(4.0, 14.0, 35.0), foot_l_rot=(2, 0, 0), knee_l_down=1.0)
    eva.key(8.70, knee_l_down=0.0)
    eva.key(8.70, foot_l=(5.0, 0, 29.0), foot_l_rot=(6, 0, 0), ease='flat')
    eva.key(8.52, hip=(0.2, 32.8, 23.4), pelvis_rot=(0, -10, 0), chest=(0, 6, 0), head=(0, 0, 0), jaw=24.0)
    eva.key(8.70, hip=(0, 31.6, 23.6), pelvis_rot=(0, 10, 0), chest=(0, 6, 0), head=(0, -12, 0), jaw=12.0,
            hand_l=(9.5, 31.0, 28.0), hand_r=(-9.5, 31.0, 25.0), elbow_l=(0.5, -0.3, -1.0), elbow_r=(-0.5, -0.3, -1.0))

    # Sachiel: all its weight on the caught arm
    ang.key(6.34, hip=(-0.4, 32.2, SACH_Z + 8.8), pelvis_rot=(174, 14, -3), chest=(-18, 12, 0), head=(8, -10, 0),
            hand_l=(-3.5, 50.0, 24.4))
    ang.key(6.62, hip=(-0.4, 31.4, SACH_Z + 8.3), pelvis_rot=(174, 18, -4), chest=(-18, 15, 0), head=(8, -14, 0),
            hand_l=(-3.5, 46.5, 23.4), hand_r=(24, 40, SACH_Z + 13), elbow_r=(0.9, 0.2, 0.4))
    # its right claw rises for a second blow
    ang.key(6.90, hip=(-0.4, 31.5, SACH_Z + 8.4), pelvis_rot=(174, 17, -4), chest=(-16, 14, 0), head=(8, -12, 0),
            hand_l=(-3.5, 47.0, 23.6), hand_r=(24, 66, SACH_Z + 12), ease='flat')
    # heaved back upright
    ang.key(7.15, hip=(-0.2, 33.6, SACH_Z + 8.0), pelvis_rot=(178, 0, -2), chest=((-8, -4, 0), 'fast'), head=(4, -16, 0),
            hand_l=((-4.0, 57.0, 26.5), 'fast'), elbow_l=(-0.8, 0.5, 0.3), hand_r=(24, 50, SACH_Z + 4))
    # dragged down and in by the arm, one stumbling step
    step(ang, 'foot_l', 7.22, 7.50, (-7.2, 0, SACH_Z + 5.0), (-8.6, 0, SACH_Z - 0.5), 176, 172, lift=1.6)
    ang.key(7.32, hip=(-0.8, 32.8, SACH_Z + 8.6), pelvis_rot=(175, 10, -5), chest=(-18, 6, 0), head=(8, -14, 0),
            hand_l=(-8.0, 47.0, 21.5), hand_r=(19, 40, SACH_Z + 12))
    ang.key(7.52, hip=(-1.5, 31.8, SACH_Z + 6.8), pelvis_rot=(172, 16, -8), chest=(-24, 10, 0), head=(10, -18, 0),
            hand_l=(-13.0, 32.0, 15.8), elbow_l=(-0.2, -1.0, -0.2), hand_r=(18, 34, SACH_Z + 10))
    # the break: the strut it was leaning on gives way.  The arm is turned over and buckles upward at the elbow, the
    # wrist still in Unit-01's hands, and the body falls in after it
    ang.key(7.55, elbow_l=(-1.0, 0.0, 0.0))
    ang.key(T_SNAP, hip=((-1.9, 30.6, SACH_Z + 3.4), 'fast'), pelvis_rot=((171, 23, -9), 'fast'), chest=((-26, 14, 0), 'fast'),
            head=(10, -24, 0), hand_l=((-13.5, 31.0, 16.6), 'fast'), elbow_l=(-0.3, 1.0, 0.2))
    ang.key(7.66, hip=(-1.8, 30.2, SACH_Z + 1.6), pelvis_rot=(172, 25, -9), chest=(-24, 14, 0), head=(8, -30, 0),
            hand_l=(-13.5, 31.0, 17.0))
    # it reels: head thrown back, the right arm flung wide, held by the broken one
    ang.key(7.80, hip=(-0.8, 33.2, SACH_Z + 3.2), pelvis_rot=(176, 4, -4), chest=(-10, -14, 0), head=(0, -36, 0),
            hand_l=(-11.5, 34.0, 31.0), hand_r=(27, 50, SACH_Z + 4), elbow_r=(0.9, 0.3, 0.2))
    # dragged two stumbling steps in, upright enough to take the foot in the belly
    step(ang, 'foot_r', 7.64, 7.92, (8.6, 0, SACH_Z + 12.5), (7.4, 0, SACH_Z + 1.0), 186, 180, lift=2.0)
    step(ang, 'foot_l', 7.90, 8.12, (-8.6, 0, SACH_Z - 0.5), (-7.2, 0, SACH_Z - 4.5), 172, 186, lift=1.6)
    ang.key(8.02, hip=(0, 32.4, SACH_Z - 1.4), pelvis_rot=(180, 14, -6), chest=(4, 10, 0), head=(4, 6, 0),
            hand_l=(-12.5, 29.0, 24.0), hand_r=(17, 30, SACH_Z - 10), elbow_r=(0.5, -0.2, 1.0))
    ang.key(T_KICK, hip=(0, 32.6, SACH_Z - 2.0), pelvis_rot=(180, 10, -4), chest=(0, 8, 0), head=(0, 10, 0),
            hand_l=(-13.0, 29.0, 24.5))


# --------------------------------------------------------------- 8.18 - 9.2 Sachiel kicked off its feet
LIE_Z = 66.0
# where the broken left arm's hand lies, the arm flung straight out from the shoulder over the ground
LIMP_L = (-42.0, 2.6, 74.0)


def flight(eva, ang):
    # folded over the foot, carried on it, then gone: on its back 0.58 s after the foot is through, and it bounces
    ang.key(8.24, hip=(0, 33.2, SACH_Z + 1.2), pelvis_rot=(180, 26, 0), chest=(0, 26, 0), head=(0, 30, 0),
            hand_l=(-14, 27, 38), hand_r=(15, 34, 36), elbow_l=(-0.6, 0.2, 0.8), elbow_r=(0.6, 0.2, 0.8))
    ang.key(8.30, hip=(0, 35.6, SACH_Z + 6.6), pelvis_rot=(180, 12, 0), chest=(0, 24, 0), head=(0, 28, 0))
    ang.key(8.48, hip=(0, 35.0, SACH_Z + 11.4), pelvis_rot=(180, -40, 2), chest=(0, -6, 0), head=(0, 12, 0),
            hand_l=(-22, 44, 52), hand_r=(22, 46, 52))
    ang.key(8.68, hip=(0, 22.0, LIE_Z - 1.2), pelvis_rot=(180, -72, -4), chest=(0, -10, 0), head=(0, -4, 0),
            hand_l=(-27, 36, 63), hand_r=(27, 34, 62))
    ang.key(8.68, elbow_l=(-0.6, 0.2, 0.8))
    ang.key(T_SLAM, hip=((0, 4.6, LIE_Z - 0.2), 'fast'), pelvis_rot=((180, -90, 0), 'fast'), chest=(0, -8, 0), head=(0, -18, 0),
            hand_l=(-35, 6, 80), hand_r=(26, 10, 75), elbow_l=(-0.5, 0.25, -1.0))
    ang.key(8.99, hip=(0, 8.4, LIE_Z + 0.5), pelvis_rot=(180, -84, 0), chest=(0, 7, 0), head=(0, 14, 0),
            hand_l=(-40, 8, 76), hand_r=(25, 6, 76))
    ang.key(9.18, hip=(0, 4.6, LIE_Z + 0.8), pelvis_rot=(180, -90, 0), chest=(0, 0, 0), head=(0, -6, 0),
            hand_l=LIMP_L, hand_r=(24, 3.5, 74), elbow_l=(-0.4, 0.06, -1.0), elbow_r=(0.8, 1.0, 0.2), ease='flat')
    # legs: torn off the ground, thrown up ahead of it, slapped down straight out. The ankles go where the fall puts
    # them; each foot is pitched to its shin's rest there (toes up as it lies) and the knees point up.
    ang.key(8.22, foot_l=(-7.2, 0, SACH_Z - 4.5), foot_r=(7.4, 0, SACH_Z + 1.0), foot_l_rot=(186, 0, 0), foot_r_rot=(180, 0, 0),
            knee_l_down=-1.0, knee_r_down=-1.0)
    ang.key(8.32, foot_l=(-7.4, 4.5, SACH_Z - 1.5), foot_r=(7.6, 5.5, SACH_Z + 3.0), foot_l_rot=(186, 2, 0), foot_r_rot=(176, -12, 0))
    ang.key(8.50, foot_l=(-8.6, 23.0, 46.5), foot_r=(8.9, 26.0, 48.0), foot_l_rot=(186, 52, 0), foot_r_rot=(176, 60, 0),
            knee_l_down=1.0, knee_r_down=1.0)
    ang.key(8.68, foot_l=(-8.6, 26.0, 41.0), foot_r=(9.0, 28.0, 42.5), foot_l_rot=(186, 76, 0), foot_r_rot=(176, 78, 0))
    ang.key(T_SLAM, foot_l=(-10.0, 13.0, 36.2), foot_r=(10.2, 15.0, 37.0), foot_l_rot=(186, 84, 0), foot_r_rot=(176, 83, 0),
            knee_l_down=2.5, knee_r_down=2.5)
    ang.key(9.02, foot_l=(-11.0, 4.4, 35.4), foot_r=(11.0, 5.2, 35.6), foot_l_rot=(186, 66, 0), foot_r_rot=(176, 66, 0))
    ang.key(9.18, foot_l=(-11.5, 1.9, 35.2), foot_r=(11.5, 1.9, 35.2), foot_l_rot=(186, 61, 0), foot_r_rot=(176, 61, 0),
            knee_l_down=3.0, knee_r_down=3.0, ease='flat')
    # it tries to rise as Unit-01 comes down on it
    ang.key(9.55, hip=(0, 4.6, LIE_Z + 0.8), pelvis_rot=(180, -90, 0), chest=(0, 0, 0), head=(0, -4, 0),
            hand_l=LIMP_L, hand_r=(24, 3.5, 74), ease='flat')
    ang.key(9.92, hip=(0, 4.8, LIE_Z + 0.8), pelvis_rot=(180, -88, 0), chest=(0, 16, 0), head=(0, 24, 0),
            hand_r=(20, 20, 70), elbow_r=(0.9, 0.6, 0.2))


# --------------------------------------------------------------- 8.7 - 10.1 the leap
KNEEL_Z = 68.0


def leap(eva, ang):
    # one stride after the kick, straight into the crouch
    step(eva, 'foot_r', 8.66, 8.94, (-6.8, 0, 11.6), (-6.0, 0, 30.5), -10, -8, lift=3.2)
    eva.key(8.94, foot_l=(5.0, 0, 29.0), foot_l_rot=(6, 0, 0))
    eva.key(8.88, hip=(0, 30.4, 26.8), pelvis_rot=(0, 20, 0), chest=(0, 8, 0), head=(0, -20, 0),
            hand_l=(10.0, 28.0, 27.0), hand_r=(-10.0, 28.0, 29.0))
    # load: deep crouch, arms swung back
    eva.key(9.04, hip=(0, 24.0, 27.6), pelvis_rot=(0, 34, 0), chest=(0, 14, 0), head=(0, -30, 0), jaw=20.0,
            hand_l=(11.0, 23.0, 22.0), hand_r=(-11.0, 23.0, 22.0), elbow_l=(1.0, 0.3, -0.3), elbow_r=(-1.0, 0.3, -0.3),
            foot_l=(5.0, 0, 29.0), foot_r=(-6.0, 0, 30.5), foot_l_rot=(6, 0, 0), foot_r_rot=(-8, 0, 0))
    # drive: legs extend, arms whip up, feet leave the ground at T_OFF
    eva.key(9.09, hand_l=(11.0, 23.0, 36.0), hand_r=(-11.0, 23.0, 36.0))
    eva.key(9.13, hand_l=(9.5, 38.0, 49.0), hand_r=(-9.5, 38.0, 49.0))
    eva.key(T_OFF, hip=((0, 36.6, 33.6), 'fast'), pelvis_rot=(0, 18, 0), chest=(0, 0, 0), head=(0, -20, 0), jaw=34.0,
            hand_l=(9.0, 54.0, 50.0), hand_r=(-9.0, 54.0, 50.0), elbow_l=(1.0, -0.2, -0.2), elbow_r=(-1.0, -0.2, -0.2))
    eva.key(9.24, hand_l=(7.5, 70.0, 46.0), hand_r=(-7.5, 70.0, 46.0))
    eva.key(T_OFF - 0.02, foot_l=(5.0, 0, 29.0), foot_r=(-6.0, 0, 30.5), foot_l_rot=(6, -26, 0), foot_r_rot=(-8, -26, 0))
    # flight: knees drawn up under it, both fists high over its head, the back arched
    eva.key(9.36, hip=(0, 53.0, 44.5), pelvis_rot=(0, 4, 0), chest=(0, -10, 0), head=(0, -4, 0), jaw=40.0,
            hand_l=(6.0, 74.0, 43.0), hand_r=(-6.0, 74.0, 43.0),
            foot_l=(7.0, 32.0, 41.0), foot_r=(-7.0, 31.0, 39.5), foot_l_rot=(8, -30, 0), foot_r_rot=(-8, -30, 0))
    eva.key(9.58, hip=(0, 59.0, 55.0), pelvis_rot=(0, -2, 0), chest=(0, -18, 0), head=(0, 8, 0), jaw=46.0,
            hand_l=(3.0, 80.0, 50.0), hand_r=(-3.0, 80.0, 50.0), elbow_l=(1.0, 0.0, -0.4), elbow_r=(-1.0, 0.0, -0.4),
            foot_l=(9.0, 39.0, 46.0), foot_r=(-9.0, 38.0, 45.0), foot_l_rot=(9, -50, 0), foot_r_rot=(-9, -50, 0),
            knee_l=10.0, knee_r=-10.0)
    # it comes down knees first, shins folded back under it
    k = kneel_controls()
    eva.key(9.84, hip=(0, 41.0, 63.6), pelvis_rot=(0, 4, 0), chest=(0, -16, 0), head=(0, 14, 0),
            foot_l=(12.6, 25.0, 50.0), foot_r=(-12.6, 25.0, 49.6), foot_l_rot=(10, -70, 0), foot_r_rot=(-10, -70, 0),
            knee_l_down=-1.2, knee_r_down=-1.2)
    eva.key(9.58, pound_w=0.0)
    eva.key(9.70, pound_w=1.0)
    eva.key(9.58, pound_l=(3.0, 70.0, -28.0), pound_r=(-3.0, 70.0, -28.0))
    eva.key(9.84, pound_l=(2.2, 57.0, -17.0), pound_r=(-2.2, 57.0, -17.0))
    eva.key(T_LAND, ease='fast', **k)
    eva.key(T_LAND, hip=((0, 17.4, KNEEL_Z), 'fast'), pelvis_rot=(0, 12, 0), chest=(0, 4, 0), head=(0, 18, 0), jaw=44.0,
            pound_l=(2.3, 28.0, 4.0), pound_r=(-2.3, 28.0, 4.0))
    eva.key(T_LAND + 0.3, ease='flat', **k)


def kneel_controls(z=KNEEL_Z, spread=12.5):
    """Knees on the ground either side of the angel's waist, shins flat behind, toes tucked."""
    return dict(foot_l=(spread + 0.6, 0, z - 16.2), foot_r=(-spread - 0.6, 0, z - 16.4),
                foot_l_rot=(10, -62, 0), foot_r_rot=(-10, -62, 0), knee_l=10.0, knee_r=-10.0,
                knee_l_down=-1.2, knee_r_down=-1.2)


# --------------------------------------------------------------- 10.1 - 15.5 ground and pound
# A fist stays on the core this long before it comes off: a blow that turns round in less than a frame is never
# drawn touching (contact.py measured every fist 1.0 to 1.7 blocks short).
DWELL = 0.05


def pound(eva, ang):
    """Hands are keyed relative to Sachiel's core (channels pound_l/pound_r, see contacts)."""
    both_up = ((2.2, 37.0, -11.0), (-2.2, 37.0, -11.0))
    # the knuckles are 0.3 to 0.5 under the hand's own point and the core's surface 0.6 over its point
    # (the lying body is not the same height on both sides of the core)
    both_hit = ((2.3, 0.9, -0.4), (-2.3, 0.55, -0.4))
    body_low = dict(hip=(0, 16.4, KNEEL_Z + 0.4), pelvis_rot=(0, 16, 0), chest=(0, 24, 0), head=(0, 20, 0))
    # the first blow is the landing itself: both fists from over the head as the knees strike
    eva.key(BLOWS[0] - 0.04, pound_l=(2.3, 15.5, 9.0), pound_r=(-2.3, 15.5, 9.0))
    eva.key(BLOWS[0], pound_l=(both_hit[0], 'fast'), pound_r=(both_hit[1], 'fast'),
            hip=((0, 16.0, KNEEL_Z + 0.8), 'fast'), pelvis_rot=((0, 22, 0), 'fast'), chest=((0, 34, 0), 'fast'), head=(0, 26, 0),
            jaw=46.0, elbow_l=(0.9, -0.3, -0.4), elbow_r=(-0.9, -0.3, -0.4))
    eva.key(BLOWS[0] + DWELL, pound_l=both_hit[0], pound_r=both_hit[1])
    plans = [  # (raise time, impact, kind)
        (None, BLOWS[0], 'landing'), (10.62, BLOWS[1], 'both'), (11.16, BLOWS[2], 'right'), (11.60, BLOWS[3], 'left'),
        (12.00, BLOWS[4], 'right'), (12.37, BLOWS[5], 'left'), (13.30, BLOWS[6], 'final')]
    for raise_t, hit, kind in plans:
        if kind == 'landing':
            pass
        elif kind in ('both', 'final'):
            up = both_up if kind == 'both' else ((1.6, 37.0, -19.0), (-1.6, 37.0, -19.0))
            eva.key(raise_t, ease='flat', pound_l=up[0], pound_r=up[1])
            eva.key(raise_t, elbow_l=(1.0, 0.1, -0.3), elbow_r=(-1.0, 0.1, -0.3))
            body_up = dict(hip=(0, 18.6 if kind == 'both' else 21.0, KNEEL_Z - 0.6), pelvis_rot=(0, -6 if kind == 'both' else -12, 0),
                           chest=(0, -22 if kind == 'both' else -32, 0), head=(0, 4 if kind == 'both' else -26, 0),
                           jaw=30.0 if kind == 'both' else 46.0, elbow_l=(0.7, 0.3, -0.6), elbow_r=(-0.7, 0.3, -0.6))
            if kind == 'final':
                # held at the top, roaring, the whole body drawn back like a bow
                eva.key(hit - 0.20, ease='flat', pound_l=(1.6, 37.6, -20.0), pound_r=(-1.6, 37.6, -20.0))
                eva.key(hit - 0.20, ease='flat', hip=(0, 21.4, KNEEL_Z - 1.0), pelvis_rot=(0, -14, 0), chest=(0, -35, 0),
                        head=(0, -8, 0), jaw=46.0)
            eva.key(hit - 0.06, pound_l=(2.3, 21.0, 6.5), pound_r=(-2.3, 21.0, 6.5))
            eva.key(hit, pound_l=(both_hit[0], 'fast'), pound_r=(both_hit[1], 'fast'))
            eva.key(hit + DWELL, pound_l=both_hit[0], pound_r=both_hit[1])
            body_hit = dict(hip=(0, 16.0 if kind == 'both' else 15.4, KNEEL_Z + 0.8), pelvis_rot=(0, 20 if kind == 'both' else 24, 0),
                            chest=(0, 32 if kind == 'both' else 38, 0), head=(0, 26, 0), jaw=40.0,
                            elbow_l=(0.9, -0.3, -0.4), elbow_r=(-0.9, -0.3, -0.4))
        else:
            s = 1 if kind == 'left' else -1
            strike = 'pound_l' if kind == 'left' else 'pound_r'
            brace = 'pound_r' if kind == 'left' else 'pound_l'
            land, lean = (s * 1.2, 1.4 if s > 0 else 1.9, -0.2), (-s * 4.2, -0.5, -3.0)
            eva.key(raise_t, ease='flat', **{strike: (s * 6.0, 33.0, -10.0), brace: (-s * 4.6, 6.0, -6.0)})
            eva.key(raise_t, elbow_l=(1.0, 0.1, -0.3), elbow_r=(-1.0, 0.1, -0.3))
            eva.key(hit - 0.06, **{strike: (s * 2.0, 21.0, 6.0)})
            eva.key(hit, **{strike: (land, 'fast'), brace: lean})
            eva.key(hit + DWELL, **{strike: land})
            body_up = dict(hip=(0, 18.2, KNEEL_Z - 0.4), pelvis_rot=(0, -2, -4 * s), chest=(s * 18, -14, 0), head=(s * 6, 6, 0),
                           jaw=32.0)
            body_hit = dict(hip=(0, 16.2, KNEEL_Z + 0.6), pelvis_rot=(0, 18, 4 * s), chest=(-s * 14, 28, 0), head=(-s * 4, 24, 0),
                            jaw=40.0)
        if kind != 'landing':
            eva.key(raise_t, ease='flat', **body_up)
            eva.key(hit, **{k: (v, 'fast') if k in ('hip', 'chest', 'pelvis_rot') else v for k, v in body_hit.items()})
        # recoil off the core.  A fist that strikes next goes up round the front of its shoulder (straight up it
        # would pass through the shoulder, the arm folded flat and its elbow turning over in a frame); one that
        # only braces the next blow stays low
        rec = hit + DWELL + 0.08
        nxt = plans[plans.index((raise_t, hit, kind)) + 1] if hit != BLOWS[-1] else None
        rising = {'both': 'lr', 'final': 'lr', 'left': 'l', 'right': 'r'}[nxt[2]] if nxt else ''
        for side, s in (('l', 1), ('r', -1)):
            if side not in rising or len(rising) == 2:
                eva.key(rec, **{'pound_' + side: (s * 2.7, 5.4, -1.0)})
            if side in rising:
                # a fist that only braced this blow starts up as the other lands
                off = hit if kind in ('left', 'right') and side != kind[0] else hit + DWELL
                eva.key(off + 0.5 * (nxt[0] - off), **{'pound_' + side: (s * (3.2 if len(rising) == 2 else 5.0), 20.0, 4.0)})
        eva.key(rec, **body_low)
    # after the last blow the fists stay ground into the broken core ...
    eva.key(14.20, pound_l=(2.6, 0.7, -0.8), pound_r=(-2.6, 0.7, -0.8), hip=(0, 16.0, KNEEL_Z + 0.6),
            pelvis_rot=(0, 18, 0), chest=(0, 28, 0), head=(0, 24, 0), jaw=24.0, ease='flat')
    # ... and it rears up off them and roars at the sky
    eva.key(14.30, pound_w=1.0)
    eva.key(T_ROAR, pound_w=0.0)
    eva.key(T_ROAR + 0.15, hip=(0, 20.0, KNEEL_Z - 1.2), pelvis_rot=(0, -4, 0), chest=(0, -26, 0), head=(0, -44, 0), jaw=46.0,
            hand_l=(18.0, 22.0, 60.0), hand_r=(-18.0, 22.0, 60.0), elbow_l=(0.5, -1.0, -0.6), elbow_r=(-0.5, -1.0, -0.6),
            shoulder_l=(10, -14), shoulder_r=(10, -14), wrist_l=(-34, 0, 0), wrist_r=(-34, 0, 0))
    eva.key(15.10, hip=(0, 19.8, KNEEL_Z - 1.0), pelvis_rot=(0, -3, 0), chest=(0, -23, 0), head=(0, -40, 3), jaw=42.0,
            hand_l=(18.4, 21.6, 60.6), hand_r=(-18.2, 21.8, 60.4), shoulder_l=(9, -12), shoulder_r=(9, -12))
    # Sachiel is driven into the ground under each blow and thrown up off it
    for hit in BLOWS:
        big = 1.7 if hit in (BLOWS[0], BLOWS[-1]) else 1.0
        ang.key(hit - 0.04, hip=(0, 4.6, LIE_Z + 0.8), pelvis_rot=(180, -90, 0), chest=(0, 0, 0), head=(0, -6, 0))
        ang.key(hit + 0.05, hip=(0, 3.9 - 0.3 * (big - 1), LIE_Z + 0.8), pelvis_rot=(180, -94, 0), chest=(0, 12 * big, 0),
                head=(0, 22 * big, 0))
        ang.key(hit + 0.22, hip=(0, 4.6, LIE_Z + 0.8), pelvis_rot=(180, -90, 0), chest=(0, 3, 0), head=(0, 4, 0))
    # the first blow smashes its lifted head and arm back down
    ang.key(BLOWS[0] + 0.07, hand_r=(26, 7, 75), elbow_r=(0.8, 1.0, 0.2))
    ang.key(BLOWS[0] + 0.28, hand_r=(24, 3.5, 74))
    # its right claw grabs at Unit-01's left forearm, then flails; the broken left arm only jerks
    ang.key(11.05, hand_r=(24, 3.5, 74))
    ang.key(11.60, hand_r=(14, 20, 70), elbow_r=(1.0, 0.2, 0.3))
    ang.key(12.30, hand_r=(12, 22, 68))
    ang.key(13.00, hand_r=(22, 6, 74), elbow_r=(0.8, 1.0, 0.2))
    for hit in BLOWS:
        # thrown up off the ground with the body and dropped again
        ang.key(hit + 0.02, hand_l=LIMP_L)
        ang.key(hit + 0.12, hand_l=(LIMP_L[0] + 1.0, LIMP_L[1] + (5.0 if hit in (BLOWS[0], BLOWS[-1]) else 3.0), LIMP_L[2] + 1.0))
        ang.key(hit + 0.30, hand_l=LIMP_L, ease='flat')
    ang.key(14.20, hand_r=(24, 3.5, 74), hand_l=LIMP_L, ease='flat')


# --------------------------------------------------------------- 15.2 - 18.6 the self-destruct embrace
def embrace(eva, ang):
    """Sachiel curls up off the ground and locks its arms round Unit-01's back; Unit-01, still
    astride it, heaves to break free and is dragged back, again and again, harder each time."""
    # the hands come down and out to where the angel's elbows will be (see Scene.solve: from T_WRAP they are held
    # to the angel's upper arms), elbows down and back
    eva.key(T_WRAP - 0.12, hand_l=EMBRACE_HANDS[0], hand_r=EMBRACE_HANDS[1], elbow_l=EMBRACE_ELBOW[0], elbow_r=EMBRACE_ELBOW[1],
            shoulder_l=(0, 0), shoulder_r=(0, 0), wrist_l=(0, 0, 0), wrist_r=(0, 0, 0))
    # pulled down onto the angel's chest
    eva.key(T_WRAP - 0.2, hip=(0, 19.6, KNEEL_Z - 0.8), pelvis_rot=(0, 0, 0), chest=(0, -16, 0), head=(0, -20, 0), jaw=30.0)
    eva.key(T_WRAP + 0.05, hip=((0, 16.4, KNEEL_Z + 1.2), 'fast'), pelvis_rot=(0, 24, 0), chest=((0, 26, 0), 'fast'), head=(0, 6, 0), jaw=30.0)
    heaves = ((15.95, 18.6, 4, -18, 0), (16.30, 16.8, 22, 4, 0), (16.80, 19.0, 2, -22, -3), (17.15, 17.0, 22, 4, 2),
              (17.65, 19.8, -2, -28, 0), (18.00, 17.2, 20, 0, 0), (18.35, 19.4, 4, -22, 3), (18.55, 18.0, 14, -10, 0))
    for t, y, c, h, roll in heaves:
        up = y > 18
        eva.key(t, hip=(0, y, KNEEL_Z + (-0.5 if up else 0.8)), pelvis_rot=(0, 15 if up else 24, roll), chest=(-roll, c, 0),
                head=(roll * 2, h, 0), jaw=44.0 if up else 28.0, shoulder_l=(7 if up else 0, -7 if up else 8),
                shoulder_r=(7 if up else 0, -7 if up else 8))
    # Sachiel: the trunk stays on the ground, the chest whips up into Unit-01 and holds
    ang.key(T_WRAP - 0.28, hip=(0, 4.6, LIE_Z + 0.8), pelvis_rot=(180, -90, 0), chest=(0, 2, 0), head=(0, 0, 0))
    ang.key(T_WRAP, chest=((0, 42, 0), 'fast'), head=(0, 26, 0))
    for t, y, c, h, roll in heaves:
        ang.key(t, hip=(0, 4.6, LIE_Z + 0.8), pelvis_rot=(180, -90, 0), chest=(0, 30 if y > 18 else 43, 0), head=(0, 20, 0))
    ang.key(T_WRAP - 0.26, hug_w=0.0)
    ang.key(T_WRAP, hug_w=1.0)


# --------------------------------------------------------------- 18.6 - 26.1 aftermath
def aftermath(eva, ang):
    k = kneel_controls()
    # the blast throws the trunk back, then it slumps
    eva.key(18.6, hand_l=(10.0, 30.0, 74.0), hand_r=(-10.0, 30.0, 74.0), shoulder_l=(0, 0), shoulder_r=(0, 0))
    eva.key(18.82, hip=(0, 18.6, KNEEL_Z - 2.6), pelvis_rot=(0, -20, 0), chest=(0, -26, 0), head=(0, -30, 0), jaw=20.0,
            hand_l=(15.0, 42.0, 66.0), hand_r=(-15.0, 42.0, 66.0), elbow_l=(0.7, -0.7, -0.2), elbow_r=(-0.7, -0.7, -0.2))
    eva.key(19.5, hip=(0, 16.0, KNEEL_Z - 0.6), pelvis_rot=(0, 26, 0), chest=(0, 30, 0), head=(0, 36, 0), jaw=4.0,
            hand_l=(9.0, 4.4, 76.0), hand_r=(-9.0, 4.4, 75.6), elbow_l=(0.9, 0.2, -0.4), elbow_r=(-0.9, 0.2, -0.4))
    # it stays down under the cross (the far shot, 19.3 to 21.75), heaving
    eva.key(20.4, hip=(0, 16.5, KNEEL_Z - 0.5), pelvis_rot=(0, 24, 0), chest=(0, 26, 0), head=(0, 30, 0))
    eva.key(21.1, hip=(0, 16.6, KNEEL_Z - 0.4), pelvis_rot=(0, 22, 0), chest=(0, 22, 0), head=(0, 14, 0))
    # left foot comes through to one knee, still in the far shot (foot sound at 21.7); the next shot opens on it planted
    eva.key(21.15, foot_l=k['foot_l'], foot_l_rot=k['foot_l_rot'], ease='flat')
    eva.key(21.25, foot_l=(13.2, 2.6, 52.6), foot_l_rot=(10, -50, 0))
    eva.key(21.45, foot_l=(14.0, 6.0, 66.0), foot_l_rot=(9, -14, 0), knee_l_down=0.0)
    eva.key(21.62, foot_l=(7.6, 1.2, 75.2), foot_l_rot=(8, 2, 0))
    eva.key(21.7, foot_l=(7.5, 0, 75.5), foot_l_rot=(8, 0, 0), knee_l=10.0, ease='flat')
    eva.key(21.9, hip=(0, 19.0, KNEEL_Z + 1.0), pelvis_rot=(0, 14, 0), chest=(0, 12, 0), head=(0, 2, 0),
            hand_l=(10.0, 20.0, 76.0), hand_r=(-9.0, 18.0, 73.0))
    # stand on it, the right foot steps up (foot sound at 22.8)
    eva.key(22.35, hip=(0, 29.0, 71.6), pelvis_rot=(0, 18, 0), chest=(0, 8, 0), head=(0, -2, 0),
            hand_l=(8.5, 26.0, 74.0), hand_r=(-8.5, 25.0, 72.0))
    eva.key(22.35, foot_r=k['foot_r'], foot_r_rot=k['foot_r_rot'], ease='flat')
    eva.key(22.43, foot_r=(-13.2, 2.6, 52.4), foot_r_rot=(-10, -50, 0))
    eva.key(22.6, foot_r=(-9.0, 7.0, 65.0), foot_r_rot=(-9, -16, 0), knee_r_down=0.0)
    eva.key(22.73, foot_r=(-5.5, 1.2, 73.6), foot_r_rot=(-8, 2, 0))
    eva.key(22.8, foot_r=(-5.4, 0, 74.0), foot_r_rot=(-8, 0, 0), knee_r=-10.0, ease='flat')
    # up to here as it was before the last roar was added: these values are that clip's own, held against the keys below
    for t, jaw, (x, y, z) in ((20.4, 1.778, (0.843, 0.129, -0.603)), (21.1, 0.776, (0.747, 0.009, -0.751)),
                              (21.9, 0.2, (0.623, -0.146, -0.889)), (22.35, 0.062, (0.562, -0.222, -0.947)),
                              (22.6, 0.025, (0.536, -0.255, -0.970))):
        eva.key(t, jaw=jaw, elbow_l=(x, y, z), elbow_r=(-x, y, z), shoulder_l=(0, 0), shoulder_r=(0, 0),
                wrist_l=(0, 0, 0), wrist_r=(0, 0, 0))
    eva.key(22.6, hip=(0, 31.885, 71.84), pelvis_rot=(0, 15.866, 0), chest=(0, 5.94, 0), head=(0, -1.752, 0),
            hand_l=(8.445, 27.532, 74.034), hand_r=(-8.445, 26.925, 72.377))
    # on both feet it draws itself in ...
    eva.key(22.96, hip=(0, 32.2, 71.6), pelvis_rot=(0, 18, 0), chest=(0, 22, 0), head=(0, 18, 0), jaw=4.0,
            hand_l=(8.4, 26.4, 77.6), hand_r=(-8.4, 26.2, 77.0), elbow_l=(0.7, -0.4, -0.8), elbow_r=(-0.7, -0.4, -0.8),
            shoulder_l=(6, 10), shoulder_r=(6, 10), wrist_l=(0, 0, 0), wrist_r=(0, 0, 0))
    # ... and roars at the sky: the opening roar's stance, heavier, with a second heave before the breath is gone
    eva.key(T_LAST_ROAR + 0.14, hip=(0, 33.4, 71.0), pelvis_rot=(0, -2, 0), chest=(0, -23, 0), head=(0, -42, 0), jaw=46.0,
            hand_l=(18.2, 31.6, 69.2), hand_r=(-18.2, 31.6, 69.0), elbow_l=(0.5, -1.0, -0.6), elbow_r=(-0.5, -1.0, -0.6),
            shoulder_l=(10, -14), shoulder_r=(10, -14), wrist_l=(-30, 0, 0), wrist_r=(-30, 0, 0))
    eva.key(23.80, hip=(0, 33.0, 71.2), pelvis_rot=(0, 1, 0), chest=(0, -18, 0), head=(0, -35, 2), jaw=40.0,
            hand_l=(17.6, 31.0, 70.0), hand_r=(-17.4, 31.2, 69.8))
    eva.key(24.10, hip=(0, 33.5, 71.0), pelvis_rot=(0, -2, 0), chest=(0, -23, 0), head=(0, -41, -2), jaw=46.0,
            hand_l=(18.4, 31.8, 69.0), hand_r=(-18.2, 31.6, 69.2), shoulder_l=(10, -13), shoulder_r=(10, -13), wrist_l=(-30, 0, 0), wrist_r=(-30, 0, 0))
    eva.key(LAST_ROAR_END + 0.15, hip=(0, 33.6, 71.6), pelvis_rot=(0, 5, 0), chest=(0, 6, 0), head=(0, 4, 0), jaw=10.0,
            hand_l=(11.5, 28.6, 73.4), hand_r=(-11.5, 28.6, 73.2), shoulder_l=(0, 2), shoulder_r=(0, 2), wrist_l=(0, 0, 0), wrist_r=(0, 0, 0))
    eva.key(23 + AFTER, foot_l=(7.5, 0, 75.5))
    step(eva, 'foot_l', 23.0 + AFTER, 23.35 + AFTER, (7.5, 0, 75.5), (5.4, 0, 74.6), 8, 6, lift=1.2)
    eva.key(23.3 + AFTER, hip=(0, 35.0, 72.0), pelvis_rot=(0, 4, 0), chest=(0, 2, 0), head=(0, 0, 0), jaw=0.0,
            hand_l=(8.4, 28.8, 74.2), hand_r=(-8.4, 28.8, 74.2), elbow_l=(0.5, -0.3, -1.0), elbow_r=(-0.5, -0.3, -1.0),
            shoulder_l=(0, 0), shoulder_r=(0, 0))
    eva.key(24.4 + AFTER, hip=(0, 35.6, 72.0), pelvis_rot=(0, 2, 0), chest=(0, 2, 0), head=(0, 2, 0),
            hand_l=(8.3, 29.2, 74.0), hand_r=(-8.3, 29.2, 74.0), knee_l=8.0, knee_r=-8.0)


# ------------------------------------------------------------------ layers
def tremor(t, t0, t1, amp, freq=8.0, seed=0.0):
    if t <= t0 or t >= t1:
        return 0.0
    env = math.sin(math.pi * (t - t0) / (t1 - t0)) ** 0.5
    return amp * env * (math.sin(2 * math.pi * freq * t + seed) * 0.6 + math.sin(2 * math.pi * freq * 1.73 * t + 2 * seed) * 0.4)


def eva_layers(t, c):
    c['chest'] = c['chest'] + np.array([tremor(t, 2.0, 4.9, 0.9, 9.0, 1.0), tremor(t, 2.0, 4.9, 0.7, 7.0, 2.0),
                                        tremor(t, 2.0, 4.9, 0.9, 8.0, 3.0)])
    c['head'] = c['head'] + np.array([tremor(t, 0.7, 1.4, 2.5, 11.0), tremor(t, 0.7, 1.4, 1.5, 9.0, 1.3), 0])
    # under the claw's weight, in the roar over the broken core and in the last one
    strain = np.array([tremor(t, T_CATCH, 7.0, 0.8, 11.0, 1.0), tremor(t, T_CATCH, 7.0, 0.9, 9.0, 2.0), tremor(t, T_CATCH, 7.0, 0.7, 10.0, 3.0)])
    c['chest'] = c['chest'] + strain
    c['hip'] = c['hip'] + np.array([tremor(t, T_CATCH, 7.0, 0.12, 12.0, 4.0), tremor(t, T_CATCH, 7.0, 0.10, 10.0, 5.0), 0])
    c['head'] = c['head'] + np.array([tremor(t, T_ROAR, 15.3, 2.5, 11.0), tremor(t, T_ROAR, 15.3, 1.5, 9.0, 1.3), 0])
    a, b = T_LAST_ROAR + 0.05, LAST_ROAR_END
    c['head'] = c['head'] + np.array([tremor(t, a, b, 2.6, 11.0, 0.7), tremor(t, a, b, 1.6, 9.0, 2.1), 0])
    c['chest'] = c['chest'] + np.array([tremor(t, a, b, 0.8, 9.0, 1.4), tremor(t, a, b, 0.9, 8.0, 0.3), 0])
    return c


def window(t, a, b, c, d):
    """0 before a, eased up to 1 by b, 1 until c, eased down to 0 by d."""
    if t <= a or t >= d:
        return 0.0
    if t < b:
        return anim.smooth((t - a) / (b - a))
    if t <= c:
        return 1.0
    return 1.0 - anim.smooth((t - c) / (d - c))


# Sachiel's left forearm (model px), elbow to hand: the arm Unit-01 catches, breaks and drags it in by
SACH_L_ELBOW = np.array([-54.410686, 108.749362, 6.75443]) / 16
SACH_L_HAND = np.array([-54.410686, 108.749362, -34.572077]) / 16


# Unit-01's shoulder tops (baked model px): Sachiel's claws clamp them from below and drag down
EVA_SHOULDER = {'l': np.array([-21.0, 153.0, -1.0]) / 16, 'r': np.array([21.0, 153.0, -1.0]) / 16}
SACH_PUSH = {'l': np.array([-13.0, 170.0, -10.0]) / 16, 'r': np.array([13.0, 170.0, -10.0]) / 16}


def _toward(grip, origin, back):
    d = grip - origin
    return grip - back * d / np.linalg.norm(d)


def eva_contacts(t, ce, am, core):
    hip = np.asarray(ce['hip'], float)
    # catch to kick: both hands clamp Sachiel's left forearm like a bat; the left lets go after the break, the
    # right holds the wrist until the foot is through
    fa = am['forearm_l']
    for side, frac, w in (('r', 0.86, window(t, T_CATCH - 0.012, T_CATCH, T_KICK, T_KICK + 0.05)),
                          ('l', 0.50, window(t, T_CATCH - 0.012, T_CATCH, T_SNAP + 0.14, T_SNAP + 0.40))):
        if w <= 0:
            continue
        grip = B.point(fa, SACH_L_ELBOW + frac * (SACH_L_HAND - SACH_L_ELBOW))
        shoulder = hip + np.array([6.0 if side == 'l' else -6.0, 12.6, 3.0])
        ce['hand_' + side] = ce['hand_' + side] * (1 - w) + _toward(grip, shoulder, 2.6) * w
    # ground and pound: fists are keyed relative to the core
    w = float(np.ravel(ce['pound_w'])[0])
    if w > 0:
        for side in 'lr':
            ce['hand_' + side] = ce['hand_' + side] * (1 - w) + (core + ce['pound_' + side]) * w
    return ce


def angel_contacts(t, ca, em):
    w = float(np.ravel(ca['hug_w'])[0])
    if w > 0:
        tu = em['torso_upper']
        for side, s2 in (('l', 'r'), ('r', 'l')):
            ca['hand_' + side] = ca['hand_' + side] * (1 - w) + B.point(tu, EVA_SHOULDER[s2]) * w
            ca['elbow_' + side] = np.array([-1.0 if side == 'l' else 1.0, -0.6, 0.1])
    return ca


class Scene:
    def __init__(self, actors):
        self.actors = actors
        self.eva_body = B.EvaBody(actors.eva_rig)
        self.eva_body.foot_points = {side: np.concatenate([tris.reshape(-1, 3) for bone, tris, _ in actors.eva_mesh.parts
                                                           if bone == 'foot_' + side])[::3] for side in 'lr'}
        self.ang_body = B.AngelBody(actors.angel_rig)
        self.eva, self.ang = build()

    def solve(self, clip_t):
        # the keys are held on each hit (HITSTOPS); what shakes (eva_layers) goes on
        t = warp(clip_t)
        ca = self.ang.sample(t)
        ar, ap, am, ai = self.ang_body.solve(ca)
        core = self.ang_body.core_world(am)
        ce = eva_contacts(t, eva_layers(clip_t, self.eva.sample(t)), am, core)
        er, ep, em, ei = self.eva_body.solve(ce)
        if float(np.ravel(ca['hug_w'])[0]) > 0:
            ca = angel_contacts(t, ca, em)
            ar, ap, am, ai = self.ang_body.solve(ca)
            # Unit-01 wrenches at the wrists clamped on its shoulders (its trunk does not depend on its hands)
            w = window(t, T_WRAP, T_WRAP + 0.2, 18.62, 18.8)
            if w > 0:
                hip = np.asarray(ce['hip'], float)
                for side, s2 in (('l', 'r'), ('r', 'l')):
                    el = np.array([54.410686 if s2 == 'r' else -54.410686, 108.749362, 6.75443]) / 16
                    top = self.actors.angel_rig.pivot['arm_' + s2]
                    grip = B.point(am['arm_' + s2], top + EMBRACE_GRIP * (el - top))
                    shoulder = hip + np.array([6.0 if side == 'l' else -6.0, 12.6, 0.0])
                    ce['hand_' + side] = ce['hand_' + side] * (1 - w) + _toward(grip, shoulder, EMBRACE_BACK) * w
                er, ep, em, ei = self.eva_body.solve(ce)
        return {'eva': (er, ep, em, ei, ce), 'angel': (ar, ap, am, ai, ca), 'core': core}
