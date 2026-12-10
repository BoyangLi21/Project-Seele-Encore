"""R66 EVA launch / surfacing sound candidates, round 2: review set only, nothing is installed.

Round 1 (tools/build_launch_audio_r66.py, D:/eva-r66-test/launch_sound) was rejected on 2026-11-30: the owner
heard bells, harps and marimbas in it ("铃铛或者说竖琴或者说马林巴琴的声音都不要有，太难听了"). Those came from
every sustained pitched source in round 1:
  ring()       modal partial banks: latch/frame/stop rings (57-65 Hz bases, up to 2 s), mid clangs (690-3050 Hz),
               pin rings (260-680 Hz), roller/coil/tick/rattle partials, beam free-bar modes on the rail locks
  resonate()   two-pole resonator banks (tau 20-70 ms, Q up to ~250) driven by stick-slip noise: grind, edge,
               creak, slide, frame groan
  stack()      harmonic sine stacks on swept pitches: linear-motor whine, 4x scream, saw drive stacks, turbine
               whistle, gear motor + mesh whine, pump hum + whine, servo, rush hum
  osc() drone  saturated 27-57 Hz sines whose harmonics reach the mids
  svf band Q 9/11   the two narrow-band "gap whistles" in rush B
  periodic pulse trains with a fixed kernel (coil thumps up to 45/s): a harmonic buzz

Round 2 uses none of them. Everything is noise, shaped in time and through low-Q filters (Butterworth order 1-2
or state-variable filters at Q <= 1), plus sub-bass thumps (fast-falling sine sweeps low-passed at 110-150 Hz,
low drive so their harmonics stay under 150 Hz):
  thump        sub pulse, pitch falling fast, gone in 0.1-0.4 s
  burst        band-limited noise transient (crack, snap, click), 0.5-10 ms decay
  body         low-passed noise with a rounded rise (the dull weight of a hit)
  crash        noise behind a low-pass that closes from kHz to a few hundred Hz (a heavy steel mass settling,
               dull instead of ringing)
  grit         dense random noise grains (debris, rack teeth, rattles), each grain fresh noise
  scrape       broadband noise with irregular stick-slip bursts through a low-Q band that wanders at random
  hiss / vent  hydraulic hiss and pressure release (high-passed noise, closing low-pass, turbulent level)
  roar         noise behind a rising low-pass and a broad (Q 0.8) rising band: the catapult's low-to-high rush
  chug         noise whose level pulses at a pump's stroke rate (a rhythm in the level, no pitch)
Pulse trains are jittered and every kernel is fresh noise, so nothing repeats exactly enough to form a pitch.
The rooms use irregular early reflections (round 1's shaft room had a regular 58.5 ms flutter).

Checks, run on every decoded OGG:
  tonality     50 ms Hann frames every 10 ms (zero-padded to 4096 points). In each frame, a bin between 150 Hz and
               6 kHz is a peak when it is a local maximum over +-2 bins and stands more than 12 dB above the median
               of the frame's dB spectrum over +-1/3 octave (at least +-10 bins) around it. A peak track continues
               while the next frame has a peak within +-2 bins; its duration is frames x 10 ms. A file fails when
               any track lasts more than 80 ms. Frames quieter than -70 dBFS or 50 dB under the file's loudest
               frame are skipped (fade tails), and so are bins below the level of a -80 dBFS sine (the codec leaves
               isolated lines in near-silent bands). The worst track (longest, then most prominent) is
               reported with its median frequency, peak prominence and duration.
  flatness     spectral flatness (geometric / arithmetic mean power, 150 Hz - 6 kHz) per frame, printed every
               100 ms; white noise reads about 0.56 in a Hann periodogram, a pure tone about 0. Low-passed noise
               also reads low because of its tilt, so the tonality check is the gate, flatness is context.
  loudness     whole-file RMS matched to round 1's mean for the same event within 1 dB (durations kept equal to
               round 1's), peaks controlled as in round 1 (smooth look-ahead gain, then soft limit to 0.89).

Usage:
  frpy tools/build_launch_audio_r66_v2.py --out D:/eva-r66-test/launch_sound_v2 --ref D:/eva-r66-test/launch_sound
  frpy tools/build_launch_audio_r66_v2.py --check <dir>        tonality table for every .ogg under <dir>
Needs numpy, scipy, soundfile and matplotlib (RAIL_AUDIO_DEPS, default F:/eva/.claude/codex-fb4-rail-work/audio-deps).
"""
from pathlib import Path
import argparse, html, json, sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_launch_audio_r66 as v1  # noqa: E402  (puts scipy/soundfile on the path first)
import numpy as np  # noqa: E402
import soundfile as sf  # noqa: E402
import build_ramiel_audio_r61 as r61  # noqa: E402
from build_ramiel_audio_r61 import RATE, times, smooth  # noqa: E402
from build_audio_r65 import hp, lp, bp, room_ir, soft_limit  # noqa: E402
from build_at_field_r66 import rc_env, svf, norm  # noqa: E402
from build_launch_audio_r66 import write_ogg, rms1, noise, sparks, cut_gate, CEIL  # noqa: E402
from scipy.ndimage import minimum_filter1d, maximum_filter1d  # noqa: E402

# --------------------------------------------------------------- tonality and flatness
T_LO, T_HI, T_DB, T_DUR = 150.0, 6000.0, 12.0, 0.080
FRAME, HOP, NFFT = 0.050, 0.010, 4096
# A bin counts only above the level a -80 dBFS sine reaches in these frames (about 20 dB SPL at a loud playback
# level): below that the Vorbis encoder leaves isolated lines in near-silent bands that nobody can hear.
FLOOR_DB = 20 * np.log10(np.hanning(int(FRAME * RATE)).sum() / 2) - 80


def frames_db(x):
    n, h = int(FRAME * RATE), int(HOP * RATE)
    if len(x) < n:
        x = np.pad(x, (0, n - len(x)))
    idx = np.arange(0, len(x) - n + 1, h)
    win = np.hanning(n)
    fr = np.stack([x[i:i + n] for i in idx])
    level = 10 * np.log10(np.mean(fr ** 2, axis=1) + 1e-20)
    spec = np.abs(np.fft.rfft(fr * win, NFFT, axis=1)) ** 2
    return spec, level, np.fft.rfftfreq(NFFT, 1 / RATE)


def tonality(x, thresh=T_DB, min_dur=T_DUR):
    spec, level, f = frames_db(x)
    db = 10 * np.log10(spec + 1e-20)
    active = level > max(level.max() - 50, -70)
    k_lo, k_hi = np.searchsorted(f, T_LO), np.searchsorted(f, T_HI, side='right')
    med = np.full_like(db, np.inf)
    for k in range(k_lo, k_hi):
        a = max(0, min(np.searchsorted(f, f[k] / 2 ** (1 / 3)), k - 10))
        b = min(len(f), max(np.searchsorted(f, f[k] * 2 ** (1 / 3), side='right'), k + 11))
        med[:, k] = np.median(db[:, a:b], axis=1)
    prom = db - med
    peak = (db >= maximum_filter1d(db, 5, axis=1)) & (prom > thresh) & (db > FLOOR_DB) & active[:, None]
    peak[:, :k_lo] = False
    peak[:, k_hi:] = False
    count = np.zeros(db.shape[1], int)
    best_p = np.zeros(db.shape[1])
    start = np.zeros(db.shape[1], int)
    worst = (0, 0.0, 0.0, 0.0)  # frames, prominence, frequency, start time
    tracks = []
    for i in range(len(db)):
        prev_c = maximum_filter1d(count, 5)
        # carry the run's start and best prominence from whichever neighbour had the longest run
        arg = np.arange(len(count))
        nb = np.stack([np.clip(arg + d, 0, len(count) - 1) for d in (-2, -1, 0, 1, 2)])
        pick = nb[np.argmax(count[nb], axis=0), arg]
        new_c = np.where(peak[i], prev_c + 1, 0)
        new_start = np.where(prev_c > 0, start[pick], i)
        new_p = np.where(prev_c > 0, np.maximum(best_p[pick], prom[i]), prom[i])
        # runs that end here
        ended = (count > 0) & ~maximum_filter1d(new_c > 0, 5).astype(bool)
        for k in np.nonzero(ended)[0]:
            tracks.append((int(count[k]), float(best_p[k]), float(f[k]), int(start[k])))
        count = new_c
        start = np.where(peak[i], new_start, 0)
        best_p = np.where(peak[i], new_p, 0.0)
    for k in np.nonzero(count)[0]:
        tracks.append((int(count[k]), float(best_p[k]), float(f[k]), int(start[k])))
    if tracks:
        worst = max(tracks, key=lambda r: (r[0], r[1]))
    dur = worst[0] * HOP
    return dict(peak_hz=round(worst[2]), prom_db=round(worst[1], 1), dur_ms=round(1000 * dur),
                at_s=round(worst[3] * HOP, 2), passed=bool(dur <= min_dur + 1e-9),
                over_ms=round(1000 * sum(r[0] for r in tracks if r[0] * HOP > min_dur + 1e-9) * HOP))


def flatness(x, step=0.1):
    spec, level, f = frames_db(x)
    band = (f >= T_LO) & (f <= T_HI)
    s = spec[:, band] + 1e-20
    fl = np.exp(np.mean(np.log(s), axis=1)) / np.mean(s, axis=1)
    active = level > max(level.max() - 50, -70)
    per = int(round(step / HOP))
    series = []
    for i in range(0, len(fl), per):
        a = active[i:i + per]
        series.append(round(float(np.mean(fl[i:i + per][a])), 2) if a.any() else None)
    vals = fl[active]
    return dict(series=series, median=round(float(np.median(vals)), 3), p10=round(float(np.percentile(vals, 10)), 3))


