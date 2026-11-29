"""R66 railway announcement voice in Japanese, Chinese and English.

MTR builds each announcement from clauses that RailAnnouncementSpeechR65.translated writes as
"Japanese|Chinese|English"; the client cuts every language into the clips listed here and plays them in
order, Japanese, then Chinese, then English. A language it cannot cut is read by the system narrator.

  - Japanese: phrases.tsv / stations.tsv, clip ids unchanged since R65 (sounds/next, sounds/phrases).
  - Chinese and English: phrases_zh.tsv / phrases_en.tsv (sounds/zh, sounds/en), from the station and line
    names in the MTR data (--mtr).
  - The first column is the text MTR's clause contains; the voice says the passenger-facing form: lines by
    their public name ("東海道線", "东海道线", "Tokaido Line") rather than the internal segment name, with a
    third column holding that name so the client names a line once where several of its segments meet;
    station readings fixed where the synthesizer gets them wrong; a reminder about belongings at the terminus.

Voices (--engine edge, default): Microsoft Edge online TTS through edge-tts, ja-JP-NanamiNeural,
zh-CN-XiaoxiaoNeural, en-US-JennyNeural; edge-tts 7.2.8 is refused by the service since 2026-11-29, point
EDGE_TTS_PATH at 7.3.1 or newer. --engine mei: Japanese only, offline Open JTalk "Mei" (CC BY 3.0).
Needs numpy and soundfile (RAIL_AUDIO_DEPS); no ffmpeg.
"""
from pathlib import Path
import argparse, asyncio, hashlib, json, os, sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
sys.path.insert(0, os.environ.get('RAIL_AUDIO_DEPS', 'F:/eva/.claude/codex-fb4-rail-work/audio-deps'))
sys.path.insert(0, 'F:/eva/.Codex/audio-runtime')
if os.environ.get('EDGE_TTS_PATH'):
    sys.path.insert(0, os.environ['EDGE_TTS_PATH'])
import numpy as np
import soundfile as sf
from build_facility_voice_r66 import finish, resample

RAIL = ROOT / 'src/main/resources/assets/projectseele_rail'
OUT = ROOT / 'artifacts/rebuild_r66/rail_voice'
RATE = 48000
VOICES = {'ja': 'ja-JP-NanamiNeural', 'zh': 'zh-CN-XiaoxiaoNeural', 'en': 'en-US-JennyNeural'}

# Japanese readings where a synthesizer misreads the display name. Katakana for names that begin with はこね:
# in hiragana Open JTalk parses は as the topic particle and says "wakone".
STATION_READING = {
    '大涌谷': 'おおわくだに', '大平台': 'おおひらだい', '懸垂都市・作戦司令部': 'けんすいとし、さくせんしれいぶ',
    '螢田': 'ほたるだ', '入生田': 'いりうだ', '箱根山谷': 'ハコネサンコク', '公園下': 'こうえんしも',
    '霧里住宅地区': 'きりさとじゅうたくちく', '鴨宮': 'かものみや', '強羅北口': 'ごうらきたぐち', '姥子': 'うばこ',
    '井細田': 'いさいだ', '公園上': 'こうえんかみ', 'ジオフロント港駅': 'ジオフロントみなとえき', '上大井': 'かみおおい',
    '栢山': 'かやま', '緑町': 'みどりちょう', '出山信号場': 'でやましんごうじょう', '上強羅': 'かみごうら',
    '小涌谷': 'こわくだに', '国連本部空港': 'こくれんほんぶくうこう', '早雲山': 'そううんざん', '桃源台港': 'とうげんだいこう',
    '風祭': 'かざまつり', '上大平台信号場': 'かみおおひらだいしんごうじょう', '桃源台': 'とうげんだい',
    '元箱根港': 'モトハコネコウ', '岩原': 'いわはら', '第3新東京市中央': 'だいさんしんとうきょうしちゅうおう',
    '飯田岡': 'いいだおか', '塔ノ沢': 'とうのさわ', 'ジオフロント外壁下駅': 'ジオフロントがいへきしたえき', '足柄': 'あしがら',
    '相模沼田': 'さがみぬまた', '箱根町港': 'ハコネマチコウ', '強羅': 'ごうら', '中強羅': 'なかごうら', '下曽我': 'しもそが',
    '富水': 'とみず', '五百羅漢': 'ごひゃくらかん', '宮ノ下': 'みやのした', '和田河原': 'わだがはら', '穴部': 'あなべ',
}
# English spoken forms: no macrons for the synthesizer, and the MTR data's "Kowakidani" is Kowakudani.
EN_SPOKEN = {'Kowakidani': 'Kowakudani', 'Tokyo-3': 'Tokyo 3', 'UN HQ': 'U.N. headquarters', 'HQ': 'headquarters',
             'NERV': 'Nerv', 'EVA': 'Eva', 'GeoFront': 'Geo-Front'}

