"""12-08: the minimap keeps what the owner's client saw; he had the city lowered and raised. Puts the whole moving
city into the Xaero list ('xaero'), or the batches' own list back for DH ('dh')."""
import json, sys, shutil
from pathlib import Path
R = Path('D:/eva-r66-test/rebake'); C = R / 'changed_chunks.json'; B = R / 'changed_chunks_batches.json'
if sys.argv[1] == 'xaero':
    shutil.copy2(C, B); d = json.loads(C.read_text()); have = {(a, b) for a, b, _ in d['chunks']}
    for cx in range(-312 >> 4, (296 >> 4) + 1):
        for cz in range(0, (560 >> 4) + 1):
            if (cx, cz) not in have: d['chunks'].append([cx, cz, [0]])
    d['chunks'].sort(); d['count'] = len(d['chunks']); C.write_text(json.dumps(d)); print('xaero list', d['count'], 'of them from batches', len(have))
else:
    shutil.copy2(B, C); print('batch list', len(json.loads(C.read_text())['chunks']))
