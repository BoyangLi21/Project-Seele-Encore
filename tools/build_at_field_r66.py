"""R66 AT Field hit candidates (event eva_at_pressure): review set only, nothing is installed.

Every waveform is seeded mathematical synthesis (additive harmonic tones, swept sines, filtered noise, a
moving comb and a synthetic room). No recording, sample, film, TV or game audio is read or imitated, so
nothing here derives from official Evangelion audio.

Why: the owner finds the R65 take (tools/build_audio_r65.py at_pressure) unpleasant. It is an inharmonic
bell/glass clang (f0 270-400 Hz, bell partial ratios, 14-22 Hz tremolo) over a 4 ms high-passed noise strike,
so it reads as a tinny clang with a click, and it plays about once a second in a fight.

Round 1 (rejected 2026-11-29), four takes each, all leveled to the loudness of the shipped R65 takes:
  A  deep pulse + hum      a rounded 85->40 Hz pulse under a warm harmonic hum (82-124 Hz, a vowel-like
                           formant that differs per take) whose moving comb ripple slows as it decays
  B  soft crystal          the field still "rings", but harmonic: a glass-harmonica-like tone (G/A/B/D
                           pentatonic roots, soft 22 ms bloom) over a low pulse, with quiet high harmonics
                           lighting up one after another as the ripple spreads
  C  pressure wave         a low boom and a pushed-air noise whose low-pass closes, a short low-mid hum, and
                           a band of air sweeping down with a slowing shimmer

Round 2 (the owner rejected A/B/C: the field's impact should sound more like swords striking each other):
  D  clean sword clash     a shaped steel-on-steel strike, then two blades ringing on a few strong free-bar
                           partials (1.5-5 kHz, shimmering doublets, a slight downward zing), ~0.6 s, low knock
  E  heavy clash           lower, bigger blades meeting hard: a second contact a few ms later re-strikes the ring,
                           a crunch, a 115->50 Hz body and short low-mid mass resonances
  F  clash + scrape        the clean clash, then stick-slip grinding that drives the same blade modes, and a faint
                           shimmering field sheen

Usage:
  python tools/build_at_field_r66.py --out D:/eva-r66-test/at_sound             round 2 (D,E,F) + current
  python tools/build_at_field_r66.py --out <dir> --families A,B,C               round 1 again
Needs numpy, scipy and soundfile (RAIL_AUDIO_DEPS, default F:/eva/.claude/codex-fb4-rail-work/audio-deps).
"""
from pathlib import Path
import argparse, html, json, os, shutil, sys, types

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, os.environ.get('RAIL_AUDIO_DEPS', 'F:/eva/.claude/codex-fb4-rail-work/audio-deps'))


def _import_scipy_signal():
    """The shared motion-work environment lost scipy.optimize._highspy._core (2026-11-24); scipy.signal only
    needs it through an import chain, so a stub lets the filters load. Nothing here solves linear programs."""
    try:
        import scipy.signal  # noqa: F401
    except ModuleNotFoundError as e:
        if '_highspy' not in str(e):
            raise

        class _Any:
            def __getattr__(self, name):
                return _Any()

            def __call__(self, *a, **k):
                return _Any()

        stub = types.ModuleType('scipy.optimize._highspy._core')
        stub.__getattr__ = lambda name: _Any()
        sys.modules['scipy.optimize._highspy._core'] = stub
        import scipy.signal  # noqa: F401


_import_scipy_signal()
import numpy as np  # noqa: E402
import soundfile as sf  # noqa: E402

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_ramiel_audio_r61 as r61  # noqa: E402
from build_ramiel_audio_r61 import RATE, times, band_noise  # noqa: E402
from build_audio_r65 import hp, lp, bp, fade_tail, room_ir, place, to_lufs  # noqa: E402
from scipy.signal import lfilter  # noqa: E402
from scipy.ndimage import minimum_filter1d  # noqa: E402

CURRENT = [ROOT / ('src/main/resources/assets/projectseele/sounds/eva_at_pressure_r65_%d.ogg' % i) for i in range(4)]
DUR = 1.1


# --------------------------------------------------------------- building blocks
def rc_env(t, start, rise, tau, hold=0.0):
    """Raised-cosine rise (no corner, so no click) then exponential decay."""
    u = t - start
    up = np.where(u < 0, 0.0, np.where(u < rise, 0.5 - 0.5 * np.cos(np.pi * np.clip(u / rise, 0, 1)), 1.0))
    return up * np.exp(-np.maximum(u - rise - hold, 0) / tau)


def pulse(t, f_hi, f_lo, sweep_tau, rise, tau, drive, start=0.0):
    """A soft pressure pulse: a sine falling from f_hi to f_lo, rounded attack, gently saturated so its
    harmonics carry on speakers that cannot play 40 Hz."""
    u = np.maximum(t - start, 0)
    f = (f_lo + (f_hi - f_lo) * np.exp(-u / sweep_tau)) * (t >= start)
    s = np.sin(2 * np.pi * np.cumsum(f) / RATE)
    return np.tanh(drive * s) / np.tanh(drive) * rc_env(t, start, rise, tau)


def harmonic_tone(t, f0, ks, amps, tau1, slope, rise, seed, cents=0.0, start=0.0, bloom=0.0):
    """Harmonic partials k*f0(t) (f0 may bend); higher partials die faster, so the tone darkens as it fades.
    With cents > 0 every partial is a pair detuned +-cents: a slow chorus beat instead of a bell's clash.
    bloom > 0 lets higher partials rise later (rise * (1 + bloom * (k - 1))): the flare opens up after the
    hit instead of starting bright, so there is no edge on the attack."""
    rng = np.random.default_rng(seed)
    base = 2 * np.pi * np.cumsum(f0 * (t >= start)) / RATE
    u = np.maximum(t - start, 0)
    out = np.zeros_like(t)
    voices = [(-cents, 0.55), (cents, 0.45)] if cents else [(0.0, 1.0)]
    for k, a in zip(ks, amps):
        tau = tau1 / (1 + slope * (k - 1))
        part = np.zeros_like(t)
        for c, share in voices:
            part += share * a * np.sin(k * base * 2 ** (c / 1200) + rng.uniform(0, 2 * np.pi)) * np.exp(-u / tau)
        out += part * rc_env(t, start, rise * (1 + bloom * (k - 1)), 1e9)
    return out


