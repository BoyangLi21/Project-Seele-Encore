"""R66 railway announcement voice: passenger-facing Japanese, synthesized offline with Open JTalk "Mei".

The matched text (first column of phrases.tsv / stations.tsv) and every clip id stay as R65 shipped
them, because MTR's own announcement clauses are matched against that text. Only what the voice
says changes:
  - lines are spoken by their public name ("東海道線"), not the internal segment name
    ("東海道線 早川—小田原 西線"); phrases.tsv gets a third column with that name so the client
    can drop a repeated line name at a station served by several segments of one line;
  - station readings that Open JTalk got wrong are fixed (a leading はこね read as the particle "wa",
    小涌谷, 井細田);
  - the terminus announcement adds the usual reminder about belongings.

Needs pyopenjtalk(-plus) with the bundled mei_normal voice, numpy and soundfile. Set RAIL_AUDIO_DEPS to a
folder holding them (default: the Codex rail work folder on the development machine).
"""
from pathlib import Path
import hashlib, json, os, sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, os.environ.get('RAIL_AUDIO_DEPS', 'F:/eva/.claude/codex-fb4-rail-work/audio-deps'))
import numpy as np
import soundfile as sf
import pyopenjtalk

RAIL = ROOT / 'src/main/resources/assets/projectseele_rail'
OUT = ROOT / 'artifacts/rebuild_r66/rail_voice'
SPEED = 1.03

# Kana where Open JTalk's own reading of the display name is wrong. Katakana for names that begin with
# はこね: in hiragana Open JTalk parses は as the topic particle and says "wakone".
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

# Public line names. Several MTR routes are one line run as separate segments or directions.
ROUTE_SPOKEN = {
    'ネルフ整備連絡線': 'ネルフ整備連絡線',
    '東海道線 早川—小田原 西線': '東海道線', '東海道線 早川—小田原 東線': '東海道線',
    '東海道線 小田原—鴨宮 西線': '東海道線', '東海道線 小田原—鴨宮 東線': '東海道線',
    '箱根湾—新箱根 航空便': '新箱根航空便',
    'ネルフ本部連絡線': 'ネルフ本部連絡線',
    '箱根登山ケーブルカー 早雲山—強羅': '箱根登山ケーブルカー',
    '御殿場線 上大井—下曽我': '御殿場線',
    'ネルフ—国連本部 高速輸送線': '国連本部高速輸送線',
    '箱根ロープウェイ 大涌谷—早雲山': '箱根ロープウェイ', '箱根ロープウェイ 桃源台—姥子—大涌谷': '箱根ロープウェイ',
    'ジオフロント螺旋線 ネルフ車両輸送': 'ジオフロント螺旋線',
    '箱根登山線 小田原—強羅': '箱根登山線',
    '小田急線 小田原—栢山 西線': '小田急線', '小田急線 小田原—栢山 東線': '小田急線',
    '大雄山線 小田原—和田河原': '大雄山線',
    '新箱根空港—ネルフ—湾岸港 直通線': '新箱根空港直通線',
    '霧里—箱根—第3新東京市—湾岸空港 直通線': '第3新東京市直通線',
    '芦ノ湖遊覧船 桃源台—箱根町—元箱根': '芦ノ湖遊覧船',
    '強羅連絡線': '強羅連絡線',
}
ROUTE_READING = {'第3新東京市直通線': 'だいさんしんとうきょうしちょくつうせん'}
REMINDER = 'お忘れ物のないよう、ご注意ください。'
# Sentence openings RailAnnouncementSpeechR65.translated writes for each kind of vehicle.
VEHICLE_OPENINGS = ['この列車は', 'この便は', 'この船は', 'このケーブルカーは', 'この電車は']


def station(name):
    return STATION_READING.get(name, name)


def route(name):
    if name not in ROUTE_SPOKEN:
        raise SystemExit('No public name for route ' + name)
    spoken = ROUTE_SPOKEN[name]
    return spoken, ROUTE_READING.get(spoken, spoken)


