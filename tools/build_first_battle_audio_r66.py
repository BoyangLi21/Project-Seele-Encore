"""R66 first battle (Sachiel's execution, redone 2026-12-04): original synthesized sounds.

The owner asked for blows with weight and a nuclear finale under a great cross. Everything here is synthesized from
seeded noise and a few short low sine sweeps (thumps, never sustained tones); no recordings, no sampled show or film
audio. Nothing rings: no struck partials, bells, plucks or mallets (owner, 2026-11-30).

  first_battle_snap     Sachiel's forearm breaking in Unit-01's hands: two dry cracks 50 ms apart, a short low thud,
                        fibres tearing (a crackle), the street answering. 1.5 s.
  first_battle_slam     a sixty-metre body thrown onto the ground, and the heaviest blows: the ground thump gliding
                        58 to 20 Hz, the weight behind it, the road surface breaking, dust, echoes. 2.8 s.
  sachiel_core_surge    the three seconds in Sachiel's embrace before it destroys itself: a pounding from inside it
                        (low thumps, each one sooner than the last), pressure swelling and beginning to buzz, a sear
                        rising over it, cut off at 3.1 s where the blast takes over. 3.3 s.
  sachiel_cross_finale  the self-destruction: a whip-crack front, the cross tearing up into the sky (a noise band
                        swept upward, buzzing, for two seconds), the blast itself (pressure falling 46 to 16 Hz, a long
                        churning roar), thunder rolling back off the city and the hills, debris, the afterwind. 17 s.

  eva_last_roar_r66     Unit-01's roar once more after the execution (owner, 2026-12-07). The one sound here with a
                        voice in it: the mod's own opening roar (eva_berserk_performed_r40.ogg, a CC0 performed
                        breath, docs/ASSETS.md) a fifth slower and lower, let out in two heaves, over a synthesized
                        chest rumble, breath and grit, and the valley answering. 3.4 s.

48 kHz mono Vorbis, peaks at 0.89 (the prologue script's building blocks and writer).

Usage:
  frpy tools/build_first_battle_audio_r66.py [--out <dir>] [--only name,name]   (default: the mod's sounds folder, all)
"""
from pathlib import Path
import argparse
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_prologue_audio_r66 as P  # noqa: E402

np = P.np
times, noise, band, unit, env = P.times, P.noise, P.band, P.unit, P.env
sweep_sine, sweep_band, crackle, valley, finish = P.sweep_sine, P.sweep_band, P.crackle, P.valley, P.finish


def snap():
    rng = np.random.default_rng(20261204)
    t = times(1.5)
    n = len(t)
    crack1 = unit(band(noise(n, rng), 900, 11000)) * env(t, .0006, .018) * 1.0
    crack2 = unit(band(noise(n, rng), 500, 6000)) * env(t, .0008, .03, .052) * .8
    thud = sweep_sine(t, 74, 30, .05) * env(t, .002, .16) * 1.1
    body = unit(band(noise(n, rng), 60, 500)) * env(t, .003, .12) * .6
    tear = unit(crackle(t, rng, 140, 9, 300, 2600, start=.03, length=.45)) * .45
    grit = unit(band(noise(n, rng), 2500, 8000)) * env(t, .01, .2, .06) * .12
    x = crack1 + crack2 + thud + body + tear + grit
    return finish(valley(x, rng, tail=.9, early=((.16, .28), (.33, .18), (.58, .1)), wet=.28), fade=.25, drive=1.8)


def slam():
    rng = np.random.default_rng(20261205)
    t = times(2.8)
    n = len(t)
    front = unit(band(noise(n, rng), 200, 7000)) * env(t, .001, .03) * .7
    thump = sweep_sine(t, 58, 20, .11) * env(t, .003, .55) * 1.6
    weight = unit(band(noise(n, rng), 18, 190)) * env(t, .01, .7) * 1.1
    shudder = unit(band(noise(n, rng), 25, 90)) * env(t, .12, .9, .08) * (1 + .5 * unit(band(noise(n, rng), None, 9))) * .6
    road = unit(crackle(t, rng, 90, 4.5, 250, 2200, start=.02, length=1.1)) * .5
    dust = unit(band(noise(n, rng), 1800, 6500)) * env(t, .05, .7, .05) * .14
    x = front + thump + weight + shudder + road + dust
    return finish(valley(x, rng, tail=1.6, early=((.24, .3), (.52, .2), (.9, .13), (1.4, .08)), wet=.32), fade=.5, drive=2.0)


def core_surge():
    rng = np.random.default_rng(20261207)
    t = times(3.3)
    n = len(t)
    end = 3.1
    grow = np.clip(t / end, 0, 1)
    # the pounding: it starts at 0.42 s apart and closes to a tenth of a second
    beats = np.zeros(n)
    k, gap = .04, .42
    while k < end - .03:
        level = .55 + .45 * k / end
        beats += sweep_sine(t, 66, 30, .05, k) * env(t, .003, .11, k) * level
        beats += unit(band(noise(n, rng), 60, 700)) * env(t, .002, .035, k) * .1 * level
        k += gap
        gap = max(.1, gap * .86)
    # pressure: a low churn and a body of noise that swell, the body beginning to buzz (in loudness, not in pitch)
    churn = unit(band(noise(n, rng), 22, 140)) * grow ** 1.6 * (1 + .4 * unit(band(noise(n, rng), None, 3))) * .7
    rate = 26 + 44 * grow ** 2
    buzz = .6 + .4 * np.sign(np.sin(2 * np.pi * np.cumsum(rate) / P.RATE + 2.5 * unit(band(noise(n, rng), None, 10))))
    body = unit(sweep_band(noise(n, rng), 240 + 1500 * grow ** 2, width=1.4)) * buzz * grow ** 2.4 * .6
    sear = unit(band(noise(n, rng), 3200, 10000)) * grow ** 4 * .3
    grit = unit(crackle(t, rng, 30, 9, 500, 4000, start=1.2, length=1.9)) * grow ** 2 * .25
    x = (unit(beats) * .9 + churn + body + sear + grit) * (t < end + .03)
    x[t >= end] *= np.exp(-(t[t >= end] - end) / .012)
    return finish(valley(x, rng, tail=.5, early=((.19, .16), (.4, .1)), wet=.14), fade=.1, drive=1.7)


