"""The five chosen motions. blender -b -P clips.py -- [--only arrive,listen] [--size 360] [--samples 24] [--every 1]
Frames go to out/<clip>/0000.png. 20 pictures a second."""
import math
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import bpy  # noqa: E402
import numpy as np  # noqa: E402
from mathutils import Euler, Matrix, Vector  # noqa: E402
import keeper as K  # noqa: E402
import rig as R  # noqa: E402

FPS = 20


def ease(t, a, b):
    x = min(1.0, max(0.0, (t - a) / (b - a)))
    return x * x * (3 - 2 * x)


def spring(t, a, speed=11.0, calm=5.5):
    """0 before a, then to 1 with a small swing past it."""
    x = t - a
    return 0.0 if x <= 0 else 1 - math.exp(-calm * x) * math.cos(speed * x)


def bump(t, a, b):
    return math.sin(math.pi * min(1.0, max(0.0, (t - a) / (b - a))))


def alive(p, t, sleepy=False):
    """Breath, and a blink now and then."""
    b = math.sin(t * (1.6 if sleepy else 2.6))
    p["scale"] = p["scale"] * np.array([1 + 0.010 * b, 1 + 0.012 * b, 1 - 0.008 * b if not sleepy else 1 + 0.028 * b])
    return p


def blink(p, t, at):
    for a in at:
        p["lid"] = np.maximum(p["lid"], bump(t, a, a + 0.2))
    return p


def hop(p, h):
    """Off the ground, feet and all."""
    p["pos"] = p["pos"] + np.array([0, 0, h])
    p["hop"] = p["hop"] + h
    return p


def squash(p, amount):
    p["scale"] = p["scale"] * np.array([1 + 0.5 * amount, 1 + 0.4 * amount, 1 - amount])
    p["pos"] = p["pos"] - np.array([0, 0, 0.45 * amount])
    return p


P = {}


def arrive(t):
    """1. Drops in, the shackle snaps shut, both arms close around the app."""
    p = R.mix(P["idle"], P["hug"], {"all": spring(t, 0.75, 9, 6), "tail": 0})
    p["tail"] = P["open"]["tail"] + (P["idle"]["tail"] - P["open"]["tail"]) * min(1.04, spring(t, 0.42, 14, 9))
    lift = np.interp(t, [0, 0.4], [1, 0]) ** 1
    p = hop(p, 1.75 * (1 - (1 - lift) ** 2))
    p = squash(p, 0.20 * bump(t, 0.38, 0.62) - 0.06 * bump(t, 0.62, 0.84))
    p = blink(alive(p, t), t, [1.75])
    return p, {"tile": (0.0, 0.0, 1.0), "air": lift}


def listen(t):
    """3. Leans in with a paw at the ear and nods while you type. Runs in a circle after 0.6 s."""
    p = R.mix(P["idle"], P["listen"], spring(t, 0.05, 8, 6))
    turn = 2 * math.pi * (t - 0.6) / 2.4
    if t > 0.6:
        p["rot"] = p["rot"] + np.array([2.6 * (1 - math.cos(2 * turn)) / 2 * 2, 1.4 * math.sin(turn), 0])
        p["tail"] = p["tail"] + np.outer(np.linspace(0, 1, R.N) * (1 - np.linspace(0, 1, R.N)) * 4, [0.035 * math.sin(turn), 0, 0])
    return blink(p, t, [1.5]), {}


def give(t):
    """4. Shackle springs open, the arms let go, the app comes forward."""
    down = bump(t, 0.05, 0.4)
    p = R.mix(P["hug"], P["open"], {"all": spring(t, 0.42, 9, 5.5), "tail": spring(t, 0.34, 12, 5)})
    p = squash(p, 0.13 * down - 0.05 * bump(t, 0.4, 0.7))
    p = hop(p, 0.20 * bump(t, 0.42, 0.82))
    p = squash(p, 0.08 * bump(t, 0.8, 1.05))
    go = ease(t, 0.5, 1.25)
    return blink(alive(p, t), t, [1.6]), {"tile": (go, 0.0, 1.0 + 0.55 * go), "gone": ease(t, 1.25, 1.5)}


def hold(t):
    """5. Sits down, eyes close, the tail curls around the app. Then only slow breath."""
    d = ease(t, 0.15, 1.15)
    p = R.mix(P["idle"], P["sleep"], {"all": d, "lid": ease(t, 0.55, 1.1), "tail": ease(t, 0.1, 1.3)})
    p = squash(p, 0.05 * bump(t, 1.0, 1.4))
    return alive(p, t, sleepy=True), {"beside": ease(t, 0.2, 0.9)}


def friend(t):
    """10. A friend's key flies into the keyhole, turns, the lock opens, the key is used up. End."""
    p = R.mix(P["idle"], P["open"], {"all": spring(t, 1.55, 9, 5.5), "tail": spring(t, 1.42, 12, 5)})
    p = squash(p, 0.05 * bump(t, 0.68, 0.9) + 0.11 * bump(t, 1.2, 1.5))
    p = hop(p, 0.20 * bump(t, 1.52, 1.95))
    p = squash(p, 0.08 * bump(t, 1.92, 2.15))
    return blink(alive(p, t), t, [2.5]), {"key": (ease(t, 0.05, 0.72), ease(t, 0.88, 1.18), ease(t, 1.22, 1.42))}


