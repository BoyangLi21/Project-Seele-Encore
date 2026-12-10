"""R66 positron cannon charge: its own sound instead of Ramiel's beam_charge.

The owner heard the cannon charge as Ramiel's (it was the same file, sounds/beam_charge.ogg, the R63 "abyss swell":
rising ultra-low swell, deep hum, high shimmer, big synthetic room). The cannon now plays `cannon_charge`.

Theme: Operation Yashima, the power of all Japan pouring into the positron rifle. Transformer and grid energy
building, never Ramiel's abyss:
  mains hum      Kanto 50 Hz. A transformer hums at twice mains (100 Hz) and its even harmonics; as the core
                 saturates under load the odd harmonics (150, 250, 350 Hz ...) come in, so the hum thickens. The
                 mains frequency climbs (screen licence, not physics) as the load builds.
  banks          more transformer banks join one after another, each a little detuned (the grid of a whole country
                 being switched onto one line); each joins with a dull contactor clunk (sub thump + low-passed noise
                 body, nothing that rings).
  pressure       capacitor-bank charge pressure: noise through a low-Q band whose centre and level climb.
  arcing         noise bursts struck at the voltage peaks of the mains half cycles (100+ per second), the share of
                 half cycles that arc growing with the load, plus bigger snaps; every burst is fresh noise.
  breaking load  in the last 0.7 s the drive, the flutter of the hum and the arc density reach their top, then the
                 sound holds there (ready to fire) and fades in 0.1 s. There is no shot.
No high shimmer (nothing sustained above ~2.5 kHz; the bus is low-passed at 9 kHz), no swell under 40 Hz, and only a
small dry open-air slap instead of a big room. No struck partials, plucks or mallets: the only pitched sources are
the sustained hum (and, in B, a rising capacitor-charger whine).

  A  transformer_yard  hum-led: seven banks join (clunks closer and closer), hum climbs 50 -> 66 Hz and thickens,
                       arcing grows from a few cracks to a dense sizzle
  B  capacitor_bank    charger-led: a rising capacitor-charger whine (420 Hz -> 2.3 kHz) over a charge pump that
                       speeds up, pressure band climbing, the hum under it, arcing joining late
  C  arc_overload      arc-led: tonal content only under 150 Hz (deep hum 50 -> 62 Hz and its 100 Hz line),
                       everything above is noise: half-cycle arc buzz, snaps and a pressure roar growing to overload

Each file is 3.0 s, 48 kHz mono Vorbis, and plays at pitch 1 when the cannon's charge is the default 60 ticks
(EvaActionFoleyR61.CHARGE_CLIP_TICKS = 60). Level: the 400 ms momentary-max loudness of beam_charge.ogg
(tools/build_ramiel_audio_r61.momentary), peaks bent under 0.89.

Checks on every decoded file:
  peaks      the sustained-peak (tonality) check of tools/build_launch_audio_r66_v2.py, when it can be imported
             (it needs build_at_field_r66 on the path); run it directly with `--check <dir>` too.
  distance   mean |difference| of the two log-spectrograms, in dB: 1/3-octave bands 40 Hz - 12.5 kHz, 10 ms frames,
             first 3.0 s of each file, each file's mean level removed and the floor clipped 60 dB under its loudest
             band-frame. References for scale: beam_charge at the pitch the cannon used to play it (52/60), and
             shamshel_whip_charge.ogg.

Usage:
  frpy tools/build_cannon_charge_r66.py --out D:/eva-r66-test/cannon_charge [--install B]
Needs numpy, scipy, soundfile and matplotlib (RAIL_AUDIO_DEPS, default F:/eva/.claude/codex-fb4-rail-work/audio-deps).
"""
from pathlib import Path
import argparse, html, json, os, shutil, sys, types

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, os.environ.get('RAIL_AUDIO_DEPS', 'F:/eva/.claude/codex-fb4-rail-work/audio-deps'))


def _import_scipy_signal():
    """Same stub as build_at_field_r66: the shared environment lost scipy.optimize._highspy._core."""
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
from scipy.signal import resample_poly  # noqa: E402

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_ramiel_audio_r61 as r61  # noqa: E402
from build_ramiel_audio_r61 import RATE, times, smooth  # noqa: E402
from build_audio_r65 import hp, lp, bp, room_ir, place, soft_limit  # noqa: E402

