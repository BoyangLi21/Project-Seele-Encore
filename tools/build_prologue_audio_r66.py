"""R66 Sachiel UN prologue: original synthesized sounds for the UN attack and the N2 mine.

The owner (2026-12-02) found the prologue's borrowed explosion sound thin and cheap. Everything here is synthesized
from seeded noise and a few short low sine sweeps (thumps, never sustained tones); no recordings, no sampled show or
film audio. Nothing rings: no struck partials, bells, plucks or mallets (owner, 2026-11-30), so metal debris is
noise clatter and the turbine whine is a narrow noise band, not a sine.

  prologue_impact_1..3     a missile or rocket bursting on the A.T. Field: crack, chest thump, body, crackle, valley
                           echoes. 2.4 s. Three seeds, one event (the game picks one).
  prologue_craft_explosion an aircraft blowing apart: double blast, fuel fireball roar, debris clatter, rumble. 4.5 s.
  prologue_crash           a wreck hitting the ground: heavy ground thump, rubble, burning crackle. 3.5 s.
  prologue_n2_blast        the N2 mine as it reaches the camera: shock front, sub-bass pressure dropping to 18 Hz,
                           a long roar, thunder rolling back off the mountains, a low tail. 14 s.
  prologue_missile_launch  ignition pop and the rocket motor's roar falling away. 1.8 s.
  prologue_gun_burst       a burst of nine rounds from the twin anti-aircraft gun. 1.4 s.
  prologue_jet_pass        a fighter passing low: roar swelling and falling with a doppler sweep. 4.5 s.
  prologue_light_lance     the Angel's light lance: a rising charge, a hard discharge crack and a buzzing sizzle
                           (noise amplitude-modulated, not a tone). 1.6 s.
  prologue_step            a footfall of the sixty-metre Angel (owner 2026-12-02: the walk had no sound): the weight
                           coming down (a low swell), the ground thump gliding 45 to 20 Hz, the ground shuddering,
                           the road surface crushed, gravel trickling, the valley answering. 3.2 s.
  prologue_n2_rumble       played with prologue_n2_blast when the shock front arrives (owner 2026-12-02: louder, longer):
                           a sub-bass pressure swell, a slow churning roar, thunder rolling back off the mountains in
                           waves, debris raining down, the afterwind gusting through. 26 s.

48 kHz mono Vorbis, peaks at 0.89. Written in blocks: this libsndfile build overflows its stack on one long write.

Usage:
  frpy tools/build_prologue_audio_r66.py [--out <dir>] [--only name,name]     (default: the mod's sounds folder, all)
Needs numpy and soundfile (RAIL_AUDIO_DEPS, default F:/eva/.claude/codex-fb4-rail-work/audio-deps).
"""
from pathlib import Path
import argparse
import os
import sys

sys.path.insert(0, os.environ.get('RAIL_AUDIO_DEPS', 'F:/eva/.claude/codex-fb4-rail-work/audio-deps'))
import numpy as np  # noqa: E402
import soundfile as sf  # noqa: E402

ROOT = Path(__file__).resolve().parents[1]
SOUNDS = ROOT / 'src/main/resources/assets/projectseele/sounds'
RATE = 48000
CEIL = 0.89


