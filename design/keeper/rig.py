"""One Keeper that moves. The skin and its fur are built once, in a rest pose with the arms held out; every frame then
bends that same skin, so hairs keep their place and nothing flickers.

blender -b -P rig.py -- --stills idle,hug,listen,open        checks the bent skin against the approved pictures
"""
import math
import sys
import time
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix, Vector

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import keeper as K  # noqa: E402

N = 80
CURVES = ("left", "right", "tail")
REST_ARM = [(0.36, 0.0, 0.04), (0.57, -0.03, 0.02), (0.74, -0.06, 0.0), (0.88, -0.08, -0.01), (0.98, -0.09, -0.01)]


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3 - 2 * t)


def even(points):
    """The same curve as N points at equal distances."""
    p = np.array([tuple(v) for v in points])
    s = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
    t = np.linspace(0, s[-1], N)
    return np.stack([np.interp(t, s, p[:, i]) for i in range(3)], 1)


def frames_of(curve):
    return np.array([[tuple(a) for a in f] for f in K.parallel_transport_frames([Vector(p) for p in curve])])


def pose(name):
    """A pose as plain numbers that can be mixed: curves in body space, body place, face shift."""
    cfg = K.PARAMS["poses"][name]
    one = Matrix.Identity(4)
    body = K.body_matrix_from_pose(cfg)
    arms = K.get_arm_curves(cfg, body)          # sleep keeps its paws above the floor in world space
    tail = K.get_tail_curve(cfg, body)[0]
    back = body.inverted()
    return {
        "left": even([back @ p for p in arms[0][0]]), "right": even([back @ p for p in arms[1][0]]),
        "tail": even([back @ p for p in tail]),
        "pos": np.array(cfg["body_pos"], float), "rot": np.array(cfg["body_rot_deg"], float),
        "scale": np.array(cfg["body_scale"], float), "face": np.array([cfg["muzzle_z_offset"]], float),
        "lid": np.array([1.0 if cfg["eyes_closed"] else 0.0]), "look": np.array(cfg["gaze_offset_deg"], float), "hop": np.zeros(1),
    }


def mix(a, b, t):
    """t is one number, or a number per part: {"tail": 0.4, "all": 0.7}."""
    at = t if isinstance(t, dict) else {"all": t}
    return {k: a[k] + (b[k] - a[k]) * at.get(k, at.get("all", 0.0)) for k in a}


def body_matrix(p):
    return K.body_matrix_from_pose({"body_pos": p["pos"], "body_rot_deg": p["rot"], "body_scale": p["scale"]})


def shape(x, arm, radius, k=0.10):
    """How far a point is outside "body joined softly with one arm" (body space, 0 = on the surface)."""
    P = K.PARAMS
    q = ((np.abs(x[:, 0]) / (P["body_w"] / 2)) ** 2.75 + (np.abs(x[:, 1]) / (P["body_d"] / 2)) ** 2.75
         + (np.abs(x[:, 2]) / (P["body_h"] / 2)) ** 2.75) ** (1 / 2.75)
    torso = (q - 1) * 0.5
    d = np.sqrt(((x[:, None] - arm[None]) ** 2).sum(2)) - radius[None]
    limb = d.min(1)
    h = np.clip(0.5 + 0.5 * (torso - limb) / k, 0, 1)
    return torso + (limb - torso) * h - k * h * (1 - h)


def snap_to(x, arm, radius, want, amount):
    """Moves points along the slope until each is as far outside the shape as it was in the rest pose."""
    x = x.copy()
    e = 0.004
    for _ in range(5):
        f = shape(x, arm, radius)
        g = np.stack([(shape(x + np.eye(3)[i] * e, arm, radius) - f) / e for i in range(3)], 1)
        step = ((want - f) / np.maximum((g * g).sum(1), 0.25))[:, None] * g
        size = np.linalg.norm(step, axis=1, keepdims=True)
        x += step * np.minimum(1, 0.06 / np.maximum(size, 1e-9)) * amount[:, None]
    return x


