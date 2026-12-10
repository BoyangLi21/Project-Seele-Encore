"""Render the exterior approval model outside Minecraft.

blender -b -P preview_comfort17.py -- <output-dir> [--draft] [--views front,court,night,gallery,door,from_home,home,rear,entrance,profile,north]
"""

import argparse
import math
from pathlib import Path
import sys

import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from comfort17_layout import CORNER_DOOR, DOOR_X, HEIGHTS, MISATO_FLOOR, TOP_FLOOR, SPANS, floor_z
from comfort17_mesh import (
    Geometry,
    finishes,
    facade,
    outdoor_fittings,
    walls_and_doors,
    courtyard,
    sidewalls,
    light_finishes,
    public_core,
    ground_lobby,
    misato_interior,
    entrance_lettering,
    site,
    surroundings,
)


def daylight(scene):
    world = scene.world
    world.use_nodes = True
    nodes = world.node_tree.nodes
    links = world.node_tree.links
    bg = nodes.get("Background")
    bg.inputs["Color"].default_value = (0.73, 0.84, 1, 1)
    bg.inputs["Strength"].default_value = 0.58
    # Sky for the camera, separate from the soft ambient fill.
    ray = nodes.new("ShaderNodeLightPath")
    env = nodes.new("ShaderNodeTexCoord")
    sep = nodes.new("ShaderNodeSeparateXYZ")
    links.new(env.outputs["Generated"], sep.inputs[0])
    ramp = nodes.new("ShaderNodeValToRGB")
    ramp.color_ramp.elements[0].position = 0.0
    ramp.color_ramp.elements[0].color = (0.77, 0.84, 0.86, 1)
    ramp.color_ramp.elements[1].position = 0.65
    ramp.color_ramp.elements[1].color = (0.37, 0.57, 0.76, 1)
    links.new(sep.outputs["Z"], ramp.inputs[0])
    sky = nodes.new("ShaderNodeBackground")
    links.new(ramp.outputs["Color"], sky.inputs["Color"])
    mix = nodes.new("ShaderNodeMixShader")
    links.new(ray.outputs["Is Camera Ray"], mix.inputs[0])
    links.new(bg.outputs[0], mix.inputs[1])
    links.new(sky.outputs[0], mix.inputs[2])
    links.new(mix.outputs[0], nodes.get("World Output").inputs["Surface"])
    data = bpy.data.lights.new("Afternoon sun", "SUN")
    data.energy = 3.0
    data.angle = math.radians(2.2)
    data.color = (1, 0.90, 0.81)
    sun = bpy.data.objects.new("Afternoon sun", data)
    scene.collection.objects.link(sun)
    sun.rotation_euler = Vector((-0.59, -0.49, -0.86)).to_track_quat("-Z", "Y").to_euler()


def set_engine(scene, draft):
    scene.render.engine = "CYCLES"
    try:
        devices = bpy.context.preferences.addons["cycles"].preferences
        devices.compute_device_type = "OPTIX"
        devices.refresh_devices()
        available = [d for d in devices.devices if d.type == "OPTIX"]
        if available:
            for device in devices.devices:
                device.use = device.type == "OPTIX"
            scene.cycles.device = "GPU"
    except (RuntimeError, TypeError):
        pass
    scene.cycles.samples = 6 if draft else 36
    scene.cycles.adaptive_threshold = 0.12 if draft else 0.045
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 5
    scene.render.threads_mode = "FIXED"
    scene.render.threads = 6
    scene.render.film_transparent = False
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGB"


def make_camera(name, eye, target, lens, ortho=0):
    data = bpy.data.cameras.new(name)
    data.lens = lens
    data.clip_start = 0.08
    data.clip_end = 1100
    if ortho:
        data.type = "ORTHO"
        data.ortho_scale = ortho
    cam = bpy.data.objects.new(name, data)
    bpy.context.scene.collection.objects.link(cam)
    cam.location = eye
    cam.rotation_euler = (Vector(target) - Vector(eye)).to_track_quat("-Z", "Y").to_euler()
    return cam


def fixture(name, xyz, energy, colour, size):
    lamp = bpy.data.lights.new(name, "AREA")
    lamp.energy = energy
    lamp.color = colour
    lamp.shape = "DISK"
    lamp.size = size
    obj = bpy.data.objects.new(name, lamp)
    bpy.context.scene.collection.objects.link(obj)
    obj.location = xyz
    return obj


