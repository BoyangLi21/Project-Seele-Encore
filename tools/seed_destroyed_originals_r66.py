#!/usr/bin/env python3
"""Write down the original Units, pilots and entry plugs a save has lost, so /seele eva reset can bring them back.

R66 (owner 2026-12-02). From the R66 jar on, the game itself records an original that leaves the world killed or
discarded (DestroyedOriginalsR66). This tool is for a save whose originals were lost before that: after the 12-01
Yashima operation Unit-00, Unit-01, Rei and Unit-00's plug had no entity left anywhere in the save.

An original is a unit of the save's ROOT_MECHANICAL_OWNER.json (eva, plug, original_npc). It is written down only when
no entity in the save carries its UUID as its own: every entity file of every dimension, passengers included, and the
player's RootVehicle in level.dat and playerdata. A reference from another entity (a launch rack's OriginalEva, the
Yashima cannon's AssignedEvaR52) does not count as the original. Plugs already in the plug ledger are left alone.

Reads only, unless --apply. With --apply, the game closed, it writes (each file backed up first, then replaced whole):
  dimensions/projectseele/geofront/data/projectseele_destroyed_originals_r66.dat    Units and pilots
  dimensions/projectseele/geofront/data/projectseele_destroyed_entry_plugs_r31.dat  plugs (existing entries kept)

Run:  frpy tools/seed_destroyed_originals_r66.py <save dir> [--apply]
"""
from __future__ import annotations

import argparse
import gzip
import io
import json
import os
from pathlib import Path
import shutil
import struct
import sys
import time
import uuid as uuidlib
import zlib

import nbtlib

GEOFRONT_DATA = Path('dimensions/projectseele/geofront/data')
LEDGER_R66 = 'projectseele_destroyed_originals_r66.dat'
LEDGER_R31 = 'projectseele_destroyed_entry_plugs_r31.dat'
NAMES = {0: 'EVA-00', 1: 'EVA-01', 2: 'EVA-02'}


def int_array(u: uuidlib.UUID) -> nbtlib.IntArray:
    return nbtlib.IntArray(list(struct.unpack('>4i', u.bytes)))


def uuid_of(tag) -> uuidlib.UUID | None:
    if tag is None or len(tag) != 4:
        return None
    return uuidlib.UUID(bytes=struct.pack('>4i', *[int(v) for v in tag]))


def plant(save: Path) -> list[dict]:
    owner = json.loads((save / 'ROOT_MECHANICAL_OWNER.json').read_text('utf8'))
    out = []
    for unit in owner['units']:
        v = int(unit['variant'])
        out.append(dict(variant=v, eva=uuidlib.UUID(unit['eva']), plug=uuidlib.UUID(unit['plug']),
                        npc=uuidlib.UUID(unit['original_npc'])))
    return out


def region_chunks(path: Path):
    """Decompressed NBT bytes of every chunk in one .mca file."""
    data = path.read_bytes()
    if len(data) < 8192:
        return
    for index in range(1024):
        entry = struct.unpack('>I', data[index * 4:index * 4 + 4])[0]
        offset, sectors = entry >> 8, entry & 0xFF
        if offset < 2 or sectors == 0:
            continue
        start = offset * 4096
        length = struct.unpack('>I', data[start:start + 4])[0]
        kind = data[start + 4]
        payload = data[start + 5:start + 4 + length]
        if kind & 0x80:
            external = path.with_name(f'c.{index % 32 + int(path.stem.split(".")[1]) * 32}.'
                                      f'{index // 32 + int(path.stem.split(".")[2]) * 32}.mcc')
            payload = external.read_bytes()
            kind &= 0x7F
        if kind == 1:
            yield gzip.decompress(payload)
        elif kind == 2:
            yield zlib.decompress(payload)
        elif kind == 3:
            yield payload
        else:
            raise SystemExit(f'{path}: chunk {index} uses compression {kind}, not read by this tool')


def own_uuids(entity, found: set[uuidlib.UUID]):
    u = uuid_of(entity.get('UUID'))
    if u is not None:
        found.add(u)
    for passenger in entity.get('Passengers', []):
        own_uuids(passenger, found)


def entity_files(save: Path):
    for folder in [save / 'entities', save / 'DIM-1' / 'entities', save / 'DIM1' / 'entities',
                   *save.glob('dimensions/*/*/entities')]:
        if folder.is_dir():
            yield from sorted(folder.glob('r.*.*.mca'))


def present(save: Path, wanted: set[uuidlib.UUID]) -> dict[uuidlib.UUID, str]:
    """Which wanted UUIDs some saved entity carries as its own, and where."""
    raw = {u.bytes: u for u in wanted}
    where: dict[uuidlib.UUID, str] = {}
    files = 0
    for path in entity_files(save):
        files += 1
        for chunk in region_chunks(path):
            if not any(b in chunk for b in raw):
                continue
            root = nbtlib.File.parse(io.BytesIO(chunk))
            found: set[uuidlib.UUID] = set()
            for entity in root.get('Entities', []):
                own_uuids(entity, found)
            for u in found & wanted:
                where.setdefault(u, str(path.relative_to(save)))
    players = [(save / 'level.dat', lambda t: t['Data'].get('Player'))]
    players += [(p, lambda t: t) for p in sorted((save / 'playerdata').glob('*.dat'))]
    for path, pick in players:
        if not path.exists():
            continue
        player = pick(nbtlib.load(path))
        vehicle = player.get('RootVehicle') if player is not None else None
        if vehicle is not None and 'Entity' in vehicle:
            found = set()
            own_uuids(vehicle['Entity'], found)
            for u in found & wanted:
                where.setdefault(u, f'{path.relative_to(save)} RootVehicle')
    print(f'read {files} entity files and the player records')
    return where