def rms_db(x):
    return float(20 * np.log10(np.sqrt(np.mean(np.asarray(x, float) ** 2)) + 1e-12))


def check_dir(d):
    rows = []
    for p in sorted(Path(d).rglob('*.ogg')):
        x, rate = sf.read(str(p))
        assert rate == RATE, p
        if x.ndim > 1:
            x = x.mean(axis=1)
        t = tonality(x)
        fl = flatness(x)
        rows.append((p.relative_to(d).as_posix(), t, fl, rms_db(x)))
        print('%-58s %s worst %5d Hz %+5.1f dB %4d ms at %.2fs  flat med %.2f p10 %.2f  rms %.1f' % (
            rows[-1][0], 'PASS' if t['passed'] else 'FAIL', t['peak_hz'], t['prom_db'], t['dur_ms'], t['at_s'],
            fl['median'], fl['p10'], rows[-1][3]), flush=True)
    return rows


def narrowband(x, avg=20, step=5):
    """Context only: frames averaged over 200 ms, so a narrow band of noise (a whistle) stands out of the averaged
    noise floor; the largest prominence over +-1/3 octave between 150 Hz and 6 kHz."""
    spec, level, f = frames_db(x)
    active = level > max(level.max() - 50, -70)
    k_lo, k_hi = np.searchsorted(f, T_LO), np.searchsorted(f, T_HI, side='right')
    best = (0.0, 0.0)
    for i in range(0, max(1, len(spec) - avg + 1), step):
        if not active[i:i + avg].all():
            continue
        db = 10 * np.log10(spec[i:i + avg].mean(axis=0) + 1e-20)
        for k in range(k_lo, k_hi, 2):
            a = max(0, min(np.searchsorted(f, f[k] / 2 ** (1 / 3)), k - 10))
            b = min(len(f), max(np.searchsorted(f, f[k] * 2 ** (1 / 3), side='right'), k + 11))
            p = db[k] - np.median(db[a:b])
            if p > best[0] and db[k] > FLOOR_DB:
                best = (float(p), float(f[k]))
    return dict(nb_db=round(best[0], 1), nb_hz=round(best[1]))


# --------------------------------------------------------------- building blocks (noise only)
def seg(t, at, span, pre=0.02):
    return max(0, int(round((at - pre) * RATE))), min(len(t), int(round((at + span) * RATE)))


def put(t, i0, y):
    out = np.zeros_like(t)
    out[i0:i0 + len(y)] = y
    return out


def thump(t, at, f_hi, f_lo, sweep, tau, rise=0.003, drive=1.2, cut=130):
    """Sub-bass thump: a sine whose pitch falls fast from f_hi to f_lo, barely saturated and low-passed (4th order)
    at `cut`, so nothing of it stands above 150 Hz; gone in a few tau."""
    i0, i1 = seg(t, at, 8 * tau + 0.05)
    tt = t[i0:i1]
    u = np.maximum(tt - at, 0)
    f = (f_lo + (f_hi - f_lo) * np.exp(-u / sweep)) * (tt >= at)
    y = np.tanh(drive * np.sin(2 * np.pi * np.cumsum(f) / RATE)) / np.tanh(drive) * rc_env(tt, at, rise, tau)
    return put(t, i0, lp(y, cut, 4))


def burst(t, at, seed, lo, hi, rise, tau, order=2, hold=0.0):
    """Band-limited noise transient (crack, snap, click)."""
    i0, i1 = seg(t, at, hold + 8 * tau + 0.01)
    n = norm(bp(noise(i1 - i0, seed), lo, hi, order))
    return put(t, i0, n * rc_env(t[i0:i1], at, rise, tau, hold))


def body(t, at, seed, cut, rise, tau, order=2, hold=0.0):
    """The dull weight of a hit: low-passed noise with a rounded rise."""
    i0, i1 = seg(t, at, hold + 8 * tau + 0.01)
    n = norm(lp(noise(i1 - i0, seed), cut, order))
    return put(t, i0, n * rc_env(t[i0:i1], at, rise, tau, hold))


def crash(t, at, seed, f0, f1, sweep, tau, rise=0.0015, q=0.6, hold=0.0):
    """A heavy steel mass taking the blow: noise behind a low-pass (Q <= 0.7, no resonance) closing from f0 to f1,
    so the hit darkens as it dies instead of ringing on."""
    i0, i1 = seg(t, at, hold + 7 * tau + 0.01)
    tt = t[i0:i1]
    u = np.maximum(tt - at, 0)
    y = svf(noise(i1 - i0, seed), f1 + (f0 - f1) * np.exp(-u / sweep), q, 'low')
    y /= np.abs(y[:int(0.06 * RATE)]).max() + 1e-9
    return put(t, i0, y * rc_env(tt, at, rise, tau, hold))


def grains(t, seed, count, weight, lo, hi, tau=(0.0006, 0.003), order=2):
    """Dense random noise grains (debris, rack teeth, loose parts), placed with density following `weight`; every
    grain is a different stretch of noise, so no two are alike."""
    return sparks(t, seed, count, weight, lo, hi, tau) if order == 2 else _grains1(t, seed, count, weight, lo, hi, tau)


def _grains1(t, seed, count, weight, lo, hi, tau):
    rng = np.random.default_rng(seed)
    src = rms1(bp(rng.standard_normal(len(t)), lo, hi, 1))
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


def wander(t, seed, rate):
    """Slow random wobble, unit RMS."""
    return rms1(lp(noise(t, seed), rate, 2))


def scrape(t, v, seed, centre, q=0.8, rate=(8, 25), power=3, floor=0.3, lo=80, hi=5000, jitter=0.35):
    """Heavy slide: broadband noise in irregular stick-slip bursts (the rate wanders, the phase drifts), through a
    low-Q band whose centre wanders at random between centre[0] and centre[1] and rises with speed v."""
    r = (rate[0] + (rate[1] - rate[0]) * v) * np.exp(jitter * np.tanh(wander(t, seed + 1, 4)))
    ph = 2 * np.pi * np.cumsum(r) / RATE + 1.2 * wander(t, seed + 2, 3)
    env = (0.5 + 0.5 * np.sin(ph)) ** power
    c0, c1 = centre
    fc = c0 * (c1 / c0) ** np.clip(0.35 + 0.35 * v + 0.25 * np.tanh(wander(t, seed + 3, 2.5)), 0, 1)
    src = bp(noise(t, seed), lo, hi, 2)
    return rms1(svf(src * (floor + (1 - floor) * env), fc, q, 'band')) * v


def hiss(t, env, seed, lo=900, hi=7000, turb=0.25, rate=10):
    """Hydraulic hiss: band noise with a turbulent level."""
    return rms1(bp(noise(t, seed), lo, hi, 2)) * env * (1 + turb * wander(t, seed + 1, rate))


def rumble(t, seed, cut=100, order=2):
    return rms1(lp(noise(t, seed), cut, order))


def chug(t, rate, seed, cut=260, depth=0.65, power=2.0, jitter=0.12):
    """Pump strokes: low noise whose level pulses at the stroke rate (a rhythm in the level, never a pitch)."""
    r = rate * np.exp(jitter * wander(t, seed + 1, 2))
    env = (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(r) / RATE)) ** power
    return rumble(t, seed, cut) * (1 - depth + depth * env)


def jit_train(t, rate, start, stop, kernel, seed, jitter=0.3):
    """Stamps kernel(at, rng) at jittered intervals of 1/rate: each gap is 1/rate * (1 +- jitter), so the train
    never locks into a buzz."""
    rng = np.random.default_rng(seed)
    ph = np.cumsum(np.maximum(rate, 0) * ((t >= start) & (t < stop))) / RATE
    marks = np.concatenate([[1e-9], 1e-9 + np.cumsum(1 + jitter * rng.uniform(-1, 1, int(ph[-1]) + 2))])
    out = np.zeros_like(t)
    for i in np.searchsorted(ph, marks):
        if i >= len(t) - 1:
            continue
        k = kernel(t[i], rng)
        n = min(len(k), len(out) - i)
        out[i:i + n] += k[:n]
    return out


def dull_hit(t, at, seed, f_hi=90, f_lo=38, tau_sub=0.25, body_cut=500, tau_body=0.08, crash_from=4000,
             crash_to=300, crash_sweep=0.08, tau_crash=0.18, crack=(700, 6000, 0.003), w=(0.7, 1.4, 0.9, 0.3, 0.7, 0.35), tau_tail=None):
    """A big steel part slamming home, heavy and dull: sub thump + low noise body + a broad low-mid knock (first-order
    band, 200-1400 Hz) + a darkening crash + a crack + a low settling rumble. The noise layers carry the weight on
    small speakers and the rumble carries the size after the blow, where round 1 leaned on ringing partials."""
    tau_tail = tau_tail or max(0.12, 2.5 * tau_body)
    return (w[0] * thump(t, at, f_hi, f_lo, 0.04, tau_sub, rise=0.002, drive=1.3)
            + w[1] * body(t, at, seed, body_cut, 0.0015, tau_body)
            + w[2] * crash(t, at, seed + 1, crash_from, crash_to, crash_sweep, tau_crash)
            + w[3] * burst(t, at, seed + 2, crack[0], crack[1], 0.0003, crack[2])
            + w[4] * burst(t, at, seed + 3, 200, 1400, 0.001, 0.7 * tau_body, order=1)
            + w[5] * body(t, at + 0.004, seed + 4, 280, 0.012, tau_tail))