def set_time(scene, night):
    nodes = scene.world.node_tree.nodes
    bg = nodes.get("Background")
    bg.inputs["Color"].default_value = (0.22, 0.38, 0.68, 1) if night else (0.73, 0.84, 1, 1)
    bg.inputs["Strength"].default_value = 0.33 if night else 0.58
    ramp = next(n.color_ramp for n in nodes if n.type == "VALTORGB")
    ramp.elements[0].color = (0.065, 0.12, 0.21, 1) if night else (0.77, 0.84, 0.86, 1)
    ramp.elements[1].color = (0.014, 0.035, 0.077, 1) if night else (0.37, 0.57, 0.76, 1)
    sun = bpy.data.lights["Afternoon sun"]
    sun.energy = 0.65 if night else 3.0
    sun.color = (0.60, 0.75, 1) if night else (1, 0.90, 0.81)
    for mat, power in [
        ("marker", 5.5 if night else 0.24),
        ("fluorescent", 5.2 if night else 1.2),
        ("entry light", 6.0 if night else 1.8),
    ]:
        shader = bpy.data.materials[mat].node_tree.nodes.get("Principled BSDF")
        shader.inputs["Emission Strength"].default_value = power
    for mat in ("curtain", "curtain shade"):
        shader = bpy.data.materials[mat].node_tree.nodes.get("Principled BSDF")
        shader.inputs["Emission Strength"].default_value = 0.024 if night else 0.12


