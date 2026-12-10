"""Install the staged delta re-bake into the formal client. Main session only, client CLOSED.

  frpy.exe D:/eva-r66-test/rebake/tools/rb_install.py            check only (default): are the staged files still valid?
  frpy.exe D:/eva-r66-test/rebake/tools/rb_install.py --apply    back up the live files, then copy / update

The staged files are only valid while the live inputs still equal the snapshot they were built from (the owner's
client rewrites Xaero region data and DH rows of every chunk it loads). If any input changed, re-run
rb_run_all.py with the client closed (about the time in timings.json) and run this again.
Backups go to D:/eva-r66-test/rebake/backup-<time>/ with the same relative paths; the DH backup is the row file."""
import sys, json, hashlib, shutil, sqlite3, time
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent))
from rb_snapshot import CLIENT, XLIVE, DHDB, client_running

ROOT = Path('D:/eva-r66-test/rebake')
PACK = CLIENT / 'resourcepacks/SEELE_GeoFront_Area_Maps.zip'


def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest() if p.exists() else None


def check():
    problems = []
    # a formal write after the snapshot (a new batch folder with pre-write backups) means the world moved on
    used = json.loads((ROOT / 'changed_chunks.json').read_text()).get('batch_dirs', [])
    now = sorted(p.name for p in Path('D:/eva-r66-test/formal_writes').iterdir() if p.is_dir() and (list(p.glob('r.*.mca')) or list(p.glob('out/r.*.mca'))))
    for n in now:
        if n not in used:
            problems.append(f'formal batch written after the snapshot: {n}')
    xm = json.loads((ROOT / 'xaero_manifest.json').read_text())
    for rel, h in xm['input_sha256'].items():
        if sha(XLIVE / rel) != h:
            problems.append(f'xaero input changed since the snapshot: {rel}')
        if not (ROOT / 'xaero' / rel).exists():
            problems.append(f'staged file missing: {rel}')
    # a valid leaf cache that appeared after the snapshot (where only .outdated existed) would show stale pixels
    for rel in xm['files']:
        p = Path(rel)
        if p.suffix == '.zip':
            layer = 'caves/-2147483648/' if 'caves' in rel else ''
            leaf = XLIVE / (layer + f'cache_1/{p.stem}.xwmc')
            if leaf.exists() and str(Path(layer + f'cache_1/{p.stem}.xwmc')) not in xm['input_sha256']:
                problems.append(f'new live leaf cache since the snapshot: {leaf.name} ({layer or "surface"})')
    am = json.loads((ROOT / 'atlas_manifest.json').read_text())
    if sha(PACK) != am['source_sha256']:
        problems.append('area-map pack changed since the snapshot')
    con = sqlite3.connect('file:' + DHDB.as_posix() + '?mode=ro', uri=True, timeout=30)
    patch = sqlite3.connect(ROOT / 'dh/lod0_patch.sqlite')
    for x, z, cs, lm in patch.execute('select PosX, PosZ, DataChecksum, LastModifiedUnixDateTime from Before'):
        live = con.execute('select DataChecksum, LastModifiedUnixDateTime from FullData where DetailLevel=0 and PosX=? and PosZ=?', (x, z)).fetchone()
        if live != (cs, lm):
            problems.append(f'DH row 0/{x}/{z} changed since the snapshot')
    con.close()
    return problems


def apply():
    stamp = time.strftime('%Y%m%d-%H%M%S'); bk = ROOT / f'backup-{stamp}'
    xm = json.loads((ROOT / 'xaero_manifest.json').read_text())
    for rel in xm['files']:
        s, t = ROOT / 'xaero' / rel, XLIVE / rel
        if t.exists():
            b = bk / 'xaero' / rel; b.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(t, b)
        tmp = t.with_name(t.name + '.rebake-tmp'); shutil.copy2(s, tmp); tmp.replace(t)
        assert sha(t) == sha(s)
    (bk / 'resourcepacks').mkdir(parents=True, exist_ok=True); shutil.copy2(PACK, bk / 'resourcepacks' / PACK.name)
    tmp = PACK.with_name(PACK.name + '.rebake-tmp'); shutil.copy2(ROOT / 'resourcepacks' / PACK.name, tmp); tmp.replace(PACK)
    shutil.copy2(ROOT / 'input/dh/lod0_before.sqlite', bk / 'dh_lod0_rows_before.sqlite')
    patch = sqlite3.connect(ROOT / 'dh/lod0_patch.sqlite')
    cols = [r[1] for r in patch.execute('pragma table_info(FullData)')]
    rows = patch.execute('select * from FullData').fetchall()
    live = sqlite3.connect(DHDB, timeout=60)
    live.execute('begin immediate')
    sets = ','.join(f'{c}=?' for c in cols[3:])
    for r in rows:
        cur = live.execute(f'update FullData set {sets} where DetailLevel=? and PosX=? and PosZ=?', list(r[3:]) + list(r[:3]))
        assert cur.rowcount == 1
    live.commit()
    for r in rows:
        assert live.execute('select * from FullData where DetailLevel=? and PosX=? and PosZ=?', r[:3]).fetchone() == r
    live.execute('pragma wal_checkpoint(TRUNCATE)'); live.close()
    print(f'installed {len(xm["files"])} Xaero files, the area-map pack and {len(rows)} DH rows; backup {bk}')


if __name__ == '__main__':
    if client_running():
        raise SystemExit('The formal client is running. Close it first.')
    p = check()
    if p:
        print('NOT VALID any more:\n  ' + '\n  '.join(p[:30]) + '\nRe-run rb_run_all.py with the client closed, then this.')
        raise SystemExit(1)
    print('staged files match the live inputs')
    if '--apply' in sys.argv:
        apply()