CLIPS = {"arrive": (arrive, 2.2), "listen": (listen, 3.0), "give": (give, 2.0), "hold": (hold, 5.1), "friend": (friend, 3.0)}


def make_key():
    gold = bpy.data.materials.new("Gold")
    n = K.ensure_node_tree(gold).nodes.get("Principled BSDF") or K.ensure_node_tree(gold).nodes.new("ShaderNodeBsdfPrincipled")
    out = next((x for x in gold.node_tree.nodes if x.type == "OUTPUT_MATERIAL"), None) or gold.node_tree.nodes.new("ShaderNodeOutputMaterial")
    gold.node_tree.links.new(n.outputs[0], out.inputs[0])
    K.set_socket(n, "Base Color", K.hex_to_linear("#F2A51E"))
    K.set_socket(n, "Roughness", 0.38)
    parts = []
    # The tip is at the origin, the ring points to the viewer's side (-Y).
    bpy.ops.mesh.primitive_torus_add(major_radius=0.105, minor_radius=0.034, location=(0, -0.46, 0), rotation=(0, math.pi / 2, 0))
    parts.append(bpy.context.object)
    bpy.ops.mesh.primitive_cylinder_add(radius=0.030, depth=0.36, location=(0, -0.18, 0), rotation=(math.pi / 2, 0, 0))
    parts.append(bpy.context.object)
    for y, h in ((-0.05, 0.085), (-0.125, 0.065)):
        bpy.ops.mesh.primitive_cube_add(size=1, location=(0, y, -h / 2 - 0.01), scale=(0.035, 0.042, h))
        parts.append(bpy.context.object)
    root = bpy.data.objects.new("Key", None)
    bpy.context.collection.objects.link(root)
    for o in parts:
        o.data.materials.append(gold)
        o.parent = root
        for f in o.data.polygons:
            f.use_smooth = o is not parts[-1] and o is not parts[-2]
    return root, parts


def main():
    a = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    opt = lambda k, d: a[a.index(k) + 1] if k in a else d
    size, samples, every = int(opt("--size", 360)), int(opt("--samples", 24)), int(opt("--every", 1))
    k = R.Keeper()
    for n in ("idle", "hug", "listen", "sleep", "open"):
        P[n] = R.pose(n)
    tile = K.build_app_tile(K.PARAMS["poses"]["hug"], K.make_tile_material())
    bpy.context.view_layer.update()
    tile_at = tile.matrix_world.copy()
    side = K.PARAMS["poses"]["sleep"]["tile"]
    beside = Matrix.Translation(side["pos"]) @ Euler([math.radians(x) for x in side["rot_deg"]]).to_matrix().to_4x4()
    key, key_parts = make_key()
    R.studio(size, samples)
    for name in opt("--only", ",".join(CLIPS)).split(","):
        fn, long = CLIPS[name]
        (HERE / "out" / name).mkdir(parents=True, exist_ok=True)
        for old in (HERE / "out" / name).glob("*.png"):
            old.unlink()
        for f in range(0, int(long * FPS), every):
            p, x = fn(f / FPS)
            k.set(p)
            tile.hide_render = not ("tile" in x or "beside" in x) or x.get("gone", 0) >= 1
            if "tile" in x:
                go, _, big = x["tile"]
                big *= 1 - x.get("gone", 0)
                tile.matrix_world = Matrix.Translation((0, -0.5 * go, 0.12 * go + 1.1 * x.get("air", 0) * 0)) @ tile_at @ Matrix.Scale(max(big, 0.001), 4)
            if "beside" in x:
                b = x["beside"]
                tile.matrix_world = Matrix.Translation((1.2 * (1 - b), 0, 0)) @ beside @ Matrix.Scale(max(b, 0.001), 4)
            for o in key_parts:
                o.hide_render = "key" not in x or x["key"][2] >= 1
            if "key" in x:
                come, turn, used = x["key"]
                nose = R.body_matrix(p) @ Vector((0, -0.42, K.PARAMS["muzzle_center_z"] + 0.015))
                far = Vector((1.35, -1.0, 1.75))
                at = far.lerp(nose + Vector((0, 0.10 * ease(come, 0.85, 1.0), 0)), come) + Vector((0, 0, 0.22 * math.sin(math.pi * come)))
                spin = Matrix.Rotation(math.radians(38 + 50 * (1 - come)), 4, "Z") @ Matrix.Rotation(math.radians(-16), 4, "X") @ Matrix.Rotation(math.radians(90 * turn), 4, "Y")
                key.matrix_world = Matrix.Translation(at) @ spin @ Matrix.Scale(max(1.25 * (1 - used), 0.001), 4)
            bpy.context.view_layer.update()
            R.snap(HERE / "out" / name / f"{f:04d}.png")


if __name__ == "__main__":
    main()