def formant(f, centre, octaves, boost):
    return 1 + boost * np.exp(-0.5 * (np.log2(np.maximum(f, 1) / centre) / octaves) ** 2)


def slowing_phase(t, rate0, rate1, tau, seed):
    """LFO phase whose rate falls from rate0 to rate1: the ripple slows as it spreads."""
    rate = rate1 + (rate0 - rate1) * np.exp(-t / tau)
    return 2 * np.pi * np.cumsum(rate) / RATE + np.random.default_rng(seed).uniform(0, 2 * np.pi)


def ripple(x, t, seed, rate0, rate1, rate_tau, d_min, d_max, mix):
    """Two-tap chorus-flanger with delays swept in anti-phase: a moving comb that slides across the partials
    (the ripple running outward), with a little Doppler shimmer on the delayed copies."""
    phi = slowing_phase(t, rate0, rate1, rate_tau, seed)
    n = np.arange(len(x), dtype=float)
    out = x.copy()
    for offset in (0.0, np.pi):
        d = d_min + (d_max - d_min) * 0.5 * (1 + np.sin(phi + offset))
        out += mix * np.interp(n - d * RATE, n, x, left=0.0)
    return out / (1 + 2 * mix)


def svf(x, fc, q, mode):
    """Time-varying state-variable filter (topology-preserving, stable for any cutoff path)."""
    g = np.tan(np.pi * np.clip(fc, 10, RATE * 0.45) / RATE)
    k = 1.0 / q
    a1 = 1 / (1 + g * (g + k))
    a2 = g * a1
    a3 = g * a2
    ic1 = ic2 = 0.0
    out = np.empty(len(x))
    want_low = mode == 'low'
    for i, (v0, b1, b2, b3) in enumerate(zip(x.tolist(), a1.tolist(), a2.tolist(), a3.tolist())):
        v3 = v0 - ic2
        v1 = b1 * ic1 + b2 * v3
        v2 = ic2 + b2 * ic1 + b3 * v3
        ic1 = 2 * v1 - ic1
        ic2 = 2 * v2 - ic2
        out[i] = v2 if want_low else v1
    return out


def thud(t, seed, cut, rise, tau, start=0.0):
    """The body of the blow without a click: low-passed noise with a rounded rise."""
    n = lp(np.random.default_rng(seed).standard_normal(len(t)), cut, 2)
    return n / (np.abs(n).max() + 1e-9) * rc_env(t, start, rise, tau)


def norm(x):
    return x / (np.abs(x).max() + 1e-9)


def finish(x, seed, wet, decay=0.28):
    """Shared end: rumble filter, a soft synthetic space (darker than R65's 9 kHz room), and a 0.3 s fade."""
    x = hp(x, 25, 2)
    x = lp(x, 7000, 2)
    ir = room_ir(1.2, seed, decay, [(0.035, 0.28), (0.08, 0.18), (0.14, 0.12), (0.23, 0.08)], bright=5000, dark=700)
    return fade_tail(place(x, ir, wet), 0.3)


# --------------------------------------------------------------- A: deep pulse + hum
A_TAKES = [
    # f0 (Hz), formant centre (Hz), tilt, odd/even weights, ripple depth, colour name
    dict(f0=110.0, fc=430, tilt=1.1, odd=1.0, even=1.0, mix=0.65, name='warm "oh" hum'),
    dict(f0=98.0, fc=760, tilt=1.0, odd=1.0, even=0.35, mix=0.6, name='hollow "ah" hum (odd partials)'),
    dict(f0=123.5, fc=360, tilt=1.2, odd=1.0, even=1.0, mix=0.7, name='dark low hum'),
    dict(f0=82.4, fc=980, tilt=0.95, odd=0.7, even=1.0, mix=0.75, name='open octave-rich hum, wider ripple'),
]


def family_a(i):
    p = A_TAKES[i]
    seed = 8100 + 17 * i
    t = times(DUR)
    rng = np.random.default_rng(seed)
    low = lp(pulse(t, rng.uniform(84, 92), rng.uniform(39, 44), 0.06, 0.006, 0.18, 1.8), 420, 2)
    # The hum bends down a little under the load and settles.
    f0 = p['f0'] * (1 + 0.03 * np.exp(-t / 0.04)) * (1 - 0.045 * (1 - np.exp(-t / 0.35)))
    ks = np.arange(1, 15)
    amps = ks ** -p['tilt'] * formant(ks * p['f0'], p['fc'], 0.6, 3.0) * np.where(ks % 2, p['odd'], p['even'])
    hum = harmonic_tone(t, f0, ks, amps, 0.20, 0.10, 0.012, seed + 1, cents=5, bloom=0.25)
    hum = ripple(lp(hum, 4000, 2), t, seed + 2, 5.0, 1.2, 0.35, 0.5e-3, 2.1e-3, p['mix'])
    body = thud(t, seed + 3, 800, 0.003, 0.035)
    sheen = band_noise(DUR, 1800, 4800, seed + 4) * rc_env(t, 0.004, 0.014, 0.11)
    sheen = ripple(sheen, t, seed + 5, 6.0, 1.5, 0.3, 0.3e-3, 1.4e-3, 0.8)
    x = 0.34 * low + 0.6 * norm(hum) + 0.14 * body + 0.07 * norm(sheen)
    return finish(x, seed + 6, 0.18)


# --------------------------------------------------------------- B: soft crystal
B_TAKES = [
    dict(f0=220.0, ks=[1, 2, 3, 4, 5, 6], amps=[1, .55, .35, .22, .15, .09], name='round glass (A)'),
    dict(f0=293.66, ks=[1, 3, 5, 7], amps=[1, .42, .22, .1], name='hollow glass, odd partials (D)'),
    dict(f0=196.0, ks=[1, 2, 3, 4, 6, 8], amps=[1, .6, .28, .3, .14, .07], name='open octave/fifth (G)'),
    dict(f0=246.94, ks=[1, 2, 4, 5, 6], amps=[1, .35, .3, .22, .1], name='sweet, 5th harmonic lifted (B)'),
]


