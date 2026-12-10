"""R66 EVA launch / surfacing sound candidates: review set only, nothing is installed.

Every waveform is original seeded mathematical synthesis: harmonic stacks on swept pitches, modal partials
(struck plates, beams and pins), filtered and shaped noise, resonator banks driven by stick-slip noise, and
synthetic rooms. No recording, sample, film, TV or game audio is read or imitated, so nothing here derives
from official Evangelion audio (or from the CC0 recordings some older launch cues ship).

Storyboard: the owner-approved F:/eva/.claude/review/launch/EP01_SURFACING_STORYBOARD.zh.md (sound section).
The owner wants power and weight (力量感) and rejected soft, pleasant field sounds, so every cue here is
heavy, mechanical and metallic. Two variants per event:

  launch_catapult           A  linear-motor whine: odd-heavy stack climbing ~65 Hz -> ~1 kHz, coil stages
                               thumping faster until they fuse, opening roar, arcing crackle, dry hard cut
                            B  thunder rail: discharge crack, three saturated saw stacks climbing 38 -> 190 Hz,
                               turbine whistle, band roar, vibration; contactor clunk on the cut
  launch_hatch_slide        A  rolling armour: lock clunks, grinding plate modes, roller knocks, gear motor,
                               two end stops a beat apart
                            B  hydraulic ram: pump hum + whine, fluid hiss, creaking stick-slip scrape, cushion
                               hiss, one double-panel clang and a rebound
  launch_rail_extend        A  geared servo whine + rack ticks, two hard beam clanks (two rails, staggered)
                            B  hydraulic pump, then ka-CHUNK: pawl click and a doubled heavy lock, pressure puff
  launch_rush               A  pressure blast: rising pass-by wind, roar, low body, displaced-air whoom
                            B  flutter + whistle: stronger turbulence flutter, two Doppler gap whistles, gust, grit
  launch_stop               A  steel slam: sub, crack, long low metallic ring, rattling parts, one long vent hiss
                            B  deep hammer: rack hits then the body settles in (two strikes), deeper ring, frame
                               groan, two pulsing valve hisses
  launch_restraint_release  A  four solenoid bolts snapping open, staggered, each with a short pin ring
                            B  three heavy pawl+pin bolts, then the arms swing clear on hydraulics and stop

Leveling: a momentary-max loudness target per event (400 ms window, as tools/build_ramiel_audio_r61.py aligned
its big events), stop and catapult the loudest. Peaks above a knee are pulled down with a smooth look-ahead gain
first (the tame_peaks idea of tools/build_at_field_r66.py), then build_audio_r65.soft_limit bends what is left.
Every bus ends with a 9.5 kHz 4th-order low-pass so the air above 10 kHz stays moderate, and the synthetic room
only gets what is above 120 Hz (the sub stays dry and tight); every onset has a shaped rise of at least 0.2 ms, so
nothing starts on a one-sample step.

Usage:
  python tools/build_launch_audio_r66.py --out D:/eva-r66-test/launch_sound
Needs numpy, scipy, soundfile and matplotlib (RAIL_AUDIO_DEPS, default F:/eva/.claude/codex-fb4-rail-work/audio-deps).
"""
from pathlib import Path
import argparse, html, json, sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
# First: stubs scipy.optimize._highspy when this environment lacks it, and puts soundfile on the path.
import build_at_field_r66 as atf  # noqa: E402
import numpy as np  # noqa: E402
import soundfile as sf  # noqa: E402
import build_ramiel_audio_r61 as r61  # noqa: E402
from build_ramiel_audio_r61 import RATE, times, osc, smooth, band_noise  # noqa: E402
from build_audio_r65 import hp, lp, fade_tail, room_ir, place, soft_limit  # noqa: E402
from build_at_field_r66 import rc_env, pulse, svf, norm, contact, resonate, thud, BAR  # noqa: E402
from scipy.ndimage import minimum_filter1d  # noqa: E402

CEIL = 0.89


def write_ogg(x, path, block=16384):
    """48 kHz mono Vorbis, written in blocks: this libsndfile build overflows its stack when one call hands it more
    than ~10 s of audio (the 14 s sequence crashed the process with no traceback)."""
    with sf.SoundFile(str(path), 'w', RATE, 1, format='OGG', subtype='VORBIS', compression_level=0.4) as f:
        x = x.astype(np.float32)
        for i in range(0, len(x), block):
            f.write(x[i:i + block])
    back, rate = sf.read(str(path))
    assert rate == RATE and abs(len(back) - len(x)) < 64, (path, len(back), len(x))
    return back


# --------------------------------------------------------------- building blocks
def rms1(x):
    return x / (np.sqrt(np.mean(x ** 2)) + 1e-12)


def noise(n_or_t, seed):
    n = n_or_t if isinstance(n_or_t, int) else len(n_or_t)
    return np.random.default_rng(seed).standard_normal(n)


def stack(t, f, ks, amps, seed, top=8500.0):
    """Harmonic partials k*f(t) of a swept pitch; each partial fades out as it nears `top`, so nothing aliases and
    the top stays moderate."""
    rng = np.random.default_rng(seed)
    ph = 2 * np.pi * np.cumsum(f) / RATE
    out = np.zeros_like(t)
    for k, a in zip(ks, amps):
        w = np.clip((top - k * f) / (0.3 * top), 0, 1)
        if w.any():
            out += a * w * np.sin(k * ph + rng.uniform(0, 2 * np.pi))
    return out


def ring(t, t0, freqs, taus, amps, seed, split=0.0, rise=0.0004, glide=0.0, glide_tau=0.05):
    """Struck metal: decaying partials with a raised-cosine onset. split > 0 makes each partial a doublet a few
    tenths of a hertz to a few hertz apart (two bending planes beating, a long ring that breathes); glide starts
    the partials a little sharp and lets them settle (the structure taking the load)."""
    rng = np.random.default_rng(seed)
    u = np.maximum(t - t0, 0)
    on = t >= t0
    bend = (1 + glide * np.exp(-u / glide_tau)) * on
    out = np.zeros_like(t)
    for f, tau, a in zip(freqs, taus, amps):
        d = split * rng.uniform(0.4, 1.0)
        for s, share in (((-0.5, 0.6), (0.5, 0.4)) if split else ((0.0, 1.0),)):
            ph = 2 * np.pi * np.cumsum((f + s * d) * bend) / RATE + rng.uniform(0, 2 * np.pi)
            out += share * a * np.sin(ph) * np.exp(-u / tau)
    return out * rc_env(t, t0, rise, 1e9)


def pulse_train(t, rate, start, stop, kernel, seed):
    """Stamps kernel(at, rng) each time the running phase of `rate` (Hz per sample) crosses a whole number."""
    rng = np.random.default_rng(seed)
    ph = np.cumsum(rate * ((t >= start) & (t < stop))) / RATE
    out = np.zeros_like(t)
    for i in np.nonzero(np.diff(np.floor(ph)) > 0)[0] + 1:
        k = kernel(t[i], rng)
        n = min(len(k), len(out) - i)
        out[i:i + n] += k[:n]
    return out


def sparks(t, seed, count, weight, lo, hi, tau=(0.0005, 0.0025)):
    """Electrical arcing: short band-passed bursts placed with density following `weight`, each with a 10-sample
    rise."""
    rng = np.random.default_rng(seed)
    src = rms1(atf.bp(rng.standard_normal(len(t)), lo, hi, 2))
    cdf = np.cumsum(np.maximum(weight, 0) + 1e-12)
    cdf /= cdf[-1]
    out = np.zeros_like(t)
    for at in np.searchsorted(cdf, rng.uniform(size=count)):
        tk = rng.uniform(*tau)
        n = int(tk * 7 * RATE)
        if at + n >= len(t):
            continue
        k = np.arange(n)
        out[at:at + n] += rng.uniform(0.25, 1.0) * src[at:at + n] * np.exp(-k / (tk * RATE)) * np.minimum(1, k / 10)
    return out