SOUNDS = ROOT / 'src/main/resources/assets/projectseele/sounds'
BEAM = SOUNDS / 'beam_charge.ogg'
SHAMSHEL = SOUNDS / 'shamshel_whip_charge.ogg'
DUR = 3.0
HOLD = 2.78       # load at its top from here; the file is "ready" from here to the end
CEIL = 0.89


# --------------------------------------------------------------- io
def write_ogg(x, path, block=16384):
    """In blocks: this libsndfile build overflows its stack on one long write (see build_launch_audio_r66)."""
    with sf.SoundFile(str(path), 'w', RATE, 1, format='OGG', subtype='VORBIS', compression_level=0.4) as f:
        x = x.astype(np.float32)
        for i in range(0, len(x), block):
            f.write(x[i:i + block])
    back, rate = sf.read(str(path))
    assert rate == RATE and abs(len(back) - len(x)) < 64, (path, len(back), len(x))
    return back


def read_mono(path):
    x, rate = sf.read(str(path))
    if x.ndim > 1:
        x = x.mean(axis=1)
    if rate != RATE:
        x = resample_poly(x, RATE, rate)
    return x


# --------------------------------------------------------------- building blocks
def rms1(x):
    return x / (np.sqrt(np.mean(x ** 2)) + 1e-12)


def wander(t, seed, rate):
    """Slow random wobble, unit RMS: low-passed noise."""
    return rms1(lp(np.random.default_rng(seed).standard_normal(len(t)), rate, 2))


def load_curve(t, power=1.6):
    """0 -> 1 over the charge, rising faster near the top, held from HOLD."""
    return np.clip(t / HOLD, 0, 1) ** power


def phase(f):
    return 2 * np.pi * np.cumsum(f) / RATE


def hum(t, mains, odd, seed, top=3200.0, tilt=1.7, jitter=0.0025):
    """Transformer hum on a (time-varying) mains frequency: even harmonics of mains (100, 200, 300 Hz at 50 Hz)
    always, odd ones (150, 250 ... Hz) weighted by `odd` (0..1, core saturation). Harmonics above `top` roll off."""
    rng = np.random.default_rng(seed)
    f = mains * (1 + jitter * wander(t, seed + 1, 3.0))
    ph = phase(f)
    out = np.zeros_like(t)
    for k in range(1, int(np.max(top) * 1.3 / mains.min()) + 1):
        hz = k * f
        roll = np.clip(1.5 - hz / (top * 0.87), 0, 1) ** 2
        if k == 1:
            a = 0.35                                  # the 50 Hz line itself, weak in a transformer
        elif k % 2 == 0:
            a = (k / 2) ** -tilt                      # 100 Hz family
        else:
            a = 0.85 * (k / 2) ** -tilt * odd         # saturation products
        out += a * roll * np.sin(k * ph + rng.uniform(0, 2 * np.pi))
    return out


def banks(t, mains, odd, entries, seed, detune=0.006, **kw):
    """Several transformer banks, each joining at its time with a 0.18 s rise, each slightly off the others."""
    rng = np.random.default_rng(seed)
    out = np.zeros_like(t)
    for i, at in enumerate(entries):
        d = 1 + rng.uniform(-detune, detune) if i else 1.0
        gain = smooth(at, at + 0.18, t) * (1.0 if i == 0 else 0.8)
        out += gain * hum(t, mains * d, odd, seed + 10 * i, **kw)
    return out


def svf_bp(x, fc, q=0.9):
    """Time-varying band-pass (TPT state-variable filter), centre `fc` per sample."""
    g = np.tan(np.pi * np.clip(fc, 20, RATE * 0.45) / RATE)
    k = 1 / q
    a1 = 1 / (1 + g * (g + k))
    s1 = s2 = 0.0
    y = np.empty_like(x)
    for i in range(len(x)):
        v3 = x[i] - s2
        v1 = a1[i] * s1 + g[i] * a1[i] * v3
        v2 = s2 + g[i] * v1
        s1 = 2 * v1 - s1
        s2 = 2 * v2 - s2
        y[i] = v1
    return y