def debris(t, at, seed, count=60, decay=0.2, lo=500, hi=3000, tau=(0.001, 0.005)):
    """Loose parts chattering after a hit: short noise grains thinning out (round 1 rang them as tiny bells)."""
    return grains(t, seed, count, rc_env(t, at + 0.015, 0.01, decay), lo, hi, tau, order=1)


def shaft_room2(seed):
    """The launch shaft: steel walls, early reflections at irregular delays (a regular flutter would pitch)."""
    rng = np.random.default_rng(seed)
    d = np.sort(rng.uniform(0.015, 0.45, 9))
    early = [(float(x), float(0.42 * np.exp(-x / 0.2) * rng.uniform(0.7, 1.0))) for x in d]
    return room_ir(1.6, seed, 0.7, early, bright=5000, dark=800)


def street(seed):
    return v1.street_room(seed)


def done(x, ir, wet, tail=0.15):
    return v1.finish(x, ir, wet, tail)


# --------------------------------------------------------------- launch_catapult
def catapult_a(take):
    seed = 19100 + 41 * take
    t = times(3.75)
    t0, cut = 0.03, (3.15, 3.3)[take]
    u = np.clip((t - 0.06) / (cut - 0.06), 0, 1)
    latch = dull_hit(t, t0, seed + 1, 80, 34, 0.42, 420, 0.1, 3500, 260, 0.07, 0.2, (700, 6000, 0.0025))
    # The first shove: the sled's mass breaking loose, a low noise surge dying over ~0.35 s.
    shove = rumble(t, seed + 11, 300) * rc_env(t, t0 + 0.005, 0.02, 0.35)
    roar = rms1(svf(noise(t, seed + 2), 140 + 1500 * u ** 1.6, 0.7, 'low')) * smooth(0.04, 0.5, t) * (0.2 + 0.8 * u ** 1.3)
    climb = rms1(svf(noise(t, seed + 3), 90 * 14 ** (u ** 1.1), 0.8, 'band')) * smooth(0.05, 0.45, t) * (0.3 + 0.7 * u ** 1.1)
    rail = rumble(t, seed + 10, 320) * smooth(0.03, 0.4, t) * (0.3 + 0.7 * u)

    def coil(at, r):
        uu = float(np.clip((at - 0.06) / (cut - 0.06), 0, 1))
        tau = 0.04 * (1 - 0.6 * uu)
        tt = times(8 * tau + 0.03)
        k = 0.7 * thump(tt, 0.003, 120 + 40 * uu, 55, tau * 0.4, tau, rise=0.0015, cut=140)
        k += 0.6 * body(tt, 0.003, int(r.integers(1 << 30)), 180 + 400 * uu, 0.001, tau * 0.8)
        k += 0.15 * burst(tt, 0.003, int(r.integers(1 << 30)), 1500, 6500, 0.0002, 0.0015)
        return (0.6 + 0.4 * uu) * k
    coils = jit_train(t, 2.5 + 28 * u ** 1.35, 0.08, cut, coil, seed + 4)
    rum = rumble(t, seed + 5, 90, 4) * smooth(0.0, 0.3, t) * (0.35 + 0.65 * u)
    sub = rumble(t, seed + 6, 55, 4) * smooth(0.02, 0.5, t) * (0.4 + 0.6 * u)
    crackle = sparks(t, seed + 7, 140, u ** 2 * (t < cut), 1500, 6500)
    tear = rms1(bp(noise(t, seed + 8), 1800, 5000, 2)) * u ** 3
    x = (1.0 * latch + 0.36 * shove + 0.3 * roar + 0.24 * climb + 0.24 * rail + 0.5 * norm(coils) + 0.12 * rum + 0.16 * sub
         + 0.04 * norm(crackle) + 0.025 * tear)
    return done(x * cut_gate(t, cut), shaft_room2(seed + 9), 0.22)


def catapult_b(take):
    seed = 19200 + 43 * take
    t = times(3.85)
    t0, cut = 0.03, (3.25, 3.4)[take]
    u = np.clip((t - 0.05) / (cut - 0.05), 0, 1)
    crack = burst(t, t0, seed + 1, 600, 7500, 0.0003, 0.006)
    flash = sparks(t, seed + 2, 90, rc_env(t, t0, 0.002, 0.06), 1200, 6500)
    boom = thump(t, t0, 64, 28, 0.08, 0.55, rise=0.004, drive=1.4, cut=120)
    hit = body(t, t0, seed + 3, 380, 0.002, 0.14)
    mass = crash(t, t0 + 0.003, seed + 4, 5000, 220, 0.12, 0.4)
    grit = np.tanh(1.2 * rumble(t, seed + 5, 320))
    eng = rms1(svf(grit, 240 + 3000 * u ** 1.2, 0.7, 'low'))
    shake = 1 + 0.22 * np.sin(2 * np.pi * np.cumsum(6 + 7 * u) / RATE)
    eng_env = smooth(0.03, 0.4, t) * (0.25 + 0.75 * u ** 1.2)
    band = rms1(svf(noise(t, seed + 6), 120 + 1900 * u ** 1.3, 0.6, 'band')) * smooth(0.04, 0.5, t) * (0.15 + 0.85 * u ** 1.3)
    sub = rumble(t, seed + 7, 50, 4) * smooth(0.02, 0.5, t) * (0.5 + 0.5 * u)
    tear = rms1(bp(noise(t, seed + 8), 2500, 7000, 2)) * u ** 2.4 * (1 + 0.3 * wander(t, seed + 9, 20))
    crackle = sparks(t, seed + 10, 90, u ** 2.5 * (t < cut), 1800, 7000)
    x = (0.6 * boom + 0.35 * crack + 0.1 * norm(flash) + 0.35 * hit + 0.4 * mass + 0.42 * eng * eng_env * shake
         + 0.16 * band + 0.16 * sub + 0.05 * tear + 0.07 * norm(crackle))
    x = x * cut_gate(t, cut)
    x += 0.6 * dull_hit(t, cut, seed + 11, 96, 44, 0.13, 600, 0.05, 3000, 350, 0.04, 0.08, (900, 7000, 0.002))
    return done(x, shaft_room2(seed + 12), 0.24)


def catapult_c(take):
    seed = 19300 + 47 * take
    t = times(3.8)
    t0, cut = 0.03, (3.2, 3.35)[take]
    u = np.clip((t - 0.08) / (cut - 0.08), 0, 1)
    blast = crash(t, t0 + 0.005, seed + 1, 5000, 500, 0.25, 0.45, rise=0.006)
    shove = thump(t, t0, 70, 30, 0.1, 0.5, rise=0.006, drive=1.3)
    latch = dull_hit(t, t0, seed + 2, 105, 45, 0.12, 600, 0.05, 3000, 350, 0.04, 0.07, (800, 6500, 0.002))
    spring = hiss(t, rc_env(t, t0 + 0.01, 0.01, 0.5), seed + 3, 1200, 6000, 0.3, 12)

    def joint(at, r):
        uu = float(np.clip((at - 0.08) / (cut - 0.08), 0, 1))
        tt = times(0.25)
        k = 0.6 * thump(tt, 0.003, 100, 45, 0.02, 0.06 * (1 - 0.5 * uu), cut=130)
        k += 0.5 * body(tt, 0.003, int(r.integers(1 << 30)), 350 + 300 * uu, 0.0015, 0.035 * (1 - 0.5 * uu))
        k += 0.15 * burst(tt, 0.003, int(r.integers(1 << 30)), 600, 4000, 0.0003, 0.003)
        return (0.5 + 0.5 * uu) * k
    joints = jit_train(t, 3 + 19 * u ** 1.3, 0.15, cut, joint, seed + 4, jitter=0.25)
    roar = rms1(svf(noise(t, seed + 5), 160 + 1400 * u ** 1.5, 0.7, 'low')) * smooth(0.1, 0.6, t) * (0.15 + 0.85 * u ** 1.3)
    wind = rms1(svf(noise(t, seed + 6), 280 * 4.5 ** (u ** 1.2), 0.75, 'band')) * u ** 1.8 * (1 + 0.2 * wander(t, seed + 7, 9))
    rail = rumble(t, seed + 10, 320) * smooth(0.05, 0.5, t) * (0.3 + 0.7 * u)
    rum = rumble(t, seed + 8, 80, 4) * smooth(0.0, 0.4, t) * (0.4 + 0.6 * u)
    x = (0.4 * blast + 0.7 * shove + 0.5 * latch + 0.06 * spring + 0.45 * norm(joints) + 0.3 * roar + 0.18 * wind
         + 0.18 * rail + 0.16 * rum)
    x = x * cut_gate(t, cut)
    return done(x, shaft_room2(seed + 9), 0.22)