def slip(t, rate, power=4):
    """Stick-slip pulse shape at a (time-varying) rate."""
    return (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(rate) / RATE)) ** power


def cut_gate(t, at, fade=0.012):
    return 1 - smooth(at, at + fade, t)


def boom(t, start, f_hi, f_lo, tau, drive, sweep=0.08, rise=0.003, cut=260):
    return lp(pulse(t, f_hi, f_lo, sweep, rise, tau, drive, start=start), cut, 2)


def shaft_room(seed):
    """A tall steel-lined shaft: a flutter echo between the walls (58.5 ms round trip) over a long dark tail."""
    early = [(0.017, 0.42)] + [(0.017 + 0.0585 * k, 0.38 * 0.78 ** k) for k in range(1, 8)]
    return room_ir(1.6, seed, 0.7, early, bright=5200, dark=800)


def street_room(seed):
    """The street between towers: facade slaps arriving later and later, then a long open tail."""
    early = [(0.043, 0.36), (0.097, 0.3), (0.171, 0.25), (0.262, 0.19), (0.39, 0.14), (0.55, 0.1), (0.74, 0.07)]
    return room_ir(2.0, seed, 0.62, early, bright=4500, dark=700)


def place_dry_lows(x, ir, wet, cut=120):
    """build_audio_r65.place on everything above `cut` only: the sub stays dry, so the room cannot smear it into a
    seconds-long boom under the metal (round 1 of this script measured 90 % of the energy below 100 Hz)."""
    hi = hp(x, cut, 2)
    return x - hi + place(hi, ir, wet)


def finish(x, ir, wet, tail=0.15):
    x = hp(x, 28, 2)
    x = lp(x, 9500, 4)
    return fade_tail(place_dry_lows(x, ir, wet), tail)


def heavy_clank(t, at, seed, freqs, taus, amps, f_hi, f_lo, tau_boom, drive=2.4, split=1.0, lo=800, hi=7000,
                weights=(0.45, 0.75, 0.3, 0.12)):
    """A big steel part slamming home: low pulse + plate modes + a shaped contact burst + a short crunch."""
    b = boom(t, at, f_hi, f_lo, tau_boom, drive, sweep=0.03, rise=0.002, cut=320)
    r = norm(ring(t, at, freqs, taus, amps, seed, split=split))
    c = contact(t, at, seed + 1, lo, hi, 0.0003, 0.002)
    k = rms1(lp(noise(t, seed + 2), 2500, 2)) * rc_env(t, at, 0.0005, 0.015)
    return weights[0] * b + weights[1] * r + weights[2] * c + weights[3] * 0.25 * k


# --------------------------------------------------------------- launch_catapult
def catapult_a(take):
    seed = 9100 + 41 * take
    rng = np.random.default_rng(seed)
    t = times(3.75)
    t0, cut = 0.03, (3.15, 3.3)[take]
    u = np.clip((t - 0.06) / (cut - 0.06), 0, 1)
    # The magnetic latch lets go: a heavy clunk on the rack and the first deep shove.
    latch = contact(t, t0, seed + 1, 700, 6000, 0.0003, 0.0025)
    latch_ring = ring(t, t0, [86, 149, 231, 362, 584, 897], [0.32, 0.24, 0.16, 0.11, 0.07, 0.045],
                      [1, .8, .6, .45, .3, .2], seed + 2, split=1.2)
    sub = boom(t, t0, 78, 34, 0.42, 2.8, sweep=0.09, rise=0.004)
    # Linear-motor whine: an odd-heavy stack climbing from ~65 Hz to ~1 kHz, gritty from the inverter ripple.
    fw = rng.uniform(62, 70) * rng.uniform(15, 17) ** (u ** 0.9)
    ks = np.arange(1, 14)
    whine = np.tanh(1.7 * norm(stack(t, fw, ks, ks ** -1.05 * np.where(ks % 2, 1.0, 0.45), seed + 3)))
    whine *= 1 + 0.22 * np.sin(2 * np.pi * np.cumsum(fw / 3) / RATE)
    scream = stack(t, fw * 3.98, [1, 2], [1, 0.3], seed + 4, top=7000) * u ** 2.2
    w_env = smooth(0.04, 0.45, t) * (0.2 + 0.8 * u ** 1.3)

    # Coil stages firing as the rack passes them: thumps from 2.5 a second to ~45, fusing into a buzz.
    def coil(at, r):
        uu = float(np.clip((at - 0.06) / (cut - 0.06), 0, 1))
        tau = 0.045 * (1 - 0.7 * uu)
        tt = times(6 * tau)
        k = pulse(tt, 150 + 60 * uu, 62, tau * 0.5, 0.0012, tau, 2.0)
        k += 0.5 * ring(tt, 0.0, [r.uniform(380, 460), r.uniform(700, 900), r.uniform(1500, 1900)],
                        [0.02, 0.012, 0.007], [0.8, 1, .5], int(r.integers(1 << 30)))
        return (0.6 + 0.4 * uu) * k
    coils = pulse_train(t, 2.5 + 42 * u ** 1.35, 0.08, cut, coil, seed + 5)
    # Air and structure roar opening up with speed; a low rumble and a rising sub drone under it.
    roar = rms1(svf(noise(t, seed + 6), 160 + 2500 * u ** 1.6, 0.8, 'low')) * smooth(0.05, 0.6, t) * (0.12 + 0.88 * u ** 1.4)
    rumble = rms1(lp(noise(t, seed + 7), 95, 2)) * smooth(0.0, 0.3, t) * (0.35 + 0.65 * u)
    drone = np.tanh(2.2 * osc(33 + 24 * u)) * smooth(0.02, 0.5, t) * (0.45 + 0.55 * u)
    crackle = sparks(t, seed + 8, 110, u ** 2 * (t < cut), 1500, 6500)
    x = (0.8 * sub + 0.3 * latch + 0.45 * norm(latch_ring) + 0.6 * whine * w_env + 0.1 * norm(scream)
         + 0.5 * norm(coils) + 0.16 * roar + 0.07 * rumble + 0.08 * drone + 0.08 * norm(crackle))
    return finish(x * cut_gate(t, cut), shaft_room(seed + 9), 0.22)


def catapult_b(take):
    seed = 9200 + 43 * take
    rng = np.random.default_rng(seed)
    t = times(3.85)
    t0, cut = 0.03, (3.25, 3.4)[take]
    u = np.clip((t - 0.05) / (cut - 0.05), 0, 1)
    # Discharge: a crack and a burst of arcing, a deep boom and the rack's low frame ringing.
    crack = contact(t, t0, seed + 1, 600, 7500, 0.0003, 0.006)
    burst = sparks(t, seed + 2, 70, rc_env(t, t0, 0.002, 0.05), 1200, 6000)
    sub = boom(t, t0, 62, 30, 0.55, 3.2, sweep=0.12, rise=0.004, cut=220)
    frame = ring(t, t0 + 0.004, [63, 102, 148, 209, 301, 431, 640], [0.65, 0.48, 0.34, 0.24, 0.16, 0.1, 0.07],
                 [1, .85, .7, .55, .4, .28, .18], seed + 3, split=0.8)
    # Three detuned saw stacks climbing 38 -> ~190 Hz: a roaring drive, saturated, its low-pass opening with speed.
    f = rng.uniform(36, 40) * 5.0 ** (u ** 1.1)
    ks = np.arange(1, 25)
    eng = sum(g * stack(t, f * r, ks, 1.0 / ks, seed + 10 + j)
              for j, (r, g) in enumerate(((1.0, 1.0), (1.0071, 0.8), (0.5, 0.6))))
    eng = svf(np.tanh(2.4 * norm(eng)), 260 + 3200 * u ** 1.2, 0.75, 'low')
    shake = 1 + 0.2 * np.sin(2 * np.pi * np.cumsum(6 + 7 * u) / RATE)
    eng_env = smooth(0.03, 0.4, t) * (0.25 + 0.75 * u ** 1.2)
    whistle = stack(t, f * 9.5, [1], [1], seed + 4, 7500) + 0.45 * stack(t, f * 9.5 * 1.53, [1], [1], seed + 5, 7500)
    roar = rms1(svf(noise(t, seed + 6), 120 + 1900 * u ** 1.3, 0.6, 'band')) * smooth(0.04, 0.5, t) * (0.15 + 0.85 * u ** 1.3)
    drone = np.tanh(2.5 * osc(27 + 15 * u)) * smooth(0.02, 0.5, t) * (0.5 + 0.5 * u)
    x = (0.8 * sub + 0.35 * crack + 0.08 * norm(burst) + 0.55 * norm(frame) + 0.7 * norm(eng) * eng_env * shake
         + 0.08 * whistle * u ** 1.6 + 0.15 * roar + 0.08 * drone)
    x = x * cut_gate(t, cut)
    # The contactors drop out: a hard clunk right on the cut.
    x += heavy_clank(t, cut, seed + 7, [118, 197, 310, 505, 820, 1260], [0.16, 0.12, 0.09, 0.06, 0.04, 0.03],
                     [1, .8, .6, .45, .3, .2], 96, 44, 0.13, 2.2, split=1.5, lo=900, weights=(0.55, 0.3, 0.15, 0.1))
    return finish(x, shaft_room(seed + 8), 0.24)