def arc_buzz(t, mains, density, seed, lo=1400, hi=7000, sharp=8):
    """Arcs struck at the voltage peaks: fresh band-passed noise inside a narrow window at the crest of each mains
    half cycle, a half cycle arcing with probability `density` (0..1) and a random strength."""
    rng = np.random.default_rng(seed)
    ph = phase(mains)
    half = np.floor(ph / np.pi).astype(int)
    n = half.max() + 2
    gate = (rng.uniform(size=n) < np.interp(np.arange(n), half, density)).astype(float)
    amp = rng.uniform(0.3, 1.0, n) ** 2
    window = np.abs(np.sin(ph)) ** sharp
    return rms1(bp(rng.standard_normal(len(t)), lo, hi, 2)) * window * gate[half] * amp[half]


def snaps(t, seed, count, weight, lo=700, hi=8500, tail=(0.008, 0.035)):
    """Bigger discharges: a crack (1-3 ms) and a short sizzle after it, placed with density following `weight`."""
    rng = np.random.default_rng(seed)
    crack_src = rms1(bp(rng.standard_normal(len(t)), lo, hi, 2))
    fizz_src = rms1(bp(rng.standard_normal(len(t)), 1800, 6500, 2))
    cdf = np.cumsum(np.maximum(weight, 0) + 1e-12)
    cdf /= cdf[-1]
    out = np.zeros_like(t)
    for at in np.searchsorted(cdf, rng.uniform(size=count)):
        tk, tz = rng.uniform(0.0008, 0.003), rng.uniform(*tail)
        m = int((tk * 7 + tz * 5) * RATE)
        if at + m >= len(t):
            continue
        k = np.arange(m) / RATE
        rise = np.minimum(1, np.arange(m) / 12)
        env = np.exp(-k / tk) + 0.35 * np.exp(-k / tz) * (0.6 + 0.4 * rng.uniform(size=m) ** 3)
        g = rng.uniform(0.4, 1.0)
        out[at:at + m] += g * rise * (crack_src[at:at + m] * np.exp(-k / tk) + fizz_src[at:at + m] * (env - np.exp(-k / tk)))
    return out


def clunk(t, at, seed, g=1.0):
    """Contactor closing: a sub thump falling 110 -> 45 Hz, a dull low-passed noise body and a short click."""
    rng = np.random.default_rng(seed)
    k = np.clip(t - at, 0, None)
    on = (t >= at).astype(float) * np.minimum(1, k / 0.002)
    f = 45 + 65 * np.exp(-k / 0.025)
    thump = np.sin(2 * np.pi * np.cumsum(f * (t >= at)) / RATE) * np.exp(-k / 0.07) * on
    body = rms1(lp(rng.standard_normal(len(t)), 520, 2)) * np.exp(-k / 0.018) * on
    click = rms1(bp(rng.standard_normal(len(t)), 1800, 5200, 2)) * np.exp(-k / 0.0012) * on
    return g * (lp(thump, 150, 2) + 0.45 * body + 0.18 * click)


def pump(t, rate, seed, bright, cuts=(300, 800), depth=0.8, jitter=0.15):
    """A charging converter's strokes: low-passed noise whose level pulses at `rate` (Hz), jittered so no pitch forms;
    `bright` (0..1) crossfades from the darker to the brighter low-pass."""
    rng = np.random.default_rng(seed)
    r = rate * (1 + jitter * wander(t, seed + 1, 6.0))
    s = (0.5 + 0.5 * np.sin(phase(r))) ** 3
    n = rng.standard_normal(len(t))
    src = (1 - bright) * rms1(lp(n, cuts[0], 2)) + bright * rms1(lp(n, cuts[1], 2))
    return src * (1 - depth + depth * s)


def whine(t, f, seed, rough=0.012):
    """Capacitor-charger whine: a sine on a rising pitch with a little FM roughness and 100 Hz ripple, a weak
    second harmonic. Sustained and gliding: no attack, no decay, nothing struck."""
    fr = f * (1 + rough * wander(t, seed, 40.0))
    ph = phase(fr)
    ripple = 0.85 + 0.15 * np.sin(phase(np.full_like(t, 100.0)))
    return (np.sin(ph) + 0.18 * np.sin(2 * ph + 0.7)) * ripple


def open_air(seed):
    """The summit at night: a couple of ground and ridge slaps, a 0.4 s dark tail. Small and dry."""
    return room_ir(0.45, seed, 0.09, [(0.011, 0.30), (0.027, 0.18), (0.061, 0.10)], bright=4200, dark=700)


