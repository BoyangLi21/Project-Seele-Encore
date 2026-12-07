"""Cinematic camera for the first battle: keyed position/target/fov with hard cuts."""
import numpy as np

import anim

# (time, position, target, fov, cut_before)
SHOTS = [
    # awakening: low, in front of Unit-01's left, looking up at the scream
    (0.0, (-52, 20, 50), (0, 36, 4), 56, False),
    (1.55, (-46, 22, 44), (0, 37, 8), 54, False),
    # the field: wide profile with the field and the angel in frame
    (1.6, (-100, 30, 14), (0, 38, 24), 46, True),
    (3.3, (-96, 31, 18), (0, 38, 24), 44, False),
    # behind Unit-01's right shoulder as it rips the field open
    (3.35, (-46, 50, -26), (0, 40, 24), 50, True),
    (5.0, (-50, 50, -28), (0, 40, 26), 50, False),
    # the charge and the claw: low in the street, looking up, so the blow comes down out of the sky
    (5.05, (-88, 7, 20), (0, 40, 30), 58, True),
    (6.10, (-86, 7, 32), (0, 46, 40), 58, False),
    # ... and stays on Unit-01 as it is driven down under it
    (6.88, (-72, 9, 34), (0, 39, 34), 54, False),
    # the surge, the arm hauled down and broken, the kick: from Sachiel's side, the arm between the camera and them
    (6.92, (-70, 26, 66), (-3, 42, 32), 52, True),
    (7.60, (-68, 25, 62), (-4, 39, 30), 50, False),
    (8.42, (-72, 26, 58), (0, 38, 40), 52, False),
    # wide and low on the flight, the slam and the leap
    (8.46, (-102, 11, 44), (0, 28, 56), 50, True),
    (9.70, (-95, 10, 58), (0, 42, 62), 56, False),
    # from the ground beyond Sachiel's head: Unit-01 comes down out of the sky with both fists
    (9.74, (-40, 7, 108), (0, 36, 68), 60, True),
    (10.10, (-39, 7, 107), (0, 27, 70), 58, False),
    (11.00, (-38, 8, 106), (0, 27, 70), 56, False),
    # profile, creeping in, for the alternating fists
    (11.04, (-72, 13, 72), (0, 24, 72), 46, True),
    (12.70, (-62, 13, 72), (0, 24, 72), 44, False),
    # the last blow: from the ground again, closer, held under the drawn-back fists
    (12.74, (-44, 9, 104), (0, 33, 69), 54, True),
    (13.62, (-40, 8, 101), (0, 35, 68), 50, False),
    (14.30, (-42, 9, 103), (0, 26, 71), 52, False),
    # the roar: from above and ahead of it, the thrown-back face and the open jaw, closing in
    (14.34, (-34, 56, 102), (0, 38, 66), 42, True),
    (15.38, (-28, 60, 96), (0, 40, 66), 38, False),
    # the embrace, close enough to read the arms locking
    (15.42, (-64, 28, 50), (0, 24, 70), 48, True),
    (18.55, (-60, 30, 52), (0, 25, 70), 46, False),
    # the blast takes them both ...
    (18.6, (-82, 40, 46), (0, 28, 70), 46, True),
    (19.25, (-86, 42, 44), (0, 34, 70), 48, False),
    # ... and the cross stands over the city: the camera goes up it as it rises, and holds
    (19.30, (-160, 26, -50), (0, 70, 72), 74, True),
    (20.10, (-168, 27, -56), (0, 126, 72), 74, False),
    (21.75, (-178, 28, -64), (0, 132, 72), 74, False),
    # Unit-01 gets up in the fire, in profile against the beam of the cross
    (21.8, (-86, 11, 62), (0, 24, 71), 48, True),
    (22.6, (-84, 12, 64), (0, 30, 72), 48, False),
    # ... and roars (23.3 to 24.45): the same shot goes in on it, the head and the thrown-back arms in frame
    (23.25, (-82, 12.5, 65), (0, 33, 72), 48, False),
    (24.5, (-70, 14, 67), (0, 37, 71.5), 48, False),
    (26.1, (-69, 14, 67), (0, 37, 71.5), 48, False),
]


class Film:
    def __init__(self):
        self.pos = anim.Channel('cam_pos', (0, 0, 0))
        self.target = anim.Channel('cam_target', (0, 0, 0))
        self.fov = anim.Channel('cam_fov', 50)
        self.cuts = []
        last = None
        for t, p, g, f, cut in SHOTS:
            if cut and last is not None:
                self.cuts.append(t)
                # The outgoing shot is held up to the cut. Its last key lies a few hundredths of a second before the
                # cut, and a frame sampled in between was half one shot and half the next: one frame of a camera
                # nowhere, seen at the cut from the roar to the embrace (fourth review capture, 2026-12-04).
                lt, lp, lg, lf, lcut = last
                for channel, value in ((self.pos, lp), (self.target, lg), (self.fov, lf)):
                    if not lcut:
                        channel.key(lt, value, tin='linear', tout='flat')
                    channel.key(t - 1e-3, value, ease='flat')
            self.pos.key(t, p, ease='flat' if cut else 'auto')
            self.target.key(t, g, ease='flat' if cut else 'auto')
            self.fov.key(t, f, ease='flat' if cut else 'auto')
            last = (t, p, g, f, cut)

    def sample(self, t):
        return self.pos(t), self.target(t), float(self.fov(t)[0])

    def free_spans(self):
        """Shots that may be pulled in by what stands in their way (FirstBattleClip.cameraFree): the far one."""
        return [[19.26, 21.79]]

    def cut_frames(self, fps):
        """The first frame at or after each cut: the game holds the frame before it, which is still the outgoing shot."""
        return sorted({int(np.ceil(c * fps - 1e-6)) for c in self.cuts})