# --------------------------------------------------------------- building blocks
def times(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def noise(n, rng):
    return rng.standard_normal(n)


def band(x, lo=None, hi=None, order=2):
    """Butterworth-shaped magnitude mask applied in the frequency domain (zero phase)."""
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    m = np.ones_like(f)
    if hi is not None:
        m *= 1 / np.sqrt(1 + (f / hi) ** (2 * order))
    if lo is not None:
        m *= 1 - 1 / np.sqrt(1 + (f / max(lo, 1e-3)) ** (2 * order))
    return np.fft.irfft(spec * m, len(x))


def unit(x):
    return x / (np.sqrt(np.mean(x ** 2)) + 1e-12)


def env(t, attack, decay, start=0.0):
    """Exponential decay with a short linear attack, starting at `start` seconds."""
    u = t - start
    e = np.where(u < 0, 0.0, np.minimum(1.0, u / max(attack, 1e-4)) * np.exp(-np.maximum(u - attack, 0) / decay))
    return e


def sweep_sine(t, f0, f1, tau, start=0.0):
    """A low thump: frequency gliding from f0 to f1 with time constant tau."""
    u = np.maximum(t - start, 0)
    f = f1 + (f0 - f1) * np.exp(-u / tau)
    ph = 2 * np.pi * np.cumsum(f) / RATE
    return np.where(t >= start, np.sin(ph), 0.0)


def sweep_band(x, centres, width=0.9, frame=2048, hop=512):
    """A band (octave-ish, width in octaves) whose centre follows `centres` (Hz per sample); overlap-add."""
    out = np.zeros(len(x) + frame)
    win = np.hanning(frame)
    f = np.fft.rfftfreq(frame, 1 / RATE)
    xp = np.concatenate([x, np.zeros(frame)])
    cp = np.concatenate([centres, np.full(frame, centres[-1])])
    for i in range(0, len(x), hop):
        seg = xp[i:i + frame] * win
        c = cp[i + frame // 2]
        lf = np.log2(np.maximum(f, 1) / c)
        m = np.exp(-0.5 * (lf / (width / 2)) ** 2)
        out[i:i + frame] += np.fft.irfft(np.fft.rfft(seg) * m, frame) * win
    return out[:len(x)] / 1.5


def crackle(t, rng, rate, decay, lo, hi, start=0.0, length=None):
    """Sparse impulses (a Poisson process thinning out) through a band: fire and grit, no pitch."""
    x = np.zeros(len(t))
    end = t[-1] if length is None else start + length
    k = start
    while k < end:
        k += rng.exponential(1 / (rate * np.exp(-(k - start) / decay) + 1e-3))
        i = int(k * RATE)
        if i >= len(t):
            break
        x[i] += rng.choice([-1, 1]) * rng.uniform(.3, 1.0) * np.exp(-(k - start) / decay)
    return band(x, lo, hi)


def delayed(x, seconds, gain):
    k = int(seconds * RATE)
    y = np.zeros_like(x)
    if k < len(x):
        y[k:] = x[:len(x) - k] * gain
    return y


def valley(x, rng, tail=1.6, early=((.21, .32), (.47, .22), (.83, .15), (1.31, .1)), wet=.35):
    """Open air between hills: a few early echoes off slopes (each duller) and a dark diffuse tail."""
    y = x.copy()
    for d, g in early:
        y += delayed(band(x, None, 2200 / (1 + 2 * d)), d, g)
    n = int(tail * 1.5 * RATE)
    ir = noise(n, rng) * np.exp(-np.arange(n) / RATE / (tail / 3))
    ir = band(ir, 60, 3000)
    ir /= np.sqrt(np.sum(ir ** 2)) + 1e-12
    m = len(y) + n
    size = 1 << int(np.ceil(np.log2(m)))
    rev = np.fft.irfft(np.fft.rfft(y, size) * np.fft.rfft(ir, size), size)[:len(y)]
    return y + wet * rev * (np.sqrt(np.mean(y ** 2)) / (np.sqrt(np.mean(rev ** 2)) + 1e-12))


def finish(x, fade=0.2, drive=1.4):
    x = x - np.mean(x)
    n = int(fade * RATE)
    x[-n:] *= np.linspace(1, 0, n) ** 2
    x[:16] *= np.linspace(0, 1, 16)
    x = np.tanh(drive * x / (np.max(np.abs(x)) + 1e-12)) / np.tanh(drive)
    return x * CEIL / (np.max(np.abs(x)) + 1e-12)


# --------------------------------------------------------------- sounds
def impact(seed):
    rng = np.random.default_rng(seed)
    t = times(2.4)
    n = len(t)
    j = lambda a, b: rng.uniform(a, b)
    crack = unit(band(noise(n, rng), 1500, 12000)) * env(t, .0008, .022) * .55
    thump = sweep_sine(t, j(85, 100), j(34, 40), .06) * env(t, .002, j(.22, .3)) * 1.3
    body = unit(band(noise(n, rng), 120, 1800)) * env(t, .003, j(.32, .45)) * .8
    rumble = unit(band(noise(n, rng), 28, 190)) * env(t, .02, j(.8, 1.1)) * .7
    grit = unit(crackle(t, rng, 90, .45, 900, 6500, start=.02, length=1.4)) * .22
    x = crack + thump + body + rumble + grit
    return finish(valley(x, rng, tail=1.4, wet=.4), drive=3.2)


def craft_explosion():
    rng = np.random.default_rng(19951004)
    t = times(4.5)
    n = len(t)
    blast = (unit(band(noise(n, rng), 900, 11000)) * env(t, .001, .03) + unit(band(noise(n, rng), 900, 11000)) * env(t, .001, .03, .12) * .7)
    thump = sweep_sine(t, 75, 30, .08) * env(t, .002, .45) * 1.4 + sweep_sine(t, 65, 28, .08, .12) * env(t, .002, .4, .12)
    fire = unit(band(noise(n, rng), 80, 900)) * (env(t, .35, 1.6, .05)) * .9
    roar = unit(band(noise(n, rng), 25, 160)) * env(t, .08, 2.2) * .9
    clatter = np.zeros(n)
    for _ in range(26):
        s = rng.uniform(.3, 2.8)
        clatter += unit(band(noise(n, rng), 1800, 6500)) * env(t, .001, rng.uniform(.01, .03), s) * rng.uniform(.1, .35) * np.exp(-(s - .3) / 1.4)
    pops = unit(crackle(t, rng, 40, 1.2, 600, 4000, start=.2, length=3.5)) * .25
    x = blast + thump + fire + roar + clatter + pops
    return finish(valley(x, rng, tail=2.0, wet=.4), drive=3.0)


def crash():
    rng = np.random.default_rng(19951011)
    t = times(3.5)
    n = len(t)
    hit = sweep_sine(t, 55, 26, .12) * env(t, .004, .6) * 1.5
    slam = unit(band(noise(n, rng), 200, 2600)) * env(t, .002, .5) * .9
    rubble = unit(band(noise(n, rng), 120, 1600)) * env(t, .05, 1.2, .05) * (0.6 + .4 * np.abs(np.sin(t * 7.3))) * .6
    fire = unit(crackle(t, rng, 70, 2.0, 700, 5000, start=.15)) * .3
    roar = unit(band(noise(n, rng), 22, 140)) * env(t, .05, 1.6) * .8
    x = hit + slam + rubble + fire + roar
    return finish(valley(x, rng, tail=1.8, wet=.35), drive=2.6)


def n2_blast():
    rng = np.random.default_rng(19950114)
    t = times(14.0)
    n = len(t)
    front = unit(band(noise(n, rng), 20, 9000)) * env(t, .0015, .09) * 1.1
    sub = sweep_sine(t, 42, 18, .5) * env(t, .01, 3.2) * 1.6
    am = 1 + .35 * unit(band(noise(n, rng), None, 1.8))
    roar = unit(band(noise(n, rng), 20, 260)) * env(t, .18, 3.6) * am * 1.2
    mid = unit(band(noise(n, rng), 200, 1500)) * env(t, .05, 1.9) * .55
    air = unit(band(noise(n, rng), 1500, 6000)) * env(t, .01, .6) * .25
    burst = unit(band(noise(n, rng), 25, 420))
    thunder = np.zeros(n)
    for d, g, lp in ((.9, .7, 380), (1.7, .55, 300), (2.6, .5, 240), (3.8, .4, 200), (5.1, .32, 160), (6.9, .24, 130), (8.8, .16, 110)):
        thunder += band(burst * env(t, .25, 1.1, d), None, lp) * g
    thunder = unit(thunder) * .8 * np.clip(t / 1.0, 0, 1)
    tail = unit(band(noise(n, rng), 14, 80)) * env(t, 1.2, 5.5, .4) * .7
    fire = unit(crackle(t, rng, 30, 5, 800, 3500, start=.5)) * .08
    x = front + sub + roar + mid + air + thunder + tail + fire
    return finish(valley(x, rng, tail=3.0, early=((.6, .35), (1.4, .25), (2.3, .18), (3.5, .12)), wet=.3), fade=1.5, drive=2.2)


def missile_launch():
    rng = np.random.default_rng(19951018)
    t = times(1.8)
    n = len(t)
    pop = unit(band(noise(n, rng), 400, 6000)) * env(t, .0008, .02) * .8
    centres = 2600 * np.exp(-t / .5) + 800
    roar = unit(sweep_band(noise(n, rng), centres, width=1.6)) * env(t, .03, .55) * .9
    hiss = unit(band(noise(n, rng), 3000, 9000)) * env(t, .02, .25) * .3
    thrust = unit(band(noise(n, rng), 50, 220)) * env(t, .02, .45) * .55
    x = pop + roar + hiss + thrust
    return finish(valley(x, rng, tail=1.0, wet=.3))


def gun_burst():
    rng = np.random.default_rng(19951025)
    t = times(1.4)
    n = len(t)
    x = np.zeros(n)
    for k in range(9):
        s = .02 + k * .105 + rng.uniform(-.006, .006)
        x += unit(band(noise(n, rng), 2000, 10000)) * env(t, .0005, .006, s) * .8
        x += sweep_sine(t, 125, 60, .015, s) * env(t, .001, .045, s) * 1.0
        x += unit(band(noise(n, rng), 300, 2000)) * env(t, .001, .05, s) * .5
    return finish(valley(x, rng, tail=1.0, wet=.35))


def jet_pass():
    rng = np.random.default_rng(19951101)
    t = times(4.5)
    n = len(t)
    peak = 2.0
    level = 1 / (1 + ((t - peak) / .55) ** 2)
    centres = 600 + 2600 / (1 + np.exp((t - peak) / .25))
    roar = unit(sweep_band(noise(n, rng), centres, width=2.2)) * level
    body = unit(band(noise(n, rng), 40, 400)) * level ** .8 * .8
    whine_c = 2800 + 1600 / (1 + np.exp((t - peak) / .2))
    whine = unit(sweep_band(noise(n, rng), whine_c, width=.12)) * level ** 1.5 * .18
    x = roar + body + whine
    return finish(valley(x, rng, tail=1.2, wet=.25), fade=.6)


def light_lance():
    rng = np.random.default_rng(19951108)
    t = times(1.6)
    n = len(t)
    fire = .18
    rise = np.clip(t / fire, 0, 1)
    centres = 400 + 3600 * rise ** 2
    charge = unit(sweep_band(noise(n, rng), centres, width=.8)) * rise ** 2 * (t < fire + .01) * .5
    crack = unit(band(noise(n, rng), 800, 14000)) * env(t, .0006, .03, fire) * 1.2
    buzz_am = 1 + .9 * np.sign(np.sin(2 * np.pi * np.cumsum(90 + 30 * unit(band(noise(n, rng), None, 6))) / RATE))
    sizzle = unit(band(noise(n, rng), 2000, 9000)) * buzz_am * env(t, .002, .38, fire) * .45
    push = unit(band(noise(n, rng), 60, 320)) * env(t, .004, .35, fire) * .8
    thump = sweep_sine(t, 90, 45, .05, fire) * env(t, .002, .2, fire) * .7
    x = charge + crack + sizzle + push + thump
    return finish(valley(x, rng, tail=1.0, wet=.3))


def step():
    rng = np.random.default_rng(19951115)
    t = times(3.2)
    n = len(t)
    land = .12
    # The weight coming down before the contact: a low swell of air and ground pressure, no pitch.
    swell = unit(band(noise(n, rng), 18, 90)) * np.clip(t / land, 0, 1) ** 2 * (t < land + .02) * .35
    thump = sweep_sine(t, 45, 20, .11, land) * env(t, .006, .55, land) * 1.7
    body = unit(band(noise(n, rng), 30, 260)) * env(t, .01, .5, land) * 1.0
    # The ground shudders for a while after: low noise, slowly amplitude-modulated by more low noise.
    am = 1 + .5 * unit(band(noise(n, rng), None, 7))
    shudder = unit(band(noise(n, rng), 16, 70)) * env(t, .05, 1.1, land) * am * .8
    crush = unit(band(noise(n, rng), 250, 2600)) * env(t, .002, .14, land) * .55
    grit = unit(crackle(t, rng, 140, .5, 700, 5000, start=land + .01, length=1.6)) * .22
    trickle = unit(crackle(t, rng, 45, 1.0, 400, 3000, start=land + .3, length=2.2)) * .12
    x = swell + thump + body + shudder + crush + grit + trickle
    return finish(valley(x, rng, tail=1.8, early=((.32, .3), (.71, .2), (1.18, .13)), wet=.38), fade=.5, drive=2.4)


def n2_rumble():
    rng = np.random.default_rng(19950115)
    t = times(26.0)
    n = len(t)
    pressure = sweep_sine(t, 30, 14, 1.2) * env(t, .25, 4.5) * 1.3
    churn_am = 1 + .45 * unit(band(noise(n, rng), None, .9))
    churn = unit(band(noise(n, rng), 16, 150)) * env(t, 1.0, 9.0, .1) * churn_am * 1.1
    growl = unit(band(noise(n, rng), 120, 600)) * env(t, .4, 3.5, .2) * .45
    burst = unit(band(noise(n, rng), 22, 360))
    thunder = np.zeros(n)
    for d, g, lp in ((1.2, .8, 340), (2.3, .65, 300), (3.7, .7, 260), (5.4, .5, 220), (7.0, .55, 200), (9.1, .4, 170),
                     (11.6, .38, 150), (14.2, .28, 130), (17.5, .22, 110), (21.0, .15, 95)):
        thunder += band(burst * env(t, .35, 1.4, d), None, lp) * g
    thunder = unit(thunder) * .9
    debris = unit(crackle(t, rng, 60, 6, 600, 4500, start=1.5, length=14)) * .14
    falls = np.zeros(n)
    for _ in range(18):
        st = rng.uniform(2.5, 16)
        falls += unit(band(noise(n, rng), 150, 1400)) * env(t, .01, rng.uniform(.15, .4), st) * rng.uniform(.15, .4) * np.exp(-(st - 2.5) / 9)
    wind_c = 300 + 500 * np.abs(unit(band(noise(n, rng), None, .35)))
    wind = unit(sweep_band(noise(n, rng), wind_c, width=1.4)) * env(t, 3.0, 9.0, 2.0) * (1 + .6 * unit(band(noise(n, rng), None, .5))) * .3
    x = pressure + churn + growl + thunder + debris + falls + wind
    x *= np.clip(t / .6, 0, 1)
    return finish(valley(x, rng, tail=3.5, early=((.8, .3), (1.9, .22), (3.1, .16), (4.6, .1)), wet=.3), fade=4.0, drive=2.0)


def write_ogg(x, path, block=16384):
    with sf.SoundFile(str(path), 'w', RATE, 1, format='OGG', subtype='VORBIS') as f:
        x = x.astype(np.float32)
        for i in range(0, len(x), block):
            f.write(x[i:i + block])
    back, rate = sf.read(str(path))
    assert rate == RATE and abs(len(back) - len(x)) < 64, (path, len(back), len(x))


SOUNDS_R66 = {
    'prologue_impact_1': lambda: impact(19950901),
    'prologue_impact_2': lambda: impact(19950902),
    'prologue_impact_3': lambda: impact(19950903),
    'prologue_craft_explosion': craft_explosion,
    'prologue_crash': crash,
    'prologue_n2_blast': n2_blast,
    'prologue_missile_launch': missile_launch,
    'prologue_gun_burst': gun_burst,
    'prologue_jet_pass': jet_pass,
    'prologue_light_lance': light_lance,
    'prologue_step': step,
    'prologue_n2_rumble': n2_rumble,
}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--out', default=str(SOUNDS))
    ap.add_argument('--only', default='', help='comma-separated names; default all')
    args = ap.parse_args()
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    only = [w for w in args.only.split(',') if w]
    for w in only:
        assert w in SOUNDS_R66, w
    for name, make in SOUNDS_R66.items():
        if only and name not in only:
            continue
        x = make()
        assert np.all(np.isfinite(x)) and np.max(np.abs(x)) <= CEIL + 1e-6
        write_ogg(x, out / f'{name}.ogg')
        print('%-26s %5.2f s  peak %.2f  rms %.3f' % (name, len(x) / RATE, np.max(np.abs(x)), np.sqrt(np.mean(x ** 2))))


if __name__ == '__main__':
    main()