def game_running(save: Path) -> bool:
    lock = save / 'session.lock'
    if not lock.exists() or os.name != 'nt':
        return False
    import msvcrt
    try:
        with open(lock, 'r+b') as f:
            msvcrt.locking(f.fileno(), msvcrt.LK_NBLCK, 1)
            f.seek(0)
            msvcrt.locking(f.fileno(), msvcrt.LK_UNLCK, 1)
        return False
    except OSError:
        return True


def replace(path: Path, root: nbtlib.File, stamp: str):
    if path.exists():
        shutil.copy2(path, path.with_name(path.name + f'.bak-r66-{stamp}'))
    tmp = path.with_name(path.name + '.tmp-r66')
    root.save(tmp, gzipped=True)
    os.replace(tmp, path)  # a new file: never written through a hard link


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('save', type=Path)
    parser.add_argument('--apply', action='store_true', help='write the ledgers (game closed)')
    args = parser.parse_args()
    save = args.save.resolve()
    data = save / GEOFRONT_DATA
    level = nbtlib.load(save / 'level.dat')['Data']
    now, version = int(level['Time']), int(level['DataVersion'])
    units = plant(save)
    fleet = {int(f['Variant']): f for f in nbtlib.load(save / 'data' / 'projectseele_eva_fleet.dat')['data']['Fleet']}
    r31_path, r66_path = data / LEDGER_R31, data / LEDGER_R66
    r31 = nbtlib.load(r31_path) if r31_path.exists() else nbtlib.File({'data': nbtlib.Compound(), 'DataVersion': nbtlib.Int(version)}, gzipped=True)
    r66 = nbtlib.load(r66_path) if r66_path.exists() else nbtlib.File({'data': nbtlib.Compound({'Version': nbtlib.Int(66), 'Losses': nbtlib.List[nbtlib.Compound]()}), 'DataVersion': nbtlib.Int(version)}, gzipped=True)
    plugs_destroyed = {uuidlib.UUID(str(k)) for k in r31['data'].keys()}
    r66_known = {uuid_of(row['Id']) for row in r66['data'].get('Losses', [])}

    wanted = {u for unit in units for u in (unit['eva'], unit['plug'], unit['npc'])}
    where = present(save, wanted)
    losses = []
    for unit in units:
        v = unit['variant']
        canonical = uuid_of(fleet[v]['Canonical']) if v in fleet else None
        phase = str(fleet[v]['Phase']) if v in fleet else 'none'
        for kind, u in (('eva', unit['eva']), ('pilot', unit['npc']), ('plug', unit['plug'])):
            state = where.get(u)
            if state:
                note = f'present ({state})'
            elif kind == 'plug' and u in plugs_destroyed:
                note = 'absent, already in the plug ledger'
            elif kind != 'plug' and u in r66_known:
                note = 'absent, already in the R66 ledger'
            elif kind == 'eva' and canonical != u:
                note = f'absent, but the fleet names {canonical} for this unit: not written'
            else:
                note = 'ABSENT: will be written'
                losses.append((kind, v, u))
            print(f'{NAMES[v]} fleet {phase:9} {kind:5} {u}  {note}')
    if not losses:
        print('nothing to write')
        return
    if not args.apply:
        print(f'{len(losses)} losses found; run again with --apply, the game closed, to write them')
        return
    if game_running(save):
        raise SystemExit('the save is open in a running game (session.lock is held); close it first')
    stamp = time.strftime('%Y%m%d-%H%M%S')
    rows = r66['data'].setdefault('Losses', nbtlib.List[nbtlib.Compound]())
    plug_written = False
    for kind, v, u in losses:
        if kind == 'plug':
            r31['data'][str(u)] = nbtlib.Compound({'IndependentUN': nbtlib.Byte(0), 'Variant': nbtlib.Int(v),
                                                   'DestroyedAt': nbtlib.Long(now), 'Position': nbtlib.Long(0),
                                                   'OriginalLossR66': nbtlib.Byte(1)})
            plug_written = True
        else:
            rows.append(nbtlib.Compound({'Id': int_array(u), 'Kind': nbtlib.String(kind), 'Variant': nbtlib.Int(v),
                                         'X': nbtlib.Int(0), 'Y': nbtlib.Int(0), 'Z': nbtlib.Int(0),
                                         'Time': nbtlib.Long(now), 'Reason': nbtlib.String('seed: absent from the save')}))
    r66['data']['Version'] = nbtlib.Int(66)
    data.mkdir(parents=True, exist_ok=True)
    replace(r66_path, r66, stamp)
    print(f'wrote {r66_path}')
    if plug_written:
        replace(r31_path, r31, stamp)
        print(f'wrote {r31_path}')
    print(f'backups end in .bak-r66-{stamp}')


if __name__ == '__main__':
    sys.exit(main())