# Public line names (Japanese, Chinese, English): several MTR routes are one line run as segments or directions.
ROUTE_PUBLIC = {
    'ネルフ整備連絡線': ('ネルフ整備連絡線', 'NERV整备联络线', 'NERV Maintenance Link Line'),
    '東海道線 早川—小田原 西線': ('東海道線', '东海道线', 'Tokaido Line'),
    '東海道線 早川—小田原 東線': ('東海道線', '东海道线', 'Tokaido Line'),
    '東海道線 小田原—鴨宮 西線': ('東海道線', '东海道线', 'Tokaido Line'),
    '東海道線 小田原—鴨宮 東線': ('東海道線', '东海道线', 'Tokaido Line'),
    '箱根湾—新箱根 航空便': ('新箱根航空便', '新箱根航班', 'Shin-Hakone flight'),
    'ネルフ本部連絡線': ('ネルフ本部連絡線', 'NERV总部联络线', 'NERV HQ Link Line'),
    '箱根登山ケーブルカー 早雲山—強羅': ('箱根登山ケーブルカー', '箱根登山缆车', 'Hakone Tozan Cable Car'),
    '御殿場線 上大井—下曽我': ('御殿場線', '御殿场线', 'Gotemba Line'),
    'ネルフ—国連本部 高速輸送線': ('国連本部高速輸送線', '联合国总部高速运输线', 'UN HQ Express Line'),
    '箱根ロープウェイ 大涌谷—早雲山': ('箱根ロープウェイ', '箱根索道', 'Hakone Ropeway'),
    '箱根ロープウェイ 桃源台—姥子—大涌谷': ('箱根ロープウェイ', '箱根索道', 'Hakone Ropeway'),
    'ジオフロント螺旋線 ネルフ車両輸送': ('ジオフロント螺旋線', 'GeoFront螺旋线', 'GeoFront Spiral Line'),
    '箱根登山線 小田原—強羅': ('箱根登山線', '箱根登山线', 'Hakone Tozan Line'),
    '小田急線 小田原—栢山 西線': ('小田急線', '小田急线', 'Odakyu Line'),
    '小田急線 小田原—栢山 東線': ('小田急線', '小田急线', 'Odakyu Line'),
    '大雄山線 小田原—和田河原': ('大雄山線', '大雄山线', 'Daiyuzan Line'),
    '新箱根空港—ネルフ—湾岸港 直通線': ('新箱根空港直通線', '新箱根机场贯通线', 'Shin-Hakone Airport Through Line'),
    '霧里—箱根—第3新東京市—湾岸空港 直通線': ('第3新東京市直通線', '第三新东京贯通线', 'Tokyo-3 Through Line'),
    '芦ノ湖遊覧船 桃源台—箱根町—元箱根': ('芦ノ湖遊覧船', '芦之湖游船', 'Lake Ashi Cruise'),
    '強羅連絡線': ('強羅連絡線', '强罗接驳线', 'Gora Link Line'),
}
ROUTE_READING = {'第3新東京市直通線': 'だいさんしんとうきょうしちょくつうせん'}
REMINDER = {'ja': 'お忘れ物のないよう、ご注意ください。', 'zh': '请带好您的随身物品。', 'en': 'Please remember to take all your belongings.'}
# Sentence openings RailAnnouncementSpeechR65.translated writes for each kind of vehicle.
OPENINGS = {'ja': ['この列車は', 'この便は', 'この船は', 'このケーブルカーは', 'この電車は'],
            'zh': ['本次列车', '本航班', '本船', '本缆车'],
            'en': ['This train', 'This flight', 'This vessel', 'This cable car']}
ALL_STOPS = {'zh': '沿途各站停靠', 'en': 'calling at all stops'}


def en_spoken(text):
    for a, b in (('Ō', 'O'), ('ō', 'o'), ('Ū', 'U'), ('ū', 'u'), ('–', ' to ')):
        text = text.replace(a, b)
    for a, b in EN_SPOKEN.items():
        text = text.replace(a, b)
    return text


def jp_station(name):
    return STATION_READING.get(name, name)


def jp_route(name):
    if name not in ROUTE_PUBLIC:
        raise SystemExit('No public name for route ' + name)
    public = ROUTE_PUBLIC[name][0]
    return public, ROUTE_READING.get(public, public)


