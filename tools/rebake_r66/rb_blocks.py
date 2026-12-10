"""Block classes the Xaero writer (and DH) need, by state string. Heuristic defaults from MC 1.20.1 / Xaero 1.47
rules, overridden by classes learned from the native map (learned.json)."""
import json, re
from pathlib import Path

AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}
# Xaero isInvisible: RenderShape.INVISIBLE (non-liquid), TORCH, GRASS, GLASS, GLASS_PANE, non-flower DoublePlantBlock
INVIS = {'minecraft:barrier', 'minecraft:light', 'minecraft:structure_void', 'minecraft:moving_piston', 'minecraft:bubble_column',
         'minecraft:torch', 'minecraft:grass', 'minecraft:glass', 'minecraft:glass_pane', 'minecraft:tall_grass', 'minecraft:large_fern',
         'minecraft:tall_seagrass', 'projectseele:period_fixture_part', 'minecraft:end_gateway', 'minecraft:end_portal'}
# implicit water (block's fluid state is water)
ALWAYS_WATER = {'minecraft:water', 'minecraft:bubble_column', 'minecraft:kelp', 'minecraft:kelp_plant', 'minecraft:seagrass',
                'minecraft:tall_seagrass'}
TRANSLUCENT_NAMES = ('stained_glass', 'minecraft:ice', 'minecraft:frosted_ice', 'slime_block', 'honey_block', 'nether_portal',
                     'minecraft:tinted_glass', 'minecraft:stained_glass')
# MapColor.NONE (no vanilla colour): skipped by Xaero's loadPixelHelp
NOCOLOR_NAMES = ('_button', 'torch', 'lever', 'minecraft:iron_bars', 'minecraft:chain', 'rail', 'minecraft:ladder', 'flower_pot',
                 'potted_', 'minecraft:end_rod', 'tripwire', 'redstone_wire', 'minecraft:light', 'skull', '_head', 'minecraft:cake',
                 'minecraft:barrier', 'minecraft:structure_void', 'glass_pane', 'minecraft:glass')
EMIT = {'minecraft:sea_lantern': 15, 'minecraft:glowstone': 15, 'minecraft:lantern': 15, 'minecraft:shroomlight': 15,
        'minecraft:ochre_froglight': 15, 'minecraft:verdant_froglight': 15, 'minecraft:pearlescent_froglight': 15,
        'minecraft:end_rod': 14, 'minecraft:torch': 14, 'minecraft:wall_torch': 14, 'minecraft:beacon': 15, 'minecraft:jack_o_lantern': 15,
        'minecraft:crying_obsidian': 10, 'minecraft:magma_block': 3, 'minecraft:soul_lantern': 10, 'minecraft:lava': 15}

# ModBlocks.java lightLevel (R66 source)
MOD_EMIT = {'projectseele:nerv_strip_light': 14, 'projectseele:nerv_ceiling_light': 15, 'projectseele:nerv_alert_light': 15,
            'projectseele:nerv_warning_beacon': 15, 'projectseele:street_light_head': 15, 'projectseele:utility_pole': 15,
            'projectseele:traffic_signal': 6, 'projectseele:nerv_staff_gate': 3, 'projectseele:nerv_briefing_tile': 6,
            'projectseele:umbilical_pylon': 6, 'projectseele:geofront_skyweave': 4, 'projectseele:dummy_tank_figure': 4,
            'projectseele:nerv_circuit_indicator': 7, 'projectseele:lcl': 4}
_learned = None


def learned():
    global _learned
    if _learned is None:
        p = Path(__file__).parent.parent / 'learned.json'
        _learned = json.loads(p.read_text()) if p.exists() else {}
    return _learned


def props(state):
    name, _, rest = state.partition('[')
    d = {}
    if rest:
        for kv in rest[:-1].split(','):
            k, v = kv.split('=', 1); d[k] = v
    return name, d


def is_water(state):
    name, p = props(state)
    return name in ALWAYS_WATER or p.get('waterlogged') == 'true'


def is_water_block(state):
    return state.startswith('minecraft:water')


def xaero_class(state):
    """'air' | 'invis' | 'overlay' | 'nocolor' | 'opaque' for the block part (fluid handled separately)."""
    name, p = props(state)
    if name in AIR:
        return 'air'
    L = learned().get('xaero', {})
    if state in L:
        return L[state]
    if name in L:
        return L[name]
    if name in INVIS or name == 'minecraft:water':
        return 'invis' if name != 'minecraft:water' else 'water'
    if any((name == t) if ':' in t else (t in name) for t in TRANSLUCENT_NAMES):
        return 'overlay'
    if name in ('projectseele:lcl',):
        return 'overlay'
    if any((name == t) if ':' in t else (t in name) for t in NOCOLOR_NAMES):
        return 'nocolor'
    return 'opaque'