def family_b(i):
    p = B_TAKES[i]
    seed = 8200 + 19 * i
    t = times(DUR)
    rng = np.random.default_rng(seed)
    low = lp(pulse(t, rng.uniform(74, 82), rng.uniform(37, 41), 0.05, 0.007, 0.18, 1.4), 400, 2)
    f0 = p['f0'] * (1 - 0.006 * (1 - np.exp(-t / 0.4)))
    tone = harmonic_tone(t, f0, p['ks'], p['amps'], 0.22, 0.28, 0.022, seed + 1, cents=3, bloom=0.2)
    # The field breathes: a shallow swell whose rate slows from 11 to 3 Hz.
    tone *= 1 - 0.16 * np.exp(-t / 0.5) * (0.5 + 0.5 * np.sin(slowing_phase(t, 11, 3, 0.3, seed + 2)))
    tone = ripple(tone, t, seed + 3, 4.0, 1.0, 0.4, 0.4e-3, 1.6e-3, 0.4)
    under = harmonic_tone(t, f0 / 2, [1, 2], [1, 0.3], 0.15, 0.0, 0.01, seed + 4)
    # Hexagon cells lighting up outward: the tone's own high harmonics, one after another, soft and short.
    sparkle = np.zeros_like(t)
    for j, k in enumerate([k for k in range(5, 22) if 1800 <= k * p['f0'] <= 4200][:6]):
        sparkle += harmonic_tone(t, f0, [k], [k ** -0.6], rng.uniform(0.09, 0.18), 0, 0.006, seed + 10 + j,
                                 start=0.008 + 0.012 * j + rng.uniform(0, 0.012))
    air = band_noise(DUR, 2200, 5000, seed + 5) * rc_env(t, 0.006, 0.02, 0.14)
    air = ripple(air, t, seed + 6, 6.0, 1.5, 0.3, 0.3e-3, 1.4e-3, 0.8)
    body = thud(t, seed + 7, 700, 0.003, 0.03)
    x = (0.30 * low + 0.5 * norm(tone) + 0.13 * norm(under) + 0.06 * norm(sparkle) + 0.08 * body
         + 0.025 * norm(air))
    return finish(x, seed + 8, 0.2)


# --------------------------------------------------------------- C: pressure wave
C_TAKES = [
    dict(hi=72, lo=34, tau=0.22, second=0.0, push=850, hum=65.4, whoosh=2800, rumble=0.25, name='single push'),
    dict(hi=68, lo=32, tau=0.19, second=0.5, push=650, hum=61.7, whoosh=2200, rumble=0.25,
         name='double push (the field flexes back), darker'),
    dict(hi=64, lo=31, tau=0.26, second=0.0, push=800, hum=55.0, whoosh=3300, rumble=0.42,
         name='long rumble, brighter sweep'),
    dict(hi=80, lo=37, tau=0.18, second=0.0, push=1000, hum=73.4, whoosh=2600, rumble=0.18,
         name='tight punch, more shimmer'),
]


def family_c(i):
    p = C_TAKES[i]
    seed = 8300 + 23 * i
    t = times(DUR)
    rng = np.random.default_rng(seed)
    boom = pulse(t, p['hi'], p['lo'], 0.09, 0.008, p['tau'], 2.2)
    if p['second']:
        boom += p['second'] * pulse(t, p['hi'] * 0.9, p['lo'], 0.07, 0.01, p['tau'] * 0.8, 2.0, start=0.075)
    boom = lp(boom, 320, 2)
    # Pushed air: noise behind a low-pass that closes from push Hz to 140 Hz.
    noise = rng.standard_normal(len(t))
    push = svf(noise, 140 + (p['push'] - 140) * np.exp(-t / 0.11), 0.8, 'low') * rc_env(t, 0.0, 0.008, 0.15)
    rumble = lp(np.random.default_rng(seed + 1).standard_normal(len(t)), 110, 2) * rc_env(t, 0.01, 0.04, 0.22)
    f0 = p['hum'] * (1 - 0.05 * (1 - np.exp(-t / 0.3)))
    ks = np.arange(2, 10)
    hum = harmonic_tone(t, f0, ks, ks ** -1.0 * formant(ks * p['hum'], 420, 0.6, 2.0), 0.20, 0.15, 0.01, seed + 2, bloom=0.2,
                        cents=6)
    hum = ripple(hum, t, seed + 3, 4.5, 1.0, 0.35, 0.6e-3, 2.4e-3, 0.6)
    # A band of air running down as the wave spreads, then a quiet shimmer that slows.
    whoosh = svf(np.random.default_rng(seed + 4).standard_normal(len(t)),
                 500 + (p['whoosh'] - 500) * np.exp(-t / 0.2), 2.2, 'band') * rc_env(t, 0.01, 0.03, 0.2)
    whoosh = ripple(whoosh, t, seed + 5, 5.0, 1.2, 0.3, 0.4e-3, 1.8e-3, 0.7)
    shimmer = band_noise(DUR, 3000, 5500, seed + 6) * rc_env(t, 0.03, 0.05, 0.22)
    shimmer = ripple(shimmer, t, seed + 7, 7.0, 1.5, 0.3, 0.3e-3, 1.2e-3, 0.8)
    shimmer *= 1.6 if i == 3 else 1.0
    x = (0.40 * boom + 0.3 * norm(push) + 0.8 * p['rumble'] * norm(rumble) + 0.5 * norm(hum) + 0.12 * norm(whoosh)
         + 0.025 * norm(shimmer))
    return finish(x, seed + 8, 0.2, decay=0.32)


# --------------------------------------------------------------- round 2: blade on blade (D/E/F)
# Free-free bar bending modes: the partials of a thin steel bar or blade, nothing harmonic and nothing bell-like.
BAR = np.array([1.0, 2.756, 5.404, 8.933, 13.344, 18.638])
T0 = 0.002  # the strike lands 2 ms in, clear of fade_tail's 1 ms fade-in


