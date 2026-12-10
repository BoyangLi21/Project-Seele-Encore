"""Whole offline delta re-bake, timed: snapshot -> changed chunks -> Xaero -> area maps -> DH -> verification.
Run with the formal client closed:  frpy.exe D:/eva-r66-test/rebake/tools/rb_run_all.py  [--allow-live]"""
import sys, time, json, subprocess
from pathlib import Path
ROOT = Path('D:/eva-r66-test/rebake'); PY = sys.executable; T = ROOT / 'tools'
live = ['--allow-live'] if '--allow-live' in sys.argv else []
since = sys.argv[sys.argv.index('--since'):][:2] if '--since' in sys.argv else []
steps = [('snapshot regions', [T / 'rb_snapshot.py', 'regions'] + live),
         ('changed chunks', [T / 'rb_changed.py'] + since),
         ('snapshot neighbours', [T / 'rb_snapshot.py', 'neighbours'] + live),
         ('snapshot xaero', [T / 'rb_snapshot.py', 'xaero'] + live),
         ('snapshot dh rows', [T / 'rb_snapshot.py', 'dh'] + live),
         ('xaero bake', [T / 'rb_xbake.py']),
         ('area maps', [T / 'rb_atlas.py']),
         ('dh bake', [T / 'rb_dh.py', 'bake']),
         ('verify xaero', [T / 'rb_verify.py']),
         ('verify dh', [T / 'rb_dh_verify.py'])]
times = {}; t0 = time.time()
for name, cmd in steps:
    t = time.time()
    r = subprocess.run([PY] + [str(c) for c in cmd], capture_output=True, text=True)
    (ROOT / 'logs' / (name.replace(' ', '_') + '.log')).write_text(r.stdout + r.stderr)
    times[name] = round(time.time() - t, 1)
    print(f'{name}: {times[name]} s', 'OK' if r.returncode == 0 else 'FAILED', flush=True)
    if r.returncode:
        print(r.stderr[-2000:]); break
times['total'] = round(time.time() - t0, 1)
(ROOT / 'timings.json').write_text(json.dumps(times, indent=1)); print(json.dumps(times))
