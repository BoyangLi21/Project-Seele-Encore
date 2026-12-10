"""Rebuild room 102 within its existing structural shell. Adjacent wards retain their walls."""

from plan import AIR, Plan, model
from revision import bed

FLOOR = -528
DOOR = (-24, -527, 395)
HEAD = (-24, -527, 399)
CHAIR = (-24, -527, 400)


def build(p: Plan):
    # The adjacent 101/103 partitions and the pyramid's south shell already close three sides.
    p.box(-34, -527, 395, -22, -524, 406, AIR)
    p.box(-34, FLOOR, 395, -22, FLOOR, 406, model("ward_floor"))
    # One flush white quartz floor tile belongs to the installed route machinery.
    p.cells.pop((-28, FLOOR, 405))
    for x in range(-34, -21):
        for z in range(395, 407):
            joint_x, joint_z = (x + 33) % 4 == 0, (z - 396) % 3 == 0
            panel = (
                "ward_panel_cross"
                if joint_x and joint_z
                else "ward_panel_seam"
                if joint_x or joint_z
                else "ward_panel"
            )
            p.prop(x, -523, z, panel, "east" if joint_z and not joint_x else "north")
    for y in range(-527, -523):
        lining = "ward_cove" if y == -524 else "ward_lining"
        for z in range(395, 407):
            p.prop(-34, y, z, lining, "east")
            p.prop(-22, y, z, lining, "west")
        for x in range(-34, -21):
            p.prop(x, y, 395, lining, "south")
            p.prop(x, y, 406, lining, "north")
        for x, z, face in (
            (-34, 395, "south"),
            (-22, 395, "west"),
            (-34, 406, "east"),
            (-22, 406, "north"),
        ):
            p.prop(x, y, z, "ward_corner", face)
    # The single north door opens into the anteroom. The former side route is part of the bedroom.
    p.doorway(*DOOR, "south", "birch_door")
    for dy in (0, 1):
        pos = (DOOR[0], DOOR[1] + dy, DOOR[2])
        p.put(*pos, p.cells[pos].replace("minecraft:birch_door", "projectseele:ward_door"))
    bed(p, *HEAD, "clinical_bed", "east")
    p.prop(*CHAIR, "visitor_seat", "north")
    p.prop(-25, -524, 399, "ward_diffuser")
    for x in range(-33, -21, 2):
        p.prop(x, -527, 406, "ward_light_wall")
    p.prop(-23, -527, 396, "ward_locker", "west")
    p.prop(-24, -527, 398, "ward_jug_table", "west")