# --------------------------------------------------------------- launch_hatch_slide
def hatch_a(take):
    seed = 9300 + 47 * take
    dur = 2.85
    t = times(dur)
    s1 = (2.18, 2.24)[take]
    s2 = s1 + (0.075, 0.1)[take]
    v = smooth(0.12, 0.55, t) * (1 - 0.6 * smooth(s1 - 0.45, s1 - 0.03, t)) * (1 - smooth(s1 - 0.03, s1 + 0.005, t))
    # The locks retract: two heavy clunks, and the hydraulics pressurise with a burst of hiss.
    unlock = sum(g * heavy_clank(t, a, seed + 20 + 5 * j, [96, 163, 250, 395, 610, 930], [0.2, 0.14, 0.1, 0.065, 0.045, 0.03],
                                 [1, .8, .6, .4, .28, .18], 115, 50, 0.08, 2.0, lo=500, hi=5000, weights=(0.5, 0.35, 0.18, 0.1))
                 for j, (a, g) in enumerate(((0.03, 0.8), (0.1 + 0.02 * take, 1.0))))
    flutter = 1 + 0.25 * rms1(lp(noise(t, seed + 2), 9, 2))
    hiss = band_noise(dur, 1200, 6500, seed + 1) * (0.9 * rc_env(t, 0.07, 0.03, 0.22) + 0.3 * v) * flutter
    # Steel panels grinding on their rails: stick-slip in noise drives a bank of low plate modes.
    drive = band_noise(dur, 60, 3000, seed + 3) * (0.3 + 0.7 * slip(t, 15 + 20 * v)) * v
    grind = resonate(drive, [(71, 1.0), (113, 0.9), (162, 0.8), (229, 0.7), (318, 0.55), (437, 0.45), (602, 0.35),
                             (828, 0.25), (1135, 0.16)], 0.07)
    # The armour edges scraping along their guides: the same stick-slip drives a few higher, shorter modes.
    edge_drive = band_noise(dur, 600, 6000, seed + 8) * (0.2 + 0.8 * slip(t, 15 + 20 * v, 6)) * v
    edge = resonate(edge_drive, [(1430, 1.0), (1990, 0.8), (2710, 0.55), (3580, 0.35)], 0.02)

    # The panels' rollers knocking over the rail joints.
    def roller(at, r):
        tt = times(0.25)
        return 0.35 * pulse(tt, 92, 46, 0.02, 0.002, 0.05, 1.8) + 0.5 * ring(
            tt, 0.0, [r.uniform(165, 195), r.uniform(270, 300), r.uniform(520, 600), r.uniform(980, 1100)],
            [0.06, 0.04, 0.03, 0.02], [1, .7, .5, .3], int(r.integers(1 << 30)))
    rollers = pulse_train(t, 6.0 * v, 0.15, s1, roller, seed + 4)
    rumble = rms1(lp(noise(t, seed + 5), 130, 2)) * v
    drone = np.tanh(2.0 * osc(31 + 6 * v)) * v
    m_env = smooth(0.05, 0.3, t) * (1 - smooth(s1 - 0.05, s1 + 0.25, t))
    mf = 42 + 26 * v
    motor = stack(t, mf, range(1, 11), [k ** -1.2 for k in range(1, 11)], seed + 6) * m_env
    mesh = stack(t, mf * 17, [1, 2], [1, .3], seed + 7) * m_env
    # End stops: each panel slams home, the second a beat later and a little lower.
    plates = np.array([124, 197, 289, 404, 551, 733, 987, 1340])
    ptaus = [0.55, 0.45, 0.36, 0.28, 0.2, 0.14, 0.1, 0.07]
    pamps = [1, .9, .8, .65, .5, .38, .26, .17]
    stops = (heavy_clank(t, s1, seed + 40, plates, ptaus, pamps, 96, 40, 0.22, 2.6)
             + 0.85 * heavy_clank(t, s2, seed + 50, plates * 0.93, ptaus, pamps, 89, 37, 0.22, 2.6))
    x = (0.5 * unlock + 0.07 * hiss + 0.55 * norm(grind) + 0.08 * norm(edge) + 0.3 * norm(rollers) + 0.05 * rumble
         + 0.05 * drone + 0.12 * norm(motor) + 0.02 * norm(mesh) + 0.9 * stops)
    return finish(x, street_room(seed + 9), 0.24, tail=0.2)


def hatch_b(take):
    seed = 9400 + 53 * take
    dur = 2.65
    t = times(dur)
    s = (2.05, 2.1)[take]
    v = smooth(0.1, 0.5, t) * (1 - 0.5 * smooth(s - 0.35, s - 0.02, t)) * (1 - smooth(s - 0.02, s + 0.005, t))
    p_env = smooth(0.0, 0.25, t) * (1 - smooth(s + 0.1, s + 0.6, t))
    # The pump: a 59 Hz hum with pressure ripple, a pump whine above it, fluid hiss and a gurgle in the lines.
    pf = 59 * (1 + 0.04 * v)
    pump = np.tanh(1.8 * norm(stack(t, pf, range(1, 15), [k ** -1.1 for k in range(1, 15)], seed + 1)))
    pump *= (1 + 0.2 * np.sin(2 * np.pi * 23 * t)) * p_env
    pwhine = stack(t, pf * 19, [1, 2], [1, .25], seed + 2) * p_env
    fluid = band_noise(dur, 900, 6000, seed + 3) * (0.5 + 0.3 * rms1(lp(noise(t, seed + 4), 6, 2)) * 0.5) * p_env
    gurgle = band_noise(dur, 300, 900, seed + 5) * (1 + 0.6 * rms1(lp(noise(t, seed + 6), 18, 2))) * p_env * v
    # The slide: stick-slip creaks (8-14 a second) through higher plate modes, a low grind under them.
    creak_drive = band_noise(dur, 150, 4000, seed + 7) * slip(t, 8 + 6 * v, 6) * v
    creak = resonate(creak_drive, [(212, 1), (347, .9), (498, .8), (731, .6), (1043, .45), (1490, .3), (1920, .2)], 0.04)
    grind = resonate(band_noise(dur, 50, 1500, seed + 8) * v, [(66, 1), (104, .8), (151, .6), (233, .4)], 0.06)
    rumble = rms1(lp(noise(t, seed + 9), 120, 2)) * v
    # The cushion valve opens just before the stop, then the panels meet their stops together (15 ms apart).
    cushion = band_noise(dur, 1500, 7000, seed + 10) * rc_env(t, s - 0.25, 0.12, 0.12) * (t < s + 0.4)
    plates = np.array([101, 163, 236, 331, 452, 607, 815, 1102])
    ptaus = [0.75, 0.6, 0.48, 0.36, 0.26, 0.18, 0.12, 0.08]
    pamps = [1, .92, .82, .68, .52, .38, .26, .16]
    stops = (heavy_clank(t, s, seed + 40, plates, ptaus, pamps, 82, 34, 0.3, 3.0)
             + 0.8 * heavy_clank(t, s + 0.015, seed + 50, plates * 1.04, ptaus, pamps, 80, 33, 0.25, 2.6)
             + 0.3 * heavy_clank(t, s + 0.13, seed + 60, plates * 1.02, [x * 0.4 for x in ptaus], pamps, 95, 45, 0.07, 1.8,
                                 weights=(0.4, 0.5, 0.12, 0.05)))
    after = band_noise(dur, 1200, 6000, seed + 11) * rc_env(t, s + 0.02, 0.02, 0.35)
    x = (0.2 * pump + 0.045 * norm(pwhine) + 0.08 * fluid + 0.05 * gurgle + 0.5 * norm(creak) + 0.45 * norm(grind)
         + 0.05 * rumble + 0.09 * cushion + 0.9 * stops + 0.06 * after)
    return finish(x, street_room(seed + 12), 0.24, tail=0.2)