def blade_modes(f1, contact, ft, torsion=0.45, lo=350, hi=9000):
    """One blade's partials: bending modes excited by where along the blade the hit lands (a mode with a node
    there stays quiet), plus a short slightly stretched torsional series. Weighted towards 1.5-5 kHz, where a
    blade sings, and rolled off above 6.5 kHz so the top stays moderate."""
    modes = [(f1 * q, abs(np.sin((i + 1.5) * np.pi * contact)) + 0.15) for i, q in enumerate(BAR)]
    modes += [(ft * j * (1 + 0.004 * j * j), torsion / j) for j in (1, 2, 3)]
    out = []
    for f, a in modes:
        if lo <= f <= hi:
            w = np.exp(-0.5 * (np.log2(f / 2800) / 1.45) ** 2) / np.sqrt(1 + (f / 6500) ** 4)
            out.append((f, a * w))
    return out


def blade_ring(t, start, modes, tau_ref, seed, zing=0.015, zing_tau=0.04, split=2.0, rise=0.0003):
    """The ring: each mode a doublet (the blade's two bending planes, a few hertz apart, so it shimmers), higher
    modes dying faster, all starting a little sharp and settling (the zing). A 0.3 ms raised-cosine onset: sharp,
    but no single-sample step."""
    rng = np.random.default_rng(seed)
    u = np.maximum(t - start, 0)
    bend = (1 + zing * np.exp(-u / zing_tau)) * (t >= start)
    out = np.zeros_like(t)
    for f, a in modes:
        # Capped below 2 kHz, and short under 1 kHz: the lowest blade modes add a thunk but must not hang on as
        # the low clang the owner disliked in R65.
        tau = tau_ref * min((2000 / f) ** 0.7, 1.15) * (0.45 if f < 1000 else 1.0)
        d = rng.uniform(0.3, 1.0) * split
        for df, share in ((-d / 2, 0.6), (d / 2, 0.4)):
            phase = 2 * np.pi * np.cumsum((f + df) * bend) / RATE + rng.uniform(0, 2 * np.pi)
            out += share * a * np.sin(phase) * np.exp(-u / tau)
    return out * rc_env(t, start, rise, 1e9)


def contact(t, start, seed, lo, hi, rise, tau):
    """Steel meeting steel: a band-limited noise burst a millisecond or two long, its first 0.2-0.3 ms rounded."""
    n = bp(np.random.default_rng(seed).standard_normal(len(t)), lo, hi, 2)
    return norm(n) * rc_env(t, start, rise, tau)


def clank(t, start, freqs, taus, amps, seed, rise=0.0006):
    """Short low-mid resonances under the blades (guard, arm, the giant's mass); gone in a tenth of a second."""
    rng = np.random.default_rng(seed)
    u = np.maximum(t - start, 0)
    out = sum(a * np.sin(2 * np.pi * f * u + rng.uniform(0, 2 * np.pi)) * np.exp(-u / tau)
              for f, tau, a in zip(freqs, taus, amps))
    return out * rc_env(t, start, rise, 1e9)


def resonate(x, modes, tau):
    """Drive the blade's modes with a signal (the scrape): one two-pole resonator per mode."""
    out = np.zeros_like(x)
    r = np.exp(-1 / (tau * RATE))
    for f, a in modes:
        w = 2 * np.pi * f / RATE
        out += a * lfilter([1 - r], [1, -2 * r * np.cos(w), r * r], x)
    return out


def finish_metal(x, seed, wet, decay=0.3):
    """Like finish(), with a brighter room and a 9.5 kHz 4th-order top so the air above 8 kHz stays moderate."""
    x = hp(x, 30, 2)
    x = lp(x, 9500, 4)
    ir = room_ir(1.2, seed, decay, [(0.031, 0.26), (0.074, 0.17), (0.13, 0.11), (0.21, 0.07)], bright=7000, dark=900)
    return fade_tail(place(x, ir, wet), 0.25)


def tame_peaks(x, target, knee=0.6, window=0.002):
    """A strike is mostly peak: at the loudness target it would run 2-5 dB into to_lufs' tanh soft limiter and be
    waveshaped. Pull those few milliseconds down with a smooth gain instead (look-ahead minimum over 2 ms, then
    a 2 ms average, which never exceeds the gain each sample needs), so the strike stays clean."""
    gain = 10 ** ((target - r61.lufs(x)) / 20)
    need = np.minimum(1.0, knee / (np.abs(x * gain) + 1e-12))
    n = int(window * RATE)
    g = minimum_filter1d(need, size=n + 1, mode='nearest')
    g = np.convolve(g, np.ones(n + 1) / (n + 1), mode='same')
    return x * np.minimum(g, need)


def two_blades(t, p, seed, tau_scale=1.0, start=T0):
    """Both blades ring: the second is a different size (r2) and is struck at a different point."""
    rng = np.random.default_rng(seed)
    m1 = blade_modes(p['f1'], p['contact'], p['ft'])
    m2 = blade_modes(p['f1'] * p['r2'], (p['contact'] * 1.37) % 0.5 + 0.05, p['ft'] * p['r2'] * 1.02)
    zing = rng.uniform(0.010, 0.022)
    ring = blade_ring(t, start, m1, p['tau'] * tau_scale, seed + 1, zing, rng.uniform(0.03, 0.05), 5.0)
    ring += 0.65 * blade_ring(t, start, m2, p['tau'] * tau_scale * 0.85, seed + 2, zing * 0.8, 0.04, 4.0)
    return ring, m1, m2


D_TAKES = [
    dict(f1=520, contact=0.23, ft=2350, tau=0.17, r2=1.07, name='short sword'),
    dict(f1=430, contact=0.31, ft=2050, tau=0.19, r2=1.09, name='long sword'),
    dict(f1=610, contact=0.18, ft=2700, tau=0.15, r2=1.06, name='knife-sized, brightest'),
    dict(f1=370, contact=0.37, ft=1800, tau=0.20, r2=1.10, name='broad blade, lowest ring'),
]