def plan(text, clip):
    """(spoken Japanese, line family or '') for one matched clause."""
    kind = clip.split('/')[-1].split('_')[0] if clip.startswith('phrases/') else 'next'
    if kind == 'next':
        return '次は、' + station(text.removeprefix('次は、').removesuffix('です。')) + 'です。', ''
    if kind == 'terminal':
        return '次は、終点、' + station(text.removeprefix('次は、終点、').removesuffix('です。')) + 'です。' + REMINDER, ''
    if kind == 'connection':
        return station(text.removesuffix('では、')) + 'では、', ''
    if kind == 'destination':
        return station(text.removesuffix('行きです。')) + '行きです。', ''
    if kind == 'route':
        family, said = route(text)
        return said, family
    if kind == 'transfer':
        family, said = route(text.removesuffix('にお乗り換えいただけます。'))
        return said + 'にお乗り換えいただけます。', family
    if kind == 'through':
        family, said = route(text.removesuffix('に直通し、'))
        return said + 'に直通し、', family
    if kind == 'train':
        return text + '、', ''
    raise SystemExit('Unknown clip kind ' + clip)


def synthesize(spoken, target):
    audio, rate = pyopenjtalk.tts(spoken, speed=SPEED)
    audio = audio / max(1, np.abs(audio).max()) * .83
    # Keep the natural clause boundary but no long silence where clips are joined.
    loud = np.flatnonzero(np.abs(audio) > .006)
    if len(loud):
        audio = audio[max(0, loud[0] - int(.025 * rate)):min(len(audio), loud[-1] + int(.09 * rate))]
    part = target.with_suffix('.part')
    sf.write(part, audio, rate, format='OGG', subtype='VORBIS')
    os.replace(part, target)
    check, hz = sf.read(target)
    assert hz == 48000 and len(check) > 3000 and np.std(check) > .015, target
    return len(check) / hz


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    rows = []
    stations = [line.rstrip('\n').split('\t') for line in (RAIL / 'stations.tsv').read_text('utf8').splitlines() if line]
    phrases = [line.rstrip('\n').split('\t') for line in (RAIL / 'phrases.tsv').read_text('utf8').splitlines() if line]
    known = {row[0] for row in phrases}
    for opening in VEHICLE_OPENINGS:
        if opening not in known:
            phrases.append([opening, 'phrases/train_' + hashlib.sha256(opening.encode()).hexdigest()[:12]])
    events_path = RAIL / 'sounds.json'
    events = json.loads(events_path.read_text('utf8'))
    for clip in [c for _, c in stations] + [row[1] for row in phrases]:
        events.setdefault(clip, dict(sounds=['projectseele_rail:' + clip]))
    events_path.write_bytes((json.dumps(events, indent=2) + '\n').replace('\n', '\r\n').encode('utf8'))
    work = [('次は、' + name + 'です。', clip) for name, clip in stations] + [(row[0], row[1]) for row in phrases]
    families = {}
    # Vorbis streams get a random serial number, so re-encoding an unchanged sentence still rewrites the file.
    previous = {}
    if (OUT / 'voice.json').is_file():
        previous = {r['clip']: r['spoken'] for r in json.loads((OUT / 'voice.json').read_text('utf8'))['clips']}
    for text, clip in work:
        spoken, family = plan(text, clip)
        families[text] = family
        target = RAIL / 'sounds' / (clip + '.ogg')
        if previous.get(clip) == spoken and target.is_file():
            seconds = len(sf.read(target)[0]) / 48000
        else:
            seconds = synthesize(spoken, target)
        rows.append(dict(text=text, clip=clip, spoken=spoken, phonemes=pyopenjtalk.g2p(spoken, kana=True),
                         seconds=round(seconds, 3), sha256=hashlib.sha256((RAIL / 'sounds' / (clip + '.ogg')).read_bytes()).hexdigest()))
    (RAIL / 'phrases.tsv').write_text(''.join(row[0] + '\t' + row[1] + ('\t' + families[row[0]] if families[row[0]] else '') + '\n'
                                              for row in phrases), 'utf8')
    (OUT / 'voice.json').write_text(json.dumps(dict(voice='Open JTalk, HTS Voice "Mei" (mei_normal), CC BY 3.0', speed=SPEED,
                                                    clips=rows), ensure_ascii=False, indent=1) + '\n', 'utf8')
    print('Rail voice clips', len(rows), 'of which line names', sum(1 for r in rows if families.get(r['text'])))


if __name__ == '__main__':
    main()