# --------------------------------------------------------------- launch_rail_extend
def rail_a(take):
    seed = 9500 + 59 * take
    dur = 1.35
    t = times(dur)
    lock1 = (0.74, 0.77, 0.72)[take]
    lock2 = lock1 + (0.06, 0.085, 0.045)[take]
    f1 = (196, 182, 211)[take]
    m = smooth(0.03, 0.16, t) * (1 - smooth(lock1 - 0.03, lock1 + 0.01, t))
    # A geared servo winding up, then spun down as the rails lock.
    f = (150 + 290 * smooth(0.03, lock1, t) ** 0.8) * (1 - 0.45 * smooth(lock1, lock1 + 0.09, t))
    ks = np.arange(1, 11)
    servo = np.tanh(1.8 * norm(stack(t, f, ks, ks ** -1.0 * np.where(np.isin(ks, [3, 5]), 1.6, 1.0), seed + 1)))
    servo *= 1 + 0.2 * np.sin(2 * np.pi * np.cumsum(f / 2) / RATE)
    s_env = smooth(0.02, 0.1, t) * (1 - smooth(lock1 - 0.01, lock1 + 0.12, t))
    whine = stack(t, f * 3.5, [1, 2], [1, .25], seed + 2) * s_env

    def tick(at, r):
        tt = times(0.02)
        return ring(tt, 0.0, [r.uniform(2100, 2500), r.uniform(3200, 3600)], [0.003, 0.002], [1, .5], int(r.integers(1 << 30)), rise=0.0002)
    ticks = pulse_train(t, 30 + 80 * m, 0.05, lock1, tick, seed + 3)
    slide = resonate(band_noise(dur, 80, 2500, seed + 4) * m, [(138, 1), (229, .8), (361, .6), (547, .45), (820, .3)], 0.05)
    rumble = rms1(lp(noise(t, seed + 5), 180, 2)) * m

    # Each rail locks: a shaped contact, the beam's free-bar modes, a low pulse and the mass under it.
    def lock(a, fb, sd):
        return (0.35 * contact(t, a, sd, 1000, 8000, 0.00025, 0.0015)
                + 0.8 * norm(ring(t, a, fb * BAR[:5], [0.42, 0.33, 0.22, 0.14, 0.09], [1, .8, .6, .4, .25], sd + 1,
                                  split=1.5, glide=0.006, glide_tau=0.02))
                + 0.55 * boom(t, a, 125, 52, 0.1, 2.2, sweep=0.02, rise=0.0015, cut=350)
                + 0.35 * norm(ring(t, a, [96, 151, 238], [0.12, 0.09, 0.06], [1, .7, .5], sd + 2)))
    locks = lock(lock1, f1, seed + 10) + 0.95 * lock(lock2, f1 * 1.06, seed + 20)
    x = (0.3 * servo * s_env + 0.05 * norm(whine) + 0.06 * norm(ticks) + 0.18 * norm(slide) + 0.05 * rumble
         + 0.9 * locks)
    return finish(x, street_room(seed + 30), 0.2)


def rail_b(take):
    seed = 9600 + 61 * take
    dur = 1.35
    t = times(dur)
    lk = (0.8, 0.84, 0.77)[take]
    pawl = lk - (0.06, 0.075, 0.05)[take]
    fb = (150, 141, 162)[take]
    m = smooth(0.02, 0.14, t) * (1 - smooth(lk - 0.04, lk, t))
    p_env = smooth(0.0, 0.08, t) * (1 - smooth(lk, lk + 0.25, t))
    # The pump labours harder as the rails rise: hum, ripple, whine, fluid hiss and a gurgle.
    pf = 50 + 22 * smooth(0.05, lk, t)
    pump = np.tanh(2.0 * norm(stack(t, pf, range(1, 13), [k ** -1.1 for k in range(1, 13)], seed + 1)))
    pump *= (1 + 0.2 * np.sin(2 * np.pi * np.cumsum(3 * pf) / RATE)) * p_env
    pwhine = stack(t, pf * 21, [1], [1], seed + 2) * p_env
    flow = band_noise(dur, 700, 5000, seed + 3) * (0.3 + 0.7 * m) * p_env
    gurgle = band_noise(dur, 250, 900, seed + 4) * (1 + 0.6 * rms1(lp(noise(t, seed + 5), 18, 2))) * p_env * m
    slide = resonate(band_noise(dur, 60, 2000, seed + 6) * m, [(121, 1), (197, .8), (305, .6), (466, .4)], 0.05)
    # ka-CHUNK: the pawl clicks into its notch, then both rails lock 6 ms apart (a thick doubled hit).
    click = (0.25 * contact(t, pawl, seed + 7, 2000, 8000, 0.0002, 0.0008)
             + 0.3 * norm(ring(t, pawl, [1250, 2140, 3380], [0.035, 0.022, 0.014], [1, .6, .35], seed + 8, split=3, rise=0.0002)))

    def chunk(a, f, sd):
        return (0.35 * contact(t, a, sd, 800, 7000, 0.0003, 0.0022)
                + 0.75 * norm(ring(t, a, f * BAR[:5], [0.55, 0.4, 0.27, 0.17, 0.1], [1, .85, .6, .4, .25], sd + 1,
                                   split=1.2, glide=0.008, glide_tau=0.025))
                + 0.6 * boom(t, a, 105, 42, 0.14, 2.8, sweep=0.03, rise=0.002, cut=300)
                + 0.04 * rms1(lp(noise(t, sd + 2), 2200, 2)) * rc_env(t, a, 0.0005, 0.02))
    chunks = chunk(lk, fb, seed + 10) + 0.85 * chunk(lk + 0.006, fb * 1.045, seed + 20)
    puff = band_noise(dur, 1500, 6500, seed + 9) * rc_env(t, lk + 0.03, 0.012, 0.16)
    x = (0.15 * pump + 0.04 * norm(pwhine) + 0.05 * flow + 0.035 * gurgle + 0.15 * norm(slide) + 0.4 * click
         + 0.85 * chunks + 0.05 * puff)
    return finish(x, street_room(seed + 30), 0.2)


# --------------------------------------------------------------- launch_rush
def rush_env(t, tp, rise_pow, decay):
    pre = np.clip(t / tp, 0, 1)
    a = np.where(t < tp, pre ** rise_pow, np.exp(-np.maximum(t - tp, 0) / decay))
    # Doppler-like pitch factor: climbing as the giant comes up at the listener, dropping as it passes.
    dp = np.where(t < tp, 0.78 + 0.5 * pre ** 2, 0.86 + 0.42 * np.exp(-np.maximum(t - tp, 0) / 0.07))
    return a, dp