def finish(x, seed, build_db, wet=0.10):
    """Master build (the whole mix starts `build_db` down and climbs to the hold), small room, bus filters, edges."""
    t = times(DUR)
    x = x * 10 ** (-build_db * (1 - np.clip(t / HOLD, 0, 1) ** 0.75) / 20)
    x = hp(x, 32, 2)
    x = place(x, open_air(seed), wet)
    x = lp(x, 9000, 4)
    end = 1 - smooth(DUR - 0.10, DUR - 0.004, t)
    start = smooth(0, 0.03, t)
    return x * end * start


def level(x, target):
    """Momentary-max loudness to `target`, peaks bent under CEIL; repeated so the limiter does not move the target."""
    for _ in range(4):
        x = x * 10 ** ((target - r61.momentary(x)) / 20)
        x = soft_limit(x, CEIL)
    return x


# --------------------------------------------------------------- candidates
def transformer_yard(seed=6601):
    t = times(DUR)
    L = load_curve(t)
    mains = 50 + 16 * load_curve(t, 1.3)
    odd = 0.08 + 0.92 * load_curve(t, 1.2)
    entries = [0.0, 0.62, 1.15, 1.58, 1.92, 2.22, 2.46]
    h = banks(t, mains, odd, entries, seed, top=2600 + 900 * L)
    drive = 1.0 + 2.6 * L
    h = np.tanh(drive * rms1(h) * 0.6) / np.tanh(drive * 0.6)
    flutter = 1 + (0.03 + 0.14 * smooth(1.9, HOLD, t)) * wander(t, seed + 3, 9.0)
    hum_bus = h * (0.35 + 0.65 * smooth(0, HOLD, t) ** 0.8) * flutter
    pressure = svf_bp(np.random.default_rng(seed + 4).standard_normal(len(t)), 180 + 900 * L ** 1.4, 0.8)
    pressure = rms1(pressure) * (0.05 + 0.32 * L)
    arcs = arc_buzz(t, mains, 0.02 + 0.6 * L ** 2.2, seed + 5) * (0.05 + 0.30 * L)
    crack = snaps(t, seed + 6, 70, L ** 2.5) * 0.55
    hits = sum(clunk(t, at, seed + 20 + i, 0.55 + 0.25 * i / len(entries)) for i, at in enumerate(entries[1:]))
    groan = rms1(lp(np.random.default_rng(seed + 7).standard_normal(len(t)), 90, 2)) * (0.06 + 0.26 * L ** 2)
    mix = 1.0 * hum_bus + pressure + arcs + crack + 0.9 * hits + groan
    return finish(mix, seed + 8, 6)


def capacitor_bank(seed=6602):
    t = times(DUR)
    L = load_curve(t)
    mains = 50 + 8 * load_curve(t, 1.5)
    odd = 0.1 + 0.6 * L
    h = banks(t, mains, odd, [0.0, 1.3, 2.1], seed, top=1800)
    h = np.tanh(1.6 * rms1(h) * 0.6) / np.tanh(0.96)
    hum_bus = h * (0.40 + 0.35 * L)
    # flash-charger curve: fast at first, slowing as the bank fills, then a final push into the hold
    u = np.clip(t / HOLD, 0, 1)
    f = 420 + 1500 * (1 - np.exp(-u * 2.2)) / (1 - np.exp(-2.2)) + 380 * smooth(2.1, HOLD, t)
    wh = whine(t, f, seed + 3) * (0.02 + 0.20 * smooth(0.05, 1.2, t)) * (1 + 0.25 * L)
    p = pump(t, 7 + 33 * L ** 1.3, seed + 4, L) * (0.20 + 0.45 * L)
    pressure = rms1(svf_bp(np.random.default_rng(seed + 5).standard_normal(len(t)), 260 + 1300 * L ** 1.2, 0.7))
    pressure *= 0.06 + 0.30 * L ** 1.5
    arcs = arc_buzz(t, mains, 0.6 * smooth(1.4, HOLD, t) ** 1.5, seed + 6, lo=1600) * (0.03 + 0.26 * L)
    crack = snaps(t, seed + 7, 40, smooth(1.2, HOLD, t) ** 2) * 0.45
    ticks = sum(clunk(t, at, seed + 30 + i, 0.4) for i, at in enumerate([0.02, 1.3, 2.1]))
    mix = hum_bus + wh + p + pressure + arcs + crack + 0.8 * ticks
    return finish(mix, seed + 8, 11)


