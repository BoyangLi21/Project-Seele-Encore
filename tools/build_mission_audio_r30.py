"""R30 mission identification lines, spoken in Japanese since 2026-12-04.

Owner, 2026-12-04: every voice in the mod is Japanese; Chinese appears only in the subtitles. The R30 lines were
Mandarin (zh-CN-XiaoyiNeural / XiaoxiaoNeural); this writes the same three events and file names in Japanese:
sounds/pa_signal_r30.ogg, pa_blue_r30.ogg, pa_alert_r30.ogg. Nothing played them from e93f851b (2026-09-23) until
2026-12-05, when the owner put them back as the facility PA of the Angel alert: TvMissionAlertR30 says them with the
alert's first three reports, 35 ticks apart, so the first two must stay inside their 1.68 s budgets.

Voice: --voice nanami (default) is the facility PA voice, ja-JP-NanamiNeural, rate -4%, pitch -2Hz, through
edge-tts; 7.2.8 is refused by the service since 2026-11-29, so point EDGE_TTS_PATH at 7.3.1 or newer.
--voice mei is the offline Open JTalk "Mei" (CC BY 3.0). The R30 chain without ffmpeg: trim silence at -48 dB
(keep 20 ms before and 30 ms after), fit the line into its length budget by raising the speaking rate (the old tool
used atempo; at most 1.4x the base rate), 100 Hz high-pass, 8.5 kHz low-pass, -18 LUFS with a -2 dBFS peak ceiling.
Subtitles and sounds.json are not written here.
"""
from pathlib import Path
import argparse, asyncio, hashlib, json, math, sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
# Puts the audio dependencies (RAIL_AUDIO_DEPS, audio-runtime, EDGE_TTS_PATH) on sys.path.
from build_facility_voice_r66 import RATE, biquad, finish, lfilter, loudness, resample, write
import numpy as np
import soundfile as sf

OUT = ROOT / 'artifacts/facility_r30/mission_audio'
BASE_RATE, PITCH, MEI_SPEED = -4, '-2Hz', .97

# event: (Japanese spoken text, Chinese subtitle as shipped in zh_cn.json (not written here), length budget in seconds)
LINES = {
    'pa_signal_r30': ('異常反応を探知。', '发现异常反应。', 1.68),
    'pa_blue_r30': ('照合完了、青。', '验证工作完成，分析图样为蓝色', 1.68),
    'pa_alert_r30': ('総員、第一種戦闘配置。', '全员进入第一战斗配置。', 4.5),
}


def trim(a):
    """The R30 silenceremove pass: cut to -48 dB of the peak, keeping 20 ms before and 30 ms after."""
    loud = np.flatnonzero(np.abs(a) > 10 ** (-48 / 20) * np.abs(a).max())
    return a[max(0, loud[0] - int(.02 * RATE)):min(len(a), loud[-1] + int(.03 * RATE))]


def nanami(name, text, rate):
    import edge_tts
    key = hashlib.sha256(('%s|%+d|%s' % (text, rate, PITCH)).encode('utf8')).hexdigest()[:10]
    path = OUT / 'nanami' / ('%s_%s.mp3' % (name, key))
    path.parent.mkdir(parents=True, exist_ok=True)
    if not path.is_file() or path.stat().st_size < 1000:
        asyncio.run(edge_tts.Communicate(text, 'ja-JP-NanamiNeural', rate='%+d%%' % rate, pitch=PITCH).save(str(path)))
    audio, hz = sf.read(path)
    if audio.ndim > 1:
        audio = audio.mean(axis=1)
    return resample(audio, hz) if hz != RATE else audio


def mei(text, speed):
    import pyopenjtalk
    audio, hz = pyopenjtalk.tts(text, speed=speed)
    assert hz == RATE
    return audio / 32768.0 if np.abs(audio).max() > 2 else audio


def fitted(name, text, limit, voice):
    """Speak at the base rate; if the trimmed take overruns the budget, speak faster until it fits."""
    speed = 1.0
    for _ in range(5):
        if voice == 'nanami':
            rate = math.ceil(round((100 + BASE_RATE) * speed - 100, 6))
            take = trim(nanami(name, text, rate))
            setting = dict(rate='%+d%%' % rate, pitch=PITCH)
        else:
            take = trim(mei(text, MEI_SPEED * speed))
            setting = dict(speed=round(MEI_SPEED * speed, 4))
        seconds = len(take) / RATE
        if seconds <= limit - .05:
            return take, setting
        speed *= seconds / (limit - .05) * 1.02
        assert speed <= 1.4, (name, speed, 'line too long for its budget')
    raise AssertionError((name, 'did not fit'))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--voice', choices=['nanami', 'mei'], default='nanami')
    voice = parser.parse_args().voice
    OUT.mkdir(parents=True, exist_ok=True)
    if voice == 'nanami':
        import edge_tts
        from importlib.metadata import version
        try:
            release = version('edge-tts')
        except Exception:
            release = getattr(edge_tts, '__version__', 'unknown')
        label = 'Microsoft Edge online TTS, ja-JP-NanamiNeural, via edge-tts %s' % release
    else:
        label = 'Open JTalk, HTS Voice "Mei" (mei_normal), CC BY 3.0'
    rows = []
    for name, (japanese, chinese, limit) in LINES.items():
        take, setting = fitted(name, japanese, limit, voice)
        for kind, frequency in (('high', 100), ('low', 8500)):
            take = lfilter(*biquad(kind, frequency), take)
        target, seconds = write(name, finish(take, target_lufs=-18.0, peak=10 ** (-2 / 20)))
        assert seconds <= limit, (name, seconds, limit)
        check, _ = sf.read(target)
        rows.append(dict(name=name, text=japanese, subtitle_cn=chinese, voice=label, **setting, seconds=round(seconds, 6),
                         budget_seconds=limit, loudness_lufs=round(loudness(check), 2),
                         sha256=hashlib.sha256(target.read_bytes()).hexdigest(),
                         source=('TV episode 05 subtitle-aligned announcement; synthetic voice' if name == 'pa_blue_r30' else
                                 'Original project wording; synthetic voice, no TV recording or actor voice imitation.')))
        print(name, japanese, round(seconds, 3), 's', setting, rows[-1]['loudness_lufs'], 'LUFS', flush=True)
    (OUT / 'sources.json').write_text(json.dumps(rows, ensure_ascii=False, indent=2) + '\n', 'utf8')
    print('R30 mission lines', len(rows), 'clips,', label)


if __name__ == '__main__':
    main()