def cross_finale():
    rng = np.random.default_rng(20261206)
    t = times(17.0)
    n = len(t)
    whip = unit(band(noise(n, rng), 600, 12000)) * env(t, .0005, .03) * 1.0
    # the cross going up: a band of noise swept upward and buzzing (amplitude, not pitch), thinning as it stands
    centres = 260 + 4200 * (1 - np.exp(-t / .35))
    buzz = .55 + .45 * np.sign(np.sin(2 * np.pi * (38 + 22 * np.clip(t / 1.5, 0, 1)) * t + 3 * unit(band(noise(n, rng), None, 12))))
    beam = unit(sweep_band(noise(n, rng), centres, width=1.2)) * buzz * env(t, .02, 1.1, .02) * .85
    sear = unit(band(noise(n, rng), 3500, 10000)) * env(t, .08, 1.6, .05) * .22
    # the blast
    b0 = .28
    front = unit(band(noise(n, rng), 20, 9000)) * env(t, .0015, .1, b0) * 1.15
    sub = sweep_sine(t, 46, 16, .55, b0) * env(t, .01, 3.6, b0) * 1.7
    am = 1 + .4 * unit(band(noise(n, rng), None, 1.6))
    roar = unit(band(noise(n, rng), 20, 280)) * env(t, .2, 4.2, b0) * am * 1.25
    mid = unit(band(noise(n, rng), 200, 1600)) * env(t, .05, 2.2, b0) * .55
    air = unit(band(noise(n, rng), 1500, 6000)) * env(t, .01, .7, b0) * .25
    burst = unit(band(noise(n, rng), 25, 420))
    thunder = np.zeros(n)
    for d, g, lp in ((1.1, .7, 380), (1.9, .58, 300), (2.9, .5, 240), (4.2, .42, 200), (5.6, .34, 160), (7.4, .26, 130), (9.4, .18, 110),
                     (11.6, .12, 95)):
        thunder += band(burst * env(t, .25, 1.2, d), None, lp) * g
    thunder = unit(thunder) * .85 * np.clip(t / 1.0, 0, 1)
    debris = unit(crackle(t, rng, 45, 2.2, 400, 3200, start=1.4, length=7.0)) * .16
    wind = unit(band(noise(n, rng), 90, 700)) * env(t, 2.5, 5.0, 2.0) * (1 + .5 * unit(band(noise(n, rng), None, .7))) * .3
    tail = unit(band(noise(n, rng), 14, 80)) * env(t, 1.4, 6.5, .6) * .75
    x = whip + beam + sear + front + sub + roar + mid + air + thunder + debris + wind + tail
    return finish(valley(x, rng, tail=3.2, early=((.6, .35), (1.4, .25), (2.3, .18), (3.5, .12)), wet=.3), fade=2.0, drive=2.2)


def last_roar():
    rng = np.random.default_rng(20261208)
    t = times(3.4)
    n = len(t)
    voice, rate = P.sf.read(str(P.SOUNDS / 'eva_berserk_performed_r40.ogg'))
    assert rate == P.RATE
    voice = voice if voice.ndim == 1 else voice.mean(axis=1)
    # a fifth slower and lower, from where its breath has caught
    at = .06 * rate + np.arange(n) * .8
    raw = np.interp(at, np.arange(len(voice)), voice, right=0.0)
    # two heaves, as the body gives them (clip 23.44 and 24.10 s, the sound starting at 23.30)
    heave = np.interp(t, [0, .08, .16, .45, .62, .80, 1.0, 1.3, 1.9], [0, .7, 1, .95, .68, 1, .9, .45, 0])
    breath = unit(raw) * heave
    level = np.sqrt(np.maximum(band(breath ** 2, None, 12), 0))
    level = level / (level.max() + 1e-12)
    chest = unit(band(noise(n, rng), 32, 130)) * level * (1 + .45 * np.sign(np.sin(2 * np.pi * 27 * t + 2.5 * unit(band(noise(n, rng), None, 9))))) * .55
    air = unit(band(noise(n, rng), 700, 5200)) * level ** 1.5 * .22
    grit = unit(crackle(t, rng, 60, 5, 250, 1800, start=.05, length=1.3)) * level * .18
    x = breath + chest + air + grit
    return finish(valley(x, rng, tail=1.8, early=((.27, .26), (.58, .17), (.97, .1)), wet=.26), fade=.7, drive=1.6)


SOUNDS = {'eva_last_roar_r66': last_roar, 'first_battle_snap': snap, 'first_battle_slam': slam, 'sachiel_core_surge': core_surge, 'sachiel_cross_finale': cross_finale}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--out', default=str(P.SOUNDS))
    ap.add_argument('--only', default='', help='comma-separated names; default all')
    args = ap.parse_args()
    only = [s for s in args.only.split(',') if s]
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    for name, make in SOUNDS.items():
        if only and name not in only:
            continue
        x = make()
        P.write_ogg(x, out / (name + '.ogg'))
        print('%-22s %5.2f s  peak %.2f  rms %.3f' % (name, len(x) / P.RATE, float(np.max(np.abs(x))), float(np.sqrt(np.mean(x * x)))))


if __name__ == '__main__':
    main()