def arc_overload(seed=6603):
    t = times(DUR)
    L = load_curve(t)
    mains = 50 + 12 * load_curve(t, 1.4)
    ph = phase(mains * (1 + 0.002 * wander(t, seed, 2.0)))
    deep = lp(np.sin(ph) * 0.55 + np.sin(2 * ph + 1.1) * (0.7 + 0.5 * L), 140, 4)
    deep = np.tanh(1.4 * deep) * (0.45 + 0.4 * L)
    # thickening without lines: low noise pulsing at the 100 Hz cycle, more of it as the load builds
    body = rms1(lp(np.random.default_rng(seed + 1).standard_normal(len(t)), 260, 2))
    body *= (0.5 + 0.5 * np.abs(np.sin(ph))) ** 2 * (0.05 + 0.32 * L ** 1.3)
    sizzle = arc_buzz(t, mains, 0.05 + 0.9 * L ** 1.8, seed + 2, lo=1200, hi=7500, sharp=6) * (0.06 + 0.42 * L)
    low_arc = arc_buzz(t, mains, 0.03 + 0.8 * L ** 2, seed + 3, lo=300, hi=1600, sharp=10) * (0.04 + 0.28 * L)
    crack = snaps(t, seed + 4, 120, 0.05 + L ** 2.2, tail=(0.012, 0.05)) * 0.6
    roar = rms1(svf_bp(np.random.default_rng(seed + 5).standard_normal(len(t)), 220 + 1600 * L ** 1.6, 0.6))
    roar *= 0.04 + 0.30 * L ** 1.8 * (1 + 0.25 * wander(t, seed + 6, 12.0) * smooth(1.9, HOLD, t))
    hits = sum(clunk(t, at, seed + 40 + i, 0.5 + 0.15 * i) for i, at in enumerate([0.0, 0.95, 1.7, 2.3]))
    mix = deep + body + sizzle + low_arc + crack + roar + 0.7 * hits
    return finish(mix, seed + 8, 13)


CANDIDATES = [
    ('A', 'transformer_yard', transformer_yard,
     'Hum-led: seven transformer banks join with dull contactor clunks, the 50 Hz hum climbs to 66 Hz and '
     'thickens as the core saturates, arcing grows from a few cracks to a dense sizzle.'),
    ('B', 'capacitor_bank', capacitor_bank,
     'Charger-led: a capacitor-charger whine rises 420 Hz to 2.3 kHz over a charge pump that speeds up, the '
     'pressure band climbs, the hum stays under it and arcing joins late.'),
    ('C', 'arc_overload', arc_overload,
     'Arc-led: deep hum only under 150 Hz (50 to 62 Hz and its 100 Hz line), above it all noise: half-cycle arc '
     'buzz, snaps and a pressure roar growing to overload.'),
]


# --------------------------------------------------------------- measurements
BANDS = 1000 * 2 ** (np.arange(-14, 11) / 3)   # 1/3 octave centres 40 Hz .. 10 kHz (edges to ~12.5 kHz)


def band_spec(x, seconds=DUR):
    x = x[:int(seconds * RATE)]
    n, h = 4096, int(0.010 * RATE)
    x = np.pad(x, (0, max(0, int(seconds * RATE) - len(x))))
    idx = np.arange(0, len(x) - n + 1, h)
    win = np.hanning(n)
    spec = np.abs(np.fft.rfft(np.stack([x[i:i + n] * win for i in idx]), axis=1)) ** 2
    f = np.fft.rfftfreq(n, 1 / RATE)
    out = np.stack([spec[:, (f >= c / 2 ** (1 / 6)) & (f < c * 2 ** (1 / 6))].sum(axis=1) for c in BANDS], axis=1)
    db = 10 * np.log10(out + 1e-20)
    db -= 10 * np.log10(np.mean(out) + 1e-20)
    return np.maximum(db, db.max() - 60)


def distance(a, b):
    """Mean |difference| of the two level-normalised 1/3-octave log-spectrograms (dB)."""
    return float(np.mean(np.abs(band_spec(a) - band_spec(b))))


