"""R66: the technical chief's short reports of the MAGI vote (world/MagiReportR66).

Original wording, synthetic Japanese voice (Microsoft Edge online TTS, ja-JP-NanamiNeural, a little lower and slower than
the facility PA so the two are told apart). No actor imitation, no TV audio, no line from the series.
Writes sounds/magi_report_*.ogg, their sounds.json events and the Chinese/English text.

EDGE_TTS_PATH=D:/eva-promo/pydeps python tools/build_magi_report_r66.py
"""
import asyncio, hashlib, json
import build_facility_voice_r66 as pa
import soundfile as sf

# line: (Japanese spoken text, Chinese text, English text)
LINES = {
    'angel': ('マギの判定が出たわ。三系統とも、目標は使徒。', 'MAGI 判定出来了。三台一致：目标是使徒。', 'The MAGI have judged it. All three agree: the target is an Angel.'),
    'launch_0': ('零号機出撃、マギは賛成三。', '零号机出击，MAGI 三票赞成。批准。', 'Unit-00 sortie: three MAGI votes in favour. Approved.'),
    'launch_1': ('初号機出撃、マギは賛成三。', '初号机出击，MAGI 三票赞成。批准。', 'Unit-01 sortie: three MAGI votes in favour. Approved.'),
    'launch_2': ('弐号機出撃、マギは賛成三。', '二号机出击，MAGI 三票赞成。批准。', 'Unit-02 sortie: three MAGI votes in favour. Approved.'),
    'launch_no': ('マギが出撃を否決。機体に電力が来ていないわ。', 'MAGI 否决出击。机体没有供电。', 'The MAGI refuse the sortie. The Unit has no power.'),
    'shot': ('マギ、射撃に賛成三。今よ。', '射击，MAGI 三票赞成。就是现在。', 'Three MAGI votes for the shot. Now.'),
    'shot_wait': ('マギは保留。コアが開くまで待って。', 'MAGI 暂缓射击。等核心露出来。', 'The MAGI hold the shot. Wait for the core to open.'),
    'shot_no': ('マギが射撃を否決。砲の準備がまだよ。', 'MAGI 否决射击。炮还没准备好。', 'The MAGI refuse the shot. The gun is not ready.'),
    'city_down': ('市街の収容、マギは承認。', '城区收纳，MAGI 批准。', 'The MAGI approve lowering the city.'),
    'city_up': ('市街の復帰、マギは承認。', '城区复位，MAGI 批准。', 'The MAGI approve raising the city.'),
}
VOICE = dict(voice='ja-JP-NanamiNeural', rate='+2%', pitch='-14Hz')


def main():
    import edge_tts
    raw = pa.ROOT / 'artifacts/rebuild_r66/magi_report'
    raw.mkdir(parents=True, exist_ok=True)
    texts = {code: json.loads((pa.ASSET / 'lang' / (code + '.json')).read_text('utf8')) for code in ('zh_cn', 'en_us')}
    # (sounds.json keeps its hand-made layout: the new events are put in before its last brace)
    listing = (pa.ASSET / 'sounds.json').read_text('utf8').rstrip()
    known = json.loads(listing)
    added = {}
    for name, (japanese, chinese, english) in LINES.items():
        mp3 = raw / (name + '_' + hashlib.sha256((japanese + str(VOICE)).encode('utf8')).hexdigest()[:12] + '.mp3')
        if not mp3.is_file() or mp3.stat().st_size < 1000:
            asyncio.run(edge_tts.Communicate(japanese, **VOICE).save(str(mp3)))
        audio, rate = sf.read(mp3)
        if audio.ndim > 1:
            audio = audio.mean(axis=1)
        clip = pa.finish(pa.resample(audio, rate) if rate != pa.RATE else audio)
        event = 'magi_report_' + name
        _, seconds = pa.write(event, clip)
        assert seconds < 6, (name, seconds)
        if event not in known:
            added[event] = {'subtitle': 'subtitles.projectseele.magi_report',
                            'sounds': [{'name': 'projectseele:' + event, 'attenuation_distance': 160}]}
        texts['zh_cn']['radio.projectseele.magi.' + name] = chinese
        texts['en_us']['radio.projectseele.magi.' + name] = english
        print(event, round(seconds, 2), 's', round(pa.loudness(clip), 1), 'LUFS')
    texts['zh_cn']['subtitles.projectseele.magi_report'] = '通报 MAGI 决议'
    texts['en_us']['subtitles.projectseele.magi_report'] = 'MAGI decision reported'
    for code, data in texts.items():
        (pa.ASSET / 'lang' / (code + '.json')).write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n', 'utf8', newline='\n')
    if added:
        body = json.dumps(added, ensure_ascii=False, indent=2)
        (pa.ASSET / 'sounds.json').write_text(listing[:-1].rstrip() + ',' + body[1:] + '\n', 'utf8', newline='\r\n')


if __name__ == '__main__':
    main()