# --------------------------------------------------------------- launch_hatch_slide
def hatch_a(take):
    seed = 19400 + 53 * take
    dur = 2.85
    t = times(dur)
    s1 = (2.18, 2.24)[take]
    s2 = s1 + (0.075, 0.1)[take]
    v = smooth(0.12, 0.55, t) * (1 - 0.6 * smooth(s1 - 0.45, s1 - 0.03, t)) * (1 - smooth(s1 - 0.03, s1 + 0.005, t))
    m_env = smooth(0.05, 0.3, t) * (1 - smooth(s1 - 0.05, s1 + 0.25, t))
    unlock = sum(g * dull_hit(t, a, seed + 20 + 5 * j, 115, 50, 0.08, 500, 0.05, 2500, 300, 0.03, 0.06, (500, 5000, 0.002))
                 for j, (a, g) in enumerate(((0.03, 0.8), (0.1 + 0.02 * take, 1.0))))
    hs = hiss(t, 0.9 * rc_env(t, 0.07, 0.03, 0.22) + 0.3 * v, seed + 1, 1200, 6500, 0.25, 9)
    grind = scrape(t, v, seed + 3, (110, 520), 0.8, (12, 30), 4, 0.3, 50, 3000)
    edge = scrape(t, v, seed + 8, (1200, 3400), 0.9, (12, 30), 6, 0.15, 600, 6500)

    def roller(at, r):
        tt = times(0.2)
        return (0.5 * thump(tt, 0.003, 92, 46, 0.02, 0.05) + 0.5 * body(tt, 0.003, int(r.integers(1 << 30)), 300, 0.0015, 0.03)
                + 0.15 * burst(tt, 0.003, int(r.integers(1 << 30)), 400, 2500, 0.0003, 0.003))
    rollers = jit_train(t, 6.0 * v, 0.2, s1 - 0.05, roller, seed + 4, jitter=0.35)
    rum = rumble(t, seed + 5, 130) * v
    motor = chug(t, 14 + 6 * v, seed + 6, 170, 0.35) * m_env
    teeth = grains(t, seed + 7, 220, m_env * (0.3 + 0.7 * v), 700, 3500, (0.0004, 0.0015))
    stops = (dull_hit(t, s1, seed + 40, 96, 40, 0.22, 500, 0.12, 4000, 250, 0.08, 0.2, (700, 6000, 0.003))
             + 0.85 * dull_hit(t, s2, seed + 50, 89, 37, 0.22, 460, 0.12, 3600, 230, 0.08, 0.2, (700, 6000, 0.003)))
    rattle = debris(t, s1, seed + 60, 70, 0.22)
    x = (0.5 * unlock + 0.05 * hs + 0.3 * grind + 0.035 * edge + 0.3 * norm(rollers) + 0.08 * rum + 0.09 * motor
         + 0.04 * norm(teeth) + 0.9 * stops + 0.1 * norm(rattle))
    return done(x, street(seed + 9), 0.24, tail=0.2)


def hatch_b(take):
    seed = 19500 + 59 * take
    dur = 2.65
    t = times(dur)
    s = (2.05, 2.1)[take]
    v = smooth(0.1, 0.5, t) * (1 - 0.5 * smooth(s - 0.35, s - 0.02, t)) * (1 - smooth(s - 0.02, s + 0.005, t))
    p_env = smooth(0.0, 0.25, t) * (1 - smooth(s + 0.1, s + 0.6, t))
    pump = chug(t, 9 * (1 + 0.1 * v), seed + 1, 260, 0.6) * p_env
    low = rumble(t, seed + 2, 110, 4) * p_env
    fluid = hiss(t, p_env * (0.5 + 0.2 * v), seed + 3, 900, 6000, 0.3, 6)
    gurgle = rms1(bp(noise(t, seed + 5), 300, 900, 2)) * (1 + 0.6 * wander(t, seed + 6, 18)) * p_env * v
    creak = scrape(t, v, seed + 7, (220, 1300), 0.9, (8, 14), 6, 0.1, 150, 4000)
    grind = scrape(t, v, seed + 8, (60, 220), 0.7, (5, 9), 2, 0.5, 40, 1500)
    rum = rumble(t, seed + 9, 120) * v
    cushion = hiss(t, rc_env(t, s - 0.25, 0.12, 0.12) * (t < s + 0.4), seed + 10, 1500, 7000)
    stops = (dull_hit(t, s, seed + 40, 82, 34, 0.3, 450, 0.14, 4500, 240, 0.09, 0.25, (700, 6500, 0.003))
             + 0.8 * dull_hit(t, s + 0.015, seed + 50, 80, 33, 0.25, 420, 0.12, 4000, 240, 0.09, 0.2, (700, 6000, 0.003))
             + 0.3 * dull_hit(t, s + 0.13, seed + 60, 95, 45, 0.07, 600, 0.04, 3000, 400, 0.03, 0.06, (800, 5000, 0.002)))
    after = hiss(t, rc_env(t, s + 0.02, 0.02, 0.35), seed + 11, 1200, 6000)
    x = (0.25 * pump + 0.12 * low + 0.06 * fluid + 0.05 * gurgle + 0.12 * creak + 0.3 * grind + 0.07 * rum
         + 0.09 * cushion + 0.9 * stops + 0.06 * after + 0.1 * norm(debris(t, s, seed + 70, 50, 0.2)))
    return done(x, street(seed + 12), 0.24, tail=0.2)


def hatch_c(take):
    seed = 19600 + 61 * take
    dur = 2.8
    t = times(dur)
    s = (2.15, 2.22)[take]
    v = smooth(0.18, 0.7, t) * (1 - 0.55 * smooth(s - 0.5, s - 0.03, t)) * (1 - smooth(s - 0.03, s + 0.005, t))
    seal = dull_hit(t, 0.04, seed + 1, 100, 42, 0.2, 700, 0.07, 5000, 500, 0.06, 0.12, (800, 7000, 0.004))
    crumble = grains(t, seed + 2, 260, rc_env(t, 0.05, 0.02, 0.5) + 0.25 * v, 300, 3500, (0.001, 0.008), order=1)
    pebbles = grains(t, seed + 3, 45, rc_env(t, 0.12, 0.05, 0.6), 150, 1200, (0.003, 0.012), order=1)
    h_env = (0.25 + 0.75 * v) * smooth(0.0, 0.3, t) * (1 - smooth(s + 0.05, s + 0.5, t))
    hs = hiss(t, h_env, seed + 4, 1000, 6500, 0.35, 7)
    grind = scrape(t, v, seed + 5, (80, 300), 0.7, (6, 14), 3, 0.4, 40, 2500)
    scuff = scrape(t, v, seed + 6, (600, 2500), 0.8, (6, 14), 5, 0.1, 300, 6000)
    rum = rumble(t, seed + 7, 90, 4) * v
    stop = dull_hit(t, s, seed + 40, 78, 32, 0.35, 420, 0.16, 4500, 220, 0.1, 0.3, (600, 6000, 0.004))
    dust = grains(t, seed + 8, 120, rc_env(t, s + 0.03, 0.03, 0.4), 2000, 6500, (0.0003, 0.001))
    x = (0.55 * seal + 0.12 * norm(crumble) + 0.12 * norm(pebbles) + 0.05 * hs + 0.36 * grind + 0.07 * scuff
         + 0.1 * rum + 0.95 * stop + 0.12 * norm(debris(t, s, seed + 9, 70, 0.25)) + 0.04 * norm(dust))
    return done(x, street(seed + 10), 0.24, tail=0.2)


# --------------------------------------------------------------- launch_rail_extend
def rail_lock(t, a, sd, scale=1.0):
    return dull_hit(t, a, sd, 125 * scale, 52 * scale, 0.1, 650, 0.05, 3500, 350, 0.04, 0.09, (1000, 7000, 0.0015))


def rail_a(take):
    seed = 19700 + 67 * take
    t = times(1.35)
    lock1 = (0.74, 0.77)[take]
    lock2 = lock1 + (0.06, 0.085)[take]
    m = smooth(0.03, 0.16, t) * (1 - smooth(lock1 - 0.03, lock1 + 0.01, t))
    sp = smooth(0.03, lock1, t) ** 0.8 * (1 - 0.6 * smooth(lock1, lock1 + 0.12, t))
    s_env = smooth(0.02, 0.1, t) * (1 - smooth(lock1 - 0.01, lock1 + 0.14, t))
    servo = rms1(svf(noise(t, seed + 1), 250 + 650 * sp, 0.9, 'band')) * s_env
    servo_low = rumble(t, seed + 2, 200) * s_env
    teeth = grains(t, seed + 3, 75, m * (0.3 + 0.7 * sp), 900, 4500, (0.0003, 0.0012))
    slide = scrape(t, m, seed + 4, (120, 450), 0.8, (15, 35), 3, 0.4, 60, 2500)
    rum = rumble(t, seed + 5, 180) * m
    locks = rail_lock(t, lock1, seed + 10) + 0.95 * rail_lock(t, lock2, seed + 20, 0.95)
    x = (0.1 * servo + 0.06 * servo_low + 0.05 * norm(teeth) + 0.11 * slide + 0.04 * rum + 0.9 * locks
         + 0.12 * norm(debris(t, lock1, seed + 30, 30, 0.15)))
    return done(x, street(seed + 31), 0.2)


def rail_b(take):
    seed = 19800 + 71 * take
    t = times(1.35)
    lk = (0.8, 0.84)[take]
    pawl = lk - (0.06, 0.075)[take]
    m = smooth(0.02, 0.14, t) * (1 - smooth(lk - 0.04, lk, t))
    p_env = smooth(0.0, 0.08, t) * (1 - smooth(lk, lk + 0.25, t))
    pump = chug(t, 6 + 6 * smooth(0.05, lk, t), seed + 1, 280, 0.6) * p_env
    low = rumble(t, seed + 2, 110, 4) * p_env
    flow = hiss(t, (0.3 + 0.7 * m) * p_env, seed + 3, 700, 5000, 0.3)
    gurgle = rms1(bp(noise(t, seed + 4), 250, 900, 2)) * (1 + 0.6 * wander(t, seed + 5, 18)) * p_env * m
    slide = scrape(t, m, seed + 6, (100, 350), 0.75, (10, 20), 2, 0.5, 50, 2000)
    click = 0.25 * burst(t, pawl, seed + 7, 2000, 8000, 0.0002, 0.0008) + 0.2 * body(t, pawl, seed + 8, 1800, 0.0003, 0.006)

    def chunk(a, sd, scale=1.0):
        return dull_hit(t, a, sd, 105 * scale, 42 * scale, 0.14, 550, 0.06, 3200, 300, 0.05, 0.1, (800, 7000, 0.0022))
    chunks = chunk(lk, seed + 10) + 0.85 * chunk(lk + 0.006, seed + 20, 1.05)
    puff = hiss(t, rc_env(t, lk + 0.03, 0.012, 0.16), seed + 9, 1500, 6500)
    x = (0.11 * pump + 0.06 * low + 0.035 * flow + 0.025 * gurgle + 0.12 * slide + 0.5 * click + 0.85 * chunks
         + 0.06 * puff)
    return done(x, street(seed + 30), 0.2)