def peak_check():
    """The sustained-peak check of build_launch_audio_r66_v2, or None when its import chain is missing here."""
    try:
        import build_launch_audio_r66_v2 as v2
        return v2.tonality, v2.flatness
    except Exception as e:  # its chain needs build_at_field_r66, which lives outside some checkouts
        print('peak check not available here (%s); run build_launch_audio_r66_v2.py --check on the folder' % e)
        return None


def spectrogram(x, path, title):
    import matplotlib
    matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    n, h = 4096, 240
    idx = np.arange(0, max(1, len(x) - n + 1), h)
    spec = np.abs(np.fft.rfft(np.stack([x[i:i + n] * np.hanning(n) for i in idx]), axis=1)) ** 2
    f = np.fft.rfftfreq(n, 1 / RATE)
    db = 10 * np.log10(spec.T + 1e-14)
    keep = (f >= 25) & (f <= 12000)
    fig, ax = plt.subplots(figsize=(7.2, 2.6), dpi=110)
    ax.pcolormesh(idx / RATE + n / 2 / RATE, f[keep], db[keep], shading='auto', cmap='magma',
                  vmin=db[keep].max() - 80, vmax=db[keep].max())
    ax.set_yscale('log')
    ax.set_ylim(25, 12000)
    ax.set_yticks([50, 100, 200, 500, 1000, 2000, 5000, 10000])
    ax.set_yticklabels(['50', '100', '200', '500', '1k', '2k', '5k', '10k'])
    ax.set_xlabel('s')
    ax.set_ylabel('Hz')
    ax.set_title(title, fontsize=9)
    fig.tight_layout()
    fig.savefig(str(path))
    plt.close(fig)


CSS = """
:root{--bg:#f6f5f2;--fg:#1d1d1f;--mut:#5f5f66;--card:#fff;--line:#dcdad4;--ok:#1f7a3a;--bad:#a3341f}
@media (prefers-color-scheme:dark){:root{--bg:#141416;--fg:#ececef;--mut:#a3a3ab;--card:#1e1e22;--line:#34343a;
--ok:#6fcf8a;--bad:#ef8a72}}
body{background:var(--bg);color:var(--fg);font:15px/1.5 system-ui,sans-serif;margin:0}
main{max-width:860px;margin:0 auto;padding:24px 16px 48px}
h1{font-size:22px;margin:0 0 4px}p.lead{color:var(--mut);margin:0 0 20px}
.card{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:14px 16px;margin:0 0 16px}
.card h2{font-size:17px;margin:0 0 4px}.card p{margin:0 0 8px}audio{width:100%}img{width:100%;height:auto}
.m{color:var(--mut);font-size:13px}.ok{color:var(--ok)}.bad{color:var(--bad)}.rec{border-color:var(--ok)}
table{border-collapse:collapse;font-size:13px;margin:8px 0 16px}td,th{border-bottom:1px solid var(--line);
padding:4px 10px;text-align:left}
"""