def rush_a(take):
    seed = 9700 + 67 * take
    dur = 1.9
    t = times(dur)
    tp = (1.0, 1.08)[take]
    a, dp = rush_env(t, tp, 2.6, 0.33)
    wind = rms1(lp(svf(noise(t, seed + 1), 220 + 2100 * (dp - 0.78) / 0.5, 0.75, 'band'), 6500, 2))
    roar = rms1(svf(noise(t, seed + 2), 180 + 1600 * a, 0.7, 'low'))
    body = rms1(lp(noise(t, seed + 3), 75, 2)) * a
    whoom = boom(t, tp - 0.06, 56, 23, 0.45, 2.4, sweep=0.14, rise=0.03, cut=200)
    hum = stack(t, 82 * dp, range(1, 7), [k ** -1.3 for k in range(1, 7)], seed + 4) * a
    flutter = 1 + 0.15 * np.sin(2 * np.pi * np.cumsum(9 + 9 * a) / RATE)
    x = (0.2 * wind * a + 0.2 * roar * a) * flutter + 0.06 * body + 0.4 * whoom + 0.08 * norm(hum)
    return finish(x, street_room(seed + 5), 0.2, tail=0.25)


def rush_b(take):
    seed = 9800 + 71 * take
    dur = 1.85
    t = times(dur)
    tp = (1.1, 1.0)[take]
    a, dp = rush_env(t, tp, 3.2, 0.28)
    flutter = 1 + 0.32 * np.sin(2 * np.pi * np.cumsum(12 + 14 * a) / RATE) * (0.6 + 0.4 * np.tanh(rms1(lp(noise(t, seed + 1), 5, 2))))
    w1 = rms1(svf(noise(t, seed + 2), 880 * dp, 9, 'band'))
    w2 = rms1(svf(noise(t, seed + 3), 1530 * dp, 11, 'band'))
    roar = rms1(svf(noise(t, seed + 4), 220 + 2400 * a, 0.7, 'low'))
    body = rms1(lp(noise(t, seed + 5), 75, 2)) * a
    grit = sparks(t, seed + 6, 140, (t > tp - 0.05) * np.exp(-np.maximum(t - tp, 0) / 0.4), 1500, 6000)
    whoom = boom(t, tp - 0.04, 50, 21, 0.5, 2.6, sweep=0.12, rise=0.025, cut=200)
    gust = rms1(lp(noise(t, seed + 7), 600, 2)) * rc_env(t, tp, 0.05, 0.5)
    x = (0.2 * roar * a * flutter + 0.06 * (w1 + 0.7 * w2) * a + 0.05 * body + 0.4 * whoom + 0.07 * gust
         + 0.06 * norm(grit))
    return finish(x, street_room(seed + 8), 0.2, tail=0.25)


# --------------------------------------------------------------- launch_stop
def rattles(t, t0, seed, count, lo, hi, spread=0.14, decay=0.2):
    """Loose parts chattering after the hit: small clanks thinning out."""
    rng = np.random.default_rng(seed)
    out = np.zeros_like(t)
    for k in range(count):
        at = t0 + 0.02 + rng.exponential(spread)
        fk = np.exp(rng.uniform(np.log(lo), np.log(hi)))
        out += (ring(t, at, [fk, 2.31 * fk, 3.9 * fk], [0.04, 0.025, 0.015], [1, .5, .25], seed + 100 + k)
                * rng.uniform(0.3, 1.0) * np.exp(-(at - t0) / decay))
    return out


def vent_hiss(t, tv, seed, decay=0.55, pulse_rate=0.0):
    """Pressure release: high-passed noise behind a low-pass closing from ~6.7 kHz to 2.4 kHz as pressure falls,
    level falling slowly, turbulent; pulse_rate > 0 adds a slowing valve flutter."""
    u = np.maximum(t - tv, 0)
    h = svf(hp(noise(t, seed), 500, 2), 2400 + 4300 * np.exp(-u / 0.6), 0.7, 'low')
    h = rms1(h) * rc_env(t, tv, 0.03, 1e9) / (1 + u / decay) * (1 + 0.2 * rms1(lp(noise(t, seed + 1), 12, 2)))
    if pulse_rate:
        h *= 1 + 0.4 * np.exp(-u / 0.5) * np.sin(2 * np.pi * np.cumsum(pulse_rate * (1 - 0.4 * np.minimum(u, 1)) * (t >= tv)) / RATE)
    return h


def stop_a(take):
    seed = 9900 + 73 * take
    dur = 2.5
    t = times(dur)
    t0 = 0.03
    base = (61, 57, 65)[take]
    tv = (0.34, 0.38, 0.31)[take]
    sub = boom(t, t0, 66, 32, 0.35, 3.2, sweep=0.08, rise=0.003, cut=240)
    crack = contact(t, t0, seed + 1, 900, 8500, 0.0003, 0.0035)
    crunch = rms1(lp(noise(t, seed + 2), 2800, 2)) * rc_env(t, t0, 0.0005, 0.03)
    body = thud(t, seed + 3, 650, 0.002, 0.09, start=t0)
    # The ring's weight sits in its 100 Hz - 1 kHz partials, where speakers carry a metallic ring; the bottom two
    # modes only underpin it.
    q = np.array([1, 1.46, 2.08, 2.84, 3.87, 5.21, 7.0, 9.36, 12.5, 16.6, 21.4])
    low_ring = ring(t, t0, base * q, [1.7, 1.5, 1.3, 1.1, 0.95, 0.8, 0.62, 0.46, 0.33, 0.22, 0.15],
                    [0.45, 0.6, 0.85, 0.9, 0.8, 0.7, 0.55, 0.42, 0.3, 0.2, 0.12], seed + 4, split=0.8, glide=0.01,
                    glide_tau=0.08)
    clang = ring(t, t0, [880, 1190, 1630, 2240, 3050], [0.25, 0.2, 0.15, 0.1, 0.07], [1, .8, .6, .4, .25], seed + 5, split=3)
    rat = rattles(t, t0, seed + 6, 14, 500, 2200)
    pop = lp(contact(t, tv, seed + 7, 300, 4000, 0.0005, 0.004), 3000, 2)
    hiss = vent_hiss(t, tv, seed + 8)
    vent = rms1(lp(noise(t, seed + 9), 350, 2)) * rc_env(t, tv, 0.02, 0.4)
    x = (0.75 * sub + 0.4 * crack + 0.1 * crunch + 0.45 * body + 0.9 * norm(low_ring) + 0.45 * norm(clang)
         + 0.18 * norm(rat) + 0.15 * pop + 0.17 * hiss + 0.03 * vent)
    return finish(x, street_room(seed + 10), 0.26, tail=0.35)


def stop_b(take):
    seed = 10000 + 79 * take
    dur = 2.5
    t = times(dur)
    t0 = 0.03
    t1 = t0 + (0.12, 0.14, 0.105)[take]
    base = (50, 47, 53)[take]
    tv1, tv2 = (0.4, 0.44, 0.37)[take], (0.66, 0.7, 0.62)[take]
    # The rack hits its stops, then the giant's mass settles into the restraints a moment later.
    sub = (boom(t, t0, 60, 30, 0.42, 3.4, sweep=0.1, rise=0.003, cut=220)
           + 0.6 * boom(t, t1, 52, 28, 0.32, 2.6, sweep=0.08, rise=0.006, cut=220))
    crack = contact(t, t0, seed + 1, 600, 6500, 0.0003, 0.005)
    crack2 = contact(t, t1, seed + 2, 500, 4000, 0.0006, 0.004)
    q = np.array([1, 1.52, 2.15, 2.97, 4.05, 5.4, 7.2, 9.6, 12.8, 16.9, 22.3])
    taus = np.array([2.0, 1.8, 1.6, 1.4, 1.15, 0.95, 0.75, 0.55, 0.4, 0.28, 0.18])
    amps = [0.4, 0.55, 0.8, 0.9, 0.85, 0.72, 0.58, 0.45, 0.32, 0.2, 0.12]
    low_ring = (ring(t, t0, base * q, taus, amps, seed + 3, split=0.6, glide=0.012, glide_tau=0.1)
                + 0.5 * ring(t, t1, base * q * 0.995, taus * 0.8, amps, seed + 4, split=0.6))
    # The frame flexes under the load: slowing stick-slip creaks through its low modes.
    u = np.maximum(t - t0, 0)
    g_drive = band_noise(dur, 100, 2000, seed + 5) * slip(t, 3 + 4 * np.exp(-u / 0.3), 6) * rc_env(t, t0 + 0.04, 0.05, 0.25)
    groan = resonate(g_drive, [(143, 1), (221, .8), (337, .6), (512, .4)], 0.06)
    clang = ring(t, t0, [690, 940, 1310, 1820, 2560], [0.3, .24, .18, .12, .08], [1, .8, .6, .4, .25], seed + 6, split=2.5)
    rat = rattles(t, t0, seed + 7, 9, 400, 1800, spread=0.18)
    hiss = vent_hiss(t, tv1, seed + 8, 0.5, pulse_rate=4.5) + 0.8 * vent_hiss(t, tv2, seed + 10, 0.6, pulse_rate=3.2)
    vent = rms1(lp(noise(t, seed + 12), 300, 2)) * (rc_env(t, tv1, 0.02, 0.35) + 0.7 * rc_env(t, tv2, 0.02, 0.4))
    x = (0.75 * sub + 0.32 * crack + 0.14 * crack2 + 0.9 * norm(low_ring) + 0.2 * norm(groan) + 0.38 * norm(clang)
         + 0.12 * norm(rat) + 0.1 * hiss + 0.03 * vent)
    return finish(x, street_room(seed + 13), 0.28, tail=0.35)