def rail_c(take):
    seed = 19900 + 73 * take
    t = times(1.35)
    steps = [(0.2, 0.42, 0.58), (0.18, 0.38, 0.55)][take]
    lk = (0.74, 0.71)[take]
    m = smooth(0.02, 0.12, t) * (1 - smooth(lk - 0.03, lk, t))
    flow = hiss(t, m * (0.4 + 0.6 * smooth(0.05, lk, t)), seed + 1, 800, 6000, 0.3, 8)
    rum = rumble(t, seed + 2, 150) * m
    slide = scrape(t, m, seed + 3, (140, 500), 0.8, (10, 22), 3, 0.4, 60, 3000)
    x = 0.04 * flow + 0.05 * rum + 0.1 * slide
    for j, a in enumerate(steps):
        g = 0.45 + 0.1 * j
        x += g * dull_hit(t, a, seed + 10 + 7 * j, 140, 60, 0.06, 800, 0.03, 3000, 400, 0.03, 0.05, (1000, 6500, 0.0015))
        x += 0.05 * hiss(t, rc_env(t, a + 0.004, 0.005, 0.06), seed + 11 + 7 * j, 1500, 6500)
    x += 0.9 * (rail_lock(t, lk, seed + 40) + 0.8 * rail_lock(t, lk + 0.012, seed + 50, 1.04))
    x += 0.09 * v1.vent_hiss(t, lk + 0.06, seed + 60, 0.35)
    return done(x, street(seed + 61), 0.2)


# --------------------------------------------------------------- launch_rush
def rush_a(take):
    seed = 20000 + 79 * take
    t = times(1.9)
    tp = (1.0, 1.08)[take]
    a, dp = v1.rush_env(t, tp, 2.6, 0.33)
    wind = rms1(lp(svf(noise(t, seed + 1), 220 + 2100 * (dp - 0.78) / 0.5, 0.75, 'band'), 6500, 2))
    roar = rms1(svf(noise(t, seed + 2), 180 + 1600 * a, 0.7, 'low'))
    low = rumble(t, seed + 3, 75) * a
    whoom = thump(t, tp - 0.06, 56, 23, 0.14, 0.45, rise=0.03, cut=110)
    push = crash(t, tp - 0.03, seed + 4, 3000, 250, 0.2, 0.35, rise=0.02)
    flutter = 1 + 0.15 * np.sin(2 * np.pi * np.cumsum(9 + 9 * a) / RATE)
    grit = grains(t, seed + 5, 90, (t > tp - 0.05) * np.exp(-np.maximum(t - tp, 0) / 0.35), 800, 5000, (0.0005, 0.003))
    x = ((0.2 * wind * a + 0.2 * roar * a) * flutter + 0.07 * low + 0.45 * whoom + 0.15 * push + 0.05 * norm(grit))
    return done(x, street(seed + 6), 0.2, tail=0.25)


def rush_b(take):
    seed = 20100 + 83 * take
    t = times(1.85)
    tp = (1.1, 1.0)[take]
    a, dp = v1.rush_env(t, tp, 3.2, 0.28)
    flutter = 1 + 0.32 * np.sin(2 * np.pi * np.cumsum(12 + 14 * a) / RATE) * (0.6 + 0.4 * np.tanh(wander(t, seed + 1, 5)))
    tear1 = rms1(svf(noise(t, seed + 2), 900 * dp, 0.7, 'band'))
    tear2 = rms1(svf(noise(t, seed + 3), 2600 * dp, 0.7, 'band'))
    roar = rms1(svf(noise(t, seed + 4), 220 + 2400 * a, 0.7, 'low'))
    low = rumble(t, seed + 5, 75) * a
    grit = grains(t, seed + 6, 140, (t > tp - 0.05) * np.exp(-np.maximum(t - tp, 0) / 0.4), 1500, 6000, (0.0005, 0.0025))
    whoom = thump(t, tp - 0.04, 50, 21, 0.12, 0.5, rise=0.025, cut=110)
    gust = rms1(lp(noise(t, seed + 7), 600, 2)) * rc_env(t, tp, 0.05, 0.5) * (1 + 0.3 * wander(t, seed + 8, 7))
    x = (0.2 * roar * a * flutter + 0.08 * (tear1 + 0.6 * tear2) * a * flutter + 0.06 * low + 0.45 * whoom
         + 0.08 * gust + 0.06 * norm(grit))
    return done(x, street(seed + 9), 0.2, tail=0.25)


def rush_c(take):
    seed = 20200 + 89 * take
    t = times(1.9)
    tp = (1.02, 1.1)[take]
    pre = smooth(0.0, tp, t) ** 2 * (t < tp + 0.02)
    deep = rumble(t, seed + 1, 70, 4) * (0.15 + 0.85 * pre) * (1 - smooth(tp + 0.05, tp + 0.8, t))
    cracking = grains(t, seed + 2, 160, pre ** 2 * (t < tp), 150, 2000, (0.002, 0.009), order=1)
    breach = crash(t, tp, seed + 3, 6500, 300, 0.15, 0.4, rise=0.006)
    whoom = thump(t, tp - 0.01, 60, 24, 0.12, 0.45, rise=0.01, cut=110)
    a, dp = v1.rush_env(t, tp, 3.0, 0.3)
    air = rms1(svf(noise(t, seed + 4), 250 + 2200 * a, 0.7, 'low')) * a
    shower = grains(t, seed + 5, 240, (t > tp) * np.exp(-np.maximum(t - tp, 0) / 0.45), 300, 4000, (0.001, 0.007), order=1)
    clods = grains(t, seed + 6, 40, (t > tp + 0.15) * np.exp(-np.maximum(t - tp, 0) / 0.5), 120, 900, (0.004, 0.015), order=1)
    x = (0.09 * deep + 0.1 * norm(cracking) + 0.45 * breach + 0.4 * whoom + 0.26 * air + 0.14 * norm(shower)
         + 0.1 * norm(clods))
    return done(x, street(seed + 7), 0.2, tail=0.25)


# --------------------------------------------------------------- launch_stop
def stop_a(take):
    seed = 20300 + 97 * take
    t = times(2.5)
    t0 = 0.03
    tv = (0.34, 0.38)[take]
    sub = thump(t, t0, (66, 60)[take], 32, 0.08, 0.38, rise=0.005, drive=1.4, cut=120)
    weight = rumble(t, seed + 1, 70, 4) * rc_env(t, t0, 0.004, 0.25)
    crack = burst(t, t0, seed + 2, 900, 6500, 0.0003, 0.0035)
    crunch = rms1(lp(noise(t, seed + 3), 2800, 2)) * rc_env(t, t0, 0.0005, 0.03)
    hit = body(t, t0 + 0.001, seed + 4, 650, 0.004, 0.11)
    mass = crash(t, t0 + 0.003, seed + 5, 4000, 300, 0.1, 0.45, rise=0.003)
    settle = rumble(t, seed + 6, 140) * rc_env(t, t0 + 0.02, 0.03, 0.7)
    # The structure booming after the blow, as noise: 80-450 Hz, dying over ~0.6 s (round 1 rang 11 partials here).
    boom = rms1(bp(noise(t, seed + 12), 80, 450, 2)) * rc_env(t, t0 + 0.004, 0.015, 0.8) * (1 + 0.15 * wander(t, seed + 13, 8))
    rattle = debris(t, t0, seed + 7, 90, 0.25)
    pop = lp(burst(t, tv, seed + 8, 300, 4000, 0.0005, 0.004), 3000, 2)
    hs = lp(v1.vent_hiss(t, tv, seed + 9), 5000, 2)
    vent = rumble(t, seed + 10, 350) * rc_env(t, tv, 0.02, 0.4)
    x = (0.55 * sub + 0.2 * weight + 0.18 * crack + 0.05 * crunch + 0.42 * hit + 0.45 * mass + 0.14 * settle
         + 0.3 * boom + 0.12 * norm(rattle) + 0.15 * pop + 0.18 * hs + 0.05 * vent)
    return done(x, street(seed + 11), 0.26, tail=0.35)