def family_d(i):
    p = D_TAKES[i]
    seed = 8400 + 29 * i
    t = times(DUR)
    ring, _, _ = two_blades(t, p, seed)
    burst = contact(t, T0, seed + 3, 1500, 9000, 0.00025, 0.0012)
    fizz = contact(t, T0, seed + 4, 4000, 8500, 0.0002, 0.006)
    body = lp(pulse(t, 150, 68, 0.02, 0.0015, 0.07, 1.6, start=T0), 400, 2)
    knock = thud(t, seed + 5, 900, 0.001, 0.02, start=T0)
    guard = clank(t, T0, [210, 330, 520], [0.045, 0.035, 0.025], [1, 0.6, 0.4], seed + 7)
    x = (0.55 * norm(ring) + 0.3 * burst + 0.06 * fizz + 0.62 * body + 0.2 * knock + 0.28 * norm(guard))
    return finish_metal(x, seed + 6, 0.18)


E_TAKES = [
    dict(f1=330, contact=0.27, ft=1650, tau=0.22, r2=1.15, flam=0.011, size=1.0, name='two greatswords'),
    dict(f1=280, contact=0.34, ft=1500, tau=0.24, r2=1.18, flam=0.008, size=0.9, name='giant blades, deepest'),
    dict(f1=380, contact=0.21, ft=1900, tau=0.20, r2=1.12, flam=0.014, size=1.1, name='sabres, late rebound'),
    dict(f1=250, contact=0.40, ft=1350, tau=0.25, r2=1.20, flam=0.010, size=0.8, name='cleaver-heavy, longest'),
]


def family_e(i):
    p = E_TAKES[i]
    seed = 8500 + 31 * i
    t = times(DUR)
    ring, m1, m2 = two_blades(t, p, seed)
    # They meet hard and rebound into each other a few milliseconds later: the modes are struck again.
    t1 = T0 + p['flam']
    ring += 0.4 * blade_ring(t, t1, m1, p['tau'], seed + 7, 0.008, 0.03, 5.0)
    ring += 0.3 * blade_ring(t, t1, m2, p['tau'] * 0.85, seed + 8, 0.006, 0.03, 4.0)
    burst = contact(t, T0, seed + 3, 1200, 8000, 0.0003, 0.0018) + 0.55 * contact(t, t1, seed + 4, 1000, 7000, 0.0003, 0.0015)
    crunch = lp(np.random.default_rng(seed + 5).standard_normal(len(t)), 2500, 2) * rc_env(t, T0, 0.0005, 0.012)
    body = lp(pulse(t, 115, 50, 0.03, 0.002, 0.12, 1.9, start=T0), 350, 2)
    s = p['size']
    mass = clank(t, T0, [150 * s, 240 * s, 380 * s, 600 * s], [0.07, 0.05, 0.035, 0.025], [1, 0.7, 0.5, 0.3], seed + 6)
    x = 0.5 * norm(ring) + 0.28 * norm(burst) + 0.12 * norm(crunch) + 0.7 * body + 0.5 * norm(mass)
    return finish_metal(x, seed + 9, 0.2, decay=0.32)


F_TAKES = [
    dict(f1=450, contact=0.29, ft=2150, tau=0.17, r2=1.08, at=0.06, length=0.16, slip=(140, 70), name='sword, medium slide'),
    dict(f1=520, contact=0.22, ft=2400, tau=0.16, r2=1.07, at=0.05, length=0.12, slip=(180, 90), name='short blade, quick slide'),
    dict(f1=380, contact=0.35, ft=1900, tau=0.19, r2=1.10, at=0.08, length=0.22, slip=(110, 55), name='long blade, long grind'),
    dict(f1=600, contact=0.19, ft=2650, tau=0.15, r2=1.06, at=0.045, length=0.10, slip=(200, 120), name='small blade, brief zip'),
]


def family_f(i):
    p = F_TAKES[i]
    seed = 8600 + 37 * i
    t = times(DUR)
    ring, m1, m2 = two_blades(t, p, seed)
    burst = contact(t, T0, seed + 3, 1500, 9000, 0.00025, 0.0012)
    body = lp(pulse(t, 140, 65, 0.02, 0.0015, 0.07, 1.6, start=T0), 400, 2)
    guard = clank(t, T0, [200, 320, 500], [0.045, 0.035, 0.025], [1, 0.6, 0.4], seed + 8)
    # The blades grind along each other: stick-slip pulses (slowing as the slide loses speed) in noise drive the
    # same blade modes, shorter-lived than the strike ring, plus a little bare grit.
    u = np.maximum(t - p['at'], 0)
    rate = p['slip'][1] + (p['slip'][0] - p['slip'][1]) * np.exp(-u / 0.1)
    slip = (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(rate) / RATE)) ** 6
    drive = band_noise(DUR, 1000, 9000, seed + 4) * rc_env(t, p['at'], 0.03, p['length']) * (0.35 + 0.65 * slip)
    scrape = norm(resonate(drive, m1 + [(f, 0.6 * a) for f, a in m2], 0.05)) + 0.12 * norm(hp(drive, 2500, 2))
    # The field's sheen: quiet air whose shimmer slows as it fades.
    sheen = band_noise(DUR, 2500, 6000, seed + 5) * rc_env(t, 0.01, 0.04, 0.22)
    sheen = ripple(sheen, t, seed + 6, 7.0, 1.5, 0.3, 0.3e-3, 1.4e-3, 0.8)
    x = (0.5 * norm(ring) + 0.28 * burst + 0.58 * body + 0.26 * norm(guard) + 0.2 * norm(scrape)
         + 0.035 * norm(sheen))
    return finish_metal(x, seed + 7, 0.2)


FAMILIES = {
    'A': ('Deep pulse + hum', 'A rounded 85->40 Hz pulse under a warm harmonic hum (82-124 Hz) with a '
          'vowel-like colour per take; a moving comb ripple sweeps the hum and slows as it fades.', family_a, A_TAKES),
    'B': ('Soft crystal barrier', 'Keeps a crystalline ring but harmonic and soft (22 ms bloom, no strike), '
          'pentatonic roots (G A B D) so random takes stay consonant, high harmonics lighting up one after another.',
          family_b, B_TAKES),
    'C': ('Pressure wave', 'A low boom and pushed air whose low-pass closes, a short low-mid hum, and a band of '
          'air sweeping down under a quiet slowing shimmer: weight first, least tonal.', family_c, C_TAKES),
    'D': ('Clean sword clash', 'A sharp steel-on-steel strike, then two blades ringing on a few strong bar partials '
          '(1.5-5 kHz, doublets that shimmer, a slight downward zing), gone in about 0.6 s; a short low knock under it.',
          family_d, D_TAKES),
    'E': ('Heavy clash', 'Bigger, lower blades meeting hard: two contacts a few ms apart re-strike the ring, a crunch, '
          'a 115->50 Hz body and short low-mid mass resonances under a longer ring.', family_e, E_TAKES),
    'F': ('Clash + scrape + field sheen', 'The clean clash, then the blades grind along each other (stick-slip noise '
          'driving the same blade modes) and a faint shimmering sheen of the field fades out.', family_f, F_TAKES),
}
# Round 1 (A/B/C, soft pulses) was rejected by the owner on 2026-11-29: he wants a sword-like metal clash.
PAGE = ['D', 'E', 'F']
STRIKES = {'D', 'E', 'F'}  # families whose strike peaks go through tame_peaks() before leveling