# --------------------------------------------------------------- launch_restraint_release
def restraint_a(take):
    seed = 10100 + 83 * take
    rng = np.random.default_rng(seed)
    dur = 1.5
    t = times(dur)
    at = [0.05] + [b + rng.uniform(-0.02, 0.02) for b in (0.23, 0.35, 0.6)]
    x = np.zeros_like(t)
    for j, (tb, g) in enumerate(zip(at, (0.85, 0.8, 0.9, 1.0))):
        f = rng.uniform(430, 680)
        sd = seed + 20 * j
        pre = norm(ring(t, tb - 0.014, [2650 * rng.uniform(.95, 1.05), 3900], [0.006, 0.004], [1, .5], sd, rise=0.0002))
        snap = contact(t, tb, sd + 1, 1200, 8000, 0.00025, 0.0013)
        pin = norm(ring(t, tb, [f, 2.42 * f, 4.08 * f, 6.3 * f], [0.24, 0.15, 0.09, 0.05], [1, .7, .45, .25], sd + 2, split=2))
        thunk = boom(t, tb, 140, 58, 0.07, 2.0, sweep=0.02, rise=0.0015, cut=400)
        mass = norm(ring(t, tb, [104, 171, 262], [0.09, 0.07, 0.05], [1, .6, .4], sd + 3))
        puff = band_noise(dur, 1500, 6000, sd + 4) * rc_env(t, tb + 0.004, 0.006, 0.08)
        x += g * (0.05 * pre + 0.35 * snap + 0.6 * pin + 0.45 * thunk + 0.3 * mass + 0.03 * puff)
    return finish(x, street_room(seed + 9), 0.2, tail=0.2)


def restraint_b(take):
    seed = 10200 + 89 * take
    rng = np.random.default_rng(seed)
    dur = 1.6
    t = times(dur)
    at = [0.05] + [b + rng.uniform(-0.025, 0.025) for b in (0.3, 0.46)]
    x = np.zeros_like(t)
    for j, tb in enumerate(at):
        sd = seed + 20 * j
        r = rng.uniform(0.92, 1.08)
        # chunk-clack: the pawl lifts, then the pin pulls out 22 ms later with a lower, longer ring.
        x += 0.2 * contact(t, tb, sd, 2000, 8000, 0.0002, 0.0008)
        x += 0.25 * norm(ring(t, tb, [1400 * r, 2380 * r, 3600 * r], [0.025, 0.016, 0.01], [1, .6, .35], sd + 1, rise=0.0002))
        tp = tb + 0.022
        f = rng.uniform(260, 420)
        x += 0.65 * norm(ring(t, tp, [f, 2.3 * f, 3.95 * f, 6.1 * f], [0.35, .22, .14, .08], [1, .7, .45, .25], sd + 2, split=1.5))
        x += 0.3 * contact(t, tp, sd + 3, 900, 7000, 0.0003, 0.0018)
        x += 0.5 * boom(t, tp, 110, 45, 0.11, 2.4, sweep=0.025, rise=0.002, cut=350)
        x += 0.03 * rms1(lp(noise(t, sd + 4), 2200, 2)) * rc_env(t, tp, 0.0005, 0.015)
    # The arms swing clear on hydraulics and hit their open stops.
    sw = (0.68, 0.71, 0.66)[take]
    end = sw + 0.32 + 0.03 * take
    s_env = smooth(sw, sw + 0.05, t) * (1 - smooth(end - 0.03, end + 0.02, t))
    fs = 260 - 90 * smooth(sw, end, t)
    servo = np.tanh(1.6 * norm(stack(t, fs, range(1, 9), [k ** -1.1 for k in range(1, 9)], seed + 5))) * s_env
    hiss = band_noise(dur, 1300, 6500, seed + 6) * rc_env(t, sw - 0.02, 0.04, 0.45)
    x += 0.12 * servo + 0.035 * hiss
    x += 0.9 * heavy_clank(t, end, seed + 7, [118, 190, 287, 430, 640, 960], [0.3, 0.22, 0.15, 0.1, 0.07, 0.05],
                           [1, .85, .65, .45, .3, .2], 90, 40, 0.14, 2.4, split=1.2)
    return finish(x, street_room(seed + 9), 0.2, tail=0.2)


# --------------------------------------------------------------- catalogue
# event -> (length, momentary-max target dB, sequence offset s, {variant: (title, description, maker, take names)})
EVENTS = {
    'launch_catapult': ('3-4 s', -13.0, 0.0, {
        'A': ('Linear-motor whine', 'Latch clunk and a 78->29 Hz shove; an odd-heavy whine climbs ~65 Hz -> ~1 kHz (a '
              'faint 4x scream on top), coil stages thump faster until they fuse into a buzz, roar opens up, arcing '
              'crackle thickens; hard 12 ms cut, only the shaft echo rings on.', catapult_a,
              ['cut at 3.15 s', 'cut at 3.30 s']),
        'B': ('Thunder rail', 'Discharge crack and 58->24 Hz boom with the frame ringing; three saturated saw stacks '
              'climb 38 -> 190 Hz behind an opening low-pass, turbine whistle, band roar, 6-13 Hz vibration; a '
              'contactor clunk lands on the cut.', catapult_b, ['cut at 3.25 s', 'cut at 3.40 s'])}),
    'launch_hatch_slide': ('2-3 s', -16.5, 4.2, {
        'A': ('Rolling armour', 'Two lock clunks and a pressurising hiss; stick-slip grinding through low plate '
              'modes (71-1135 Hz), roller knocks over rail joints, a gear motor; both panels slam their stops a '
              'beat apart.', hatch_a, ['stops 2.18 / 2.26 s', 'stops 2.24 / 2.34 s']),
        'B': ('Hydraulic ram', 'A 59 Hz pump with ripple and whine, fluid hiss and gurgle; creaking stick-slip scrape '
              'over a low grind; the cushion valve hisses, then one doubled clang and a rebound.', hatch_b,
              ['stop 2.05 s', 'stop 2.10 s'])}),
    'launch_rail_extend': ('1-1.5 s', -16.0, 6.9, {
        'A': ('Servo + double clank', 'A geared servo winds up 150 -> 440 Hz with rack ticks and a slide rumble, '
              'spins down as the rails lock: two hard beam clanks (free-bar modes) 45-85 ms apart.', rail_a,
              ['locks 60 ms apart', 'locks 85 ms apart, lower', 'locks 45 ms apart, higher']),
        'B': ('Hydraulic ka-CHUNK', 'A labouring pump (hum, ripple, whine, fluid), a pawl click, then both rails lock '
              '6 ms apart as one thick heavy CHUNK, and a pressure puff.', rail_b,
              ['pawl 60 ms early', 'pawl 75 ms early, lower', 'pawl 50 ms early, higher'])}),
    'launch_rush': ('1.5-2 s', -15.0, 7.9, {
        'A': ('Pressure blast', 'Wind roar climbing to the pass with a Doppler-like rise then drop, low body, a '
              'rounded displaced-air whoom at the moment it bursts out.', rush_a, ['peak 1.00 s', 'peak 1.08 s']),
        'B': ('Flutter + whistle', 'Heavier turbulence flutter, two Doppler gap whistles, a brighter roar, a deep whoom, '
              'a gust tail and lifted grit.', rush_b, ['peak 1.10 s', 'peak 1.00 s'])}),
    'launch_stop': ('2-2.5 s', -12.5, 9.1, {
        'A': ('Steel slam', 'Sub, shaped crack and crunch, a long low metallic ring (57-65 Hz base, beating '
              'doublets, 1.7 s), a short mid clang, rattling parts; one long vent hiss closing from 6.7 to 2.4 kHz.',
              stop_a, ['base 61 Hz, vent 0.34 s', 'base 57 Hz, vent 0.38 s', 'base 65 Hz, vent 0.31 s']),
        'B': ('Deep hammer', 'Two strikes (the rack hits, the mass settles in 105-140 ms later), a deeper 47-53 Hz '
              'ring held 2 s, the frame groaning, two pulsing valve hisses.', stop_b,
              ['settle 120 ms', 'settle 140 ms, deepest', 'settle 105 ms, highest'])}),
    'launch_restraint_release': ('1.5 s', -17.0, 12.2, {
        'A': ('Four snapping bolts', 'Four solenoid bolts 0.12-0.25 s apart: a tick, a snap, a short pin ring '
              '(430-680 Hz), a low thunk and a puff each; the last the heaviest.', restraint_a,
              ['take 0', 'take 1', 'take 2']),
        'B': ('Three pawl bolts + arms', 'Three heavy chunk-clack bolts (pawl, then a lower longer pin ring), then the '
              'arms swing clear on hydraulics and hit their open stops.', restraint_b, ['take 0', 'take 1', 'take 2'])}),
}