def stop_b(take):
    seed = 20400 + 101 * take
    t = times(2.5)
    t0 = 0.03
    t1 = t0 + (0.12, 0.14)[take]
    tv1, tv2 = (0.4, 0.44)[take], (0.66, 0.7)[take]
    sub = (thump(t, t0, 60, 30, 0.1, 0.42, rise=0.005, drive=1.4, cut=120)
           + 0.6 * thump(t, t1, 52, 28, 0.08, 0.32, rise=0.006, drive=1.3, cut=120))
    weight = rumble(t, seed + 1, 70, 4) * (rc_env(t, t0, 0.004, 0.25) + 0.6 * rc_env(t, t1, 0.006, 0.25))
    crack = burst(t, t0, seed + 2, 600, 5500, 0.0003, 0.005)
    crack2 = burst(t, t1, seed + 3, 500, 4000, 0.0006, 0.004)
    hit = body(t, t0 + 0.001, seed + 4, 550, 0.004, 0.12) + 0.6 * body(t, t1, seed + 5, 450, 0.004, 0.12)
    mass = crash(t, t0 + 0.003, seed + 6, 4000, 240, 0.1, 0.5, rise=0.003) + 0.5 * crash(t, t1, seed + 7, 3500, 220, 0.1, 0.4)
    # The frame straining under the load: noise bursts slowing from 7 to 3 a second through a wandering low-Q band
    # (round 1 drove resonators with them, a groan with a pitch).
    u = np.maximum(t - t0, 0)
    rate = (3 + 4 * np.exp(-u / 0.3)) * np.exp(0.3 * np.tanh(wander(t, seed + 17, 3)))
    bursts = (0.5 + 0.5 * np.sin(2 * np.pi * np.cumsum(rate) / RATE)) ** 6
    fc = 160 * (500 / 160) ** np.clip(0.5 + 0.3 * np.tanh(wander(t, seed + 18, 2.5)), 0, 1)
    strain = rms1(svf(bp(noise(t, seed + 8), 100, 2000, 2), fc, 0.9, 'band')) * bursts * rc_env(t, t0 + 0.06, 0.05, 0.3)
    settle = rumble(t, seed + 9, 130) * rc_env(t, t0 + 0.02, 0.03, 0.8)
    boom = rms1(bp(noise(t, seed + 19), 70, 400, 2)) * (rc_env(t, t0 + 0.004, 0.015, 0.8) + 0.6 * rc_env(t, t1 + 0.004, 0.015, 0.8))
    rattle = debris(t, t0, seed + 10, 60, 0.3, 400, 2500)
    hs = lp(v1.vent_hiss(t, tv1, seed + 11, 0.5, pulse_rate=4.5) + 0.8 * v1.vent_hiss(t, tv2, seed + 13, 0.6, pulse_rate=3.2), 5000, 2)
    vent = rumble(t, seed + 15, 300) * (rc_env(t, tv1, 0.02, 0.35) + 0.7 * rc_env(t, tv2, 0.02, 0.4))
    x = (0.55 * sub + 0.2 * weight + 0.16 * crack + 0.1 * crack2 + 0.42 * hit + 0.42 * mass + 0.12 * strain
         + 0.3 * boom + 0.14 * settle + 0.1 * norm(rattle) + 0.15 * hs + 0.05 * vent)
    return done(x, street(seed + 16), 0.28, tail=0.35)


def stop_c(take):
    seed = 20500 + 103 * take
    t = times(2.5)
    t0 = 0.03
    tb = (0.3, 0.36)[take]
    sub = thump(t, t0, 58, 26, 0.12, 0.5, rise=0.006, drive=1.4, cut=110)
    weight = rumble(t, seed + 1, 60, 4) * rc_env(t, t0, 0.006, 0.35)
    crack = burst(t, t0, seed + 2, 700, 7000, 0.0004, 0.006)
    hit = body(t, t0 + 0.001, seed + 3, 500, 0.004, 0.16)
    mass = crash(t, t0 + 0.003, seed + 4, 4000, 200, 0.14, 0.55, rise=0.003)
    tail = rumble(t, seed + 5, 110, 4) * rc_env(t, t0 + 0.05, 0.08, 1.0)
    boom = rms1(bp(noise(t, seed + 11), 70, 420, 2)) * rc_env(t, t0 + 0.004, 0.015, 0.9) * (1 + 0.15 * wander(t, seed + 12, 6))
    blow = crash(t, tb, seed + 6, 7500, 1500, 0.6, 0.55, rise=0.03, hold=0.15)
    blow_hp = hp(blow, 400, 2)
    blow_low = rumble(t, seed + 7, 250) * rc_env(t, tb, 0.03, 0.5, hold=0.1)
    hs2 = v1.vent_hiss(t, tb + 0.75, seed + 8, 0.4)
    rattle = debris(t, t0, seed + 9, 50, 0.3, 300, 2000, (0.002, 0.008))
    x = (0.55 * sub + 0.2 * weight + 0.15 * crack + 0.42 * hit + 0.45 * mass + 0.14 * tail + 0.32 * boom
         + 0.3 * blow_hp + 0.06 * blow_low + 0.1 * hs2 + 0.1 * norm(rattle))
    return done(x, street(seed + 10), 0.28, tail=0.35)


# --------------------------------------------------------------- launch_restraint_release
def bolt(t, tb, sd, g=1.0, heavy=1.0):
    """One solenoid bolt: a tick as the coil pulls, the snap, a dull thunk with a little sub, a puff of air."""
    x = 0.08 * burst(t, tb - 0.014, sd, 2000, 7000, 0.0002, 0.0006)
    x += 0.35 * burst(t, tb, sd + 1, 1200, 8000, 0.00025, 0.0013)
    x += 0.4 * heavy * thump(t, tb, 140, 58, 0.02, 0.07, rise=0.0015, cut=150)
    x += 0.9 * body(t, tb, sd + 2, 700, 0.001, 0.035)
    x += 0.6 * burst(t, tb, sd + 3, 250, 1200, 0.0008, 0.02, order=1)
    x += 0.05 * hiss(t, rc_env(t, tb + 0.004, 0.006, 0.08), sd + 4, 1500, 6000)
    return g * x


def restraint_a(take):
    seed = 20600 + 107 * take
    rng = np.random.default_rng(seed)
    t = times(1.5)
    at = [0.05] + [b + rng.uniform(-0.02, 0.02) for b in (0.23, 0.35, 0.6)]
    x = sum(bolt(t, tb, seed + 20 * j, g, 1.0 + 0.3 * (j == 3)) for j, (tb, g) in enumerate(zip(at, (0.85, 0.8, 0.9, 1.0))))
    x += 0.05 * hiss(t, smooth(0.0, 0.1, t) * (1 - smooth(0.6, 1.0, t)), seed + 99, 900, 5000, 0.3)
    return done(x, street(seed + 9), 0.2, tail=0.2)


def restraint_b(take):
    seed = 20700 + 109 * take
    rng = np.random.default_rng(seed)
    t = times(1.6)
    at = [0.05] + [b + rng.uniform(-0.025, 0.025) for b in (0.3, 0.46)]
    x = np.zeros_like(t)
    for j, tb in enumerate(at):
        sd = seed + 20 * j
        x += 0.22 * burst(t, tb, sd, 2000, 8000, 0.0002, 0.0008) + 0.15 * body(t, tb, sd + 1, 1500, 0.0003, 0.006)
        tp = tb + 0.022
        x += 1.0 * dull_hit(t, tp, sd + 2, 110, 45, 0.11, 600, 0.04, 3000, 350, 0.03, 0.06, (900, 7000, 0.0018),
                            w=(0.4, 1.6, 0.9, 0.3, 1.0, 0.35))
        x += 0.04 * hiss(t, rc_env(t, tp + 0.005, 0.008, 0.07), sd + 5, 1500, 6000)
    sw = (0.68, 0.71)[take]
    end = sw + 0.32 + 0.03 * take
    s_env = smooth(sw, sw + 0.05, t) * (1 - smooth(end - 0.03, end + 0.02, t))
    x += 0.035 * hiss(t, rc_env(t, sw - 0.02, 0.04, 0.45), seed + 6, 1300, 6500)
    x += 0.06 * scrape(t, s_env, seed + 7, (150, 600), 0.8, (10, 18), 3, 0.4, 60, 3000)
    x += 0.06 * rumble(t, seed + 8, 160) * s_env
    x += 0.6 * dull_hit(t, end, seed + 10, 90, 40, 0.14, 500, 0.08, 3500, 280, 0.06, 0.15, (700, 6000, 0.003),
                        w=(0.5, 1.4, 0.9, 0.3, 0.8, 0.35))
    x += 0.07 * norm(debris(t, end, seed + 11, 30, 0.15))
    return done(x, street(seed + 9), 0.2, tail=0.2)


def restraint_c(take):
    seed = 20800 + 113 * take
    rng = np.random.default_rng(seed)
    t = times(1.55)
    gaps = np.linspace(0.12, 0.05, 7) * rng.uniform(0.85, 1.15, 7)
    at = 0.05 + np.concatenate([[0], np.cumsum(gaps[:-1])])
    x = np.zeros_like(t)
    for j, tb in enumerate(at):
        sd = seed + 20 * j
        g = rng.uniform(0.6, 0.85) * (1.0 if j < len(at) - 1 else 1.25)
        x += g * 0.25 * burst(t, tb, sd, 1500, 7500, 0.0002, 0.001)
        x += g * dull_hit(t, tb + 0.012, sd + 1, 130, 55, 0.06, 750, 0.03, 2800, 400, 0.025, 0.045, (1000, 6500, 0.0012))
    tv = at[-1] + 0.12
    x += 0.12 * v1.vent_hiss(t, tv, seed + 90, 0.3)
    x += 0.04 * rumble(t, seed + 91, 300) * rc_env(t, tv, 0.02, 0.3)
    return done(x, street(seed + 92), 0.2, tail=0.2)