# --------------------------------------------------------------- measurement
def env_db(x, win=0.01):
    n = int(win * RATE)
    k = len(x) // n
    r = np.sqrt(np.mean(x[:k * n].reshape(k, n) ** 2, axis=1))
    return 20 * np.log10(r + 1e-12)


def metrics(x):
    m = r61.measure(x)
    peak = float(np.abs(x).max())
    onset = int(np.argmax(np.abs(x) > 0.01 * peak))
    first = x[onset:onset + int(0.02 * RATE)]
    crest20 = 20 * np.log10(np.abs(first).max() / (np.sqrt(np.mean(first ** 2)) + 1e-12))
    spec = np.abs(np.fft.rfft(x)) ** 2
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    total = spec.sum() + 1e-20
    hf4 = 10 * np.log10(spec[f >= 4000].sum() / total + 1e-12)
    pres = 10 * np.log10(spec[(f >= 1000) & (f < 4000)].sum() / total + 1e-12)
    ring = 10 * np.log10(spec[(f >= 1500) & (f < 5000)].sum() / total + 1e-12)
    hf8 = 10 * np.log10(spec[f >= 8000].sum() / total + 1e-12)
    above = f >= 200
    centroid200 = float((f[above] * spec[above]).sum() / (spec[above].sum() + 1e-20))
    o = x[onset:onset + int(0.03 * RATE)]
    so = np.abs(np.fft.rfft(o, 4096)) ** 2
    fo = np.fft.rfftfreq(4096, 1 / RATE)
    hf_onset = 10 * np.log10(so[fo >= 2000].sum() / (so.sum() + 1e-20) + 1e-12)
    e = env_db(x)
    top = e.max()
    below = np.where(e > top - 40)[0]
    t40 = (below[-1] + 1) * 0.01 - onset / RATE
    resid = e[78:82].mean() - top if len(e) > 82 else -99.0
    rise = (int(np.argmax(e >= top - 1)) + 1) * 0.01
    # The click itself: the peak of everything above 1 kHz during the first 20 ms (files are loudness-matched),
    # and how spiky that band is there (a noise strike is spiky, a blooming tone or soft air is not).
    hf_first = hp(x, 1000, 4)[onset:onset + int(0.02 * RATE)]
    click = 20 * np.log10(np.abs(hf_first).max() + 1e-9)
    hf_crest = 20 * np.log10(np.abs(hf_first).max() / (np.sqrt(np.mean(hf_first ** 2)) + 1e-12))
    # How instant the attack is: the peak of the first 2 ms against the whole file's peak (a strike is near 0 dB).
    first2 = 20 * np.log10(np.abs(x[onset:onset + int(0.002 * RATE)]).max() / peak + 1e-9)
    # Attack time: onset to the first sample at half the early peak (a digital step is ~0, a shaped strike 0.1-1 ms).
    early = np.abs(x[onset:onset + int(0.03 * RATE)])
    attack_ms = 1000 * int(np.argmax(early >= 0.5 * early.max())) / RATE
    # Mean power per band (dBFS), to see where the level sits: sub, low-mid body, mids, presence, top.
    band = {}
    for name, lo, hi in (('sub', 20, 100), ('body', 100, 400), ('mid', 400, 1000), ('pres', 1000, 4000), ('top', 4000, 24000)):
        band[name] = round(float(10 * np.log10(spec[(f >= lo) & (f < hi)].sum() / len(x) ** 2 * 2 + 1e-12)), 1)
    r1 = lambda v: round(float(v), 1)  # noqa: E731
    return dict(lufs=m['lufs'], peak=round(peak, 3), centroid=m['centroid_hz'], centroid200=round(centroid200),
                hf4k_db=r1(hf4), hf8k_db=r1(hf8), ring_db=r1(ring), attack_ms=round(attack_ms, 2), presence_1_4k_db=r1(pres), crest20_db=r1(crest20), hf_crest20_db=r1(hf_crest),
                first2ms_db=r1(first2), click_db=r1(click), hf_onset_db=r1(hf_onset), t40=round(float(t40), 2),
                resid08_db=r1(resid), env_peak_s=round(rise, 2), seconds=m['seconds'], bands=band)


# --------------------------------------------------------------- output
def write_ogg(x, path):
    sf.write(str(path), x.astype(np.float32), RATE, format='OGG', subtype='VORBIS', compression_level=0.4)
    back, rate = sf.read(str(path))
    assert rate == RATE
    return back


def rapid(takes, gap=0.8, order=(0, 1, 2, 3, 0)):
    """Five hits gap seconds apart, summed as the game would; scaled down only if the sum would clip."""
    step = int(gap * RATE)
    out = np.zeros(step * (len(order) - 1) + max(len(x) for x in takes))
    for j, k in enumerate(order):
        out[j * step:j * step + len(takes[k])] += takes[k]
    peak = float(np.abs(out).max())
    return (out * (0.97 / peak) if peak > 0.97 else out), peak


