"""R66 facility PA: original Japanese NERV announcements rewritten after the TV series' launch procedure.

Writes the 18 dry clips (sounds/pa_*.ogg), their baked hangar takes (sounds/hangar_pa_*_r46.ogg, same room
impulse as tools/build_audio_r47.py), the timing files the server reads (audio/facility_voice_r45.json,
audio/hangar_pa_reverb_r46.json) and the Chinese/English subtitles. Event names are unchanged.

Voices: --voice mei synthesizes offline with Open JTalk and HTS Voice "Mei" (CC BY 3.0, the railway voice);
--voice nanami uses the Microsoft Nanami neural voice through edge-tts (needs the network service).
No character voice, actor imitation or TV audio. Needs only numpy and soundfile (no ffmpeg, no scipy).
"""
from pathlib import Path
import argparse, asyncio, hashlib, json, math, os, sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, os.environ.get('RAIL_AUDIO_DEPS', 'F:/eva/.claude/codex-fb4-rail-work/audio-deps'))
sys.path.insert(0, str(ROOT / '.Codex/audio-runtime'))
sys.path.insert(0, 'F:/eva/.Codex/audio-runtime')
# edge-tts 7.2.8 in the shared runtime gets 403 since 2026-11-29; point EDGE_TTS_PATH at a newer copy (7.3.1 works).
if os.environ.get('EDGE_TTS_PATH'):
    sys.path.insert(0, os.environ['EDGE_TTS_PATH'])
import numpy as np
import soundfile as sf

ASSET = ROOT / 'src/main/resources/assets/projectseele'
OUT = ROOT / 'artifacts/rebuild_r66/facility_voice'
RATE = 48000


def lfilter(b, a, x):
    """Direct-form biquad (a[0] == 1)."""
    y = np.zeros(len(x)); x1 = x2 = y1 = y2 = 0.0
    b0, b1, b2 = b; a1, a2 = a[1], a[2]
    for i, v in enumerate(x):
        out = b0 * v + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2, x1, y2, y1 = x1, v, y1, out
        y[i] = out
    return y


def biquad(kind, frequency):
    """Second-order Butterworth high- or low-pass (RBJ cookbook, Q = 1/sqrt 2)."""
    w = 2 * math.pi * frequency / RATE; alpha = math.sin(w) / math.sqrt(2); c = math.cos(w)
    b = [(1 + c) / 2, -(1 + c), (1 + c) / 2] if kind == 'high' else [(1 - c) / 2, 1 - c, (1 - c) / 2]
    a0 = 1 + alpha
    return [v / a0 for v in b], [1, -2 * c / a0, (1 - alpha) / a0]


def fftconvolve(x, h):
    n = len(x) + len(h) - 1; size = 1 << (n - 1).bit_length()
    return np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(h, size), size)[:n]


