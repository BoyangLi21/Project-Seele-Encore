"""R66 command bridge: the three sounds of its consoles, made from shaped noise only.

deck_key    a desk key going down: one short dry click and the softer stop of the key bottoming.
deck_guard  the cancel key's guard flipping up: a thin snap, then the hinge stop.
deck_lever  the armament lever thrown: three detent ticks and a low stop.

Nothing here has a pitch: every part is white noise through a wide band (FFT mask, fixed seed) under a fast decay, so
there is no bell, harp or marimba-like ring. No recording and no official audio is read. Mono 48 kHz Ogg Vorbis.

    python tools/gen_deck_sounds_r66.py [--ffmpeg path/to/ffmpeg] [--out src/main/resources/assets/projectseele/sounds]
"""
import argparse
import shutil
import subprocess
from pathlib import Path

import numpy as np

RATE = 48000
ROOT = Path(__file__).resolve().parent.parent


def band(noise, low, high):
    """White noise kept between two frequencies, with raised-cosine edges a third of an octave wide."""
    spectrum = np.fft.rfft(noise)
    f = np.fft.rfftfreq(len(noise), 1.0 / RATE)
    lo_edge = np.clip((np.log2(np.maximum(f, 1.0) / low) + 1 / 3) * 3, 0, 1)
    hi_edge = np.clip((np.log2(high / np.maximum(f, 1.0)) + 1 / 3) * 3, 0, 1)
    mask = (0.5 - 0.5 * np.cos(np.pi * lo_edge)) * (0.5 - 0.5 * np.cos(np.pi * hi_edge))
    return np.fft.irfft(spectrum * mask, len(noise))


def burst(rng, length, at, low, high, decay, gain, attack=0.0004):
    """One click: band noise from `at` seconds on, up in `attack`, falling by 1/e every `decay` seconds."""
    out = np.zeros(length)
    start = int(at * RATE)
    n = min(length - start, int(decay * 9 * RATE))
    t = np.arange(n) / RATE
    body = band(rng.standard_normal(n), low, high)
    body *= np.minimum(1.0, t / attack) * np.exp(-t / decay)
    out[start:start + n] = body / (np.max(np.abs(body)) + 1e-9) * gain
    return out


def finish(x):
    """Ends on silence (the tail fades over its last 4 ms) and peaks at -3 dBFS."""
    fade = int(0.004 * RATE)
    x[-fade:] *= np.linspace(1, 0, fade)
    return x / np.max(np.abs(x)) * 0.708


def key():
    rng = np.random.default_rng(6601)
    n = int(0.11 * RATE)
    x = burst(rng, n, 0.002, 1800, 7000, 0.0035, 1.0)
    x += burst(rng, n, 0.002, 180, 900, 0.010, 0.55)
    x += burst(rng, n, 0.024, 900, 3800, 0.0045, 0.38)
    return finish(x)


def guard():
    rng = np.random.default_rng(6602)
    n = int(0.20 * RATE)
    x = burst(rng, n, 0.002, 2600, 9000, 0.0028, 1.0)
    x += burst(rng, n, 0.004, 500, 2000, 0.007, 0.35)
    x += burst(rng, n, 0.075, 350, 2600, 0.012, 0.6)
    x += burst(rng, n, 0.078, 3000, 8000, 0.003, 0.3)
    return finish(x)


def lever():
    rng = np.random.default_rng(6603)
    n = int(0.34 * RATE)
    x = np.zeros(n)
    for i, at in enumerate((0.004, 0.046, 0.088)):
        x += burst(rng, n, at, 1500, 6000, 0.003, 0.42 + 0.06 * i)
    x += burst(rng, n, 0.130, 90, 700, 0.028, 1.0, attack=0.0012)
    x += burst(rng, n, 0.130, 900, 4200, 0.008, 0.5)
    return finish(x)


def encode(ffmpeg, x, path):
    subprocess.run([ffmpeg, '-v', 'error', '-y', '-f', 'f32le', '-ar', str(RATE), '-ac', '1', '-i', '-',
                    '-c:a', 'libvorbis', '-q:a', '6', str(path)], input=x.astype('<f4').tobytes(), check=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--ffmpeg', default=shutil.which('ffmpeg'))
    parser.add_argument('--out', default=str(ROOT / 'src/main/resources/assets/projectseele/sounds'))
    args = parser.parse_args()
    if not args.ffmpeg:
        raise SystemExit('ffmpeg not found: pass --ffmpeg')
    for name, make in (('deck_key_r66', key), ('deck_guard_r66', guard), ('deck_lever_r66', lever)):
        x = make()
        encode(args.ffmpeg, x, Path(args.out) / (name + '.ogg'))
        # The strongest single frequency against the whole: a ring would stand far above a click's flat spread.
        spectrum = np.abs(np.fft.rfft(x)) ** 2
        print('%s %.0f ms, peak %.2f, strongest bin %.2f%% of the energy' % (name, len(x) * 1000 / RATE, np.max(np.abs(x)), spectrum.max() / spectrum.sum() * 100))


if __name__ == '__main__':
    main()