# --------------------------------------------------------------- leveling and measurement
def level(x, target, knee=0.86, window=0.005):
    """Momentary-max target. Peaks that would pass the knee are pulled down by a smooth gain (a minimum over
    +-window, then a moving average over the same span, which never exceeds the gain any sample needs), then
    soft_limit bends what is left under the 0.89 ceiling. Returns the signal and the total peak reduction (dB)."""
    g = 10 ** ((target - r61.momentary(x)) / 20)
    would = float(np.abs(x).max() * g)
    n = int(window * RATE)
    for _ in range(3):
        x = x * 10 ** ((target - r61.momentary(x)) / 20)
        need = np.minimum(1.0, knee / (np.abs(x) + 1e-12))
        if need.min() >= 1:
            break
        gg = minimum_filter1d(need, size=2 * n + 1, mode='nearest')
        x = x * np.convolve(gg, np.ones(2 * n + 1) / (2 * n + 1), mode='same')
    x = soft_limit(x * 10 ** ((target - r61.momentary(x)) / 20), CEIL)
    return x, round(float(20 * np.log10(max(would / np.abs(x).max(), 1.0))), 1)


def metrics(x):
    m = r61.measure(x)
    spec = np.abs(np.fft.rfft(x)) ** 2
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    total = spec.sum() + 1e-20

    def share(lo, hi):
        return round(float(10 * np.log10(spec[(f >= lo) & (f < hi)].sum() / total + 1e-12)), 1)
    peak = float(np.abs(x).max())
    onset = int(np.argmax(np.abs(x) > 0.01 * peak))
    early = np.abs(x[onset:onset + int(0.1 * RATE)])
    attack = 1000 * int(np.argmax(early >= 0.5 * early.max())) / RATE
    # Any edge that slipped through shows up above 12 kHz (every bus is low-passed at 9.5 kHz): worst 5 ms there.
    h = hp(x, 12000, 4)
    w = int(0.005 * RATE)
    k = len(h) // w
    hf12 = float(20 * np.log10(np.sqrt(np.mean(h[:k * w].reshape(k, w) ** 2, axis=1)).max() + 1e-12))
    def band(lo, hi):
        """Mean power in a band, dBFS (same measure as build_at_field_r66's band table)."""
        return round(float(10 * np.log10(spec[(f >= lo) & (f < hi)].sum() / len(x) ** 2 * 2 + 1e-12)), 1)
    return dict(seconds=m['seconds'], lufs=m['lufs'], mmax=m['momentary_max'], peak=round(peak, 3),
                tp_db=m['true_peak_db'], crest_db=m['crest_db'], centroid=m['centroid_hz'],
                sub=band(20, 100), body=band(100, 400), mid=band(400, 1000), pres=band(1000, 4000), top=band(4000, 24000),
                sub_share_db=share(20, 100), hf10_db=share(10000, 24000),
                hf12_5ms_dbfs=round(hf12, 1), attack_ms=round(attack, 2), last=m['last_sample'])


COLUMNS = [('seconds', 's'), ('lufs', 'LUFS'), ('mmax', 'Mmax'), ('peak', 'peak'), ('tp_db', 'true pk dB'),
           ('gr_db', 'limit dB'), ('crest_db', 'crest dB'), ('centroid', 'centroid Hz'), ('sub', '20-100 Hz'),
           ('body', '100-400 Hz'), ('mid', '400-1k'), ('pres', '1-4k'), ('top', '>4k'), ('sub_share_db', 'sub share dB'),
           ('hf10_db', '>10 kHz share dB'), ('hf12_5ms_dbfs', 'worst 5 ms >12 kHz dBFS'), ('attack_ms', 'attack ms'),
           ('last', 'last sample')]


# --------------------------------------------------------------- output
def spectrogram(takes, title, path):
    import matplotlib
    matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    gap = np.zeros(int(0.2 * RATE))
    starts, parts, pos = [], [], 0
    for a in takes:
        starts.append(pos / RATE)
        parts += [a, gap]
        pos += len(a) + len(gap)
    x = np.concatenate(parts)
    nfft, hop = 2048, 256
    win = np.hanning(nfft)
    xp = np.pad(x, (0, nfft))
    frames = np.array([np.abs(np.fft.rfft(xp[i:i + nfft] * win)) for i in range(0, len(x), hop)]).T
    db = 20 * np.log10(frames / (win.sum() / 2) + 1e-9)
    fr = np.fft.rfftfreq(nfft, 1 / RATE)
    tt = np.arange(frames.shape[1]) * hop / RATE
    keep = (fr >= 20) & (fr <= 20000)
    fig, ax = plt.subplots(figsize=(13, 4.0), dpi=100)
    im = ax.pcolormesh(tt, fr[keep], db[keep], shading='auto', cmap='magma', vmin=-100, vmax=-10)
    ax.set_yscale('log')
    ax.set_yticks([30, 60, 100, 200, 500, 1000, 2000, 4000, 10000])
    ax.set_yticklabels(['30', '60', '100', '200', '500', '1k', '2k', '4k', '10k'])
    ax.axhline(10000, color='white', lw=0.5, ls='--', alpha=0.6)
    for j, s in enumerate(starts):
        ax.text(s + 0.02, 17000, 'take %d' % j, color='white', fontsize=9, va='top')
    ax.set_ylim(20, 20000)
    ax.set_xlabel('seconds')
    ax.set_ylabel('Hz')
    ax.set_title(title)
    fig.colorbar(im, ax=ax, label='dBFS')
    fig.tight_layout()
    fig.savefig(path)
    plt.close(fig)