def page(out, rows, refs, beam_level, chosen):
    cards = []
    for r in rows:
        chk = r['check']
        if chk is None:
            line = 'peak check: not run here'
        else:
            line = '<span class="%s">%s</span>: worst sustained peak %d Hz, %+.1f dB, %d ms (at %.2f s)' % (
                'ok' if chk['passed'] else 'bad', 'PASS' if chk['passed'] else 'FAIL', chk['peak_hz'], chk['prom_db'],
                chk['dur_ms'], chk['at_s'])
        cards.append(
            '<div class="card%s"><h2>%s %s%s</h2><p>%s</p><audio controls preload="none" src="%s"></audio>'
            '<img src="%s" alt="spectrogram %s"><p class="m">distance from beam_charge %.1f dB &middot; %s &middot; '
            'momentary max %.1f LUFS, peak %.2f, %.2f s</p></div>' % (
                ' rec' if r['key'] == chosen else '', r['key'], html.escape(r['name']),
                ' &middot; wired into the game' if r['key'] == chosen else '', html.escape(r['desc']),
                r['file'], r['png'], r['name'], r['distance'], line, r['momentary'], r['peak'], r['seconds']))
    ref_rows = ''.join('<tr><td>%s</td><td>%.1f dB</td></tr>' % (html.escape(k), v) for k, v in refs)
    doc = ('<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,'
           'initial-scale=1"><title>Cannon Charge R66</title><style>%s</style></head><body><main>'
           '<h1>Positron cannon charge, R66</h1><p class="lead">Three original candidates for <code>cannon_charge</code> '
           '(Operation Yashima: the grid of all Japan pouring into the rifle), and Ramiel&#39;s beam_charge.ogg, which '
           'the cannon used to play, for comparison. Each candidate is 3.0 s and plays at pitch 1 for the default '
           '60-tick charge; it ends at full charge with no shot.</p>%s'
           '<div class="card"><h2>beam_charge.ogg (Ramiel, unchanged)</h2><p>R63 abyss swell: rising ultra-low swell, '
           'deep hum, high shimmer, big synthetic room. Momentary max %.1f LUFS.</p>'
           '<audio controls preload="none" src="beam_charge_reference.ogg"></audio><img src="beam_charge_reference.png" '
           'alt="spectrogram beam_charge"></div>'
           '<h2 style="font-size:17px">Distance scale</h2><p class="m">Mean |difference| of level-normalised 1/3-octave '
           'log-spectrograms over the first 3.0 s (dB).</p><table><tr><th>pair</th><th>distance</th></tr>%s</table>'
           '</main></body></html>') % (CSS, ''.join(cards), beam_level, ref_rows)
    (out / 'index.html').write_text(doc, encoding='utf-8')


# --------------------------------------------------------------- main
def build(out, install):
    out.mkdir(parents=True, exist_ok=True)
    beam = read_mono(BEAM)
    target = r61.momentary(beam)
    checks = peak_check()
    rows = []
    for key, name, fn, desc in CANDIDATES:
        x = level(fn(), target)
        path = out / ('cannon_charge_%s_%s.ogg' % (key, name))
        back = write_ogg(x, path)
        row = dict(key=key, name=name, desc=desc, file=path.name, png=path.with_suffix('.png').name,
                   distance=round(distance(back, beam), 2), momentary=round(r61.momentary(back), 2),
                   peak=round(float(np.max(np.abs(back))), 3), seconds=round(len(back) / RATE, 3), check=None)
        if checks:
            row['check'] = checks[0](back)
            row['flatness'] = checks[1](back)['median']
        spectrogram(back, out / row['png'], '%s %s' % (key, name))
        rows.append(row)
        print('%s %-18s distance %.2f dB  momentary %.2f  peak %.3f  %s' % (
            key, name, row['distance'], row['momentary'], row['peak'],
            row['check'] if row['check'] else 'check not run'), flush=True)
    shutil.copyfile(BEAM, out / 'beam_charge_reference.ogg')
    spectrogram(beam[:int(4.5 * RATE)], out / 'beam_charge_reference.png', 'beam_charge (first 4.5 s of 12.7 s)')
    old_pitch = resample_poly(beam, 60, 52)            # what the cannon played: pitch 52/60, so 60/52 longer
    refs = [('beam_charge vs beam_charge at the cannon pitch 0.87 (same file)', distance(old_pitch, beam))]
    if SHAMSHEL.exists():
        refs.append(('beam_charge vs shamshel_whip_charge.ogg (another sound in the game)',
                     distance(read_mono(SHAMSHEL), beam)))
    refs += [('beam_charge vs %s %s' % (r['key'], r['name']), r['distance']) for r in rows]
    for k, v in refs[:2]:
        print('reference: %s %.2f dB' % (k, v))
    page(out, rows, refs, target, install)
    (out / 'summary.json').write_text(json.dumps(dict(target_momentary=target, rows=rows, refs=refs), indent=1,
                                                 default=str), encoding='utf-8')
    if install:
        pick = next(r for r in rows if r['key'] == install)
        shutil.copyfile(out / pick['file'], SOUNDS / 'cannon_charge.ogg')
        print('installed %s as %s' % (pick['file'], SOUNDS / 'cannon_charge.ogg'))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--out', type=Path, default=Path('D:/eva-r66-test/cannon_charge'))
    ap.add_argument('--install', choices=[c[0] for c in CANDIDATES], help='copy this candidate to cannon_charge.ogg')
    a = ap.parse_args()
    build(a.out, a.install)


if __name__ == '__main__':
    main()