def spectrogram(takes, title, path):
    import matplotlib
    matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    gap = np.zeros(int(0.15 * RATE))
    x = np.concatenate([np.concatenate([a, gap]) for a in takes])
    nfft, hop = 2048, 256
    win = np.hanning(nfft)
    frames = np.array([np.abs(np.fft.rfft(np.pad(x, (0, nfft))[i:i + nfft] * win)) for i in range(0, len(x), hop)]).T
    db = 20 * np.log10(frames / (win.sum() / 2) + 1e-9)
    f = np.fft.rfftfreq(nfft, 1 / RATE)
    tt = np.arange(frames.shape[1]) * hop / RATE
    keep = (f >= 20) & (f <= 16000)
    fig, ax = plt.subplots(figsize=(13, 4.2), dpi=100)
    im = ax.pcolormesh(tt, f[keep], db[keep], shading='auto', cmap='magma', vmin=-100, vmax=-10)
    ax.set_yscale('log')
    ax.set_yticks([30, 60, 100, 200, 500, 1000, 2000, 4000, 8000, 16000])
    ax.set_yticklabels(['30', '60', '100', '200', '500', '1k', '2k', '4k', '8k', '16k'])
    ax.axhline(4000, color='white', lw=0.5, ls='--', alpha=0.6)
    for j in range(len(takes)):
        ax.text(j * (DUR + 0.15) + 0.02, 18000, 'take %d' % j, color='white', fontsize=9, va='top')
    ax.set_ylim(20, 20000)
    ax.set_xlabel('seconds')
    ax.set_ylabel('Hz')
    ax.set_title(title)
    fig.colorbar(im, ax=ax, label='dBFS')
    fig.tight_layout()
    fig.savefig(path)
    plt.close(fig)


COLUMNS = [('lufs', 'LUFS'), ('peak', 'peak'), ('centroid', 'centroid Hz'), ('centroid200', 'centroid >200 Hz'),
           ('ring_db', '1.5-5 kHz dB'), ('hf4k_db', '>4 kHz dB'), ('hf8k_db', '>8 kHz dB'), ('crest20_db', 'crest 20 ms dB'),
           ('attack_ms', 'attack ms'), ('first2ms_db', 'first 2 ms dB re peak'), ('click_db', 'click dBFS'),
           ('hf_onset_db', 'onset >2 kHz dB'), ('t40', 'tail -40 dB s'), ('resid08_db', 'left at 0.8 s dB'),
           ('seconds', 'length s')]
# The comparison table at the top of the page: harshness, brightness, body and pile-up.
SUMMARY = ['lufs', 'peak', 'centroid200', 'ring_db', 'hf4k_db', 'hf8k_db', 'crest20_db', 'attack_ms', 'click_db', 't40',
           'resid08_db']


def means(rows):
    return {k: round(float(np.mean([r['m'][k] for r in rows])), 2) for k, _ in COLUMNS}


def page(out, groups):
    css = """
:root{--bg:#f6f5f2;--card:#fff;--ink:#1d1d1f;--muted:#6b6b70;--line:#e2e0da;--accent:#7a3cd6}
@media (prefers-color-scheme:dark){:root:not([data-theme="light"]){--bg:#141416;--card:#1d1d21;--ink:#ececf0;--muted:#9a9aa3;--line:#2e2e34;--accent:#b48cff}}
:root[data-theme="dark"]{--bg:#141416;--card:#1d1d21;--ink:#ececf0;--muted:#9a9aa3;--line:#2e2e34;--accent:#b48cff}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:15px/1.5 system-ui,-apple-system,"Segoe UI","Microsoft YaHei",sans-serif}
main{max-width:1180px;margin:0 auto;padding:24px 16px 64px}h1{font-size:24px;margin:0 0 4px}
.lede{color:var(--muted);margin:0 0 24px}section{background:var(--card);border:1px solid var(--line);border-radius:12px;padding:18px;margin:0 0 20px}
h2{font-size:19px;margin:0 0 4px}h2 span{color:var(--accent)}.desc{color:var(--muted);margin:0 0 12px}
.row{display:grid;grid-template-columns:minmax(150px,1.2fr) minmax(220px,1.3fr);gap:6px 14px;align-items:center;padding:8px 0;border-top:1px solid var(--line)}
.row b{font-weight:600}audio{width:100%;height:36px}.rapid{background:color-mix(in srgb,var(--accent) 8%,transparent);border-radius:8px;padding:8px}
.tbl{overflow-x:auto;margin-top:10px}table{border-collapse:collapse;font-size:13px;width:100%;font-variant-numeric:tabular-nums}
th,td{padding:4px 8px;border-bottom:1px solid var(--line);text-align:right;white-space:nowrap}th:first-child,td:first-child{text-align:left}
th{color:var(--muted);font-weight:500}img{width:100%;border-radius:8px;margin-top:12px;border:1px solid var(--line)}
.note{font-size:13px;color:var(--muted)}@media (max-width:640px){.row{grid-template-columns:1fr}}
"""
    parts = ['<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" '
             'content="width=device-width,initial-scale=1"><title>AT Field Hits</title><style>%s</style></head><body><main>' % css,
             '<h1>AT Field hit: R66 candidates, round 2</h1><p class="lede">Event <code>eva_at_pressure</code>. '
             'Round 2 follows the owner\'s note that the field\'s impact sounds more like swords striking: a sharp '
             'steel clash with a high blade ring. Every take is original seeded synthesis (tools/build_at_field_r66.py), '
             'leveled to the current takes\' loudness. In game it plays at sounds.json volume 0.65, one random take per '
             'hit, often about once a second. Rapid fire = 5 hits 0.8 s apart (takes 0,1,2,3,0), summed with no '
             're-leveling. Round 1 (A/B/C, soft pulses, rejected) stays in index_round1.html.</p>']
    labels = dict(COLUMNS)
    parts.append('<section><h2>Family means</h2><p class="desc">1.5-5 kHz is the blade ring; &gt;8 kHz should stay '
                 'moderate; attack ms shows a sharp but shaped onset (0 = a one-sample digital step); left at 0.8 s is '
                 'the pile-up. Measures are explained at the bottom.</p><div class="tbl"><table><tr><th>family</th>%s</tr>' % ''.join(
                     '<th>%s</th>' % labels[k] for k in SUMMARY))
    for g in groups:
        avg = means(g['rows'])
        parts.append('<tr><td>%s</td>%s</tr>' % (html.escape(g['key'] + ' ' + g['title']),
                                                 ''.join('<td>%s</td>' % avg[k] for k in SUMMARY)))
    parts.append('</table></div></section>')
    for g in groups:
        parts.append('<section><h2><span>%s</span> %s</h2><p class="desc">%s</p>' % (
            html.escape(g['key']), html.escape(g['title']), html.escape(g['desc'])))
        for row in g['rows']:
            parts.append('<div class="row"><div><b>%s</b><br><span class="note">%s</span></div>'
                         '<audio controls preload="none" src="%s"></audio></div>' % (
                             html.escape(row['label']), html.escape(row['name']), html.escape(row['file'])))
        parts.append('<div class="row rapid"><div><b>Rapid fire</b><br><span class="note">5 hits, 0.8 s apart%s</span>'
                     '</div><audio controls preload="none" src="%s"></audio></div>' % (
                         html.escape(g['rapid_note']), html.escape(g['rapid'])))
        parts.append('<div class="tbl"><table><tr><th>take</th>%s</tr>' % ''.join('<th>%s</th>' % h for _, h in COLUMNS))
        for row in g['rows']:
            parts.append('<tr><td>%s</td>%s</tr>' % (html.escape(row['label']),
                                                     ''.join('<td>%s</td>' % row['m'][k] for k, _ in COLUMNS)))
        parts.append('</table></div><img src="%s" alt="Spectrogram of the four takes of %s"></section>' % (
            html.escape(g['spec']), html.escape(g['title'])))
    parts.append('<p class="note">centroid = power-weighted spectral centroid (r61.measure); centroid &gt;200 Hz '
                 'ignores the sub/thump; 1.5-5 kHz, &gt;4 kHz, &gt;8 kHz = share of the whole file energy; attack = '
                 'onset to half the early peak; crest 20 ms = peak/RMS of the first 20 ms; click = peak of the &gt;1 kHz band '
                 'in the first 20 ms (the strike), dBFS at matched loudness; first 2 ms = peak of the first 2 ms against the '
                 'file peak (an instant strike is near 0 dB, a rounded attack far below); onset &gt;2 kHz = '
                 'share of the first 30 ms above 2 kHz; tail -40 dB = time until the 10 ms envelope stays 40 dB under '
                 'its maximum; left at 0.8 s = level when the next hit of a rapid series lands.</p></main></body></html>')
    (out / 'index.html').write_text('\n'.join(parts), encoding='utf8')