class Keeper:
    def __init__(self, extra=()):
        bpy.ops.wm.read_factory_settings(use_empty=True)
        rest = dict(K.PARAMS["poses"]["open"], body_pos=(0, 0, 0.605), body_rot_deg=(0, 0, 0), body_scale=(1, 1, 1),
                    muzzle_z_offset=0.0, happy_smile=False, gaze_offset_deg=(0, 0))
        plain = K.get_arm_curves

        def arms(cfg, mat):
            r = [K.PARAMS[k] for k in ("shoulder_flare_radius", "arm_radius_shoulder", "arm_radius_mid",
                                       "arm_radius_wrist", "arm_radius_paw")]
            return [K.catmull_rom_chain([mat @ Vector((side * x, y, z)) for x, y, z in REST_ARM], r,
                                        K.PARAMS["arm_curve_steps"]) for side in (-1.0, 1.0)]
        K.get_arm_curves = arms
        self.body_rest = K.body_matrix_from_pose(rest)
        eye, felt = K.make_eye_material(), K.make_felt_detail_material("Felt", K.PARAMS["color_keyhole"])
        self.skin, meta = K.build_unified_body(rest, self.body_rest, K.make_plush_skin_material(), K.make_fur_hair_material())
        self.eyes = K.build_eyes(self.skin, rest, self.body_rest, eye, felt)
        self.lids = K.build_eyes(self.skin, dict(rest, eyes_closed=True), self.body_rest, eye, felt)
        self.mouth = K.build_keyhole_nose_mouth(self.skin, rest, self.body_rest, felt)
        K.get_arm_curves = plain
        self.place = {o: o.matrix_world.copy() for o in self.eyes + self.lids + self.mouth}

        me = self.skin.data
        co = np.empty(len(me.vertices) * 3)
        me.vertices.foreach_get("co", co)
        self.world = co.reshape(-1, 3)
        inv = np.array(self.body_rest.inverted())
        self.local = self.world @ inv[:3, :3].T + inv[:3, 3]
        self._bind(meta, inv)
        self.skin.shape_key_add(name="rest")
        self.key = self.skin.shape_key_add(name="now")
        self.key.value = 1.0
        K.attach_plush_fur(self.skin, me.materials[1])

    def _bind(self, meta, inv):
        def to_local(pts):
            return even([Vector(p) for p in np.array([tuple(v) for v in pts]) @ inv[:3, :3].T + inv[:3, 3]])
        curves = {"left": to_local(meta["arm_curves"][0][0]), "right": to_local(meta["arm_curves"][1][0]),
                  "tail": to_local(meta["tail_pts"])}
        P = K.PARAMS
        core = ((np.abs(self.local[:, 0]) / (P["body_w"] / 2)) ** 2.6 + (np.abs(self.local[:, 1]) / (P["body_d"] / 2)) ** 2.6
                + (np.abs(self.local[:, 2]) / (P["body_h"] / 2)) ** 2.6) ** (1 / 2.6)
        self.bind, left = {}, np.ones(len(self.local))
        for name, c in curves.items():
            d = np.linalg.norm(self.local[:, None] - c[None], axis=2)
            i = d.argmin(1)
            near, s = d[np.arange(len(i)), i], i / (N - 1)
            f = frames_of(c)[i]
            off = np.einsum("nij,nj->ni", f, self.local - c[i])
            r = P["tail_radius"] if name == "tail" else P["arm_radius_shoulder"]
            w = smooth(2.2 * r, 1.35 * r, near) * smooth(0.90, 1.06, core)
            w = w * (smooth(0.03, 0.14, s) if name == "tail" else smooth(0.02, 0.36, s))
            self.bind[name] = (i, off, w)
        self.joint = {}
        for name in ("left", "right"):
            c = curves[name]
            t = np.linspace(0, 1, 5)
            rad = np.interp(np.linspace(0, 1, N), t, [P[k] for k in ("shoulder_flare_radius", "arm_radius_shoulder",
                            "arm_radius_mid", "arm_radius_wrist", "arm_radius_paw")])
            i, _, _ = self.bind[name]
            d = np.linalg.norm(self.local - c[i], axis=1)
            side = np.sign(self.local[:, 0]) == (-1 if name == "left" else 1)
            a = smooth(0.52, 0.40, d) * smooth(0.75, 0.50, i / (N - 1)) * side * (self.bind["tail"][2] < 0.01) * smooth(-0.42, -0.34, self.local[:, 2])
            ids = np.nonzero(a > 0.001)[0]
            self.joint[name] = (ids, a[ids], rad, shape(self.local[ids], c, rad))
        total = sum(b[2] for b in self.bind.values())
        over = np.maximum(total, 1.0)
        self.bind = {k: (i, o, w / over) for k, (i, o, w) in self.bind.items()}
        self.on_body = 1 - total / over
        z, y = self.local[:, 2], self.local[:, 1]
        feet = np.array([tuple(c) for c in meta["foot_centers"]])
        fd = np.min(np.linalg.norm(self.world[:, None] - feet[None], axis=2), axis=1)
        self.foot = smooth(P["foot_ry"] * 1.9, P["foot_ry"] * 1.05, fd) * smooth(0.26, 0.12, self.world[:, 2])
        mz = P["muzzle_center_z"]
        self.face = smooth(-0.10, -0.26, y) * np.exp(-((self.local[:, 0] / 0.42) ** 4)) * np.exp(-(((z - mz - 0.05) / 0.36) ** 4))

    def set(self, p):
        """Bends the skin into a pose made of numbers."""
        out = self.local.copy()
        out[:, 2] += self.face * p["face"][0]
        out *= self.on_body[:, None]
        for name in CURVES:
            i, off, w = self.bind[name]
            c = p[name]
            at = c[i] + np.einsum("nij,ni->nj", frames_of(c)[i], off)
            out += at * w[:, None]
        for name, (ids, amount, rad, want) in self.joint.items():
            out[ids] = snap_to(out[ids], p[name], rad, want, amount)
        m = body_matrix(p)
        a = np.array(m)
        out = out @ a[:3, :3].T + a[:3, 3]
        ground = self.world + np.array([p["pos"][0] * 0.9, p["pos"][1] * 0.9, p["hop"][0]])
        out += (ground - out) * self.foot[:, None]
        self.key.data.foreach_set("co", out.ravel())
        self.skin.data.update()
        move = m @ Matrix.Translation((0, 0, p["face"][0])) @ self.body_rest.inverted()
        lid = float(p["lid"][0])
        for o in self.eyes:
            o.hide_render = lid > 0.85
            at = self.place[o]
            squash = Matrix.Translation(at.translation) @ Matrix.Diagonal((1, 1, max(0.12, 1 - lid), 1)) @ Matrix.Translation(-at.translation)
            o.matrix_world = move @ squash @ at
        for o in self.lids:
            o.hide_render = lid <= 0.85
            o.matrix_world = move @ self.place[o]
        for o in self.mouth:
            o.matrix_world = move @ self.place[o]


