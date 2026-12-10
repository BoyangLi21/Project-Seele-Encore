"""Copy the inputs of the delta re-bake from the formal client, read-only: changed regions (those with R66 pre-write
backups), their neighbours, the affected Xaero files, and the DH LOD0 rows. Refuses while the client runs unless
--allow-live (a live copy can be torn and goes stale as the owner plays)."""
import sys, json, shutil, sqlite3, subprocess, argparse
from pathlib import Path

CLIENT = Path('F:/eva/artifacts/r53_repair_20261015/client')
WORLD = CLIENT / 'saves/HOTFIX_20261025'
REG = WORLD / 'dimensions/projectseele/geofront/region'
DHDB = WORLD / 'dimensions/projectseele/geofront/data/DistantHorizons.sqlite'
XLIVE = CLIENT / 'xaero/world-map/HOTFIX^us^20261025/projectseele$geofront'
ROOT = Path('D:/eva-r66-test/rebake')
FW = Path('D:/eva-r66-test/formal_writes')


def client_running():
    out = subprocess.run(['powershell', '-NoProfile', '-Command',
                          "Get-CimInstance Win32_Process -Filter \"Name='javaw.exe' or Name='java.exe'\" | ForEach-Object { $_.CommandLine }"],
                         capture_output=True, text=True).stdout
    return 'r53_repair_20261015' in out


def regions_step():
    dst = ROOT / 'input/region'; dst.mkdir(parents=True, exist_ok=True)
    names = sorted({f.name for f in FW.rglob('r.*.mca') if 'b778' not in str(f) and 'entities' not in str(f)})
    for n in names:
        shutil.copy2(REG / n, dst / n)
    return names


def neighbours_step():
    ch = json.loads((ROOT / 'changed_chunks.json').read_text())['chunks']
    need = set()
    for cx, cz, _ in ch:
        sx, sz = cx >> 2, cz >> 2
        for x in range(sx * 4 - 1, sx * 4 + 5):
            for z in range(sz * 4 - 1, sz * 4 + 5):
                need.add((x >> 5, z >> 5))
    got = []
    for rx, rz in sorted(need):
        n = f'r.{rx}.{rz}.mca'
        if (REG / n).exists():
            shutil.copy2(REG / n, ROOT / 'input/region' / n); got.append(n)
    return got


def xaero_step():
    ch = json.loads((ROOT / 'changed_chunks.json').read_text())['chunks']
    regs = sorted({(cx >> 5, cz >> 5) for cx, cz, _ in ch})
    for d in ('input/xaero', 'input/xaero_outdated'):
        if (ROOT / d).exists():
            shutil.rmtree(ROOT / d)
    copied = []
    def cp(rel, base='input/xaero'):
        s = XLIVE / rel
        if s.exists():
            t = ROOT / base / rel; t.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(s, t); copied.append(str(rel))
    for rx, rz in regs:
        for layer in ('', 'caves/-2147483648/'):
            raw = 'cm$converted/' + ('caves/-2147483648/' if layer else '') + f'{rx}_{rz}.zip'
            cp(Path(raw)); cp(Path(layer + f'cache_1/{rx}_{rz}.xwmc'))
            # Since 12-08 his Xaero reads cm$converted and redraws leaf caches from the raw records itself, so leaf caches
            # are not staged (the plain cache_1 path above finds nothing). The live leaf picture, current or outdated, is
            # copied as the area-map source: rb_xbake colours the changed pixels on top of it for rb_atlas.
            for n in (f'{rx}_{rz}.xwmc', f'{rx}_{rz}.xwmc.outdated'):
                s_ = XLIVE / 'cm$converted' / layer / 'cache_1' / n
                if s_.exists():
                    t = ROOT / 'input/xaero_outdated' / layer / 'cache_1' / f'{rx}_{rz}.xwmc.outdated'
                    t.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(s_, t); copied.append(str(s_.relative_to(XLIVE)))
                    break
            for L in (1, 2, 3):
                cp(Path(layer + f'cache/{L}/{rx >> L}_{rz >> L}.xwmc'))
    cp(Path('dimension_config.txt'))
    return copied


def dh_step():
    ch = json.loads((ROOT / 'changed_chunks.json').read_text())['chunks']
    secs = sorted({(cx >> 2, cz >> 2) for cx, cz, _ in ch})
    out = ROOT / 'input/dh/lod0_before.sqlite'; out.parent.mkdir(parents=True, exist_ok=True)
    if out.exists():
        out.unlink()
    src = sqlite3.connect('file:' + DHDB.as_posix() + '?mode=ro', uri=True, timeout=30)
    dst = sqlite3.connect(out)
    dst.execute(src.execute("select sql from sqlite_master where name='FullData'").fetchone()[0])
    n = len([r for r in src.execute('pragma table_info(FullData)')])
    src.execute('begin')
    rows = [src.execute('select * from FullData where DetailLevel=0 and PosX=? and PosZ=?', s).fetchone() for s in secs]
    src.execute('commit'); src.close()
    dst.executemany('insert into FullData values (' + ','.join('?' * n) + ')', [r for r in rows if r]); dst.commit()
    return dict(sections=len(secs), rows=sum(1 for r in rows if r))


if __name__ == '__main__':
    ap = argparse.ArgumentParser(); ap.add_argument('step', choices=('regions', 'neighbours', 'xaero', 'dh'))
    ap.add_argument('--allow-live', action='store_true'); a = ap.parse_args()
    if client_running() and not a.allow_live:
        raise SystemExit('The formal client is running; close it first (or pass --allow-live for a trial copy).')
    r = {'regions': regions_step, 'neighbours': neighbours_step, 'xaero': xaero_step, 'dh': dh_step}[a.step]()
    print(a.step, r if not isinstance(r, list) else len(r))
