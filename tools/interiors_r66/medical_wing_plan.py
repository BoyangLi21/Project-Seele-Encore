"""Draw the medical wing from actual saved block states at standing and equipment heights."""

import argparse
from collections import Counter
from pathlib import Path
from xml.etree.ElementTree import Element, SubElement, ElementTree

from PIL import Image, ImageDraw, ImageFont

from plan import REG, World

FLOOR = -528
LEFT, RIGHT, NORTH, SOUTH = -49, -7, 375, 407
S = 23
X0, Z0 = 116, 200


def draw_world(save, out):
    world = World(save / REG)
    out.mkdir(parents=True, exist_ok=True)
    svg = Element(
        "svg", xmlns="http://www.w3.org/2000/svg", width="1640", height="1100", viewBox="0 0 1640 1100"
    )
    im = Image.new("RGB", (1640, 1100), "#f8f6ef")
    d = ImageDraw.Draw(im)
    fonts = {}
    ink, mute = "#263e3c", "#526a67"

    def rect(x, y, w, h, fill):
        d.rectangle((x, y, x + w - 1, y + h - 1), fill=fill)
        SubElement(svg, "rect", x=str(x), y=str(y), width=str(w), height=str(h), fill=fill)

    def line(x, y, X, Y, color, width=1):
        d.line((x, y, X, Y), fill=color, width=width)
        SubElement(
            svg,
            "line",
            x1=str(x),
            y1=str(y),
            x2=str(X),
            y2=str(Y),
            stroke=color,
            **{"stroke-width": str(width)},
        )

    def text(x, y, value, size=17, color=ink, bold=False, center=False):
        key = (size, bold)
        if key not in fonts:
            filename = "msyhbd.ttc" if bold else "msyh.ttc"
            fonts[key] = ImageFont.truetype(str(Path("C:/Windows/Fonts") / filename), size)
        d.text((x, y), value, fill=color, font=fonts[key], anchor="mm" if center else "lm")
        node = SubElement(
            svg,
            "text",
            x=str(x),
            y=str(y),
            fill=color,
            **{
                "font-size": str(size),
                "font-family": "Microsoft YaHei, Noto Sans CJK SC, sans-serif",
                "font-weight": "700" if bold else "400",
                "text-anchor": "middle" if center else "start",
                "dominant-baseline": "central",
            },
        )
        node.text = value

    def pos(x, z):
        return (X0 + (x - LEFT) * S, Z0 + (z - NORTH) * S)

    def tag(x, z, s, sz=16):
        a, b = pos(x, z)
        text(a, b, s, sz, ink, True, True)

    def sub(x, z, s, sz=14):
        a, b = pos(x, z)
        text(a, b, s, sz, mute, False, True)

    def kind(state):
        if "kind=" in state:
            return state.split("kind=", 1)[1].split("]")[0].split(",")[0]
        return state.split("[")[0].split(":")[-1]

    bg = "#f8f6ef"
    wall = "#526b68"
    grid = "#dadbd0"
    door = "#bd734d"
    bed = "#81aca5"
    equip = "#b7a487"
    rect(0, 0, 1640, 1100, bg)
    text(60, 58, "金字塔医疗翼", 40, ink, True)
    text(345, 64, "现状平面", 29)
    text(62, 118, "GeoFront   /   地面 Y −528   ·   北向上   ·   每小格 1 格", 21, mute)
    line(62, 153, 1577, 153, "#b2bbae")
    revised = "facing=east" in world.get(-24, FLOOR + 1, 399) and "clinical_bed" in world.get(
        -24, FLOOR + 1, 399
    )
    counts = Counter()
    fixtures = {
        "ward_locker",
        "ward_jug_table",
        "ward_stool",
        "visitor_seat",
        "quartz_stairs",
        "chest",
        "document_cart",
        "tech_bench",
        "drinking_fountain",
        "nerv_storage_panel",
    }
    for z in range(NORTH, SOUTH + 1):
        for x in range(LEFT, RIGHT + 1):
            base = kind(world.get(x, FLOOR, z))
            low = kind(world.get(x, FLOOR + 1, z))
            upper = kind(world.get(x, FLOOR + 2, z))
            px, py = pos(x, z)
            fill = ("#ecede2" if z <= 386 else "#f0eadd") if base != "air" else bg
            if (x < -30 or x > -26) and z < 377:
                fill = bg
            if (
                (-34 <= x <= -22 and 395 <= z <= 406)
                if revised
                else (-33 <= x <= -23 and 396 <= z <= 403)
            ):
                fill = "#e0eee6"
            rect(px, py, S, S, fill)
            line(px, py, px + S, py, grid)
            line(px, py, px, py + S, grid)
            if low.endswith("_door"):
                rect(px + 1, py + 9, S - 2, 5, door) if "facing=east" not in world.get(
                    x, FLOOR + 1, z
                ) else rect(px + 9, py + 1, 5, S - 2, door)
                counts["door"] += 1
            elif low.endswith("_bed"):
                state = world.get(x, FLOOR + 1, z)
                across = "facing=east" in state or "facing=west" in state
                if across:
                    rect(px + 1, py + 3, S - 1, S - 6, bed)
                    if "part=head" in state:
                        rect(px + (S - 9 if "facing=east" in state else 3), py + 5, 6, S - 10, "#eef6f1")
                else:
                    rect(px + 3, py + 1, S - 6, S - 1, bed)
                    if "part=head" in state:
                        rect(
                            px + 5, py + (S - 9 if "facing=south" in state else 3), S - 10, 6, "#eef6f1"
                        )
                counts["bed"] += 1
            elif low == "ward_light_wall":
                rect(px, py + S - 5, S, 4, "#819e9e")
            elif low == "ward_corner":
                state = world.get(x, FLOOR + 1, z)
                west = ("facing=south" in state) or ("facing=east" in state)
                north = ("facing=south" in state) or ("facing=west" in state)
                rect(px if west else px + S - 4, py, 4, S, wall)
                rect(px, py if north else py + S - 4, S, 4, wall)
            elif low == "ward_lining":
                state = world.get(x, FLOOR + 1, z)
                if "facing=east" in state:
                    rect(px, py, 4, S, wall)
                elif "facing=west" in state:
                    rect(px + S - 4, py, 4, S, wall)
                elif "facing=north" in state:
                    rect(px, py + S - 4, S, 4, wall)
                else:
                    rect(px, py, S, 4, wall)
            elif low in fixtures:
                rect(px + 4, py + 4, S - 8, S - 8, equip)
            elif low not in ("air", "cave_air", "light"):
                rect(px, py, S, S, wall)
            if upper in ("nerv_medical_panel", "ward_service"):
                rect(px + 3, py + 2, S - 6, 4, "#387b93")
    for x in range(-34, -21):
        if kind(world.get(x, FLOOR + 1, 406)) == "ward_light_wall":
            px, py = pos(x, 406)
            rect(px, py + S - 5, 2 * S - 1, 4, "#789c9b")
    for x in range(-34, -21):
        for z in range(395, 407):
            if kind(world.get(x, -524, z)) != "ward_diffuser":
                continue
            left, top = pos(x + 0.5 - 1.23, z + 0.5 - 1.69)
            right, bottom = pos(x + 0.5 + 1.23, z + 0.5 + 1.69)
            for y0 in (top, bottom):
                for xx in range(round(left), round(right), 8):
                    line(xx, y0, min(xx + 4, right), y0, "#52808a", 2)
            for x0 in (left, right):
                for yy in range(round(top), round(bottom), 8):
                    line(x0, yy, x0, min(yy + 4, bottom), "#52808a", 2)
    for x in range(-45, -6, 5):
        px, py = pos(x, 375)
        text(px + S / 2, py - 17, str(x), 13, mute, False, True)
    for z in range(375, 408, 5):
        px, py = pos(-49, z)
        text(px - 27, py + S / 2, str(z), 14, mute, False, True)
    tag(-27.6, 376.0, "↓", 21)
    tag(-28.0, 381.8, "医疗翼公共门厅", 24)
    sub(-28.0, 383.3, "北入口连接金字塔内公共走廊", 16)
    tag(-42.0, 392.0, "101", 25)
    tag(-27.8, 390.6, "102", 24)
    sub(-27.8, 392.1, "前室", 17)
    tag(-13.8, 392.0, "103", 25)
    tag(-28.4, 402.7 if revised else 398.0, "102 单人病房", 18)
    sub(-41.7, 404.1, "静养病房")
    sub(-13.7, 404.1, "静养病房")
    for n, zz in enumerate([208, 385, 577, 755]):
        line(1152, zz - 20, 1575, zz - 20, "#bdc4b8")
    text(1152, 225, "从哪里进入", 23, ink, True)
    text(1152, 267, "公共入口在北墙，Z 377。", 18)
    text(1152, 306, "门厅南侧的三组双扇门分别通往", 17)
    text(1152, 335, "101、102、103。", 17)
    text(1152, 402, "102 目前的走法", 23, ink, True)
    text(1152, 444, "前室南端的单扇门直接进病房。" if revised else "先经前室。西侧双门进入病房，", 17)
    text(
        1152,
        473,
        "室内净宽 12.75 格，进深 11.75 格。" if revised else "东侧窄通道绕至床旁的单扇门。",
        17,
    )
    text(1152, 515, "床头朝东，坐标 (−24, 399)。" if revised else "病床靠南，床头在 (−28, 402)。", 17)
    text(
        1152,
        544,
        "水壶柜在床北，探视椅在床南。南墙为低亮灯墙。" if revised else "探视椅紧邻床头西侧。",
        17,
    )
    text(1152, 594, "颜色与设备", 23, ink, True)
    for i, (c, title) in enumerate(
        [
            (wall, "墙体与隔断"),
            (door, "门扇"),
            (bed, "病床"),
            (equip, "家具、设备"),
            ("#387b93", "上方医用面板 / 灯位"),
            ("#789c9b", "低亮度灯墙"),
        ]
    ):
        col, row = i % 2, i // 2
        xx, yy = 1152 + col * 214, 632 + row * 36
        rect(xx, yy - 7, 18, 14, c)
        text(xx + 28, yy, title, 16)
    text(1152, 773, "标注坐标", 23, ink, True)
    for j, entry in enumerate(
        [
            "图上坐标按 (X, Z) 读取。",
            "102 北墙单门  (−24, 395)" if revised else "102 前室双门  (−32 / −31, 395)",
            "探视椅  (−24, 400)" if revised else "102 床旁侧门  (−23, 403)",
            "北侧三组入口门所在行  Z 387",
        ]
    ):
        text(1152, 816 + j * 33, entry, 16)
    line(60, 1013, 1578, 1013, "#b2bbae")
    text(62, 1054, "图中 101、102、103 和公共门厅均按测试存档的实际方块绘制。", 18, mute)
    lx, ly = 1298, 1047
    for i in range(5):
        rect(lx + i * S, ly, S, 6, wall if i % 2 == 0 else "#b3bfb4")
    text(lx + 5 * S + 12, ly + 3, "5 格", 16, mute)
    assert counts == {"bed": 6, "door": 7 if revised else 9}, counts
    im.save(out / "medical-wing-plan.png", optimize=True)
    ElementTree(svg).write(out / "medical-wing-plan.svg", encoding="utf-8", xml_declaration=True)


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("save", type=Path)
    cli.add_argument("output", type=Path)
    args = cli.parse_args()
    draw_world(args.save, args.output)