def key_entry_pose(scene, lamp):
    leaf = bpy.data.objects["Katsuragi | hinged entry leaf"]
    pivot = Vector((DOOR_X + 0.035, CORNER_DOOR - 0.563, floor_z(MISATO_FLOOR)))
    leaf.data.transform(Matrix.Translation(-pivot))
    leaf.location = pivot
    for frame, angle, power, label in ((1, 0, 0, "11-A-2 closed"), (25, -84, 240, "11-A-2 open")):
        leaf.rotation_euler.z = math.radians(angle)
        leaf.keyframe_insert(data_path="rotation_euler", index=2, frame=frame)
        lamp.data.energy = power
        lamp.data.keyframe_insert(data_path="energy", frame=frame)
        scene.timeline_markers.new(label, frame=frame)
    scene.frame_start = 1
    scene.frame_end = 25
    scene.frame_set(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--draft", action="store_true")
    parser.add_argument(
        "--views", default="front,court,night,gallery,door,from_home,home,rear,entrance,profile,north"
    )
    args = parser.parse_args(sys.argv[sys.argv.index("--") + 1 :])
    out = args.destination.resolve()
    out.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.world = bpy.data.worlds.new("Courtyard daylight")
    scene.unit_settings.system = "METRIC"
    g = Geometry()
    finishes(g)
    light_finishes(g)
    for mirrored in (False, True):
        g.south = mirrored
        facade(g)
        outdoor_fittings(g)
        walls_and_doors(g)
        courtyard(g)
        sidewalls(g)
    g.south = False
    ground_lobby(g)
    public_core(g)
    misato_interior(g)
    site(g)
    surroundings(g)
    g.joined()
    entrance_lettering(g)
    daylight(scene)
    set_engine(scene, args.draft)
    fixture("Entrance downlight", (1, -0.3, 2.84), 90, (1, 0.85, 0.68), 2.6)
    fixture("Public foyer light", (1, -6.0, 3.70), 310, (1, 0.87, 0.72), 5.0)
    entry_z = floor_z(MISATO_FLOOR)
    for y in (CORNER_DOOR, -36 - CORNER_DOOR):
        for x in (-11.6, -5.8, 0, 5.8, 11.6):
            fixture("Eleventh-floor soffit light", (x, y, entry_z + 3.015), 46, (0.80, 0.92, 1), 1.25)
    entry_lamp = fixture(
        "Katsuragi entry interior",
        (16.48, CORNER_DOOR - 0.12, entry_z + 3.55),
        240,
        (1, 0.85, 0.67),
        1.6,
    )
    key_entry_pose(scene, entry_lamp)
    cameras = {
        "front": make_camera(
            "01 Street and three upper terraces", (64, 89, 43), (-1.6, -13.0, 20.15), 44
        ),
        "court": make_camera("02 Through-roof courtyard overview", (44, 33, 114), (0, -18, 22.7), 37),
        "night": make_camera("03 Evening street elevation", (-32, 86, 13.4), (0, -7, 20.8), 43),
        "gallery": make_camera(
            "04 Eleventh-floor internal gallery", (6.6, -12.75, 35.86), (12.38, -18.37, 35.60), 20
        ),
        "door": make_camera(
            "05 Corridor approaching the open front door",
            (2.25, CORNER_DOOR + 0.09, entry_z + 1.56),
            (DOOR_X, CORNER_DOOR, entry_z + 1.54),
            28,
        ),
        "from_home": make_camera(
            "11 Looking out of the genkan along the whole gallery",
            (DOOR_X + 0.92, CORNER_DOOR - 0.035, entry_z + 1.56),
            (-DOOR_X, CORNER_DOOR + 0.012, entry_z + 1.49),
            25,
        ),
        "home": make_camera(
            "06 Katsuragi loggia at the east end", (27.9, 5.8, 42.20), (19.10, -3.38, 35.43), 41
        ),
        "rear": make_camera("07 South wing and raking end", (-60, -118, 42), (0.3, -22, 20.0), 47),
        "entrance": make_camera("08 Street entrance", (7.7, 13.0, 2.38), (1.1, -0.34, 1.93), 37),
        "profile": make_camera("09 Both upper rakes", (101, -18, 21), (0, -18, 21), 45, 54.0),
        "north": make_camera("10 City-facing elevation", (0, 111, 22), (0, -9, 22), 48, 70.0),
    }
    scene["Scale"] = "1 Blender unit = 1 metre = 1 block. +Y points north towards Tokyo-3 (map -Z)."
    scene["Footprint"] = (
        "48 x 36 m. Ground level 0; main roof 42 m. North and south slopes begin at 30 m."
    )
    scene["Storeys"] = len(HEIGHTS)
    scene["Homes per residential floor"] = 2 * len(SPANS)
    scene["Total dwellings"] = (TOP_FLOOR - 1) * 2 * len(SPANS)
    scene["Balconies"] = "Five per outer face over six equal modules: 1 + 1 + 2 + 1 + 1."
    scene["Courtyard"] = (
        "Open to the sky down to the ground floor; 24.4 x 8.4 m. Both wings open to the same four-sided gallery."
    )
    scene["Apartment 11-A-2"] = (
        "North wing, east corner, middle of three inclined levels. The entry is on the end wall, directly in line with the northern long gallery."
    )
    scene["Preview"] = (
        "Approval model. Two eye-level corridor views show the hinged entry open. Street frontage is north. Public entrance at x=1."
    )
    set_time(scene, False)
    scene.camera = cameras["front"]
    if not args.draft:
        scene.render.resolution_x = 1600
        scene.render.resolution_y = 1050
        bpy.context.preferences.filepaths.save_version = 0
        for screen in bpy.data.screens:
            for area in screen.areas:
                if area.type == "VIEW_3D":
                    space = area.spaces.active
                    space.region_3d.view_perspective = "CAMERA"
                    space.overlay.show_overlays = False
                    space.shading.color_type = "MATERIAL"
        bpy.ops.wm.save_as_mainfile(filepath=str(out / "Comfort17.blend"), compress=True)
    for name in args.views.split(","):
        scene.camera = cameras[name]
        drawing = name in ("profile", "north")
        for collection in ("Context", "Site"):
            bpy.data.collections[collection].hide_render = drawing
        set_time(scene, name in ("night", "door"))
        scene.frame_set(25 if name in ("door", "from_home") else 1)
        scene.render.film_transparent = drawing
        scene.render.image_settings.color_mode = "RGBA" if drawing else "RGB"
        scene.render.resolution_x, scene.render.resolution_y = (
            (1310, 1130) if name == "profile" else (1600, 1050)
        )
        scene.render.resolution_percentage = 47 if args.draft else 100
        scene.render.filepath = str(out / (name + ".png"))
        bpy.ops.render.render(write_still=True)
        print("Saved", name, flush=True)


if __name__ == "__main__":
    main()