def resample(x, rate):
    n = int(round(len(x) * RATE / rate))
    spectrum = np.fft.rfft(x); out = np.zeros(n // 2 + 1, dtype=complex)
    m = min(len(spectrum), len(out)); out[:m] = spectrum[:m]
    return np.fft.irfft(out, n) * n / len(x)

# event: (Japanese spoken text, Chinese subtitle, English subtitle)
LINES = {
    'pa_prepare': ('発進準備。アンビリカルブリッジ収納。', '发射准备。脐带桥收回。', 'Launch preparation. Umbilical bridge retracting.'),
    'pa_insert': ('了解。エントリープラグ、挿入。', '明白，插入插入栓', 'Roger. Inserting entry plug.'),
    'pa_lock': ('プラグ固定。エルシーエル注入。', '插入栓固定。注入 LCL。', 'Plug locked. Filling with LCL.'),
    'pa_drain': ('冷却水を排出します。', '排出冷却水。', 'Draining the coolant.'),
    'pa_transfer': ('拘束具解除。射出口へ移送。レール上から退避してください。', '拘束具解除。机体移往射出口。请撤离轨道。', 'Restraints released. Moving the unit to the launch port. Clear the track.'),
    'pa_ready': ('発進準備完了。', '发射准备完成', 'Ready for launch.'),
    'pa_recover': ('地上より機体を収容。リフト周辺から離れてください。', '从地面收容机体。请远离升降台。', 'Retrieving the unit from the surface. Stay clear of the lift.'),
    'pa_return': ('機体、ケイジへ戻します。', '机体送回机库。', 'Sending the unit back to the cage.'),
    'pa_fill': ('拘束具固定。冷却水、注入開始。', '拘束具固定。开始注入冷却水。', 'Restraints locked. Coolant filling.'),
    'pa_standby': ('機体、定位置で待機。', '机体就位待机。', 'Unit in position, standing by.'),
    'pa_fault': ('工程中断。整備班は至急、設備を点検してください。', '工序中断。整备班请火速检查设备。', 'Sequence halted. Maintenance team, inspect the equipment at once.'),
    'pa_door_open': ('ゲート開放。開口部に近づかないでください。', '闸门开启。请勿靠近开口。', 'Gate opening. Do not approach the opening.'),
    'pa_door_close': ('ゲート閉鎖。可動部から退避してください。', '闸门关闭。请远离活动部位。', 'Gate closing. Stand clear of moving parts.'),
    'pa_3': ('三。', '三。', 'Three.'),
    'pa_2': ('二。', '二。', 'Two.'),
    'pa_1': ('一。', '一。', 'One.'),
    'pa_launch': ('発進。', '发射。', 'Launch.'),
    'pa_combat_r31': ('使徒接近。総員、第一種戦闘配置。各員は直ちに持ち場についてください。', '使徒接近。全员第一种战斗配置。各员请立即就位。', 'Angel approaching. All personnel, Level One battle stations. Report to your posts immediately.'),
}

COUNTDOWN = ('pa_3', 'pa_2', 'pa_1')


def k_weighted(a):
    a = lfilter([1.53512485958697, -2.69169618940638, 1.19839281085285], [1, -1.69065929318241, 0.73248077421585], a)
    return lfilter([1.0, -2.0, 1.0], [1, -1.99004745483398, 0.99007225036621], a)


def loudness(a):
    """ITU-R BS.1770 integrated loudness (mono, 48 kHz); clips shorter than one block are measured whole."""
    k = k_weighted(a)
    block, hop = int(.4 * RATE), int(.1 * RATE)
    if len(k) < block:
        return -0.691 + 10 * math.log10(max(1e-12, float(np.mean(k * k))))
    powers = np.array([np.mean(k[i:i + block] ** 2) for i in range(0, len(k) - block + 1, hop)])
    gated = powers[-0.691 + 10 * np.log10(np.maximum(powers, 1e-12)) > -70]
    if not len(gated):
        return -70.0
    relative = -0.691 + 10 * math.log10(float(np.mean(gated))) - 10
    gated = gated[-0.691 + 10 * np.log10(gated) > relative]
    return -0.691 + 10 * math.log10(float(np.mean(gated)))


def finish(a, target_lufs=-19.0, peak=10 ** (-3 / 20)):
    a = a - np.mean(a)
    loud = np.flatnonzero(np.abs(a) > 10 ** (-48 / 20) * np.abs(a).max())
    if len(loud):
        a = a[max(0, loud[0] - int(.05 * RATE)):min(len(a), loud[-1] + int(.10 * RATE))]
    # Gain to the target, then pull short syllable peaks under the ceiling with 5 ms block gains
    # (smoothed over neighbouring blocks); a few rounds settle both loudness and peak.
    for _ in range(6):
        a = a * 10 ** ((target_lufs - loudness(a)) / 20)
        if np.abs(a).max() <= peak:
            break
        block = 240; count = -(-len(a) // block)
        padded = np.pad(np.abs(a), (0, count * block - len(a)))
        gains = np.minimum(1, peak / np.maximum(padded.reshape(count, block).max(axis=1), 1e-9))
        gains = np.min(np.stack([np.roll(gains, s) for s in (-2, -1, 0, 1, 2)]), axis=0)
        a = a * np.interp(np.arange(len(a)), np.arange(count) * block + block / 2, gains)
    if np.abs(a).max() > peak:
        a = a * peak / np.abs(a).max()
    n = min(240, len(a)); a[:n] *= np.linspace(0, 1, n)
    n = min(960, len(a)); a[-n:] *= np.linspace(1, 0, n)
    return a


def mei(text):
    import pyopenjtalk
    audio, rate = pyopenjtalk.tts(text, speed=.97)
    assert rate == RATE
    return audio / 32768.0 if np.abs(audio).max() > 2 else audio


def nanami(texts):
    import edge_tts
    raw = OUT / 'nanami'; raw.mkdir(parents=True, exist_ok=True)

    async def run():
        for name, text in texts.items():
            text_id = hashlib.sha256(text.encode('utf8')).hexdigest()[:12]
            path = raw / (name + '_' + text_id + '.mp3')
            if not path.is_file() or path.stat().st_size < 1000:
                await edge_tts.Communicate(text, 'ja-JP-NanamiNeural', rate='-4%', pitch='-2Hz').save(str(path))
    asyncio.run(run())
    result = {}
    for name in texts:
        text_id = hashlib.sha256(texts[name].encode('utf8')).hexdigest()[:12]
        audio, rate = sf.read(raw / (name + '_' + text_id + '.mp3'))
        if audio.ndim > 1:
            audio = audio.mean(axis=1)
        result[name] = resample(audio, rate) if rate != RATE else audio
    return result


def hangar_ir():
    """The R47 hangar room: early reflections plus a seeded diffuse tail (tools/build_audio_r47.py)."""
    tail = 2.6; rng = np.random.default_rng(4705); ir = np.zeros(round(tail * RATE)); ir[0] = 1
    for delay, gain in [(0.078, .30), (.147, .22), (.233, .16), (.341, .12), (.487, .085)]:
        ir[round(delay * RATE)] += gain
    diffuse = rng.standard_normal(len(ir))
    for kind, frequency in (('high', 240), ('low', 4500)):
        diffuse = lfilter(*biquad(kind, frequency), diffuse)
    t = np.arange(len(ir)) / RATE
    diffuse *= np.exp(-t * 6.91 / 2.15) * (1 - np.exp(-np.maximum(t - .08, 0) * 12))
    diffuse[t < .08] = 0
    diffuse *= .45 / max(1e-8, np.linalg.norm(diffuse))
    return ir + diffuse


def write(name, a):
    target = ASSET / 'sounds' / (name + '.ogg')
    part = target.with_suffix('.part')
    # libsndfile's Vorbis encoder overflows the Windows stack when handed ~10 s in one call: feed it in blocks.
    with sf.SoundFile(part, 'w', RATE, 1, format='OGG', subtype='VORBIS') as out:
        for start in range(0, len(a), 8192):
            out.write(a[start:start + 8192].astype(np.float32))
    os.replace(part, target)
    check, hz = sf.read(target)
    assert hz == RATE and len(check) > 2000, target
    return target, len(check) / RATE


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--voice', choices=['mei', 'nanami'], default='mei')
    voice = parser.parse_args().voice
    assert len(LINES) == 18, 'all 18 facility events must have wording'
    OUT.mkdir(parents=True, exist_ok=True)
    raw = nanami({n: w[0] for n, w in LINES.items()}) if voice == 'nanami' else {n: mei(w[0]) for n, w in LINES.items()}
    if voice == 'mei':
        label = 'Open JTalk, HTS Voice "Mei" (mei_normal), speed 0.97, CC BY 3.0'
    else:
        import edge_tts
        from importlib.metadata import version
        try:
            release = version('edge-tts')
        except Exception:
            release = getattr(edge_tts, '__version__', 'unknown')
        label = 'Microsoft Edge online TTS, ja-JP-NanamiNeural, via edge-tts %s, rate -4%%, pitch -2Hz' % release
    rows, hangar = [], []
    ir = hangar_ir()
    for name, (japanese, chinese, english) in LINES.items():
        dry = finish(raw[name])
        target, seconds = write(name, dry)
        if name in COUNTDOWN:
            assert seconds < .95, (name, seconds)
        rows.append(dict(name=name, text=japanese, subtitle_cn=chinese, voice=label, seconds=round(seconds, 6),
                         minimum_sequence_ticks=int(seconds * 20 + .999) + 6, loudness_lufs=round(loudness(dry), 2),
                         sha256=hashlib.sha256(target.read_bytes()).hexdigest(),
                         source=('TV episode 01 subtitle-aligned announcement; synthetic voice' if name in ('pa_insert', 'pa_ready') else
                                 'R66 original NERV facility wording after the TV launch procedure; synthetic voice, no actor imitation or TV audio'),
                         installed=True))
        room = fftconvolve(dry, ir)
        room = room - room.mean(); room = room * .72 / max(1e-6, np.abs(room).max())
        n = min(240, len(room)); room[:n] *= np.linspace(0, 1, n)
        n = min(2400, len(room)); room[-n:] *= np.linspace(1, 0, n)
        wet_name = 'hangar_' + name + '_r46'
        _, wet_seconds = write(wet_name, room)
        hangar.append(dict(name=wet_name, seconds=wet_seconds, minimum_sequence_ticks=math.ceil(wet_seconds * 20) + 6, peak=.72))
        print(name, round(seconds, 2), 's', rows[-1]['loudness_lufs'], 'LUFS', flush=True)
    previous = {r['name']: r for r in json.loads((ASSET / 'audio/hangar_pa_reverb_r46.json').read_text('utf8'))}
    assert set(previous) == {h['name'] for h in hangar}, 'hangar take list changed'
    order = list(previous)
    hangar.sort(key=lambda h: order.index(h['name']))
    (ASSET / 'audio/facility_voice_r45.json').write_text(json.dumps(rows, ensure_ascii=False, indent=2), 'utf8')
    (ASSET / 'audio/hangar_pa_reverb_r46.json').write_text(json.dumps(hangar, indent=2) + '\n', 'utf8')
    for code, column in (('zh_cn', 1), ('en_us', 2)):
        path = ASSET / 'lang' / (code + '.json')
        data = json.loads(path.read_text('utf8'))
        for name, wording in LINES.items():
            data['subtitles.projectseele.' + name] = wording[column]
        path.write_bytes((json.dumps(data, ensure_ascii=False, indent=2) + '\n').replace('\n', '\r\n').encode('utf8'))
    (OUT / 'sources.json').write_text(json.dumps(dict(voice=label, clips=rows, hangar=hangar), ensure_ascii=False, indent=2) + '\n', 'utf8')
    print('Facility PA', len(rows), 'clips +', len(hangar), 'hangar takes,', label)


if __name__ == '__main__':
    main()
