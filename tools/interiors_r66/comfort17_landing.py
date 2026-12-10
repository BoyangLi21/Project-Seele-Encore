"""Twelve-stop east public lift. Native controller offsets and car materials match the existing R65 adapter."""

from comfort17_game_layout import ORIGIN
from comfort17_layout import TOP_FLOOR, ROOF, floor_z

AIR = "minecraft:air"


def m(key):
    return "minecraft:" + key


CX, CZ = -22, 786
# Keep the car and door planes free of tile anchors and baked structural surfaces.
SHAFT = ((CX - 3, ORIGIN[1] - 1, CZ - 2), (CX + 3, ORIGIN[1] + ROOF, CZ + 3))
LIFT_ID = "r65-public-comfort17"
LANDING = m("gray_stained_glass")
CABIN = m("light_gray_stained_glass")
CALL = m("polished_blackstone_button[face=wall,facing=west,powered=false]")


def prepare(p):
    base = ORIGIN[1]
    # A solid landing bridges the gallery and doorway. The 5×5 car has its own continuous well.
    low, high = SHAFT
    p.box(*low, high[0] - 1, high[1] - 1, high[2] - 1, AIR)
    for y in range(base, base + ROOF):
        for z in range(CZ - 2, CZ + 3):
            p.put(CX + 3, y, z, m("light_gray_concrete"))
            p.put(CX - 3, y, z, m("light_gray_concrete"))
    p.box(CX - 2, base - 2, CZ - 2, CX + 2, base - 2, CZ + 2, m("smooth_stone"))
    p.box(CX - 2, base + ROOF, CZ - 2, CX + 2, base + ROOF, CZ + 2, m("smooth_quartz"))
    floors = []
    for k in range(1, TOP_FLOOR + 1):
        y = base + floor_z(k)
        label = "1F 大堂" if k == 1 else "11F 葛城 (11-A-2)" if k == 11 else f"{k}F"
        ctrl = (CX + 3, y, CZ)
        p.put(*ctrl, "movingelevators:elevator_block[facing=west]")
        p.tags[ctrl] = {
            "id": "movingelevators:elevator_tile",
            "snbt": '{data:{camoState:{Name:"minecraft:light_gray_concrete"},showButtons:0b,hasName:1b,color:3b,name:"'
            + label
            + '",facing:1,redstone:0b}}',
        }
        ld = [(CX - 3, y + dy, z) for dy in (0, 1) for z in (CZ - 1, CZ)]
        cd = [(CX - 2, y + dy, z) for dy in (0, 1) for z in (CZ - 1, CZ)]
        for pt in ld:
            p.put(*pt, LANDING)
        # On the bare shaft face beside the doors, where the gallery wall cannot hide it.
        pos = (CX - 4, y + 1, CZ - 2)
        p.put(*pos, CALL)
        for z in range(CZ - 2, CZ + 3):
            p.put(CX - 3, y - 1, z, m("smooth_quartz"))
        floors.append(
            dict(
                label=label,
                cabin=[CX, y, CZ],
                exit="west",
                approach_y=y,
                controller=ctrl,
                calls=[
                    dict(
                        kind="vanilla_button",
                        position=pos,
                        state=CALL,
                        facing="west",
                        target_controller=ctrl,
                    )
                ],
                restricted=False,
                landing_doors=[dict(pos=pt, closed_state=LANDING) for pt in ld],
                cabin_doors=[dict(pos=pt, closed_state=CABIN) for pt in cd],
            )
        )
    for x in range(CX - 2, CX + 3):
        for z in range(CZ - 2, CZ + 3):
            p.put(x, base - 1, z, m("polished_deepslate"))
            p.put(x, base + 4, z, m("sea_lantern" if (x, z) == (CX, CZ) else "smooth_quartz"))
            if abs(x - CX) == 2 or abs(z - CZ) == 2:
                p.box(x, base, z, x, base + 3, z, m("white_concrete"))
    for door in floors[0]["cabin_doors"]:
        p.put(*door["pos"], CABIN)
    # Two stacked displays form the native 15-row selector, so all twelve stops show at once.
    for dy, kind, eid in (
        (1, "button_block", "button_tile"),
        (2, "display_block", "display_tile"),
        (3, "display_block", "display_tile"),
    ):
        spot = (CX + 2, base + dy, CZ)
        p.put(*spot, "movingelevators:" + kind)
        p.tags[spot] = {
            "id": "movingelevators:" + eid,
            "snbt": '{data:{camoState:{Name:"minecraft:white_concrete"},controllerX:'
            + str(CX + 3)
            + ",controllerY:"
            + str(base)
            + ",controllerZ:"
            + str(CZ)
            + ",facing:4,controllerFacing:1,redstone:0b}}",
        }
    return dict(
        id=LIFT_ID,
        controller_side="east",
        controller_facing="west",
        inside_button_offset=[2, 1, 0],
        inside_display_offset=[2, 2, 0],
        floors=floors,
    )