def studio(size, samples):
    """The approved light with a camera that never moves."""
    cam = bpy.data.objects.new("Camera", bpy.data.cameras.new("Camera"))
    bpy.context.collection.objects.link(cam)
    bpy.context.scene.camera = cam
    target = Vector((0.0, 0.0, 0.92))
    cam.data.lens, cam.data.sensor_width = 95.0, 36.0
    cam.location = target + Vector((0.0, -7.9, 0.75))
    cam.rotation_euler = (target - cam.location).to_track_quat("-Z", "Y").to_euler()
    K.setup_world_and_lighting(Vector((0, 0, 0.85)), None)
    K.configure_cycles_render(size, samples, HERE / "out" / "x.png", None, "auto")
    bpy.context.scene.render.use_persistent_data = True


def snap(path):
    t = time.perf_counter()
    bpy.context.scene.render.filepath = str(path)
    bpy.ops.render.render(write_still=True)
    print(f"[rig] {Path(path).name} {time.perf_counter() - t:.1f}s", flush=True)


if __name__ == "__main__":
    a = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    if "--stills" in a:
        k = Keeper()
        studio(640, 64)
        for name in a[a.index("--stills") + 1].split(","):
            if name.startswith("mix:"):                      # mix:idle:hug:0.5
                _, x, y, t = name.split(":")
                k.set(mix(pose(x), pose(y), float(t)))
            else:
                k.set(pose(name))
            snap(HERE / "out" / f"rig-{name.replace(':', '-')}.png")