CSS = """
:root{--bg:#f4f3ef;--card:#fff;--ink:#1c1c1e;--muted:#66666c;--line:#e0ded7;--accent:#b4401f}
@media (prefers-color-scheme:dark){:root:not([data-theme="light"]){--bg:#131315;--card:#1c1c20;--ink:#ececef;--muted:#9a9aa2;--line:#2d2d33;--accent:#ff8a5c}}
:root[data-theme="dark"]{--bg:#131315;--card:#1c1c20;--ink:#ececef;--muted:#9a9aa2;--line:#2d2d33;--accent:#ff8a5c}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:15px/1.5 system-ui,-apple-system,"Segoe UI","Microsoft YaHei",sans-serif}
main{max-width:1200px;margin:0 auto;padding:24px 16px 64px}h1{font-size:24px;margin:0 0 4px}
.lede{color:var(--muted);margin:0 0 20px}section{background:var(--card);border:1px solid var(--line);border-radius:12px;padding:18px;margin:0 0 20px}
h2{font-size:19px;margin:0 0 2px}h3{font-size:16px;margin:0 0 2px}h3 span{color:var(--accent)}.desc{color:var(--muted);margin:0 0 10px;font-size:14px}
.pair{display:grid;grid-template-columns:1fr 1fr;gap:18px}.row{display:grid;grid-template-columns:minmax(120px,1fr) minmax(200px,1.6fr);gap:4px 12px;align-items:center;padding:6px 0;border-top:1px solid var(--line)}
audio{width:100%;height:34px}.tbl{overflow-x:auto;margin-top:12px}table{border-collapse:collapse;font-size:12.5px;width:100%;font-variant-numeric:tabular-nums}
th,td{padding:4px 7px;border-bottom:1px solid var(--line);text-align:right;white-space:nowrap}th:first-child,td:first-child{text-align:left}
th{color:var(--muted);font-weight:500}img{width:100%;border-radius:8px;margin-top:10px;border:1px solid var(--line)}
.note{font-size:13px;color:var(--muted)}code{font-size:13px}@media (max-width:760px){.pair{grid-template-columns:1fr}.row{grid-template-columns:1fr}}
"""


def page(out, groups, seqs):
    p = ['<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,'
         'initial-scale=1"><title>Launch Sound Candidates</title><style>%s</style></head><body><main>' % CSS,
         '<h1>EVA launch / surfacing sounds: R66 candidates</h1><p class="lede">Six events from the EP01 surfacing '
         'storyboard, two variants each (A, B), 2-3 takes. Every take is original seeded synthesis '
         '(<code>tools/build_launch_audio_r66.py</code>): no recording, sample or film/game audio is read or imitated. '
         '48 kHz mono Vorbis, not installed. Each event is leveled to a momentary-max target (400 ms window): stop '
         '-12.5, catapult -13, rush -15, rail -16, hatch -16.5, restraints -17. The sequences below place take 0 of '
         'each event on one timeline to judge the balance (catapult 0 s, hatch 4.2, rails 6.9, rush 7.9, stop 9.1, '
         'restraints 12.2).</p>']
    p.append('<section><h2>Whole sequence</h2>')
    for key, (path, peak) in seqs.items():
        p.append('<div class="row"><div><b>Variant %s chain</b><br><span class="note">all take-0 files%s</span></div>'
                 '<audio controls preload="none" src="%s"></audio></div>' % (
                     key, '' if peak <= 0.97 else ' (sum peaked %.2f, scaled to 0.97)' % peak, html.escape(path)))
    p.append('</section>')
    labels = dict(COLUMNS)
    summary = ['lufs', 'mmax', 'peak', 'gr_db', 'centroid', 'sub', 'body', 'mid', 'pres', 'top', 'hf10_db']
    p.append('<section><h2>Means per variant</h2><div class="tbl"><table><tr><th>event / variant</th>%s</tr>' % ''.join(
        '<th>%s</th>' % labels[k] for k in summary))
    for g in groups:
        for key, var in g['variants'].items():
            avg = {k: round(float(np.mean([r['m'][k] for r in var['rows']])), 1) for k in summary}
            p.append('<tr><td>%s %s</td>%s</tr>' % (html.escape(g['event']), key, ''.join('<td>%s</td>' % avg[k] for k in summary)))
    p.append('</table></div></section>')
    for g in groups:
        p.append('<section><h2>%s</h2><p class="desc">%s, momentary-max target %s dB</p><div class="pair">' % (
            html.escape(g['event']), html.escape(g['length']), g['target']))
        for key, var in g['variants'].items():
            p.append('<div><h3><span>%s</span> %s</h3><p class="desc">%s</p>' % (key, html.escape(var['title']), html.escape(var['desc'])))
            for r in var['rows']:
                p.append('<div class="row"><div><b>%s</b><br><span class="note">%s</span></div><audio controls '
                         'preload="none" src="%s"></audio></div>' % (html.escape(r['label']), html.escape(r['name']),
                                                                   html.escape(r['file'])))
            p.append('</div>')
        p.append('</div><div class="tbl"><table><tr><th>take</th>%s</tr>' % ''.join('<th>%s</th>' % h for _, h in COLUMNS))
        for key, var in g['variants'].items():
            for r in var['rows']:
                p.append('<tr><td>%s</td>%s</tr>' % (html.escape(r['label']), ''.join('<td>%s</td>' % r['m'][k] for k, _ in COLUMNS)))
        p.append('</table></div>')
        for key, var in g['variants'].items():
            p.append('<img src="%s" alt="Spectrogram of %s variant %s takes">' % (html.escape(var['spec']), html.escape(g['event']), key))
        p.append('</section>')
    p.append('<p class="note">Mmax = loudest 400 ms (BS.1770 K-weighted); LUFS = gated integrated loudness; limit dB = how '
             'far the peak would have gone past what was kept (smooth look-ahead gain plus soft limit); crest = peak / RMS '
             'of the active part; 20-100 Hz ... &gt;4k = mean power per band in dBFS; sub share and &gt;10 kHz share = '
             'that band\'s share of the whole file\'s energy; worst '
             '5 ms &gt;12 kHz = loudest 5 ms window above 12 kHz (an unshaped edge would show here, the buses are '
             'low-passed at 9.5 kHz); attack = onset to half of the first 100 ms peak.</p></main></body></html>')
    (out / 'index.html').write_text('\n'.join(p), encoding='utf8')


def build(out):
    out.mkdir(parents=True, exist_ok=True)
    groups, report, firsts = [], {}, {'A': [], 'B': []}
    for event, (length, target, offset, variants) in EVENTS.items():
        g = dict(event=event, length=length, target=target, variants={})
        for key, (title, desc, make, names) in variants.items():
            d = out / event
            d.mkdir(exist_ok=True)
            rows, xs = [], []
            for i, name in enumerate(names):
                x, gr = level(make(i), target)
                fn = '%s_%s%d.ogg' % (event, key.lower(), i)
                back = write_ogg(x, d / fn)
                xs.append(back)
                m = metrics(back)
                m['gr_db'] = gr
                rows.append(dict(label='%s%d' % (key, i), name=name, file='%s/%s' % (event, fn), m=m))
                print('%-26s %s%d %s' % (event, key, i, ' '.join('%s=%s' % (k, m[k]) for k, _ in COLUMNS)), flush=True)
            spec = 'spec_%s_%s.png' % (event, key)
            spectrogram(xs, '%s %s: %s' % (event, key, title), out / spec)
            g['variants'][key] = dict(title=title, desc=desc, rows=rows, spec=spec)
            firsts[key].append((offset, xs[0]))
        groups.append(g)
        report[event] = {k: v['rows'] for k, v in g['variants'].items()}
    seqs = {}
    for key, parts in firsts.items():
        total = max(int(o * RATE) + len(x) for o, x in parts)
        mix = np.zeros(total)
        for o, x in parts:
            mix[int(o * RATE):int(o * RATE) + len(x)] += x
        peak = float(np.abs(mix).max())
        if peak > 0.97:
            mix *= 0.97 / peak
        write_ogg(mix, out / ('sequence_%s.ogg' % key.lower()))
        seqs[key] = ('sequence_%s.ogg' % key.lower(), peak)
    page(out, groups, seqs)
    (out / 'measure.json').write_text(json.dumps(report, indent=1), encoding='utf8')
    return report


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('--out', type=Path, required=True)
    build(p.parse_args().out)


if __name__ == '__main__':
    main()
