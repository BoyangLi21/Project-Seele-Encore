"""Read the formal save and the pre-road backup into boxes (now.npz, preroad.npz). Read only."""
import time
from lib823 import Dense, FORMAL_RDIR, PREROAD_RDIR, HERE

for name, rdir in (('now', FORMAL_RDIR), ('preroad', PREROAD_RDIR)):
    t = time.time()
    d = Dense(rdir)
    d.save(HERE / f'{name}.npz')
    print(name, d.grid.shape, len(d.names), 'states', round(time.time() - t), 's', 'missing', int((d.grid < 0).sum()))