def emission(state):
    name, p = props(state)
    if name == 'minecraft:light':
        return int(p.get('level', 15))
    if name in ('minecraft:redstone_lamp', 'minecraft:redstone_torch', 'minecraft:redstone_wall_torch', 'minecraft:campfire'):
        return (15 if name != 'minecraft:redstone_torch' and name != 'minecraft:redstone_wall_torch' else 7) if p.get('lit') == 'true' else 0
    if name in EMIT:
        return EMIT[name]
    if name in MOD_EMIT:
        if p.get('lit') == 'false':
            return 0
        if name == 'projectseele:utility_pole':
            return 15 if p.get('part', '').lower() in ('lamp', 'street') else 0
        return MOD_EMIT[name]
    L = learned().get('emission', {})
    if name in L:
        return L[name]
    return 0


def blocks_light(state):
    """Full light blocker (opaque cube) for the approximate light flood (only used where the save has no light)."""
    name, p = props(state)
    if name in AIR or is_water(state):
        return False
    c = xaero_class(state)
    if c in ('invis', 'overlay', 'nocolor'):
        return False
    if any(t in name for t in ('slab', 'stairs', 'wall', 'fence', 'door', 'trapdoor', 'pane', 'bars', 'carpet', 'button', 'sign',
                               'banner', 'leaves', 'glass', 'chain', 'lantern', 'flower', 'sapling', 'fern', 'bush', 'rail',
                               'pressure_plate', 'pot', 'bed', 'chair', 'seat', 'stool', 'guard', 'rail', 'post', 'pole',
                               'fixture', 'light', 'sofa', 'shutter', 'piano', 'bench')):
        return False
    return True


WOODS = ('oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'mangrove', 'cherry', 'bamboo')
FLAMMABLE_TOKENS = ('leaves', 'wool', 'carpet', 'bookshelf', 'lectern', 'hay_block', 'target', 'beehive', 'bee_nest', 'composter',
                    'barrel', 'chest', 'crafting_table', 'note_block', 'jukebox', 'loom', 'smithing_table', 'fletching_table',
                    'cartography_table', 'scaffolding', 'dried_kelp_block', 'tnt', 'vine', 'azalea', 'banner', 'bed', 'daylight_detector')
REPLACEABLE = {'minecraft:grass', 'minecraft:fern', 'minecraft:tall_grass', 'minecraft:large_fern', 'minecraft:dead_bush', 'minecraft:vine',
               'minecraft:glow_lichen', 'minecraft:snow', 'minecraft:water', 'minecraft:lava', 'minecraft:light', 'minecraft:structure_void',
               'minecraft:seagrass', 'minecraft:tall_seagrass', 'minecraft:fire', 'minecraft:soul_fire', 'minecraft:crimson_roots',
               'minecraft:warped_roots', 'minecraft:nether_sprouts', 'minecraft:hanging_roots', 'minecraft:bubble_column'}
DESTROY_TOKENS = ('torch', '_button', 'lever', 'rail', 'pressure_plate', 'sapling', 'flower_pot', 'potted_', 'ladder', 'lantern', 'door',
                  'redstone_wire', 'repeater', 'comparator', 'candle', 'cobweb', 'coral', 'amethyst_bud', 'pointed_dripstone',
                  'cake', 'tripwire', 'poppy', 'dandelion', 'tulip', 'orchid', 'allium', 'azure_bluet', 'oxeye_daisy', 'cornflower',
                  'lily_of_the_valley', 'wither_rose', 'sunflower', 'lilac', 'rose_bush', 'peony', 'kelp', 'sugar_cane', 'bamboo_sapling',
                  'sweet_berry', 'wheat', 'carrots', 'potatoes', 'beetroots', 'mushroom', 'sea_pickle', 'lily_pad', 'big_dripleaf',
                  'small_dripleaf', 'spore_blossom', 'frogspawn', 'turtle_egg', 'end_rod', 'skull', '_head')


def enterable(state):
    """Xaero full-cave 'enter ground': !(ignitedByLava || canBeReplaced || PushReaction.DESTROY || shouldOverlay)."""
    name, p = props(state)
    if name in AIR or name in REPLACEABLE or name == 'minecraft:water':
        return False
    if xaero_class(state) == 'overlay':
        return False
    short = name.split(':', 1)[1]
    if name.startswith('minecraft:'):
        if any(short.startswith(w + '_') for w in WOODS) and not short.endswith('_ore'):
            return False
        if short.startswith('stripped_') or short in ('bamboo', 'bamboo_block', 'bamboo_mosaic'):
            return False
        if any(t in short for t in FLAMMABLE_TOKENS):
            return False
        if any(t in short for t in DESTROY_TOKENS):
            return False
    else:
        if any(t in short for t in ('leaves', 'wool', 'carpet', 'torch', 'button', 'lever', 'door', 'lantern', 'pot')):
            return False
    return True