# --------------------------------------------------------------- catalogue
# event -> (length, sequence offset s, {variant: (title, description, maker, take names)})
EVENTS = {
    'launch_catapult': ('3-4 s', 0.0, {
        'A': ('Rail roar', 'Latch clunk and a deep 80->34 Hz shove; the rush is all noise: a low-pass opening from '
              '140 Hz to ~4 kHz and a broad band climbing 90 Hz -> 2.7 kHz, coil passes as jittered dull thumps '
              'speeding up from 2.5 to ~30 a second, rising crackle and air tearing; hard 12 ms cut.', catapult_a,
              ['cut at 3.15 s', 'cut at 3.30 s']),
        'B': ('Thunder rail', 'Discharge crack, 64->28 Hz boom and a darkening steel crash; a saturated low-noise '
              'roar opening with speed and shaking at 6-13 Hz, a broad roaring band, sub rumble, air tearing; a dull '
              'contactor clunk lands on the cut.', catapult_b, ['cut at 3.25 s', 'cut at 3.40 s']),
        'C': ('Air-blast sled', 'The air spring fires: a bright pressure blast darkening over half a second over a '
              'deep shove; then the sled runs up the rail, joints knocking faster and faster (3 -> 22 a second, '
              'jittered), roar and wind climbing.', catapult_c, ['cut at 3.20 s', 'cut at 3.35 s'])}),
    'launch_hatch_slide': ('2-3 s', 4.2, {
        'A': ('Rolling armour', 'Two lock clunks and a pressurising hiss; a low grinding scrape (irregular stick-slip '
              'noise through a wandering low-Q band), roller knocks, gear-teeth grit; both panels hit their stops a '
              'beat apart, loose parts chattering.', hatch_a, ['stops 2.18 / 2.26 s', 'stops 2.24 / 2.34 s']),
        'B': ('Hydraulic ram', 'Pump strokes as a pulsing low rush (~9 a second), fluid hiss and gurgle; scraping '
              'stick-slip bursts over a low grind; the cushion valve hisses, then one doubled stop and a rebound.',
              hatch_b, ['stop 2.05 s', 'stop 2.10 s']),
        'C': ('Breaking road', 'The seam seal cracks: a crunch, crumbling grit and pebbles; a slower, heavier grind '
              'under a long hydraulic hiss; one huge stop and dust trickling.', hatch_c, ['stop 2.15 s', 'stop 2.22 s'])}),
    'launch_rail_extend': ('1-1.5 s', 6.9, {
        'A': ('Servo + double clank', 'The servo as noise: a broad band climbing 250 -> 900 Hz with speed, gear-teeth '
              'grains, a slide scrape; two dull heavy clanks 60-85 ms apart as the rails lock.', rail_a,
              ['locks 60 ms apart', 'locks 85 ms apart']),
        'B': ('Hydraulic ka-CHUNK', 'Pump strokes, fluid hiss and gurgle, a slide scrape; a pawl click, then both '
              'rails lock 6 ms apart as one thick CHUNK, and a pressure puff.', rail_b,
              ['pawl 60 ms early', 'pawl 75 ms early']),
        'C': ('Pneumatic ratchet', 'Air flow and a slide scrape; the rails ratchet up in three clunks, each with a '
              'burst of air, then lock with a doubled heavy clank and vent.', rail_c,
              ['steps 0.20/0.42/0.58 s', 'steps 0.18/0.38/0.55 s'])}),
    'launch_rush': ('1.5-2 s', 7.9, {
        'A': ('Pressure blast', 'Wind and roar climbing to the burst with a Doppler-like rise and drop, a pushed-air '
              'crash, a rounded whoom, a little grit.', rush_a, ['peak 1.00 s', 'peak 1.08 s']),
        'B': ('Turbulent gust', 'Heavier turbulence flutter, two broad air-tearing bands that rise and fall (round 1 '
              'had narrow whistles here), a deep whoom, a gust tail and lifted grit.', rush_b,
              ['peak 1.10 s', 'peak 1.00 s']),
        'C': ('Earth breach', 'A deep rumble builds and the ground cracks (low grains), then the breach: a crash '
              'darkening from 6.5 kHz, a whoom, the air, a debris shower and falling clods.', rush_c,
              ['breach 1.02 s', 'breach 1.10 s'])}),
    'launch_stop': ('2-2.5 s', 9.1, {
        'A': ('Steel slam', 'Sub, crack, crunch, a dull body and a heavy crash darkening from 6 kHz to 280 Hz, the '
              'structure settling as a rumble, loose parts; one long vent hiss closing from 6.7 to 2.4 kHz.',
              stop_a, ['vent 0.34 s', 'vent 0.38 s, lower']),
        'B': ('Deep hammer', 'Two strikes (the rack hits, the mass settles in 120-140 ms later), the frame straining '
              'in slowing noise bursts, a rumble settling, two pulsing valve hisses.', stop_b,
              ['settle 120 ms', 'settle 140 ms']),
        'C': ('Slam + blowdown', 'One massive dull hit with a long dark rumble, then a big pressure blowdown that '
              'opens bright and darkens, and a smaller valve after it.', stop_c,
              ['blowdown 0.30 s', 'blowdown 0.36 s'])}),
    'launch_restraint_release': ('1.5 s', 12.2, {
        'A': ('Four snapping bolts', 'Four solenoid bolts 0.12-0.25 s apart: a tick, a snap, a dull thunk with a '
              'little sub and a puff each; the last the heaviest.', restraint_a, ['take 0', 'take 1']),
        'B': ('Three pawl bolts + arms', 'Three chunk-clack bolts (pawl click, then a dull clunk), then the arms '
              'swing clear on hydraulics (hiss, scrape) and hit their open stops.', restraint_b, ['take 0', 'take 1']),
        'C': ('Clamp ripple', 'Seven clamps snapping open down the body, the gaps closing from 120 to 50 ms, the '
              'last one heavier; a short vent sigh after.', restraint_c, ['take 0', 'take 1'])}),
}


# --------------------------------------------------------------- leveling
def ref_targets(ref):
    """Round 1's whole-file RMS per event (power mean over its takes), from the delivered OGGs."""
    out = {}
    for event in EVENTS:
        vals = []
        for p in sorted((ref / event).glob('*.ogg')):
            x, _ = sf.read(str(p))
            vals.append(np.mean(x ** 2))
        ms = [r61.momentary(sf.read(str(p))[0]) for p in sorted((ref / event).glob('*.ogg'))]
        out[event] = dict(rms=round(float(10 * np.log10(np.mean(vals))), 2), mmax=round(float(np.mean(ms)), 2),
                          lo=round(float(10 * np.log10(min(vals))), 2), hi=round(float(10 * np.log10(max(vals))), 2),
                          n=len(vals))
    return out


def level_rms(x, target, knee=0.86, window=0.005):
    """Whole-file RMS to `target` dBFS. Peaks past the knee are pulled down by a smooth gain (minimum over +-5 ms,
    then a moving average over the same span), then soft_limit bends what is left under 0.89, and the RMS is
    restored. Returns the signal and how far the peak would have gone past what was kept (dB)."""
    n = int(window * RATE)
    box = np.ones(2 * n + 1) / (2 * n + 1)
    would = float(np.abs(x).max() * 10 ** ((target - rms_db(x)) / 20))
    for _ in range(8):
        x = x * 10 ** ((target - rms_db(x)) / 20)
        need = np.minimum(1.0, knee / (np.abs(x) + 1e-12))
        if need.min() >= 1:
            break
        x = x * np.convolve(minimum_filter1d(need, size=2 * n + 1, mode='nearest'), box, mode='same')
    for _ in range(3):
        x = soft_limit(x * 10 ** ((target - rms_db(x)) / 20), CEIL)
    return x, round(float(20 * np.log10(max(would / np.abs(x).max(), 1.0))), 1)


# --------------------------------------------------------------- output
def sparkline(series, w=220, h=36):
    pts = [(i, v) for i, v in enumerate(series) if v is not None]
    if not pts:
        return ''
    n = max(len(series) - 1, 1)
    path = ' '.join('%.1f,%.1f' % (w * i / n, h - 2 - (h - 4) * min(v, 1.0)) for i, v in pts)
    return ('<svg class="spark" viewBox="0 0 %d %d" width="%d" height="%d" role="img" aria-label="flatness over time">'
            '<line x1="0" y1="%.1f" x2="%d" y2="%.1f" class="ref"/><polyline points="%s"/></svg>' % (
                w, h, w, h, h - 2 - (h - 4) * 0.56, w, h - 2 - (h - 4) * 0.56, path))


CSS2 = v1.CSS + """
.ok{color:#1d7a3a;font-weight:600}.bad{color:#b4401f;font-weight:600}
@media (prefers-color-scheme:dark){:root:not([data-theme="light"]) .ok{color:#5fd08a}}
:root[data-theme="dark"] .ok{color:#5fd08a}
.spark{display:block}.spark polyline{fill:none;stroke:var(--accent);stroke-width:1.5}.spark .ref{stroke:var(--line);stroke-dasharray:3 3}
.tone{font-size:12.5px;color:var(--muted)}
"""

COLS = [('rms_db', 'RMS dB'), ('target', 'v1 RMS'), ('mmax', 'Mmax'), ('peak', 'peak'), ('gr_db', 'limit dB'),
        ('centroid', 'centroid Hz'), ('sub', '20-100'), ('body', '100-400'), ('mid', '400-1k'), ('pres', '1-4k'),
        ('top', '>4k'), ('peak_hz', 'worst Hz'), ('prom_db', 'prom dB'), ('dur_ms', 'dur ms'), ('result', 'tonality'),
        ('flat_med', 'flat med'), ('flat_p10', 'flat p10'), ('nb_db', 'avg-spec peak dB')]