def jp_plan(text, clip):
    """(spoken Japanese, line family or '') for one Japanese clip."""
    kind = clip.split('/')[-1].split('_')[0] if clip.startswith('phrases/') else 'next'
    if kind == 'next':
        return '次は、' + jp_station(text.removeprefix('次は、').removesuffix('です。')) + 'です。', ''
    if kind == 'terminal':
        return '次は、終点、' + jp_station(text.removeprefix('次は、終点、').removesuffix('です。')) + 'です。' + REMINDER['ja'], ''
    if kind == 'connection':
        return jp_station(text.removesuffix('では、')) + 'では、', ''
    if kind == 'destination':
        return jp_station(text.removesuffix('行きです。')) + '行きです。', ''
    if kind == 'route':
        family, said = jp_route(text)
        return said, family
    if kind == 'transfer':
        family, said = jp_route(text.removesuffix('にお乗り換えいただけます。'))
        return said + 'にお乗り換えいただけます。', family
    if kind == 'through':
        family, said = jp_route(text.removesuffix('に直通し、'))
        return said + 'に直通し、', family
    if kind == 'train':
        return text + '、', ''
    raise SystemExit('Unknown clip kind ' + clip)


def foreign_rows(names, language):
    """(text in the clause, kind, spoken, family) for every Chinese or English clip."""
    column = 1 if language == 'zh' else 2
    stations = [v[column] for v in names['stations'].values()]
    routes = [(v[column], ROUTE_PUBLIC[jp][column]) for jp, v in names['routes'].items()]
    say = en_spoken if language == 'en' else (lambda s: s)
    rows = []
    if language == 'zh':
        for st in stations:
            rows += [('下一站是' + st, 'next', '下一站是' + say(st) + '。', ''),
                     ('下一站是终点站' + st, 'terminal', '下一站是终点站' + say(st) + '。' + REMINDER['zh'], ''),
                     ('在' + st, 'connection', '在' + say(st) + '，', ''),
                     ('开往' + st, 'destination', '开往' + say(st) + '。', '')]
        for full, public in routes:
            # A list reads "可换乘A、B": the first line rides on the transfer clip, the rest are bare names.
            rows += [(full, 'route', public, public), ('可换乘' + full, 'transfer', '可换乘' + public, public),
                     ('直通' + full, 'through', '直通' + public + '，', public)]
    else:
        for st in stations:
            rows += [('Next station: ' + st, 'next', 'The next station is ' + say(st) + '.', ''),
                     ('Next and final station: ' + st, 'terminal', 'The next station is ' + say(st) + ', the last stop. ' + REMINDER['en'], ''),
                     ('Change at ' + st, 'connection', 'At ' + say(st) + ',', ''),
                     ('to ' + st, 'destination', 'to ' + say(st) + '.', ''),
                     ('is bound for ' + st, 'bound', 'is bound for ' + say(st) + '.', '')]
        for full, public in routes:
            # "Interchange for A and B": the first line rides on the transfer clip, each further one says "and the B".
            rows += [(full, 'route', 'and the ' + say(public), public),
                     ('Interchange for ' + full, 'transfer', 'Please change here for the ' + say(public), public),
                     ('for ' + full, 'change', 'change for the ' + say(public), public),
                     ('continues on ' + full, 'through', 'continues on the ' + say(public), public)]
    rows += [(o, 'opening', o + ('，' if language == 'zh' else ''), '') for o in OPENINGS[language]]
    rows.append((ALL_STOPS[language], 'stops', ALL_STOPS[language] + ('。' if language == 'zh' else '.'), ''))
    seen, unique = set(), []
    for row in rows:
        if row[0] not in seen:
            seen.add(row[0]); unique.append(row)
    return unique


def load_names(mtr):
    from mtr_patch_records import load
    names = {}
    for kind in ('stations', 'routes'):
        for f in sorted((Path(mtr) / kind).glob('*/*')):
            parts = load(f)['name'].split('||')[0].split('|')
            if len(parts) == 3:
                names.setdefault(kind, {})[parts[0].replace('NERV', 'ネルフ')] = parts
    return names


def edge_batch(jobs):
    """jobs: {cache path: (voice, text)} -> mp3 files, four at a time."""
    import edge_tts
    semaphore = asyncio.Semaphore(4)

    async def one(path, voice, text):
        if path.is_file() and path.stat().st_size > 1000:
            return
        async with semaphore:
            for attempt in range(4):
                try:
                    await edge_tts.Communicate(text, voice).save(str(path))
                    return
                except Exception:
                    if attempt == 3:
                        raise
                    await asyncio.sleep(2 + attempt * 2)

    async def run():
        await asyncio.gather(*(one(p, v, t) for p, (v, t) in jobs.items()))
    asyncio.run(run())


