"""Pictures of the Keeper for the app. blender -b -P export.py -- [--size 1060] [--samples 96] [--only hug,open] [--out DIR]

The last picture but one of a strip is its end pose, the last one is a little past it, so the app can play it with a spring.
The eyes are left out: the app draws them, so they can blink and look around. For strips with an app in them, a second
picture says where that app is seen, so the real icon goes behind the paws. pack.py makes the files for the app."""
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import bpy  # noqa: E402
import numpy as np  # noqa: E402
from bpy_extras.object_utils import world_to_camera_view  # noqa: E402
from mathutils import Euler, Matrix, Vector  # noqa: E402
import keeper as K  # noqa: E402
import clips  # noqa: E402
import rig as R  # noqa: E402

PAST = 1.08


def tilt(x, y=0.0, z=0.0):
    return Euler([np.radians(v) for v in (x, y, z)]).to_matrix().to_4x4()


def limb(points):
    return R.even([Vector(p) for p in K.catmull_rom_chain([Vector(p) for p in points], [0.1] * len(points), 60)[0]])


def poses():
    p = {n: R.pose(n) for n in ("idle", "hug", "listen", "sleep", "open")}
    arm = lambda pts, side: limb([(side * x, y, z) for x, y, z in pts])
    out = [(0.36, -0.02, 0.02), (0.55, -0.14, -0.14), (0.56, -0.34, -0.30), (0.43, -0.52, -0.38), (0.25, -0.60, -0.37)]
    p["offer"] = dict(p["idle"], left=arm(out, -1), right=arm(out, 1), face=np.array([0.03]), tail=p["open"]["tail"])
    p["wave"] = dict(p["idle"], right=p["open"]["right"], rot=np.array([0.0, -3.0, 0.0]))
    # Before the shackle snaps shut; only the tail differs.
    p["unlocked"] = dict(p["idle"], tail=p["open"]["tail"])
    p["hugopen"] = dict(p["hug"], tail=p["open"]["tail"])
    # Without a tail: the app draws one that counts the time or holds on to a star.
    inside = np.linspace((0, 0.05, 0.0), (0, 0.06, 0.02), R.N)
    for n in ("idle", "hug", "open"):
        p["bare-" + n] = dict(p[n], tail=inside)
    return p


# name: from, to, steps, where the app is
STRIPS = {
    "hug": ("idle", "hug", 9, "hug"),
    "snap": ("hugopen", "hug", 7, "hug"),
    "lock": ("unlocked", "idle", 7, None),
    "listen": ("idle", "listen", 9, None),
    "open": ("idle", "open", 10, None),
    "give": ("hug", "open", 10, None),
    "sleep": ("idle", "sleep", 12, "beside"),
    "offer": ("open", "offer", 8, "offer"),
    "wave": ("idle", "wave", 9, None),
    "bare-hug": ("bare-idle", "bare-hug", 7, "hug"),
    "bare-open": ("bare-idle", "bare-open", 8, None),
}


def friends_key(out, dot, others):
    """The key alone, with its tip in the keyhole: six pictures while it comes, seven while it turns."""
    key, parts = clips.make_key()
    for o in others:
        o.hide_render = True
    nose = R.body_matrix(poses()["idle"]) @ Vector((0, -0.42, K.PARAMS["muzzle_center_z"] + 0.015))
    steps = [(i / 6, 0) for i in range(6)] + [(1, i / 6) for i in range(7)]
    for i, (come, turn) in enumerate(steps):
        spin = tilt(0, 0, 38 + 50 * (1 - come)) @ tilt(-16) @ tilt(0, 90 * turn)
        key.matrix_world = Matrix.Translation(nose) @ spin @ Matrix.Scale(1.25, 4)
        bpy.context.view_layer.update()
        R.snap(out / f"key-{i:02d}.png")
    return {"nose": dot(nose), "count": len(steps)}


def main():
    a = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    opt = lambda k, d: a[a.index(k) + 1] if k in a else d
    size, samples = int(opt("--size", 1060)), int(opt("--samples", 96))
    out = Path(opt("--out", HERE / "out" / "app"))
    out.mkdir(parents=True, exist_ok=True)
    k = R.Keeper()
    P = poses()
    tile = K.build_app_tile(K.PARAMS["poses"]["hug"], K.make_tile_material())
    bpy.context.view_layer.update()
    hug_at = tile.matrix_world.copy()
    side = K.PARAMS["poses"]["sleep"]["tile"]
    places = {"hug": hug_at, "beside": Matrix.Translation(side["pos"]) @ tilt(*side["rot_deg"]),
              "offer": Matrix.Translation((0.0, -0.62, 0.30)) @ tilt(-6)}
    R.studio(size, samples)
    scene, cam = bpy.context.scene, bpy.context.scene.camera
    bpy.context.view_layer.update()
    everything = [o for o in scene.objects if o.type == "MESH" and o is not tile]

    def dot(v):
        q = world_to_camera_view(scene, cam, Vector(v))
        return [q.x * size, (1 - q.y) * size]

    def still(path, only_tile):
        for o in everything:
            o.is_holdout = only_tile
        tile.hide_render = not only_tile
        scene.cycles.samples = 24 if only_tile else samples
        R.snap(path)

    meta = {"size": size, "floor": dot((0, 0, 0)), "unit": dot((1, 0, 0))[0] - dot((0, 0, 0))[0], "strips": {}}
    known = out / "meta.json"
    if known.exists():
        meta |= {k: v for k, v in json.loads(known.read_text()).items() if k in ("strips", "key")}
    middle = [sum((k.place[o] @ Vector(c) for c in o.bound_box), Vector()) / 8 for o in k.eyes]
    left = [m for m in middle if m.x < 0]
    right = [m for m in middle if m.x > 0]
    eyes_at = [sum(s, Vector()) / len(s) for s in (left, right)]
    for name in opt("--only", ",".join(STRIPS) + ",key").split(","):
        if name == "key":
            meta["key"] = friends_key(out, dot, everything + [tile])
            known.write_text(json.dumps(meta, indent=1))
            continue
        start, end, steps, app = STRIPS[name]
        rows = []
        for i in range(steps):
            t = i / (steps - 2) if i < steps - 1 else PAST
            p = R.mix(P[start], P[end], t)
            p["lid"] = np.zeros(1)
            p["face"] = np.clip(p["face"], -0.02, 0.12)
            k.set(p)
            for o in k.eyes + k.lids:
                o.hide_render = True
            move = R.body_matrix(p) @ Matrix.Translation((0, 0, p["face"][0])) @ k.body_rest.inverted()
            row = {"t": t, "eyes": [dot(move @ e) for e in eyes_at]}
            r = K.PARAMS["eye_radius"]
            row["eye"] = dot(move @ (eyes_at[0] + Vector((r, 0, 0))))[0] - row["eyes"][0][0]
            bpy.context.view_layer.update()
            still(out / f"{name}-{i:02d}.png", False)
            if app:
                tile.matrix_world = places[app]
                bpy.context.view_layer.update()
                row["app"] = [dot(tile.matrix_world @ Vector(c)) for c in ((0, 0, 0), (0.5, 0, 0), (0, 0, 0.5))]
                still(out / f"{name}-{i:02d}-app.png", True)
            rows.append(row)
        meta["strips"][name] = {"from": start, "to": end, "frames": rows}
        known.write_text(json.dumps(meta, indent=1))


main()