def build(out, keys):
    out.mkdir(parents=True, exist_ok=True)
    report = {}
    groups = []
    (out / 'current').mkdir(exist_ok=True)
    cur = []
    rows = []
    for i, src in enumerate(CURRENT):
        dst = out / 'current' / src.name
        shutil.copyfile(src, dst)
        x, rate = sf.read(str(dst))
        assert rate == RATE
        cur.append(x)
        rows.append(dict(label='current %d' % i, name='R65 glass ring + strike', file='current/' + src.name, m=metrics(x)))
    target = float(np.mean([r['m']['lufs'] for r in rows]))
    mix, peak = rapid(cur)
    write_ogg(mix, out / 'current' / 'current_rapid.ogg')
    spectrogram(cur, 'Current R65 eva_at_pressure (4 takes)', out / 'spec_current.png')
    groups.append(dict(key='Current', title='R65 shipped', rows=rows, rapid='current/current_rapid.ogg',
                       rapid_note='' if peak <= 0.97 else ' (sum peaked %.2f, scaled to 0.97)' % peak,
                       spec='spec_current.png', rapid_peak=peak,
                       desc='Inharmonic glassy ring (f0 270-400 Hz, bell ratios, 14-22 Hz tremolo), 4 ms high-passed '
                            'noise strike, sub thump and knock.'))
    report['current'] = rows
    for key in keys:
        title, desc, make, takes = FAMILIES[key]
        d = out / key
        d.mkdir(exist_ok=True)
        xs = []
        rows = []
        for i in range(4):
            raw = make(i)
            if key in STRIKES:
                raw = tame_peaks(raw, target)
            # How far the peaks still go past the soft limiter's knee at the loudness target (0 = untouched).
            over = np.abs(raw).max() * 10 ** ((target - r61.lufs(raw)) / 20) / (0.7 * 0.89)
            x = to_lufs(raw, target)
            back = write_ogg(x, d / ('at_%s_%d.ogg' % (key.lower(), i)))
            xs.append(back)
            rows.append(dict(label='%s%d' % (key, i), name=takes[i]['name'], file='%s/at_%s_%d.ogg' % (key, key.lower(), i),
                             m=metrics(back), over_knee_db=round(float(20 * np.log10(max(over, 1.0))), 1)))
        mix, peak = rapid(xs)
        write_ogg(mix, d / ('at_%s_rapid.ogg' % key.lower()))
        spectrogram(xs, '%s: %s (4 takes)' % (key, title), out / ('spec_%s.png' % key))
        groups.append(dict(key=key, title=title, desc=desc, rows=rows, rapid='%s/at_%s_rapid.ogg' % (key, key.lower()),
                           rapid_note='' if peak <= 0.97 else ' (sum peaked %.2f, scaled to 0.97)' % peak,
                           spec='spec_%s.png' % key, rapid_peak=peak))
        report[key] = rows
    page(out, groups)
    (out / 'measure.json').write_text(json.dumps(dict(target_lufs=round(target, 2), groups=report), indent=1),
                                      encoding='utf8')
    print('target LUFS %.2f' % target)
    hdr = '%-10s' % 'take' + ''.join('%11s' % k[:10] for k, _ in COLUMNS)
    print(hdr)
    for g in groups:
        for r in g['rows']:
            print('%-10s' % r['label'] + ''.join('%11s' % r['m'][k] for k, _ in COLUMNS), r['m']['bands'],
                  'over knee %s dB' % r.get('over_knee_db', '-'))
        avg = means(g['rows'])
        print('%-10s' % (g['key'] + ' mean') + ''.join('%11.2f' % avg[k] for k, _ in COLUMNS),
              'rapid peak %.2f' % g['rapid_peak'])
    return report


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('--out', type=Path, required=True)
    p.add_argument('--families', default=','.join(PAGE), help='families to render and show (default %(default)s)')
    a = p.parse_args()
    build(a.out, [k.strip().upper() for k in a.families.split(',') if k.strip()])


if __name__ == '__main__':
    main()