def write(target, audio):
    target.parent.mkdir(parents=True, exist_ok=True)
    part = target.with_suffix('.part')
    # libsndfile's Vorbis encoder overflows the Windows stack on long single writes.
    with sf.SoundFile(part, 'w', RATE, 1, format='OGG', subtype='VORBIS') as out:
        for start in range(0, len(audio), 8192):
            out.write(audio[start:start + 8192].astype(np.float32))
    os.replace(part, target)
    check, hz = sf.read(target)
    assert hz == RATE and len(check) > 3000 and np.std(check) > .005, target
    return len(check) / RATE


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--engine', choices=['edge', 'mei'], default='edge')
    parser.add_argument('--mtr', default='F:/eva/.claude/codex-fb4-rail-work/cold-world/mtr/projectseele/geofront')
    engine = parser.parse_args().engine
    mtr = parser.parse_args().mtr
    OUT.mkdir(parents=True, exist_ok=True)
    stations = [line.split('\t') for line in (RAIL / 'stations.tsv').read_text('utf8').splitlines() if line]
    phrases = [line.split('\t') for line in (RAIL / 'phrases.tsv').read_text('utf8').splitlines() if line]
    known = {row[0] for row in phrases}
    for opening in OPENINGS['ja']:
        if opening not in known:
            phrases.append([opening, 'phrases/train_' + hashlib.sha256(opening.encode()).hexdigest()[:12]])
    # Every clip: (language, text, clip id, spoken, family)
    work = []
    for text, clip in [('次は、' + n + 'です。', c) for n, c in stations] + [(r[0], r[1]) for r in phrases]:
        spoken, family = jp_plan(text, clip)
        work.append(('ja', text, clip, spoken, family))
    if engine == 'edge':
        names = load_names(mtr)
        for language in ('zh', 'en'):
            for text, kind, spoken, family in foreign_rows(names, language):
                work.append((language, text, language + '/' + kind + '_' + hashlib.sha256(text.encode()).hexdigest()[:12], spoken, family))
    voice_of = (lambda language: VOICES[language]) if engine == 'edge' else (lambda language: 'Open JTalk mei_normal 1.03')
    previous = {}
    if (OUT / 'voice.json').is_file():
        previous = {r['clip']: (r['spoken'], r.get('voice')) for r in json.loads((OUT / 'voice.json').read_text('utf8'))['clips']}
    todo = [w for w in work if previous.get(w[2]) != (w[3], voice_of(w[0])) or not (RAIL / 'sounds' / (w[2] + '.ogg')).is_file()]
    cache = OUT / 'edge'; cache.mkdir(parents=True, exist_ok=True)
    def cached(w):
        return cache / (hashlib.sha256((VOICES[w[0]] + '|' + w[3]).encode()).hexdigest()[:20] + '.mp3')
    if engine == 'edge':
        edge_batch({cached(w): (VOICES[w[0]], w[3]) for w in todo})
    else:
        import pyopenjtalk
    rows = []
    for w in work:
        language, text, clip, spoken, family = w
        target = RAIL / 'sounds' / (clip + '.ogg')
        if w in todo:
            if engine == 'edge':
                audio, rate = sf.read(cached(w))
                audio = audio.mean(axis=1) if audio.ndim > 1 else audio
                audio = resample(audio, rate) if rate != RATE else audio
            else:
                audio, rate = pyopenjtalk.tts(spoken, speed=1.03)
                audio = audio / max(1.0, float(np.abs(audio).max()))
            seconds = write(target, finish(audio, target_lufs=-18.0))
        else:
            seconds = len(sf.read(target)[0]) / RATE
        rows.append(dict(language=language, text=text, clip=clip, spoken=spoken, voice=voice_of(language),
                         seconds=round(seconds, 3), sha256=hashlib.sha256(target.read_bytes()).hexdigest()))
    families = {(w[0], w[1]): w[4] for w in work}
    def table(language, entries):
        return ''.join(t + '\t' + c + ('\t' + families[(language, t)] if families[(language, t)] else '') + '\n' for t, c in entries)
    (RAIL / 'phrases.tsv').write_text(table('ja', [(r[0], r[1]) for r in phrases]), 'utf8')
    for language in ('zh', 'en'):
        entries = [(w[1], w[2]) for w in work if w[0] == language]
        if entries:
            (RAIL / ('phrases_' + language + '.tsv')).write_text(table(language, entries), 'utf8')
    events_path = RAIL / 'sounds.json'
    events = json.loads(events_path.read_text('utf8'))
    for w in work:
        events.setdefault(w[2], dict(sounds=['projectseele_rail:' + w[2]]))
    events_path.write_bytes((json.dumps(events, indent=2) + '\n').replace('\n', '\r\n').encode('utf8'))
    (OUT / 'voice.json').write_text(json.dumps(dict(engine=engine, clips=rows), ensure_ascii=False, indent=1) + '\n', 'utf8')
    print('Rail voice clips', len(rows), {lang: sum(1 for r in rows if r['language'] == lang) for lang in ('ja', 'zh', 'en')},
          'synthesized', len(todo))


if __name__ == '__main__':
    main()