def page(out, groups, seqs, v1rows, targets):
    p = ['<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,'
         'initial-scale=1"><title>Launch Sounds v2</title><style>%s</style></head><body><main>' % CSS2,
         '<h1>EVA launch / surfacing sounds: R66 round 2</h1><p class="lede">Rebuilt without any bell, harp or marimba '
         'tone: no modal partials, resonator banks, harmonic stacks, sine drones or narrow filters. Everything is noise '
         'shaped in time and through low-Q filters, plus sub thumps that stay under 150 Hz '
         '(<code>tools/build_launch_audio_r66_v2.py</code>; original seeded synthesis, nothing recorded or sampled). '
         'Six events, three variants each, two takes. Each event is matched to round 1\'s whole-file RMS within 1 dB. '
         '48 kHz mono Vorbis, not installed. Round 1 is untouched in <code>../launch_sound</code>.</p>',
         '<section><h2>Tonality gate</h2><p class="desc">Every file below is checked after encoding: 50 ms frames every '
         '10 ms; a peak between 150 Hz and 6 kHz that stands more than 12 dB above the median spectrum around it '
         '(+-1/3 octave) and lasts more than 80 ms fails the file. "worst" is the longest-lasting such peak. Flatness '
         '(150 Hz - 6 kHz; white noise reads about 0.56 in this measure, a pure tone 0) is drawn per 100 ms; the dashed '
         'line is white noise. "avg-spec peak" is context: the biggest peak in 200 ms averaged spectra, where a narrow '
         'band of noise (a whistle) would show.</p>']
    allpass = all(r['m']['passed'] for g in groups for var in g['variants'].values() for r in var['rows'])
    p.append('<p><b>Round 2: %s.</b> Round 1 for comparison: %d of %d files fail the same check.</p>' % (
        '<span class="ok">all %d files pass</span>' % sum(len(var['rows']) for g in groups for var in g['variants'].values())
        if allpass else '<span class="bad">some files fail</span>', sum(1 for r in v1rows if not r[1]['passed']), len(v1rows)))
    p.append('</section><section><h2>Whole sequence</h2>')
    for key, (path, peak, tone) in seqs.items():
        p.append('<div class="row"><div><b>Variant %s chain</b><br><span class="note">all take-0 files, %s%s</span></div>'
                 '<audio controls preload="none" src="%s"></audio></div>' % (
                     key, 'tonality %s' % ('pass' if tone['passed'] else 'FAIL'),
                     '' if peak <= 0.97 else ' (sum peaked %.2f, scaled to 0.97)' % peak, html.escape(path)))
    p.append('</section>')
    for g in groups:
        tg = targets[g['event']]
        p.append('<section><h2>%s</h2><p class="desc">%s; round 1 RMS %.1f dBFS (takes %.1f to %.1f)</p>' % (
            html.escape(g['event']), html.escape(g['length']), tg['rms'], tg['lo'], tg['hi']))
        for key, var in g['variants'].items():
            p.append('<h3><span>%s</span> %s</h3><p class="desc">%s</p>' % (key, html.escape(var['title']), html.escape(var['desc'])))
            for r in var['rows']:
                m = r['m']
                p.append('<div class="row"><div><b>%s</b> <span class="%s">%s</span><br><span class="note">%s</span><br>'
                         '<span class="tone">worst %d Hz, %+.1f dB, %d ms; flatness med %.2f</span>%s</div>'
                         '<audio controls preload="none" src="%s"></audio></div>' % (
                             html.escape(r['label']), 'ok' if m['passed'] else 'bad', 'PASS' if m['passed'] else 'FAIL',
                             html.escape(r['name']), m['peak_hz'], m['prom_db'], m['dur_ms'], m['flat_med'],
                             sparkline(m['flat_series']), html.escape(r['file'])))
        p.append('<div class="tbl"><table><tr><th>take</th>%s</tr>' % ''.join('<th>%s</th>' % h for _, h in COLS))
        for key, var in g['variants'].items():
            for r in var['rows']:
                cells = []
                for k, _ in COLS:
                    v = r['m'][k]
                    if k == 'result':
                        v = '<span class="%s">%s</span>' % ('ok' if r['m']['passed'] else 'bad', v)
                    cells.append('<td>%s</td>' % v)
                p.append('<tr><td>%s</td>%s</tr>' % (html.escape(r['label']), ''.join(cells)))
        p.append('</table></div>')
        for key, var in g['variants'].items():
            p.append('<img src="%s" alt="Spectrogram of %s variant %s takes">' % (html.escape(var['spec']), html.escape(g['event']), key))
        p.append('</section>')
    p.append('<section><h2>Round 1, same check</h2><div class="tbl"><table><tr><th>file</th><th>worst Hz</th>'
             '<th>prom dB</th><th>dur ms</th><th>tonality</th></tr>')
    for name, tone, fl, rms in v1rows:
        p.append('<tr><td>%s</td><td>%d</td><td>%+.1f</td><td>%d</td><td><span class="%s">%s</span></td></tr>' % (
            html.escape(name), tone['peak_hz'], tone['prom_db'], tone['dur_ms'], 'ok' if tone['passed'] else 'bad',
            'pass' if tone['passed'] else 'FAIL'))
    p.append('</table></div></section>')
    p.append('<p class="note">RMS = whole-file RMS of the decoded file (durations equal to round 1\'s); Mmax = loudest '
             '400 ms (BS.1770 K-weighted); limit dB = how far the peak would have gone past what was kept; 20-100 ... '
             '&gt;4k = mean power per band in dBFS.</p></main></body></html>')
    (out / 'index.html').write_text('\n'.join(p), encoding='utf8')


def build(out, ref, only):
    out.mkdir(parents=True, exist_ok=True)
    targets = ref_targets(ref)
    groups, report, firsts = [], {}, {}
    for event, (length, offset, variants) in EVENTS.items():
        if only and event not in only:
            continue
        g = dict(event=event, length=length, variants={})
        target = targets[event]['rms']
        for key, (title, desc, make, names) in variants.items():
            d = out / event
            d.mkdir(exist_ok=True)
            rows, xs = [], []
            for i, name in enumerate(names):
                x, gr = level_rms(make(i), target)
                fn = '%s_%s%d.ogg' % (event, key.lower(), i)
                back = write_ogg(x, d / fn)
                xs.append(back)
                m = v1.metrics(back)
                tone, fl, nb = tonality(back), flatness(back), narrowband(back)
                m.update(gr_db=gr, rms_db=round(rms_db(back), 2), target=target, flat_med=fl['median'],
                         flat_p10=fl['p10'], flat_series=fl['series'], result='PASS' if tone['passed'] else 'FAIL', **tone, **nb)
                assert abs(m['rms_db'] - target) <= 1.0, (fn, m['rms_db'], target)
                rows.append(dict(label='%s%d' % (key, i), name=name, file='%s/%s' % (event, fn), m=m))
                print('%-26s %s%d rms %.2f (v1 %.2f) mmax %.1f (v1 %.1f) peak %.3f limit %.1f  %s worst %5d Hz %+5.1f dB %3d ms  '
                      'avg-spec %.1f dB @ %d Hz  centroid %d  bands %s/%s/%s/%s/%s' % (
                          event, key, i, m['rms_db'], target, m['mmax'], targets[event]['mmax'], m['peak'], gr,
                          m['result'], m['peak_hz'], m['prom_db'],
                          m['dur_ms'], m['nb_db'], m['nb_hz'], m['centroid'], m['sub'], m['body'], m['mid'], m['pres'],
                          m['top']), flush=True)
                print('    flatness/100 ms: %s' % ' '.join('-' if v is None else '%.2f' % v for v in fl['series']), flush=True)
            spec = 'spec_%s_%s.png' % (event, key)
            v1.spectrogram(xs, '%s %s: %s' % (event, key, title), out / spec)
            g['variants'][key] = dict(title=title, desc=desc, rows=rows, spec=spec)
            firsts.setdefault(key, []).append((offset, xs[0]))
        groups.append(g)
        report[event] = {k: [dict(r, m={kk: vv for kk, vv in r['m'].items()}) for r in v['rows']]
                         for k, v in g['variants'].items()}
    if only:
        return report
    seqs = {}
    for key, parts in firsts.items():
        total = max(int(o * RATE) + len(x) for o, x in parts)
        mix = np.zeros(total)
        for o, x in parts:
            mix[int(o * RATE):int(o * RATE) + len(x)] += x
        peak = float(np.abs(mix).max())
        if peak > 0.97:
            mix *= 0.97 / peak
        back = write_ogg(mix, out / ('sequence_%s.ogg' % key.lower()))
        tone = tonality(back)
        print('sequence %s: %s worst %d Hz %+.1f dB %d ms' % (key, 'PASS' if tone['passed'] else 'FAIL', tone['peak_hz'],
                                                               tone['prom_db'], tone['dur_ms']), flush=True)
        seqs[key] = ('sequence_%s.ogg' % key.lower(), peak, tone)
    print('round 1 check:', flush=True)
    v1rows = check_dir(ref)
    v1rows = [r for r in v1rows if '/' in r[0]]
    page(out, groups, seqs, v1rows, targets)
    (out / 'measure.json').write_text(json.dumps(dict(targets=targets, events=report, round1=[
        dict(file=r[0], **r[1], flat_median=r[2]['median'], rms_db=round(r[3], 2)) for r in v1rows]), indent=1),
        encoding='utf8')
    return report


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('--out', type=Path)
    p.add_argument('--ref', type=Path, default=Path('D:/eva-r66-test/launch_sound'))
    p.add_argument('--check', type=Path)
    p.add_argument('--only', default='', help='comma list of event names (quick look, no page)')
    a = p.parse_args()
    if a.check:
        check_dir(a.check)
    if a.out:
        build(a.out, a.ref, [e for e in a.only.split(',') if e])


if __name__ == '__main__':
    main()
