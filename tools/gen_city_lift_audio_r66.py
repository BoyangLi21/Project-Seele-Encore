"""R66 Tokyo-3's moving towers: the sound of the city going up and down, made from shaped noise only.

city_lift_loop    the lift machinery at work: a deep rumble, the grind of the racks and slow load changes (12 s, seamless).
city_lift_unlock  a tower's locks let go: a dull clunk, escaping air, the load taken up.
city_lift_lock    a tower set down in its frame: one heavy blow and the rumble running out into the ground.

Nothing here has a pitch: every part is noise through a wide band (FFT mask, fixed seed) under an envelope, so there is
no bell, harp or marimba-like ring. No recording and no official audio is read. Mono 48 kHz Ogg Vorbis.

    python tools/gen_city_lift_audio_r66.py [--out src/main/resources/assets/projectseele/sounds]
"""
import argparse
from pathlib import Path

import numpy as np
import soundfile

from gen_deck_sounds_r66 import RATE, ROOT, band, burst


def swell(rng, n, slowest, fastest):
    """A slow wandering level, 0 to 1, that joins up at the loop's end."""
    spectrum = np.zeros(n // 2 + 1, complex)
    f = np.fft.rfftfreq(n, 1.0 / RATE)
    keep = (f >= slowest) & (f <= fastest)
    spectrum[keep] = rng.standard_normal(keep.sum()) + 1j * rng.standard_normal(keep.sum())
    x = np.fft.irfft(spectrum, n)
    return 0.5 + 0.5 * x / np.max(np.abs(x))


def level(x, rms):
    return x * rms / np.sqrt(np.mean(x * x))


def loop():
    # An FFT mask over the whole length wraps round, so the end runs into the beginning without a seam.
    rng = np.random.default_rng(6611)
    n = 12 * RATE
    noise = lambda low, high: band(rng.standard_normal(n), low, high)
    x = level(noise(28, 110), 0.16)
    x += level(noise(90, 420), 0.10) * (0.55 + 0.45 * swell(rng, n, 0.08, 0.6))
    # The racks: the mesh passes six times a second, never quite evenly.
    beat = 2 * np.pi * np.cumsum(5.5 + 1.0 * swell(rng, n, 0.08, 0.4)) / RATE
    beat *= np.round(beat[-1] / (2 * np.pi)) * 2 * np.pi / beat[-1]
    x += level(noise(260, 1500), 0.045) * (0.35 + 0.65 * (0.5 + 0.5 * np.sin(beat)) ** 2)
    # Steel under load, now and then.
    x += level(noise(500, 2600), 0.03) * swell(rng, n, 0.15, 1.2) ** 5 * 4
    return x


def unlock():
    rng = np.random.default_rng(6612)
    n = int(2.6 * RATE)
    x = burst(rng, n, 0.010, 45, 260, 0.085, 1.0, attack=0.002)
    x += burst(rng, n, 0.010, 300, 2200, 0.022, 0.42)
    x += burst(rng, n, 0.170, 60, 420, 0.070, 0.60, attack=0.002)
    x += burst(rng, n, 0.175, 500, 2800, 0.018, 0.25)
    x += burst(rng, n, 0.240, 900, 6500, 0.260, 0.16, attack=0.05)
    x += burst(rng, n, 0.350, 35, 180, 0.240, 0.50, attack=0.12)
    return x


def lock():
    rng = np.random.default_rng(6613)
    n = int(3.6 * RATE)
    x = burst(rng, n, 0.010, 30, 150, 0.230, 1.0, attack=0.003)
    x += burst(rng, n, 0.010, 130, 700, 0.075, 0.65, attack=0.0015)
    x += burst(rng, n, 0.012, 700, 3600, 0.022, 0.28)
    x += burst(rng, n, 0.260, 70, 500, 0.060, 0.40, attack=0.002)
    x += burst(rng, n, 0.120, 28, 120, 0.380, 0.45, attack=0.10)
    x += burst(rng, n, 0.420, 1200, 6000, 0.220, 0.07, attack=0.05)
    return x


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default=str(ROOT / "src/main/resources/assets/projectseele/sounds"))
    out = Path(parser.parse_args().out)
    for name, x in (("city_lift_loop", loop()), ("city_lift_unlock", unlock()), ("city_lift_lock", lock())):
        x = x / np.max(np.abs(x)) * 0.708
        if "loop" not in name:
            fade = int(0.05 * RATE)
            x[-fade:] *= np.linspace(1, 0, fade)
        with soundfile.SoundFile(out / f"{name}_r66.ogg", "w", RATE, 1, format="OGG", subtype="VORBIS") as f:
            for i in range(0, len(x), 4096):
                f.write(x[i:i + 4096].astype(np.float32))
        back, rate = soundfile.read(out / f"{name}_r66.ogg")
        spectrum = np.abs(np.fft.rfft(back)) ** 2
        f = np.fft.rfftfreq(len(back), 1.0 / rate)
        share = [round(float(spectrum[(f >= a) & (f < b)].sum() / spectrum.sum()), 3) for a, b in ((20, 80), (80, 200), (200, 800), (800, 4000), (4000, 12000))]
        print(name, round(len(back) / rate, 2), "s, peak", round(float(np.max(np.abs(back))), 2), "rms", round(float(np.sqrt(np.mean(back ** 2))), 3), "bands", share,
              "seam", round(float(abs(back[0] - back[-1])), 4))
