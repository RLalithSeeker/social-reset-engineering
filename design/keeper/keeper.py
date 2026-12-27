"""The Keeper — procedural 3D plush padlock mascot renderer for Blender 5.x (background mode).

Run:
    "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b -P keeper.py -- --pose idle --size 768 --samples 96

Poses: idle, hug, listen, sleep, open (or 'all' to render every pose sequentially).
Outputs transparent RGBA PNGs to out/<pose>.png.
"""

from __future__ import annotations

import argparse
import math
import os
import sys
import time
from pathlib import Path

import bmesh
import bpy
from mathutils import Euler, Matrix, Vector

# =============================================================================
# MASTER LOOK & GEOMETRY TABLE (every number that shapes the look lives here)
# =============================================================================
PARAMS = {
    # --- Palette (sRGB hex, converted to linear in code) ---
    "color_body_base": "#E0202A",       # warm red-orange plush midtone
    "color_body_light": "#EC3238",      # warm peach-orange plush highlights / tips
    "color_body_deep": "#B8141F",       # deep crimson-red roots / paw tips / crevices
    "color_cream": "#FFF6EC",           # muzzle velvet & tail cream stripes
    "color_plum": "#4A1226",            # tail dark plum stripes
    "color_cheek": "#FF9AA6",           # faint pink cheek blush
    "color_eye": "#050304",             # glossy near-black safety eyes (no white)
    "color_keyhole": "#2C0B18",         # dark plum-charcoal felt keyhole & sleep curves
    "color_tile": "#7B5CF0",            # plain violet app tile
    "color_world": "#FAF2EB",           # soft warm studio ambient fill
    "color_key_light": "#FFFCFA",       # big upper-left softbox daylight
    "color_bounce_light": "#FFE3E0",    # warm tabletop bounce from below
    "color_rim_light": "#FFF1EE",       # thin back-right fur edge glow
    "color_fill_light": "#F5EEF8",      # gentle cool-neutral shadow fill
    "color_ground_bounce": "#F5EFE8",   # shadow catcher subtle warm bounce albedo

    # --- Torso Cushion Proportions (1.00 = body height) ---
    "body_w": 1.10,                     # a little wider than tall
    "body_h": 1.00,
    "body_d": 0.80,                     # soft cushion depth
    "body_super_xy": 2.75,              # rounded-rectangle cushion corner roundness (XY)
    "body_super_z": 2.85,               # rounded-rectangle cushion corner roundness (Z)
    "body_belly_sag_w": 0.065,          # lower belly plush fullness (width)
    "body_belly_sag_d": 0.060,          # lower belly plush fullness (front)
    "body_crown_taper": 0.055,          # gentle upper shoulder/head rounding
    "body_u_segs": 56,
    "body_v_segs": 40,
    "foot_lift_standing": 0.105,        # torso bottom clearance above Z=0 when standing

    # --- Low Velvet Muzzle Bump & Sunken Eye Dimples (in body-local space) ---
    "muzzle_center_z": -0.075,          # slightly below middle of body
    "muzzle_rx": 0.165,                 # cream muzzle half-width
    "muzzle_rz": 0.118,                 # cream muzzle half-height
    "muzzle_bump_depth": 0.058,         # low soft pillow bump protruding in -Y
    "muzzle_color_feather": 0.042,      # soft plush transition from cream to red-orange
    "eye_dx": 0.172,                    # close-set eyes
    "eye_dz_from_muzzle": 0.118,        # slightly above muzzle center
    "eye_socket_radius": 0.082,         # soft sunken dimple radius around each eye
    "eye_socket_depth": 0.022,          # subtle indentation in fur/skin
    "cheek_dx": 0.285,                  # faint pink cheek horizontal offset
    "cheek_dz_from_muzzle": 0.0,      # just below/outside eyes
    "cheek_rx": 0.088,
    "cheek_rz": 0.058,
    "cheek_strength": 0.0,             # faint, warm blush (not heavy circles)

    # --- Arms, Shoulders, Paws, Finger Dents & Feet ---
    "arm_ring_segs": 24,
    "arm_curve_steps": 28,
    "shoulder_flare_radius": 0.19,     # thick sloped shoulder junction inside torso
    "arm_radius_shoulder": 0.150,       # thick at shoulder
    "arm_radius_mid": 0.118,            # chubby forearm
    "arm_radius_wrist": 0.104,          # slightly slimmer at wrist
    "arm_radius_paw": 0.118,            # round chubby paw end (same skin, no glove)
    "paw_palm_flatten": 0.84,           # subtle natural plush paw flattening
    "paw_darken_start": 0.62,           # smooth darkening begins along last ~38% of arm
    "paw_darken_strength": 0.42,        # slightly darker fur on paws (no colour edge)
    "finger_dent_count": 2,             # at most two soft finger dents
    "finger_dent_depth": 0.013,         # subtle soft plush crease
    "finger_dent_width": 0.028,
    "foot_rx": 0.145,                   # stubby plump feet
    "foot_ry": 0.175,
    "foot_rz": 0.118,
    "foot_dx": 0.275,
    "foot_y": -0.065,
    "foot_darken_strength": 0.36,

    # --- Tail / Padlock Shackle ---
    "tail_radius": 0.116,               # diameter ~0.232 = 20% of body width (1/5)
    "tail_ring_segs": 26,
    "tail_curve_steps": 68,
    "tail_root_flare": 1.32,            # gentle root swell where ends sink into head
    "tail_stripe_bands": 9.3,           # bold alternating cream & dark plum bands
    "tail_stripe_softness": 0.11,       # plush-fur stripe transition softness
    "tail_root_blend": 0.02,            # smooth blend into red-orange head fur at ends
    "tail_arch_x": 0.37,                # shackle arch half-width
    "tail_arch_y": 0.44,                # grows from back of head (+Y)
    "tail_arch_peak_z": 1.15,           # local Z peak above torso center -> clear hole at 64px

    # --- Face Geometry (Eyes, Sleep Eyelids, Keyhole Nose-Mouth) ---
    "eye_radius": 0.054,                # small glossy near-black eyes
    "eye_depth_scale": 0.78,            # slightly flattened resin safety-eye dome
    "eye_sink_offset": 0.012,           # nestled slightly into the sunken socket
    "eye_roughness": 0.045,             # crisp single soft highlight
    "eye_coat_weight": 0.25,
    "eye_coat_roughness": 0.02,
    "sleep_eye_width": 0.088,           # soft embroidered closed-eye curve width
    "sleep_eye_dip": 0.024,             # gentle happy downward U-arc depth
    "sleep_eye_thickness": 0.0085,
    "keyhole_circle_r": 0.036,          # top circle = cute nose
    "keyhole_slot_top_w": 0.020,        # upper slot half-width
    "keyhole_slot_bot_w": 0.031,        # flared lower keyhole half-width
    "keyhole_slot_h": 0.066,            # vertical keyhole drop
    "keyhole_smile_w": 0.056,           # subtle friendly mouth curve from keyhole bottom
    "keyhole_smile_lift": 0.014,        # gentle upturned smile ends
    "keyhole_smile_lift_happy": 0.022,  # happier curve for 'open' pose
    "keyhole_thickness": 0.010,         # soft felt appliqué relief on cream muzzle
    "keyhole_bevel": 0.004,

    # --- Rounded-Square Violet App Tile (hug & sleep) ---
    "tile_width_ratio": 0.38,           # 38% of body width
    "tile_thickness": 0.108,
    "tile_corner_radius": 0.095,        # soft iOS/app-icon rounded corners
    "tile_edge_bevel": 0.026,           # rounded front/back edges
    "tile_roughness": 0.34,
    "tile_coat_weight": 0.10,
    "hug_belly_squish_depth": 0.032,    # plush belly slightly yields behind hugged tile
    "hug_contact_fur_scale": 0.42,      # fur compresses/bends slightly at tile contact

    # --- Single-Skin Voxel Remesh & Smoothing ---
    "remesh_voxel_size": 0.0115,        # crisp enough for finger dents & armpits, fast
    "smooth_factor": 0.50,
    "smooth_iterations": 12,

    # --- Plush Fur (Particle Hair < 250k strands with children for 6 GB VRAM) ---
    "fur_parent_count": 80000,           # 4200 * 46 = 193,200 total strands (< 250k)
    "fur_children_render": 9,
    "fur_children_viewport": 8,
    "fur_matte": 1.0,           # 0 = shiny hair, 1 = matte fluff
    "fur_length": 0.042,                # 4.4% of body height (spec: 3-5%)
    "fur_hair_step": 5,                 # 5 segments per strand for soft curve
    "fur_render_step": 3,               # 2^3 = 8 smooth curve subdivisions
    "fur_root_radius": 0.22,            # * 0.01 radius_scale = 2.7 mm soft plush fiber
    "fur_tip_radius": 0.075,            # fine downy tip (soft outline, never spiky)
    "fur_radius_scale": 0.01,
    "fur_shape": -0.22,                 # slightly full shaft, soft taper at tip
    "fur_normal_factor": 0.90,
    "fur_comb_down_z": -0.34,           # combed gently downward
    "fur_length_random": 0.08,          # subtle organic random length
    "fur_clump_factor": 0.0,           # slight plush clumping (low so never spiky)
    "fur_clump_shape": -0.32,
    "fur_roughness_1": 0.007,           # uniform plush softness
    "fur_roughness_1_size": 0.11,
    "fur_roughness_2": 0.0,           # random downy silhouette fuzz
    "fur_roughness_endpoint": 0.010,    # soft non-spiky outline tips
    "fur_roughness_end_shape": 1.4,
    "fur_kink_amplitude": 0.007,       # very gentle plush curl
    "fur_kink_frequency": 1.35,
    "fur_kink_flat": 0.35,
    "fur_bsdf_roughness": 0.6,         # spec: Principled Hair, roughness ~0.45
    "fur_bsdf_radial_roughness": 0.58,  # soft matte plush scatter across fiber
    "fur_bsdf_coat": 0.0,               # no plastic shine
    "fur_bsdf_ior": 1.04,
    "fur_bsdf_random_color": 0.0,
    "fur_bsdf_random_roughness": 0.0,
    "fur_root_darken": 1.0,            # subtle warmer-deeper roots via HairInfo Intercept
    "fur_tip_lighten": 0.04,            # warm glowing tips via HairInfo Intercept
    "fur_muzzle_density": 1.0,         # thinner on muzzle
    "fur_muzzle_length": 0.4,          # short velvet on muzzle
    "fur_face_density": 1.0,           # slightly thinner across face center
    "fur_face_length": 0.7,            # neat short fur framing face
    "fur_eye_clear_radius": 0.064,      # zero hair inside eyes
    "fur_eye_collar_radius": 0.09,     # soft frame around eyes
    "fur_keyhole_clear_margin": 0.012,  # zero hair poking through keyhole
    "skin_roughness": 0.88,             # velvet under-skin material
    "skin_sheen_weight": 0.0,
    "skin_sheen_roughness": 0.48,

    # --- Studio Lighting & Shadow Catcher ---
    "world_strength": 0.72,
    "key_pos": (-2.35, -2.55, 2.85),    # big soft key from upper left
    "key_size": 2.8,
    "key_energy": 265.0,
    "bounce_pos": (0.15, -1.65, -0.78), # warm bounce from below
    "bounce_size_x": 3.4,
    "bounce_size_y": 2.6,
    "bounce_energy": 58.0,
    "rim_pos": (2.15, 2.05, 1.95),      # thin rim from behind right for fur glow
    "rim_size_x": 0.46,
    "rim_size_y": 2.35,
    "rim_energy": 80.0,
    "fill_pos": (2.55, -2.05, 1.15),    # gentle right fill (glossy off -> 1 eye highlight)
    "fill_size": 3.2,
    "fill_energy": 60.0,
    "shadow_catcher_size": 12.0,

    # --- Camera & Framing ---
    "camera_lens_mm": 95.0,             # long lens (>= 85 mm)
    "camera_sensor_mm": 36.0,
    "camera_elevation_deg": 7.5,        # slightly above eye level
    "camera_margin": 0.08,              # 8% margin around whole character
    "camera_fur_pad": 0.052,            # account for plush fur halo in bbox framing
    "camera_shadow_pad_z": 0.035,       # tiny floor shadow breathing room

    # --- Cycles & Color Management ---
    "view_transform": "Standard",
    "view_looks": ("AgX - Punchy", "AgX - Medium High Contrast", "None"),
    "exposure": 0.06,
    "max_bounces": 8,
    "diffuse_bounces": 4,
    "glossy_bounces": 4,
    "transmission_bounces": 4,
    "transparent_max_bounces": 10,
    "sample_clamp_indirect": 8.0,
    "adaptive_threshold": 0.015,

    # --- Per-Pose Definitions ---
    "poses": {
        "idle": {
            "body_pos": (0.0, 0.0, 0.605),
            "body_rot_deg": (0.0, 0.0, 0.0),
            "body_scale": (1.0, 1.0, 1.0),
            "muzzle_z_offset": 0.0,
            "eyes_closed": False,
            "gaze_offset_deg": (0.0, 0.0),
            "happy_smile": False,
            "tile": None,
            "tail_mode": "closed",
            "arm_mode": "idle",
            "feet_mode": "standing",
        },
        "hug": {
            "body_pos": (0.0, 0.0, 0.605),
            "body_rot_deg": (2.0, 0.0, 0.0),
            "body_scale": (1.0, 1.0, 1.0),
            "muzzle_z_offset": 0.115,   # peering sweetly above the hugged tile
            "eyes_closed": False,
            "gaze_offset_deg": (0.0, 0.0),
            "happy_smile": False,
            "tile": {
                "pos": (0.0, -0.445, 0.262),
                "rot_deg": (-8.0, 0.0, 0.0),
            },
            "tail_mode": "closed",
            "arm_mode": "hug",
            "feet_mode": "standing",
        },
        "listen": {
            "body_pos": (0.0, 0.0, 0.605),
            "body_rot_deg": (5.5, 11.5, 8.5),  # tilted & glancing down to the right
            "body_scale": (1.0, 1.0, 1.0),
            "muzzle_z_offset": 0.0,
            "eyes_closed": False,
            "gaze_offset_deg": (10.0, 14.0),   # subtle down-right eye aim
            "happy_smile": False,
            "tile": None,
            "tail_mode": "listen",
            "arm_mode": "listen",
            "feet_mode": "standing",
        },
        "sleep": {
            "body_pos": (-0.12, 0.02, 0.455),
            "body_rot_deg": (5.0, -4.0, -3.0),
            "body_scale": (1.06, 1.04, 0.88),  # sitting low and cozy
            "muzzle_z_offset": -0.015,
            "eyes_closed": True,               # two soft embroidered curves
            "gaze_offset_deg": (0.0, 0.0),
            "happy_smile": False,
            "tile": {
                "pos": (0.95, 0.02, 0.265),
                "rot_deg": (-10.0, 0.0, -10.0), # resting nearly flat beside body
            },
            "tail_mode": "sleep_curl",
            "arm_mode": "sleep",
            "feet_mode": "sitting",
        },
        "open": {
            "body_pos": (0.0, 0.0, 0.615),
            "body_rot_deg": (-2.5, -2.0, 0.0), # cheerful slight lift
            "body_scale": (1.0, 1.0, 1.02),
            "muzzle_z_offset": 0.015,
            "eyes_closed": False,
            "gaze_offset_deg": (-4.0, 0.0),
            "happy_smile": True,
            "tile": None,
            "tail_mode": "open",
            "arm_mode": "open",
            "feet_mode": "standing",
        },
    },
}


# =============================================================================
# COLOR, MATH & BLENDER 5.x SAFE API HELPERS
# =============================================================================
def srgb_to_linear_channel(c: float) -> float:
    if c <= 0.04045:
        return c / 12.92
    return ((c + 0.055) / 1.055) ** 2.4


def hex_to_linear(hex_str: str, alpha: float = 1.0) -> tuple[float, float, float, float]:
    h = hex_str.lstrip("#")
    r = srgb_to_linear_channel(int(h[0:2], 16) / 255.0)
    g = srgb_to_linear_channel(int(h[2:4], 16) / 255.0)
    b = srgb_to_linear_channel(int(h[4:6], 16) / 255.0)
    return (r, g, b, alpha)


def lerp_rgba(
    a: tuple[float, float, float, float],
    b: tuple[float, float, float, float],
    t: float,
) -> tuple[float, float, float, float]:
    t = max(0.0, min(1.0, t))
    return (
        a[0] + (b[0] - a[0]) * t,
        a[1] + (b[1] - a[1]) * t,
        a[2] + (b[2] - a[2]) * t,
        a[3] + (b[3] - a[3]) * t,
    )


def smoothstep(edge0: float, edge1: float, x: float) -> float:
    if abs(edge1 - edge0) < 1e-8:
        return 1.0 if x >= edge1 else 0.0
    t = max(0.0, min(1.0, (x - edge0) / (edge1 - edge0)))
    return t * t * (3.0 - 2.0 * t)


def clamp(v: float, lo: float, hi: float) -> float:
    return max(lo, min(hi, v))


def set_attr(obj, prop: str, value) -> bool:
    if hasattr(obj, prop):
        try:
            setattr(obj, prop, value)
            return True
        except (AttributeError, TypeError, ValueError):
            return False
    return False


def set_enum_if_exists(obj, prop: str, candidates: tuple[str, ...]) -> str | None:
    if not hasattr(obj, prop):
        return None
    for cand in candidates:
        try:
            setattr(obj, prop, cand)
            return cand
        except (TypeError, ValueError):
            continue
    return None


def ensure_node_tree(datablock):
    if getattr(datablock, "node_tree", None) is None and hasattr(datablock, "use_nodes"):
        datablock.use_nodes = True
    return datablock.node_tree


def find_socket(sockets, name: str, sock_type: str | None = None):
    for sock in sockets:
        if sock.name == name and (sock_type is None or sock.type == sock_type):
            return sock
    for sock in sockets:
        if sock.name == name:
            return sock
    return None


def set_socket(node, names: str | tuple[str, ...], value, sock_type: str | None = None) -> bool:
    if isinstance(names, str):
        names = (names,)
    for name in names:
        sock = find_socket(node.inputs, name, sock_type)
        if sock is None:
            continue
        try:
            cur = sock.default_value
            if hasattr(cur, "__len__") and not isinstance(value, (tuple, list)):
                n = len(cur)
                if n == 4:
                    sock.default_value = (float(value), float(value), float(value), 1.0)
                else:
                    sock.default_value = tuple(float(value) for _ in range(n))
            elif not hasattr(cur, "__len__") and isinstance(value, (tuple, list)):
                sock.default_value = float(value[0])
            else:
                sock.default_value = value
            return True
        except (TypeError, ValueError):
            continue
    return False


def set_smooth_shading(mesh: bpy.types.Mesh) -> None:
    if len(mesh.polygons) > 0:
        mesh.polygons.foreach_set("use_smooth", [True] * len(mesh.polygons))
    mesh.update()


def catmull_rom_chain(
    ctrl_pts: list[Vector],
    ctrl_radii: list[float],
    samples: int,
) -> tuple[list[Vector], list[float], list[float]]:
    """Sample a C1 Catmull-Rom curve through ctrl_pts with matching radii and normalized arc length."""
    n = len(ctrl_pts)
    assert n >= 2 and len(ctrl_radii) == n
    ext_p = [ctrl_pts[0] + (ctrl_pts[0] - ctrl_pts[1])] + list(ctrl_pts) + [
        ctrl_pts[-1] + (ctrl_pts[-1] - ctrl_pts[-2])
    ]
    ext_r = [ctrl_radii[0]] + list(ctrl_radii) + [ctrl_radii[-1]]

    pts: list[Vector] = []
    rads: list[float] = []
    segs = n - 1
    for i in range(samples):
        u = i / float(samples - 1)
        s = u * segs
        idx = min(int(math.floor(s)), segs - 1)
        t = s - idx
        p0, p1, p2, p3 = ext_p[idx], ext_p[idx + 1], ext_p[idx + 2], ext_p[idx + 3]
        r0, r1, r2, r3 = ext_r[idx], ext_r[idx + 1], ext_r[idx + 2], ext_r[idx + 3]
        t2 = t * t
        t3 = t2 * t
        p = 0.5 * (
            (2.0 * p1)
            + (-p0 + p2) * t
            + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2
            + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3
        )
        r = 0.5 * (
            (2.0 * r1)
            + (-r0 + r2) * t
            + (2.0 * r0 - 5.0 * r1 + 4.0 * r2 - r3) * t2
            + (-r0 + 3.0 * r1 - 3.0 * r2 + r3) * t3
        )
        pts.append(p)
        rads.append(max(0.01, r))

    arc = [0.0]
    for i in range(1, len(pts)):
        arc.append(arc[-1] + (pts[i] - pts[i - 1]).length)
    total = max(arc[-1], 1e-6)
    s_norm = [a / total for a in arc]
    return pts, rads, s_norm


def parallel_transport_frames(pts: list[Vector]) -> list[tuple[Vector, Vector, Vector]]:
    """Compute twist-free (tangent, normal, binormal) frames along a 3D polyline."""
    n = len(pts)
    tangents: list[Vector] = []
    for i in range(n):
        if i == 0:
            t = pts[1] - pts[0]
        elif i == n - 1:
            t = pts[-1] - pts[-2]
        else:
            t = pts[i + 1] - pts[i - 1]
        if t.length < 1e-8:
            t = Vector((0.0, 0.0, 1.0))
        tangents.append(t.normalized())

    ref = Vector((0.0, -1.0, 0.0))
    if abs(tangents[0].dot(ref)) > 0.9:
        ref = Vector((1.0, 0.0, 0.0))
    normal = (ref - tangents[0] * tangents[0].dot(ref)).normalized()
    binormal = tangents[0].cross(normal).normalized()

    frames = [(tangents[0], normal, binormal)]
    for i in range(1, n):
        t_prev = tangents[i - 1]
        t_cur = tangents[i]
        axis = t_prev.cross(t_cur)
        if axis.length > 1e-7:
            angle = math.acos(clamp(t_prev.dot(t_cur), -1.0, 1.0))
            rot = Matrix.Rotation(angle, 3, axis.normalized())
            normal = (rot @ normal).normalized()
        normal = (normal - t_cur * t_cur.dot(normal)).normalized()
        binormal = t_cur.cross(normal).normalized()
        frames.append((t_cur, normal, binormal))
    return frames


def nearest_polyline_info(
    p: Vector,
    pts: list[Vector],
    s_norm: list[float],
) -> tuple[float, float, int]:
    """Return (min_distance, arc_param_s, segment_index) from point p to polyline."""
    best_d2 = 1e18
    best_s = 0.0
    best_i = 0
    for i in range(len(pts) - 1):
        a = pts[i]
        b = pts[i + 1]
        ab = b - a
        ab_len2 = ab.length_squared
        if ab_len2 < 1e-12:
            t = 0.0
            proj = a
        else:
            t = clamp((p - a).dot(ab) / ab_len2, 0.0, 1.0)
            proj = a + ab * t
        d2 = (p - proj).length_squared
        if d2 < best_d2:
            best_d2 = d2
            best_s = s_norm[i] + (s_norm[i + 1] - s_norm[i]) * t
            best_i = i
    return math.sqrt(best_d2), best_s, best_i


def body_matrix_from_pose(pose_cfg: dict) -> Matrix:
    pos = Vector(pose_cfg["body_pos"])
    rot_deg = pose_cfg["body_rot_deg"]
    rot = Euler(
        (math.radians(rot_deg[0]), math.radians(rot_deg[1]), math.radians(rot_deg[2])),
        "XYZ",
    ).to_matrix().to_4x4()
    sc = pose_cfg["body_scale"]
    scale_m = Matrix.Diagonal((sc[0], sc[1], sc[2], 1.0))
    return Matrix.Translation(pos) @ rot @ scale_m


# =============================================================================
# GEOMETRY BUILDERS (ONE CONTINUOUS SKIN: BODY + ARMS + FEET + TAIL)
# =============================================================================
def add_torso_cushion(bm: bmesh.types.BMesh, body_mat: Matrix, pose_cfg: dict) -> None:
    """Build parametric super-ellipsoid padlock cushion with muzzle bump & sunken eye sockets."""
    hx = PARAMS["body_w"] * 0.5
    hy = PARAMS["body_d"] * 0.5
    hz = PARAMS["body_h"] * 0.5
    p_xy = PARAMS["body_super_xy"]
    p_z = PARAMS["body_super_z"]
    e1 = 2.0 / p_z
    e2 = 2.0 / p_xy

    u_segs = PARAMS["body_u_segs"]
    v_segs = PARAMS["body_v_segs"]

    muzzle_z = PARAMS["muzzle_center_z"] + pose_cfg["muzzle_z_offset"]
    eye_z = muzzle_z + PARAMS["eye_dz_from_muzzle"]
    eye_dx = PARAMS["eye_dx"]
    tile_cfg = pose_cfg.get("tile")
    inv_body = body_mat.inverted()
    tile_local_center = inv_body @ Vector(tile_cfg["pos"]) if tile_cfg else None

    def spow(val: float, exp: float) -> float:
        return math.copysign(abs(val) ** exp, val)

    def deform_local(pt: Vector) -> Vector:
        x, y, z = pt.x, pt.y, pt.z
        nz = clamp(z / hz, -1.0, 1.0)

        # Soft plush gravity fullness at lower belly, gentle crown taper at top
        belly_w = 1.0 + PARAMS["body_belly_sag_w"] * math.exp(-((nz + 0.42) / 0.55) ** 2)
        crown_w = 1.0 - PARAMS["body_crown_taper"] * smoothstep(0.20, 1.0, nz)
        x *= belly_w * crown_w

        if y < 0.0:
            belly_d = 1.0 + PARAMS["body_belly_sag_d"] * math.exp(-((nz + 0.30) / 0.52) ** 2)
            y *= belly_d

        # Front-face sculpted softness (only on -Y front side)
        if y < -0.05:
            front_mask = smoothstep(-0.08, -0.26, y)

            # Low velvety muzzle pillow bump
            mx = x / PARAMS["muzzle_rx"]
            mz = (z - muzzle_z) / PARAMS["muzzle_rz"]
            mr2 = mx * mx + mz * mz
            if mr2 < 2.2:
                bump = PARAMS["muzzle_bump_depth"] * math.exp(-1.45 * mr2) * front_mask
                y -= bump

            # Subtle sunken eye sockets (keeps glossy eyes nestled in plush fur)
            if not pose_cfg["eyes_closed"]:
                sr = PARAMS["eye_socket_radius"]
                for sx in (-1.0, 1.0):
                    dx = x - sx * eye_dx
                    dz = z - eye_z
                    d2 = (dx * dx + dz * dz) / (sr * sr)
                    if d2 < 2.5:
                        dimple = PARAMS["eye_socket_depth"] * math.exp(-1.6 * d2) * front_mask
                        y += dimple

            # Subtle plush belly indentation behind hugged violet tile
            if pose_cfg["arm_mode"] == "hug" and tile_local_center is not None:
                half_t = (PARAMS["body_w"] * PARAMS["tile_width_ratio"]) * 0.46
                tx = (x - tile_local_center.x) / half_t
                tz = (z - tile_local_center.z) / half_t
                tr2 = tx * tx + tz * tz
                if tr2 < 1.8:
                    squish = PARAMS["hug_belly_squish_depth"] * math.exp(-1.4 * tr2) * front_mask
                    y += squish

        return Vector((x, y, z))

    rings: list[list[bmesh.types.BMVert]] = []
    south_pt = body_mat @ deform_local(Vector((0.0, 0.0, -hz)))
    north_pt = body_mat @ deform_local(Vector((0.0, 0.0, hz)))
    v_south = bm.verts.new(south_pt)
    v_north = bm.verts.new(north_pt)

    for j in range(1, v_segs):
        phi = -0.5 * math.pi + math.pi * (j / float(v_segs))
        cphi = math.cos(phi)
        sphi = math.sin(phi)
        ring: list[bmesh.types.BMVert] = []
        for i in range(u_segs):
            theta = 2.0 * math.pi * (i / float(u_segs))
            ct = math.cos(theta)
            st = math.sin(theta)
            lx = hx * spow(cphi, e1) * spow(ct, e2)
            ly = hy * spow(cphi, e1) * spow(st, e2)
            lz = hz * spow(sphi, e1)
            wpt = body_mat @ deform_local(Vector((lx, ly, lz)))
            ring.append(bm.verts.new(wpt))
        rings.append(ring)

    # South pole cap
    first_ring = rings[0]
    for i in range(u_segs):
        ni = (i + 1) % u_segs
        bm.faces.new((v_south, first_ring[ni], first_ring[i]))

    # Quad strips
    for j in range(len(rings) - 1):
        r0 = rings[j]
        r1 = rings[j + 1]
        for i in range(u_segs):
            ni = (i + 1) % u_segs
            bm.faces.new((r0[i], r0[ni], r1[ni], r1[i]))

    # North pole cap
    last_ring = rings[-1]
    for i in range(u_segs):
        ni = (i + 1) % u_segs
        bm.faces.new((last_ring[i], last_ring[ni], v_north))


def add_swept_tube(
    bm: bmesh.types.BMesh,
    pts: list[Vector],
    rads: list[float],
    ring_segs: int,
    cap_start: bool = True,
    cap_end: bool = True,
    palm_flatten: float = 1.0,
    finger_dents: bool = False,
) -> None:
    """Build a closed smooth swept tube along 3D polyline with hemispherical caps & optional finger dents."""
    frames = parallel_transport_frames(pts)
    rings: list[list[bmesh.types.BMVert]] = []

    def add_cap_rings(center: Vector, axis_dir: Vector, n_vec: Vector, b_vec: Vector, r: float, is_end: bool):
        cap_steps = 5
        local_rings = []
        for step in range(1, cap_steps):
            ang = 0.5 * math.pi * (step / float(cap_steps))
            ring_r = r * math.cos(ang)
            axial = r * math.sin(ang) * (1.0 if is_end else -1.0)
            ring_verts = []
            for k in range(ring_segs):
                phi = 2.0 * math.pi * (k / float(ring_segs))
                c = math.cos(phi)
                s = math.sin(phi)
                local_n = c * ring_r * palm_flatten
                local_b = s * ring_r
                offset = axis_dir * axial + n_vec * local_n + b_vec * local_b

                # Up to two soft plush finger dents near the distal paw tip
                if finger_dents and is_end and step >= 1:
                    dent_amp = PARAMS["finger_dent_depth"] * math.sin(ang)
                    dent_w = PARAMS["finger_dent_width"]
                    # Two subtle creases dividing the round paw into 3 soft plush pads
                    for target_b in (-0.34 * r, 0.34 * r):
                        db = local_b - target_b
                        groove = math.exp(-((db / dent_w) ** 2))
                        offset -= axis_dir * (dent_amp * groove)
                        offset -= n_vec * (0.35 * dent_amp * groove * math.copysign(1.0, c if abs(c) > 0.05 else 1.0))

                ring_verts.append(bm.verts.new(center + offset))
            local_rings.append(ring_verts)
        pole = bm.verts.new(center + axis_dir * (r * (1.0 if is_end else -1.0)))
        return local_rings, pole

    start_cap_rings, start_pole = ([], None)
    if cap_start:
        t0, n0, b0 = frames[0]
        start_cap_rings, start_pole = add_cap_rings(pts[0], t0, n0, b0, rads[0], is_end=False)
        for rring in reversed(start_cap_rings):
            rings.append(rring)

    for idx, (pt, rad, (t_vec, n_vec, b_vec)) in enumerate(zip(pts, rads, frames)):
        u = idx / float(max(1, len(pts) - 1))
        flat = 1.0 + (palm_flatten - 1.0) * smoothstep(0.60, 1.0, u)
        ring = []
        for k in range(ring_segs):
            phi = 2.0 * math.pi * (k / float(ring_segs))
            c = math.cos(phi)
            s = math.sin(phi)
            offset = n_vec * (c * rad * flat) + b_vec * (s * rad)
            ring.append(bm.verts.new(pt + offset))
        rings.append(ring)

    end_cap_rings, end_pole = ([], None)
    if cap_end:
        te, ne, be = frames[-1]
        end_cap_rings, end_pole = add_cap_rings(pts[-1], te, ne, be, rads[-1], is_end=True)
        for rring in end_cap_rings:
            rings.append(rring)

    if start_pole is not None:
        r0 = rings[0]
        for k in range(ring_segs):
            nk = (k + 1) % ring_segs
            bm.faces.new((start_pole, r0[nk], r0[k]))

    for j in range(len(rings) - 1):
        r0 = rings[j]
        r1 = rings[j + 1]
        for k in range(ring_segs):
            nk = (k + 1) % ring_segs
            bm.faces.new((r0[k], r0[nk], r1[nk], r1[k]))

    if end_pole is not None:
        re = rings[-1]
        for k in range(ring_segs):
            nk = (k + 1) % ring_segs
            bm.faces.new((re[k], re[nk], end_pole))


def add_ellipsoid_part(
    bm: bmesh.types.BMesh,
    center: Vector,
    radii: tuple[float, float, float],
    rot_mat: Matrix,
    flatten_ground_z: float | None = None,
    u_segs: int = 24,
    v_segs: int = 16,
) -> None:
    """Add a smooth ellipsoid (e.g., shoulder fillet gusset or stubby plush foot)."""
    rx, ry, rz = radii
    rings: list[list[bmesh.types.BMVert]] = []

    def place(v_local: Vector) -> Vector:
        w = center + (rot_mat @ v_local)
        if flatten_ground_z is not None and w.z < flatten_ground_z:
            # Softly compress bottom onto the floor plane (no sharp crease)
            w.z = flatten_ground_z + 0.12 * (w.z - flatten_ground_z)
            w.z = max(flatten_ground_z, w.z)
        return w

    v_south = bm.verts.new(place(Vector((0.0, 0.0, -rz))))
    v_north = bm.verts.new(place(Vector((0.0, 0.0, rz))))

    for j in range(1, v_segs):
        phi = -0.5 * math.pi + math.pi * (j / float(v_segs))
        cphi = math.cos(phi)
        sphi = math.sin(phi)
        ring = []
        for i in range(u_segs):
            th = 2.0 * math.pi * (i / float(u_segs))
            lv = Vector((rx * cphi * math.cos(th), ry * cphi * math.sin(th), rz * sphi))
            ring.append(bm.verts.new(place(lv)))
        rings.append(ring)

    for i in range(u_segs):
        ni = (i + 1) % u_segs
        bm.faces.new((v_south, rings[0][ni], rings[0][i]))
    for j in range(len(rings) - 1):
        for i in range(u_segs):
            ni = (i + 1) % u_segs
            bm.faces.new((rings[j][i], rings[j][ni], rings[j + 1][ni], rings[j + 1][i]))
    for i in range(u_segs):
        ni = (i + 1) % u_segs
        bm.faces.new((rings[-1][i], rings[-1][ni], v_north))


def get_arm_curves(pose_cfg: dict, body_mat: Matrix) -> list[tuple[list[Vector], list[float], list[float]]]:
    """Return world-space (pts, rads, s_norm) for left and right chubby arms."""
    mode = pose_cfg["arm_mode"]
    r_sh_in = PARAMS["shoulder_flare_radius"]
    r_sh = PARAMS["arm_radius_shoulder"]
    r_mid = PARAMS["arm_radius_mid"]
    r_wr = PARAMS["arm_radius_wrist"]
    r_paw = PARAMS["arm_radius_paw"]
    steps = PARAMS["arm_curve_steps"]

    curves = []
    for side in (-1.0, 1.0):
        if mode == "idle":
            # Short arms that start halfway down and rest against the sides
            local_pts = [
                Vector((side * 0.36, 0.00, 0.02)),
                Vector((side * 0.55, -0.03, -0.03)),
                Vector((side * 0.665, -0.07, -0.13)),
                Vector((side * 0.70, -0.11, -0.24)),
                Vector((side * 0.695, -0.13, -0.29)),
            ]
            ctrl_r = [r_sh_in, r_sh, r_mid, r_wr, r_paw]
            w_pts = [body_mat @ p for p in local_pts]

        elif mode == "hug":
            # Elbows bent outwards; forearms wrap forward so paws press firmly onto the violet tile
            local_pts = [
                Vector((side * 0.36, -0.02, 0.02)),
                Vector((side * 0.565, -0.12, -0.05)),
                Vector((side * 0.60, -0.31, -0.17)),
                Vector((side * 0.43, -0.49, -0.25)),
                Vector((side * 0.225, -0.555, -0.25)),
            ]
            ctrl_r = [r_sh_in, r_sh, r_mid * 1.03, r_wr, r_paw]
            w_pts = [body_mat @ p for p in local_pts]

        elif mode == "listen":
            if side < 0.0:
                # Viewer's-left paw raised beside the tilted head in one round bend
                local_pts = [
                    Vector((-0.36, 0.00, 0.06)),
                    Vector((-0.58, -0.04, 0.05)),
                    Vector((-0.73, -0.09, 0.13)),
                    Vector((-0.78, -0.13, 0.27)),
                    Vector((-0.745, -0.16, 0.39)),
                ]
                ctrl_r = [r_sh_in, r_sh, r_mid, r_mid, r_mid]
            else:
                # Viewer's-right arm relaxed gently at the side
                local_pts = [
                    Vector((0.39, 0.00, 0.14)),
                    Vector((0.62, -0.03, 0.04)),
                    Vector((0.755, -0.06, -0.12)),
                    Vector((0.76, -0.09, -0.24)),
                    Vector((0.735, -0.11, -0.30)),
                ]
                ctrl_r = [r_sh_in, r_sh, r_mid, r_wr, r_paw]
            w_pts = [body_mat @ p for p in local_pts]

        elif mode == "sleep":
            # Cozy relaxed arms resting downward/forward while sitting low
            local_pts = [
                Vector((side * 0.39, -0.02, 0.10)),
                Vector((side * 0.62, -0.06, -0.03)),
                Vector((side * 0.73, -0.15, -0.22)),
                Vector((side * 0.67, -0.24, -0.35)),
                Vector((side * 0.59, -0.29, -0.39)),
            ]
            ctrl_r = [r_sh_in, r_sh, r_mid, r_wr, r_paw]
            w_pts = [body_mat @ p for p in local_pts]
            # Keep paw comfortably above ground plane Z >= 0.11
            for idx in range(len(w_pts)):
                if w_pts[idx].z < 0.125:
                    w_pts[idx].z = 0.125

        elif mode == "open":
            # Happy arms lifted up and out in one round bend
            local_pts = [
                Vector((side * 0.36, 0.00, 0.06)),
                Vector((side * 0.58, -0.04, 0.06)),
                Vector((side * 0.74, -0.09, 0.15)),
                Vector((side * 0.83, -0.13, 0.28)),
                Vector((side * 0.87, -0.16, 0.41)),
            ]
            ctrl_r = [r_sh_in, r_sh, r_mid, r_mid, r_mid]
            w_pts = [body_mat @ p for p in local_pts]

        else:
            raise ValueError(f"Unknown arm_mode: {mode}")

        pts, rads, s_norm = catmull_rom_chain(w_pts, ctrl_r, steps)
        curves.append((pts, rads, s_norm))

    return curves


def get_tail_curve(pose_cfg: dict, body_mat: Matrix) -> tuple[list[Vector], list[float], list[float], bool]:
    """Return world-space (pts, rads, s_norm, both_ends_buried) for the striped padlock-shackle tail."""
    mode = pose_cfg["tail_mode"]
    r = PARAMS["tail_radius"]
    r_root = r * PARAMS["tail_root_flare"]
    steps = PARAMS["tail_curve_steps"]
    ax = PARAMS["tail_arch_x"]
    ay = PARAMS["tail_arch_y"]
    peak = PARAMS["tail_arch_peak_z"]

    if mode in ("closed", "listen"):
        sway = 0.04 if mode == "listen" else 0.012
        local_pts = [
            Vector((-ax * 0.86, 0.24, 0.02)),        # root in the back, hidden by the body
            Vector((-ax * 1.00, ay + 0.02, 0.24)),
            Vector((-ax * 1.04, ay, 0.88)),
            Vector((-ax * 0.64 + sway, ay - 0.01, peak - 0.02)),
            Vector((0.0 + sway, ay - 0.01, peak + 0.04)),
            Vector((ax * 0.64 + sway, ay - 0.01, peak - 0.02)),
            Vector((ax * 1.04, ay, 0.88)),
            Vector((ax * 1.00, ay + 0.02, 0.24)),
            Vector((ax * 0.86, 0.24, 0.02)),         # tip tucked in behind the other side
        ]
        ctrl_r = [r_root, r * 1.04, r, r, r, r, r, r * 1.04, r_root]
        w_pts = [body_mat @ p for p in local_pts]
        pts, rads, s_norm = catmull_rom_chain(w_pts, ctrl_r, steps)
        return pts, rads, s_norm, True

    elif mode == "open":
        # Left root stays buried in head; right shackle lifts cleanly up and swings open to +X
        local_pts = [
            Vector((-ax * 0.86, 0.24, 0.02)),
            Vector((-ax * 1.00, ay + 0.02, 0.26)),
            Vector((-ax * 1.02, ay + 0.01, 0.95)),
            Vector((-ax * 0.52, ay - 0.01, peak + 0.14)),
            Vector((0.08, ay - 0.02, peak + 0.24)),
            Vector((0.52, ay - 0.04, peak + 0.14)),
            Vector((0.76, ay - 0.07, 0.96)),
            Vector((0.80, ay - 0.10, 0.78)),         # open rounded shackle end lifted cleanly out
        ]
        ctrl_r = [r_root, r * 1.04, r, r, r, r, r * 0.98, r * 0.95]
        w_pts = [body_mat @ p for p in local_pts]
        pts, rads, s_norm = catmull_rom_chain(w_pts, ctrl_r, steps)
        return pts, rads, s_norm, False

    elif mode == "sleep_curl":
        # Grows from back of head, drapes down behind right side, curls cozily around tile on floor
        tile_pos = Vector(pose_cfg["tile"]["pos"])
        root_w = body_mat @ Vector((0.08, 0.24, 0.28))
        exit_w = body_mat @ Vector((0.28, 0.34, 0.36))
        w_pts = [
            root_w,
            exit_w,
            Vector((0.46, 0.36, 0.56)),
            Vector((0.68, 0.32, 0.34)),
            Vector((tile_pos.x + 0.12, tile_pos.y + 0.35, 0.14)),
            Vector((tile_pos.x + 0.35, tile_pos.y + 0.18, 0.122)),
            Vector((tile_pos.x + 0.36, tile_pos.y - 0.12, 0.120)),
            Vector((tile_pos.x + 0.16, tile_pos.y - 0.35, 0.120)),
            Vector((tile_pos.x - 0.10, tile_pos.y - 0.36, 0.118)),
        ]
        ctrl_r = [r_root, r * 1.05, r, r, r, r, r, r * 0.96, r * 0.90]
        pts, rads, s_norm = catmull_rom_chain(w_pts, ctrl_r, steps + 12)
        return pts, rads, s_norm, False

    else:
        raise ValueError(f"Unknown tail_mode: {mode}")


def add_feet(bm: bmesh.types.BMesh, pose_cfg: dict, body_mat: Matrix) -> list[Vector]:
    """Add two short stubby feet merged into the lower torso; return world foot centers."""
    mode = pose_cfg["feet_mode"]
    rx = PARAMS["foot_rx"]
    ry = PARAMS["foot_ry"]
    rz = PARAMS["foot_rz"]
    dx = PARAMS["foot_dx"]
    fy = PARAMS["foot_y"]

    centers = []
    for side in (-1.0, 1.0):
        if mode == "standing":
            body_origin = Vector(pose_cfg["body_pos"])
            c = Vector((body_origin.x + side * dx, body_origin.y + fy, rz * 0.88))
            yaw = side * math.radians(-11.0)
            rot = Euler((0.0, 0.0, yaw), "XYZ").to_matrix()
            # Main plump foot
            add_ellipsoid_part(bm, c, (rx, ry, rz), rot, flatten_ground_z=0.002)
            # Upper ankle fillet bridging solidly into lower torso
            bridge = Vector((c.x * 0.94, c.y + 0.02, c.z + 0.12))
            add_ellipsoid_part(bm, bridge, (rx * 1.05, ry * 0.85, rz * 1.10), rot)
            centers.append(c)
        else:
            # Sitting low ('sleep'): stubby feet tucked forward and slightly splayed
            body_origin = Vector(pose_cfg["body_pos"])
            c = Vector((body_origin.x + side * 0.25, body_origin.y - 0.34, rz * 0.86))
            yaw = side * math.radians(-22.0)
            rot = Euler((math.radians(10.0), 0.0, yaw), "XYZ").to_matrix()
            add_ellipsoid_part(bm, c, (rx * 0.96, ry * 1.10, rz * 0.92), rot, flatten_ground_z=0.002)
            bridge = Vector((c.x * 0.92, c.y + 0.12, c.z + 0.06))
            add_ellipsoid_part(bm, bridge, (rx * 0.95, ry * 0.95, rz * 0.95), rot)
            centers.append(c)

    return centers


def build_unified_body(
    pose_cfg: dict,
    body_mat: Matrix,
    skin_mat: bpy.types.Material,
    fur_mat: bpy.types.Material,
) -> tuple[bpy.types.Object, dict]:
    """Build body + shoulders + arms + feet + tail as ONE remeshed continuous skin mesh."""
    bm = bmesh.new()

    # 1. Torso cushion
    add_torso_cushion(bm, body_mat, pose_cfg)

    # 2. Sloped shoulder gussets + chubby arms with round paws & soft finger dents
    arm_curves = get_arm_curves(pose_cfg, body_mat)
    for pts, rads, _ in arm_curves:
        # Organic shoulder slope gusset bridging torso wall into upper arm
        sh_center = pts[0].lerp(pts[1], 0.42)
        sh_dir = (pts[1] - pts[0]).normalized()
        sh_rot = sh_dir.to_track_quat("X", "Z").to_matrix()
        add_ellipsoid_part(
            bm,
            sh_center,
            (rads[0] * 1.15, rads[0] * 0.95, rads[0] * 1.05),
            sh_rot,
        )
        add_swept_tube(
            bm,
            pts,
            rads,
            ring_segs=PARAMS["arm_ring_segs"],
            cap_start=True,
            cap_end=True,
            palm_flatten=PARAMS["paw_palm_flatten"],
            finger_dents=(PARAMS["finger_dent_count"] > 0),
        )

    # 3. Short stubby feet
    foot_centers = add_feet(bm, pose_cfg, body_mat)

    # 4. Striped padlock-shackle tail (both ends sink seamlessly into head)
    tail_pts, tail_rads, tail_s, tail_both_buried = get_tail_curve(pose_cfg, body_mat)
    add_swept_tube(
        bm,
        tail_pts,
        tail_rads,
        ring_segs=PARAMS["tail_ring_segs"],
        cap_start=True,
        cap_end=True,
        palm_flatten=1.0,
        finger_dents=False,
    )

    raw_mesh = bpy.data.meshes.new("KeeperBodyRaw")
    bm.to_mesh(raw_mesh)
    bm.free()

    body_obj = bpy.data.objects.new("KeeperBody", raw_mesh)
    bpy.context.collection.objects.link(body_obj)

    # Voxel remesh + smooth to fuse every limb & tail root into ONE continuous plush skin
    remesh_mod = body_obj.modifiers.new(name="VoxelRemesh", type="REMESH")
    remesh_mod.mode = "VOXEL"
    remesh_mod.voxel_size = PARAMS["remesh_voxel_size"]
    set_attr(remesh_mod, "adaptivity", 0.0)
    set_attr(remesh_mod, "use_smooth_shade", True)

    smooth_mod = body_obj.modifiers.new(name="SmoothSkin", type="SMOOTH")
    smooth_mod.factor = PARAMS["smooth_factor"]
    smooth_mod.iterations = PARAMS["smooth_iterations"]

    bpy.context.view_layer.update()
    depsgraph = bpy.context.evaluated_depsgraph_get()
    eval_obj = body_obj.evaluated_get(depsgraph)
    baked_mesh = bpy.data.meshes.new_from_object(
        eval_obj, preserve_all_data_layers=False, depsgraph=depsgraph
    )
    baked_mesh.name = "KeeperBodyMesh"

    body_obj.modifiers.clear()
    body_obj.data = baked_mesh
    bpy.data.meshes.remove(raw_mesh)
    set_smooth_shading(baked_mesh)

    # Assign materials: Slot 0 = plush velvet under-skin, Slot 1 = Principled Hair fur
    baked_mesh.materials.append(skin_mat)
    baked_mesh.materials.append(fur_mat)

    # Populate Face-Corner Color Attribute & Fur Vertex Groups on the unified remeshed skin
    inv_body = body_mat.inverted()
    populate_body_attributes(
        body_obj=body_obj,
        pose_cfg=pose_cfg,
        inv_body=inv_body,
        arm_curves=arm_curves,
        foot_centers=foot_centers,
        tail_pts=tail_pts,
        tail_s=tail_s,
        tail_both_buried=tail_both_buried,
    )

    meta = {
        "arm_curves": arm_curves,
        "foot_centers": foot_centers,
        "tail_pts": tail_pts,
        "tail_s": tail_s,
    }
    return body_obj, meta


def populate_body_attributes(
    body_obj: bpy.types.Object,
    pose_cfg: dict,
    inv_body: Matrix,
    arm_curves: list[tuple[list[Vector], list[float], list[float]]],
    foot_centers: list[Vector],
    tail_pts: list[Vector],
    tail_s: list[float],
    tail_both_buried: bool,
) -> None:
    """Compute per-vertex fur density, fur length, and Face-Corner linear colors."""
    mesh = body_obj.data

    col_base = hex_to_linear(PARAMS["color_body_base"])
    col_light = hex_to_linear(PARAMS["color_body_light"])
    col_deep = hex_to_linear(PARAMS["color_body_deep"])
    col_cream = hex_to_linear(PARAMS["color_cream"])
    col_plum = hex_to_linear(PARAMS["color_plum"])
    col_cheek = hex_to_linear(PARAMS["color_cheek"])

    muzzle_z = PARAMS["muzzle_center_z"] + pose_cfg["muzzle_z_offset"]
    muzzle_rx = PARAMS["muzzle_rx"]
    muzzle_rz = PARAMS["muzzle_rz"]
    eye_dx = PARAMS["eye_dx"]
    eye_z = muzzle_z + PARAMS["eye_dz_from_muzzle"]
    cheek_dx = PARAMS["cheek_dx"]
    cheek_z = muzzle_z + PARAMS["cheek_dz_from_muzzle"]
    cheek_rx = PARAMS["cheek_rx"]
    cheek_rz = PARAMS["cheek_rz"]

    tail_r = PARAMS["tail_radius"]
    stripe_bands = PARAMS["tail_stripe_bands"]
    stripe_soft = PARAMS["tail_stripe_softness"]
    root_blend = PARAMS["tail_root_blend"]
    paw_start = PARAMS["paw_darken_start"]
    paw_dark = PARAMS["paw_darken_strength"]
    foot_dark = PARAMS["foot_darken_strength"]

    # Tile contact region for 'hug' pose (fur bends/shortens slightly at contact)
    tile_cfg = pose_cfg.get("tile")
    tile_pos = Vector(tile_cfg["pos"]) if tile_cfg else None
    tile_half = (PARAMS["body_w"] * PARAMS["tile_width_ratio"]) * 0.5
    is_hug = pose_cfg["arm_mode"] == "hug" and tile_pos is not None

    # Torso local half-extents for detecting whether a vertex belongs to the tail outside the head
    hx = PARAMS["body_w"] * 0.5
    hy = PARAMS["body_d"] * 0.5
    hz = PARAMS["body_h"] * 0.5

    vg_density = body_obj.vertex_groups.new(name="fur_density")
    vg_length = body_obj.vertex_groups.new(name="fur_length")

    # Pre-downsample tail & arm curves slightly for super-fast per-vertex queries
    tail_q_pts = tail_pts[::2] + [tail_pts[-1]]
    tail_q_s = tail_s[::2] + [tail_s[-1]]
    arm_q = [(pts[::2] + [pts[-1]], s[::2] + [s[-1]]) for pts, _, s in arm_curves]

    n_verts = len(mesh.vertices)
    vert_colors: list[tuple[float, float, float, float]] = [(0.0, 0.0, 0.0, 1.0)] * n_verts

    for v in mesh.vertices:
        w = v.co
        loc = inv_body @ w

        # 1. Base plush warm red-orange with gentle vertical warmth gradient
        nz = clamp(loc.z / hz, -1.0, 1.0)
        c = lerp_rgba(col_deep, col_base, smoothstep(-1.05, -0.15, nz))
        # Subtle warm sunlit lightness on upper chest/crown
        crown_glow = smoothstep(0.10, 0.95, nz) * 0.22
        c = lerp_rgba(c, col_light, crown_glow)

        density = 1.0
        length = 1.0

        # 2. Smoothly darker fur on paws (no gloves, no colour edge)
        for a_pts, a_s in arm_q:
            ad, as_param, _ = nearest_polyline_info(w, a_pts, a_s)
            if ad < PARAMS["arm_radius_shoulder"] * 1.25 and as_param > paw_start:
                paw_t = smoothstep(paw_start, 0.96, as_param) * smoothstep(
                    PARAMS["arm_radius_shoulder"] * 1.25, PARAMS["arm_radius_paw"] * 0.85, ad
                )
                c = lerp_rgba(c, col_deep, paw_t * paw_dark)

        # 3. Slightly darker stubby feet soles/toes (smooth blend)
        for fc in foot_centers:
            fd = (w - fc).length
            if fd < PARAMS["foot_ry"] * 1.25:
                ft = smoothstep(PARAMS["foot_ry"] * 1.25, PARAMS["foot_rx"] * 0.55, fd)
                low_t = smoothstep(0.18, 0.02, w.z)
                c = lerp_rgba(c, col_deep, ft * low_t * foot_dark)

        # 4. Tail (Padlock Shackle): bold alternating cream & dark plum stripes,
        #    blending smoothly into red-orange fur where the ends sink into the head
        td, ts_param, _ = nearest_polyline_info(w, tail_q_pts, tail_q_s)
        # Check whether point is outside the torso head core so head fur never gets striped
        torso_norm = (
            (abs(loc.x) / (hx * 0.96)) ** 2.6
            + (abs(loc.y) / (hy * 0.96)) ** 2.6
            + (abs(loc.z) / (hz * 0.96)) ** 2.6
        ) ** (1.0 / 2.6)
        if td < tail_r * 1.48 and torso_norm > 0.94:
            # Smooth fade right where tail exits the head fur (no seam)
            end_fade_start = smoothstep(0.03, 0.03 + root_blend, ts_param)
            end_fade_end = (
                smoothstep(0.97, 0.97 - root_blend, ts_param) if tail_both_buried else 1.0
            )
            radial_fade = smoothstep(tail_r * 1.48, tail_r * 1.05, td)
            head_clear = smoothstep(0.94, 1.08, torso_norm)
            tail_mask = end_fade_start * end_fade_end * radial_fade * head_clear

            if tail_mask > 1e-4:
                # Periodic stripe phase along arc length
                # Counted from the top of the arch, so both sides match.
                phase = (ts_param - 0.5) * stripe_bands * math.pi
                stripe_val = 0.5 + 0.5 * math.cos(phase)
                stripe_mix = smoothstep(0.5 - stripe_soft, 0.5 + stripe_soft, stripe_val)
                tail_col = lerp_rgba(col_plum, col_cream, stripe_mix)
                c = lerp_rgba(c, tail_col, tail_mask)

        # 5. Front Face: cream muzzle, faint pink cheeks, eye cutouts, shorter face fur
        if loc.y < -0.10:
            front_face = smoothstep(-0.12, -0.26, loc.y)

            # Soft blush cheeks
            for sx in (-1.0, 1.0):
                cdx = (loc.x - sx * cheek_dx) / cheek_rx
                cdz = (loc.z - cheek_z) / cheek_rz
                cd2 = cdx * cdx + cdz * cdz
                if cd2 < 2.2:
                    blush = math.exp(-1.55 * cd2) * PARAMS["cheek_strength"] * front_face
                    c = lerp_rgba(c, col_cheek, blush)

            # Cream velvet muzzle oval
            mx = loc.x / muzzle_rx
            mz = (loc.z - muzzle_z) / muzzle_rz
            mr = math.sqrt(mx * mx + mz * mz)
            feather = PARAMS["muzzle_color_feather"] / muzzle_rx
            muzzle_mask = (1.0 - smoothstep(1.0 - feather, 1.0 + feather, mr)) * front_face
            if muzzle_mask > 1e-4:
                c = lerp_rgba(c, col_cream, muzzle_mask)
                density = density * (1.0 - muzzle_mask) + PARAMS["fur_muzzle_density"] * muzzle_mask
                length = length * (1.0 - muzzle_mask) + PARAMS["fur_muzzle_length"] * muzzle_mask

            # General face framing (slightly shorter & neater fur around whole face)
            fx = loc.x / (muzzle_rx * 1.85)
            fz = (loc.z - (muzzle_z + 0.05)) / (muzzle_rz * 2.15)
            fr = math.sqrt(fx * fx + fz * fz)
            face_mask = (1.0 - smoothstep(0.65, 1.15, fr)) * front_face
            if face_mask > 1e-4:
                density = min(density, 1.0 - face_mask * (1.0 - PARAMS["fur_face_density"]))
                length = min(length, 1.0 - face_mask * (1.0 - PARAMS["fur_face_length"]))

            # Keyhole nose-mouth cutout (zero hair poking through felt keyhole)
            kh_r = PARAMS["keyhole_circle_r"] + PARAMS["fur_keyhole_clear_margin"]
            kh_top_z = muzzle_z + 0.020
            kh_bot_z = kh_top_z - PARAMS["keyhole_slot_h"] - 0.030
            dist_kh_circle = math.sqrt(loc.x * loc.x + (loc.z - kh_top_z) ** 2)
            in_kh_slot = (
                abs(loc.x) < (PARAMS["keyhole_smile_w"] * 1.16 + 0.030)
                and kh_bot_z <= loc.z <= kh_top_z
            )
            if (dist_kh_circle < kh_r or in_kh_slot) and front_face > 0.5:
                density = 0.0
                length = min(length, 0.15)

            # Eye cutouts (leave out eyes cleanly; shorten collar right around eyes)
            clear_r = PARAMS["fur_eye_clear_radius"]
            collar_r = PARAMS["fur_eye_collar_radius"]
            for sx in (-1.0, 1.0):
                ed = math.sqrt((loc.x - sx * eye_dx) ** 2 + (loc.z - eye_z) ** 2)
                if pose_cfg["eyes_closed"]:
                    # Smaller tidy clearing right along closed sleep curve
                    if ed < clear_r * 0.72 and front_face > 0.5:
                        density = min(density, 0.18)
                        length = min(length, 0.28)
                else:
                    if ed < clear_r and front_face > 0.5:
                        density = 0.0
                        length = 0.12
                    elif ed < collar_r and front_face > 0.5:
                        et = smoothstep(clear_r, collar_r, ed)
                        density = min(density, et * 0.85)
                        length = min(length, 0.38 + 0.45 * et)

        # 6. 'hug' tile contact compression (fur bends/compresses where tile touches belly & paws)
        if is_hug and tile_pos is not None:
            dx_t = max(0.0, abs(w.x - tile_pos.x) - tile_half)
            dz_t = max(0.0, abs(w.z - tile_pos.z) - tile_half)
            dy_t = max(0.0, abs(w.y - tile_pos.y) - PARAMS["tile_thickness"] * 0.5)
            d_tile = math.sqrt(dx_t * dx_t + dy_t * dy_t + dz_t * dz_t)
            if d_tile < 0.075:
                ct = 1.0 - smoothstep(0.01, 0.075, d_tile)
                length = min(length, 1.0 - ct * (1.0 - PARAMS["hug_contact_fur_scale"]))

        vert_colors[v.index] = c
        vg_density.add([v.index], clamp(density, 0.0, 1.0), "REPLACE")
        vg_length.add([v.index], clamp(length, 0.08, 1.0), "REPLACE")

    # Write Face-Corner (CORNER domain) FLOAT_COLOR attribute for reliable Cycles particle hair lookup
    col_attr = mesh.color_attributes.new(name="keeper_col", type="BYTE_COLOR", domain="CORNER")
    n_loops = len(mesh.loops)
    flat_rgba = [0.0] * (n_loops * 4)
    for loop_idx, loop in enumerate(mesh.loops):
        r, g, b, a = vert_colors[loop.vertex_index]
        base = loop_idx * 4
        flat_rgba[base] = r
        flat_rgba[base + 1] = g
        flat_rgba[base + 2] = b
        flat_rgba[base + 3] = a
    col_attr.data.foreach_set("color", flat_rgba)

    set_attr(mesh.color_attributes, "active_color", col_attr)
    set_attr(mesh.color_attributes, "render_color_index", 0)
    mesh.update()


# =============================================================================
# FACE & PROP GEOMETRY (EYES, SLEEP CURVES, KEYHOLE NOSE-MOUTH, VIOLET TILE)
# =============================================================================
def raycast_front_surface(
    body_obj: bpy.types.Object,
    body_mat: Matrix,
    local_x: float,
    local_z: float,
) -> tuple[Vector, Vector]:
    """Raycast from in front of body_obj toward (local_x, 0, local_z) to find exact post-remesh surface."""
    origin = body_mat @ Vector((local_x, -1.25, local_z))
    target = body_mat @ Vector((local_x, 0.20, local_z))
    direction = (target - origin).normalized()
    hit, loc, norm, _ = body_obj.ray_cast(origin, direction)
    if hit:
        return loc, norm.normalized()
    fallback_pos = body_mat @ Vector((local_x, -PARAMS["body_d"] * 0.5, local_z))
    fallback_n = (body_mat.to_3x3() @ Vector((0.0, -1.0, 0.0))).normalized()
    return fallback_pos, fallback_n


def build_eyes(
    body_obj: bpy.types.Object,
    pose_cfg: dict,
    body_mat: Matrix,
    eye_mat: bpy.types.Material,
    sleep_mat: bpy.types.Material,
) -> list[bpy.types.Object]:
    """Build glossy near-black safety eyes (sunken slightly) or soft curved sleep eyelids."""
    muzzle_z = PARAMS["muzzle_center_z"] + pose_cfg["muzzle_z_offset"]
    eye_z = muzzle_z + PARAMS["eye_dz_from_muzzle"]
    eye_dx = PARAMS["eye_dx"]
    created: list[bpy.types.Object] = []

    if pose_cfg["eyes_closed"]:
        # Two soft embroidered curved sleeping eyes (gentle downward U-arcs)
        w_half = PARAMS["sleep_eye_width"] * 0.5
        dip = PARAMS["sleep_eye_dip"]
        thick = PARAMS["sleep_eye_thickness"]
        steps = 20

        for idx, side in enumerate((-1.0, 1.0)):
            curve_pts = []
            curve_r = []
            for s_i in range(steps):
                u = s_i / float(steps - 1)
                t = -1.0 + 2.0 * u
                lx = side * eye_dx + t * w_half
                lz = eye_z - dip * (1.0 - t * t) + 0.008 * t * side
                surf_p, surf_n = raycast_front_surface(body_obj, body_mat, lx, lz)
                curve_pts.append(surf_p + surf_n * (thick * 0.55))
                # Gently taper ends like neat plush stitching
                taper = 0.55 + 0.45 * math.sin(math.pi * u)
                curve_r.append(thick * taper)

            bm = bmesh.new()
            add_swept_tube(bm, curve_pts, curve_r, ring_segs=14, cap_start=True, cap_end=True)
            m = bpy.data.meshes.new(f"SleepEyeMesh_{idx}")
            bm.to_mesh(m)
            bm.free()
            set_smooth_shading(m)
            m.materials.append(sleep_mat)
            obj = bpy.data.objects.new(f"SleepEye_{idx}", m)
            bpy.context.collection.objects.link(obj)
            created.append(obj)
        return created

    # Open eyes: two small glossy near-black resin plush safety eyes (no white, no rings)
    r = PARAMS["eye_radius"]
    depth_sc = PARAMS["eye_depth_scale"]
    sink = PARAMS["eye_sink_offset"]
    gaze_pitch, gaze_yaw = pose_cfg["gaze_offset_deg"]

    for idx, side in enumerate((-1.0, 1.0)):
        # Subtle gaze offset for 'listen' (looking down to the right)
        gx_shift = math.radians(gaze_yaw) * 0.045
        gz_shift = -math.radians(gaze_pitch) * 0.040
        surf_p, surf_n = raycast_front_surface(
            body_obj, body_mat, side * eye_dx + gx_shift, eye_z + gz_shift
        )

        bm = bmesh.new()
        bmesh.ops.create_uvsphere(bm, u_segments=28, v_segments=18, radius=r)
        for v in bm.verts:
            v.co.y *= depth_sc
        m = bpy.data.meshes.new(f"KeeperEyeMesh_{idx}")
        bm.to_mesh(m)
        bm.free()
        set_smooth_shading(m)
        m.materials.append(eye_mat)

        eye_obj = bpy.data.objects.new(f"KeeperEye_{idx}", m)
        bpy.context.collection.objects.link(eye_obj)

        # Orient eye dome along surface normal + gentle gaze offset
        aim = surf_n.copy()
        gaze_rot = Euler((math.radians(gaze_pitch), 0.0, math.radians(gaze_yaw)), "XYZ").to_matrix()
        aim = (gaze_rot @ aim).normalized()
        rot_q = aim.to_track_quat("-Y", "Z")
        eye_obj.rotation_mode = "QUATERNION"
        eye_obj.rotation_quaternion = rot_q
        eye_obj.location = surf_p + surf_n * (r * depth_sc * 0.42 - sink)
        created.append(eye_obj)

    return created


def build_keyhole_nose_mouth(
    body_obj: bpy.types.Object,
    pose_cfg: dict,
    body_mat: Matrix,
    keyhole_mat: bpy.types.Material,
) -> list[bpy.types.Object]:
    """Build the dark keyhole (nose + mouth in one) & subtle friendly smile hugged onto muzzle."""
    muzzle_z = PARAMS["muzzle_center_z"] + pose_cfg["muzzle_z_offset"]
    r_top = PARAMS["keyhole_circle_r"]
    w_top = PARAMS["keyhole_slot_top_w"]
    w_bot = PARAMS["keyhole_slot_bot_w"]
    slot_h = PARAMS["keyhole_slot_h"]
    thick = PARAMS["keyhole_thickness"]
    top_z = muzzle_z + 0.022
    bot_z = top_z - slot_h

    # Construct clean 2D keyhole silhouette (upper circle seamlessly joining tapered lower slot)
    y_join = -math.sqrt(max(1e-6, r_top * r_top - w_top * w_top))
    ang_right = math.atan2(y_join, w_top)
    ang_left = math.atan2(y_join, -w_top)
    if ang_left < ang_right:
        ang_left += 2.0 * math.pi

    outline_2d: list[tuple[float, float]] = []
    arc_steps = 22
    for i in range(arc_steps + 1):
        a = ang_right + (ang_left - ang_right) * (i / float(arc_steps))
        outline_2d.append((r_top * math.cos(a), top_z + r_top * math.sin(a)))

    # Smooth tapered left side -> softly rounded keyhole bottom -> tapered right side
    outline_2d.append((-w_bot, bot_z + 0.008))
    outline_2d.append((-w_bot * 0.72, bot_z))
    outline_2d.append((0.0, bot_z - 0.003))
    outline_2d.append((w_bot * 0.72, bot_z))
    outline_2d.append((w_bot, bot_z + 0.008))

    # Project outline onto the actual remeshed muzzle surface and extrude into beveled felt appliqué
    bm = bmesh.new()
    back_verts = []
    front_verts = []
    mid_verts = []

    cx = 0.0
    cz = 0.5 * (top_z + bot_z)
    center_p, center_n = raycast_front_surface(body_obj, body_mat, cx, cz)

    for px, pz in outline_2d:
        sp, sn = raycast_front_surface(body_obj, body_mat, px, pz)
        # Slightly embed back into muzzle velvet so zero gap ever shows
        v_back = bm.verts.new(sp - sn * 0.005)
        v_mid = bm.verts.new(sp + sn * (thick * 0.72))
        # Slightly inset front ring for soft rounded plush-felt pillow edge
        ix = px * 0.86
        iz = cz + (pz - cz) * 0.86
        isp, isn = raycast_front_surface(body_obj, body_mat, ix, iz)
        v_front = bm.verts.new(isp + isn * (thick * 1.12))
        back_verts.append(v_back)
        mid_verts.append(v_mid)
        front_verts.append(v_front)

    n = len(outline_2d)
    for i in range(n):
        ni = (i + 1) % n
        bm.faces.new((back_verts[i], back_verts[ni], mid_verts[ni], mid_verts[i]))
        bm.faces.new((mid_verts[i], mid_verts[ni], front_verts[ni], front_verts[i]))

    # Front pillow cap centered at keyhole midpoint
    v_center_front = bm.verts.new(center_p + center_n * (thick * 1.25))
    v_center_back = bm.verts.new(center_p - center_n * 0.006)
    for i in range(n):
        ni = (i + 1) % n
        bm.faces.new((front_verts[i], front_verts[ni], v_center_front))
        bm.faces.new((back_verts[ni], back_verts[i], v_center_back))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    kh_mesh = bpy.data.meshes.new("KeyholeMesh")
    bm.to_mesh(kh_mesh)
    bm.free()
    set_smooth_shading(kh_mesh)
    kh_mesh.materials.append(keyhole_mat)

    kh_obj = bpy.data.objects.new("KeeperKeyhole", kh_mesh)
    bpy.context.collection.objects.link(kh_obj)
    created = [kh_obj]

    # Small friendly embroidered mouth curving smoothly out from the bottom of the keyhole
    smile_w = PARAMS["keyhole_smile_w"] * (1.16 if pose_cfg["happy_smile"] else 1.0)
    smile_lift = (
        PARAMS["keyhole_smile_lift_happy"]
        if pose_cfg["happy_smile"]
        else PARAMS["keyhole_smile_lift"]
    )
    if pose_cfg["eyes_closed"]:
        smile_w *= 0.78
        smile_lift *= 0.65

    smile_r = 0.0052
    for side_idx, side in enumerate((-1.0, 1.0)):
        s_pts = []
        s_rads = []
        steps = 12
        for k in range(steps):
            u = k / float(steps - 1)
            lx = side * (w_bot * 0.35 + (smile_w - w_bot * 0.35) * u)
            # Gentle dip then upturned friendly cheek smile
            lz = bot_z - 0.007 * math.sin(math.pi * u * 0.65) + smile_lift * (u ** 1.85)
            sp, sn = raycast_front_surface(body_obj, body_mat, lx, lz)
            s_pts.append(sp + sn * (smile_r * 0.78))
            s_rads.append(smile_r * (1.0 - 0.35 * u))

        sbm = bmesh.new()
        add_swept_tube(sbm, s_pts, s_rads, ring_segs=10, cap_start=True, cap_end=True)
        sm = bpy.data.meshes.new(f"KeeperSmileMesh_{side_idx}")
        sbm.to_mesh(sm)
        sbm.free()
        set_smooth_shading(sm)
        sm.materials.append(keyhole_mat)
        sobj = bpy.data.objects.new(f"KeeperSmile_{side_idx}", sm)
        bpy.context.collection.objects.link(sobj)
        created.append(sobj)

    return created


def build_app_tile(pose_cfg: dict, tile_mat: bpy.types.Material) -> bpy.types.Object | None:
    """Build the plain violet (#7B5CF0) rounded-square app tile (38% of body width) for hug/sleep."""
    tile_cfg = pose_cfg.get("tile")
    if tile_cfg is None:
        return None

    size = PARAMS["body_w"] * PARAMS["tile_width_ratio"]
    half = size * 0.5
    thick = PARAMS["tile_thickness"]
    cr = min(PARAMS["tile_corner_radius"], half * 0.48)
    eb = min(PARAMS["tile_edge_bevel"], thick * 0.38)

    # Rounded square 2D perimeter in XZ plane
    arc_n = 10
    corners = [
        (half - cr, half - cr, 0.0, 0.5 * math.pi),
        (-half + cr, half - cr, 0.5 * math.pi, math.pi),
        (-half + cr, -half + cr, math.pi, 1.5 * math.pi),
        (half - cr, -half + cr, 1.5 * math.pi, 2.0 * math.pi),
    ]
    perim_2d: list[tuple[float, float]] = []
    for cx, cz, a0, a1 in corners:
        for i in range(arc_n):
            a = a0 + (a1 - a0) * (i / float(arc_n))
            perim_2d.append((cx + cr * math.cos(a), cz + cr * math.sin(a)))

    # Extrude cleanly along Y with smooth multi-step rounded edge bevel
    bm = bmesh.new()
    profile_steps = 5
    rings: list[list[bmesh.types.BMVert]] = []
    half_y = thick * 0.5

    # Front rounded bezel -> side -> back rounded bezel
    y_inset_pairs: list[tuple[float, float]] = []
    for s in range(profile_steps + 1):
        ang = 0.5 * math.pi * (s / float(profile_steps))
        y_val = -(half_y - eb + eb * math.cos(ang))
        inset = eb * (1.0 - math.sin(ang))
        y_inset_pairs.append((y_val, inset))
    for s in range(profile_steps + 1):
        ang = 0.5 * math.pi * (s / float(profile_steps))
        y_val = half_y - eb + eb * math.sin(ang)
        inset = eb * (1.0 - math.cos(ang))
        y_inset_pairs.append((y_val, inset))

    for y_val, inset in y_inset_pairs:
        ring = []
        scale_in = max(0.2, (half - inset) / half)
        for px, pz in perim_2d:
            ring.append(bm.verts.new(Vector((px * scale_in, y_val, pz * scale_in))))
        rings.append(ring)

    n = len(perim_2d)
    for j in range(len(rings) - 1):
        for i in range(n):
            ni = (i + 1) % n
            bm.faces.new((rings[j][i], rings[j][ni], rings[j + 1][ni], rings[j + 1][i]))

    # Front & back flat rounded faces
    v_front_c = bm.verts.new(Vector((0.0, -half_y, 0.0)))
    v_back_c = bm.verts.new(Vector((0.0, half_y, 0.0)))
    for i in range(n):
        ni = (i + 1) % n
        bm.faces.new((rings[0][ni], rings[0][i], v_front_c))
        bm.faces.new((rings[-1][i], rings[-1][ni], v_back_c))

    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new("AppTileMesh")
    bm.to_mesh(mesh)
    bm.free()
    set_smooth_shading(mesh)
    mesh.materials.append(tile_mat)

    tile_obj = bpy.data.objects.new("AppTile", mesh)
    bpy.context.collection.objects.link(tile_obj)
    tile_obj.location = Vector(tile_cfg["pos"])
    rx, ry, rz = tile_cfg["rot_deg"]
    tile_obj.rotation_euler = Euler(
        (math.radians(rx), math.radians(ry), math.radians(rz)), "XYZ"
    )
    return tile_obj


# =============================================================================
# MATERIALS (BLENDER 5.x SAFE — BY-NAME SOCKET LOOKUPS, NO DEPRECATED PROPS)
# =============================================================================
def make_plush_skin_material() -> bpy.types.Material:
    """Velvet plush under-skin matching the Face-Corner color attribute."""
    mat = bpy.data.materials.new("PlushSkinMat")
    nt = ensure_node_tree(mat)
    nodes = nt.nodes
    links = nt.links
    nodes.clear()

    out = nodes.new("ShaderNodeOutputMaterial")
    out.location = (420, 0)

    bsdf = nodes.new("ShaderNodeBsdfPrincipled")
    bsdf.location = (120, 0)
    set_socket(bsdf, "Roughness", PARAMS["skin_roughness"])
    set_socket(bsdf, ("Specular IOR Level", "Specular"), 0.18)
    set_socket(bsdf, ("Sheen Weight", "Sheen"), PARAMS["skin_sheen_weight"])
    set_socket(bsdf, "Sheen Roughness", PARAMS["skin_sheen_roughness"])
    set_socket(bsdf, "Sheen Tint", hex_to_linear(PARAMS["color_body_light"]))

    attr = nodes.new("ShaderNodeAttribute")
    attr.location = (-360, 40)
    attr.attribute_type = "GEOMETRY"
    attr.attribute_name = "keeper_col"

    # Subtle micro-velvet tonal texture on skin/muzzle
    tex_coord = nodes.new("ShaderNodeTexCoord")
    tex_coord.location = (-760, -180)
    noise = nodes.new("ShaderNodeTexNoise")
    noise.location = (-520, -180)
    set_socket(noise, "Scale", 95.0)
    set_socket(noise, "Detail", 4.0)
    set_socket(noise, "Roughness", 0.6)
    links.new(tex_coord.outputs["Object"], noise.inputs["Vector"])

    # Slightly darker roots under the fur for rich plush depth
    hsv = nodes.new("ShaderNodeHueSaturation")
    hsv.location = (-120, 40)
    set_socket(hsv, "Saturation", 0.97)
    set_socket(hsv, "Value", 0.5)  # bare skin around the eyes must not outshine the fur
    links.new(attr.outputs["Color"], hsv.inputs["Color"])
    # Red skin is kept darker than its fur; cream skin stays bright, or the gaps look like dirt.
    parts = nodes.new("ShaderNodeSeparateColor")
    links.new(attr.outputs["Color"], parts.inputs["Color"])
    level = nodes.new("ShaderNodeMapRange")
    set_socket(level, "From Min", 0.05)
    set_socket(level, "From Max", 0.7)
    set_socket(level, "To Min", 0.66)
    set_socket(level, "To Max", 1.0)
    links.new(parts.outputs["Green"], level.inputs["Value"])
    links.new(level.outputs["Result"], hsv.inputs["Value"])

    bump = nodes.new("ShaderNodeBump")
    bump.location = (-120, -200)
    set_socket(bump, "Strength", 0.06)
    set_socket(bump, "Distance", 0.004)
    links.new(noise.outputs["Fac"], bump.inputs["Height"])

    links.new(hsv.outputs["Color"], bsdf.inputs["Base Color"])
    if "Normal" in bsdf.inputs:
        links.new(bump.outputs["Normal"], bsdf.inputs["Normal"])
    links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
    return mat


def make_fur_hair_material() -> bpy.types.Material:
    """Principled Hair BSDF plush fur shader reading Face-Corner attribute + root-to-tip warmth."""
    mat = bpy.data.materials.new("PlushFurMat")
    nt = ensure_node_tree(mat)
    nodes = nt.nodes
    links = nt.links
    nodes.clear()

    out = nodes.new("ShaderNodeOutputMaterial")
    out.location = (660, 0)

    hair = nodes.new("ShaderNodeBsdfHairPrincipled")
    hair.location = (360, 0)
    set_enum_if_exists(hair, "parametrization", ("COLOR",))
    set_enum_if_exists(hair, "model", ("CHIANG", "HUANG"))
    set_socket(hair, "Roughness", PARAMS["fur_bsdf_roughness"])
    set_socket(hair, "Radial Roughness", PARAMS["fur_bsdf_radial_roughness"])
    set_socket(hair, "Coat", PARAMS["fur_bsdf_coat"])
    set_socket(hair, "IOR", PARAMS["fur_bsdf_ior"])
    set_socket(hair, "Offset", math.radians(2.0))
    set_socket(hair, "Random Color", PARAMS["fur_bsdf_random_color"])
    set_socket(hair, "Random Roughness", PARAMS["fur_bsdf_random_roughness"])

    attr = nodes.new("ShaderNodeAttribute")
    attr.location = (-560, 120)
    attr.attribute_type = "GEOMETRY"
    attr.attribute_name = "keeper_col"

    hair_info = nodes.new("ShaderNodeHairInfo")
    hair_info.location = (-560, -140)

    # Darken slightly at roots for realistic plush depth
    root_hsv = nodes.new("ShaderNodeHueSaturation")
    root_hsv.location = (-280, 220)
    set_socket(root_hsv, "Saturation", 1.12)
    set_socket(root_hsv, "Value", PARAMS["fur_root_darken"])
    links.new(attr.outputs["Color"], root_hsv.inputs["Color"])

    # Warm luminous tips for plush rim glow
    tip_hsv = nodes.new("ShaderNodeHueSaturation")
    tip_hsv.location = (-280, -20)
    set_socket(tip_hsv, "Saturation", 0.92)
    set_socket(tip_hsv, "Value", 1.0 + PARAMS["fur_tip_lighten"])
    links.new(attr.outputs["Color"], tip_hsv.inputs["Color"])

    # Smooth root -> mid -> tip blend using HairInfo.Intercept
    root_ramp = nodes.new("ShaderNodeMapRange")
    root_ramp.location = (-280, -240)
    set_enum_if_exists(root_ramp, "interpolation_type", ("SMOOTHSTEP", "LINEAR"))
    set_attr(root_ramp, "clamp", True)
    set_socket(root_ramp, "From Min", 0.0)
    set_socket(root_ramp, "From Max", 0.45)
    set_socket(root_ramp, "To Min", 0.0)
    set_socket(root_ramp, "To Max", 1.0)
    links.new(hair_info.outputs["Intercept"], root_ramp.inputs["Value"])

    mix_root_mid = nodes.new("ShaderNodeMix")
    mix_root_mid.location = (-40, 140)
    mix_root_mid.data_type = "RGBA"
    mix_root_mid.blend_type = "MIX"
    links.new(root_ramp.outputs["Result"], find_socket(mix_root_mid.inputs, "Factor", "VALUE"))
    links.new(root_hsv.outputs["Color"], find_socket(mix_root_mid.inputs, "A", "RGBA"))
    links.new(attr.outputs["Color"], find_socket(mix_root_mid.inputs, "B", "RGBA"))

    tip_ramp = nodes.new("ShaderNodeMapRange")
    tip_ramp.location = (-40, -180)
    set_enum_if_exists(tip_ramp, "interpolation_type", ("SMOOTHSTEP", "LINEAR"))
    set_attr(tip_ramp, "clamp", True)
    set_socket(tip_ramp, "From Min", 0.55)
    set_socket(tip_ramp, "From Max", 1.0)
    set_socket(tip_ramp, "To Min", 0.0)
    set_socket(tip_ramp, "To Max", 0.85)
    links.new(hair_info.outputs["Intercept"], tip_ramp.inputs["Value"])

    mix_tip = nodes.new("ShaderNodeMix")
    mix_tip.location = (160, 80)
    mix_tip.data_type = "RGBA"
    mix_tip.blend_type = "MIX"
    links.new(tip_ramp.outputs["Result"], find_socket(mix_tip.inputs, "Factor", "VALUE"))
    links.new(
        find_socket(mix_root_mid.outputs, "Result", "RGBA"),
        find_socket(mix_tip.inputs, "A", "RGBA"),
    )
    links.new(tip_hsv.outputs["Color"], find_socket(mix_tip.inputs, "B", "RGBA"))

    links.new(
        find_socket(mix_tip.outputs, "Result", "RGBA"),
        find_socket(hair.inputs, "Color", "RGBA"),
    )
    if PARAMS["fur_matte"] > 0.0:
        # Matte strands: no white shine on the tips, which reads as dust on a dark colour.
        soft = nodes.new("ShaderNodeBsdfDiffuse")
        thru = nodes.new("ShaderNodeBsdfTranslucent")
        for n in (soft, thru):
            links.new(find_socket(mix_tip.outputs, "Result", "RGBA"), n.inputs["Color"])
        fluff = nodes.new("ShaderNodeMixShader")
        set_socket(fluff, "Fac", 0.5)
        links.new(soft.outputs["BSDF"], fluff.inputs[1])
        links.new(thru.outputs["BSDF"], fluff.inputs[2])
        both = nodes.new("ShaderNodeMixShader")
        set_socket(both, "Fac", PARAMS["fur_matte"])
        links.new(hair.outputs["BSDF"], both.inputs[1])
        links.new(fluff.outputs["Shader"], both.inputs[2])
        links.new(both.outputs["Shader"], out.inputs["Surface"])
    else:
        links.new(hair.outputs["BSDF"], out.inputs["Surface"])
    return mat


def make_eye_material() -> bpy.types.Material:
    """Glossy near-black safety eye (no white, crisp single highlight)."""
    mat = bpy.data.materials.new("KeeperEyeMat")
    nt = ensure_node_tree(mat)
    nodes = nt.nodes
    links = nt.links
    nodes.clear()

    out = nodes.new("ShaderNodeOutputMaterial")
    out.location = (320, 0)
    bsdf = nodes.new("ShaderNodeBsdfPrincipled")
    bsdf.location = (0, 0)
    set_socket(bsdf, "Base Color", hex_to_linear(PARAMS["color_eye"]))
    set_socket(bsdf, "Roughness", PARAMS["eye_roughness"])
    set_socket(bsdf, "IOR", 1.52)
    set_socket(bsdf, ("Specular IOR Level", "Specular"), 0.6)
    set_socket(bsdf, ("Coat Weight", "Clearcoat"), PARAMS["eye_coat_weight"])
    set_socket(bsdf, ("Coat Roughness", "Clearcoat Roughness"), PARAMS["eye_coat_roughness"])
    links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
    return mat


def make_felt_detail_material(name: str, hex_col: str) -> bpy.types.Material:
    """Soft dark plum-charcoal felt/embroidered thread material for keyhole & sleep eyelids."""
    mat = bpy.data.materials.new(name)
    nt = ensure_node_tree(mat)
    nodes = nt.nodes
    links = nt.links
    nodes.clear()

    out = nodes.new("ShaderNodeOutputMaterial")
    out.location = (320, 0)
    bsdf = nodes.new("ShaderNodeBsdfPrincipled")
    bsdf.location = (0, 0)
    set_socket(bsdf, "Base Color", hex_to_linear(hex_col))
    set_socket(bsdf, "Roughness", 0.86)
    set_socket(bsdf, ("Specular IOR Level", "Specular"), 0.14)
    set_socket(bsdf, ("Sheen Weight", "Sheen"), 0.65)
    set_socket(bsdf, "Sheen Roughness", 0.50)
    set_socket(bsdf, "Sheen Tint", hex_to_linear("#6B3248"))
    links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
    return mat


def make_tile_material() -> bpy.types.Material:
    """Plain violet (#7B5CF0) soft-matte tactile rounded app tile."""
    mat = bpy.data.materials.new("AppTileMat")
    nt = ensure_node_tree(mat)
    nodes = nt.nodes
    links = nt.links
    nodes.clear()

    out = nodes.new("ShaderNodeOutputMaterial")
    out.location = (320, 0)
    bsdf = nodes.new("ShaderNodeBsdfPrincipled")
    bsdf.location = (0, 0)
    set_socket(bsdf, "Base Color", hex_to_linear(PARAMS["color_tile"]))
    set_socket(bsdf, "Roughness", PARAMS["tile_roughness"])
    set_socket(bsdf, ("Specular IOR Level", "Specular"), 0.42)
    set_socket(bsdf, ("Coat Weight", "Clearcoat"), PARAMS["tile_coat_weight"])
    set_socket(bsdf, ("Coat Roughness", "Clearcoat Roughness"), 0.24)
    links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
    return mat


def make_shadow_catcher_material() -> bpy.types.Material:
    """Neutral warm matte floor material for subtle upward bounce on the shadow catcher."""
    mat = bpy.data.materials.new("ShadowCatcherMat")
    nt = ensure_node_tree(mat)
    nodes = nt.nodes
    links = nt.links
    nodes.clear()

    out = nodes.new("ShaderNodeOutputMaterial")
    out.location = (300, 0)
    bsdf = nodes.new("ShaderNodeBsdfPrincipled")
    bsdf.location = (0, 0)
    set_socket(bsdf, "Base Color", hex_to_linear(PARAMS["color_ground_bounce"]))
    set_socket(bsdf, "Roughness", 0.92)
    set_socket(bsdf, ("Specular IOR Level", "Specular"), 0.05)
    links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
    return mat


# =============================================================================
# PARTICLE HAIR FUR SYSTEM (< 250k STRANDS, SOFT PLUSH OUTLINE)
# =============================================================================
def attach_plush_fur(body_obj: bpy.types.Object, fur_mat: bpy.types.Material) -> int:
    """Attach particle hair fur with density/length vertex groups and gentle downward comb."""
    mod = body_obj.modifiers.new(name="PlushFur", type="PARTICLE_SYSTEM")
    psys = mod.particle_system
    psys.name = "PlushFurSystem"
    pset = psys.settings
    pset.name = "PlushFurSettings"

    pset.type = "HAIR"
    set_attr(pset, "use_advanced_hair", True)
    pset.count = PARAMS["fur_parent_count"]
    pset.hair_length = PARAMS["fur_length"]
    set_attr(pset, "hair_step", PARAMS["fur_hair_step"])
    set_attr(pset, "render_step", PARAMS["fur_render_step"])
    set_attr(pset, "display_step", 3)

    # Even organic distribution across the remeshed single skin
    set_enum_if_exists(pset, "emit_from", ("FACE",))
    set_enum_if_exists(pset, "distribution", ("JIT", "RAND"))
    set_attr(pset, "use_even_distribution", True)
    set_attr(pset, "use_modifier_stack", False)

    # Gently combed downward + natural length randomness
    # These are growth speeds, and a hair grows for four units of time.
    speed = PARAMS["fur_length"] / 4
    set_attr(pset, "normal_factor", speed * PARAMS["fur_normal_factor"])
    set_attr(pset, "object_align_factor", (0.0, 0.0, speed * PARAMS["fur_comb_down_z"]))
    set_attr(pset, "factor_random", speed * PARAMS["fur_length_random"])

    # Soft fine plush strand geometry (never spiky needles)
    set_attr(pset, "root_radius", PARAMS["fur_root_radius"])
    set_attr(pset, "tip_radius", PARAMS["fur_tip_radius"])
    set_attr(pset, "radius_scale", PARAMS["fur_radius_scale"])
    set_attr(pset, "shape", PARAMS["fur_shape"])
    set_attr(pset, "use_close_tip", True)

    # Interpolated children with soft clumping, downy roughness & gentle plush curl
    set_enum_if_exists(pset, "child_type", ("INTERPOLATED", "SIMPLE"))
    set_attr(pset, "child_nbr", PARAMS["fur_children_viewport"])
    set_attr(pset, "rendered_child_count", PARAMS["fur_children_render"])
    set_attr(pset, "child_length", 0.94)
    set_attr(pset, "child_length_threshold", 0.0)
    set_attr(pset, "clump_factor", PARAMS["fur_clump_factor"])
    set_attr(pset, "clump_shape", PARAMS["fur_clump_shape"])
    set_attr(pset, "roughness_1", PARAMS["fur_roughness_1"])
    set_attr(pset, "roughness_1_size", PARAMS["fur_roughness_1_size"])
    set_attr(pset, "roughness_2", PARAMS["fur_roughness_2"])
    set_attr(pset, "roughness_2_threshold", 0.0)
    set_attr(pset, "roughness_endpoint", PARAMS["fur_roughness_endpoint"])
    set_attr(pset, "roughness_end_shape", PARAMS["fur_roughness_end_shape"])
    set_enum_if_exists(pset, "kink", ("CURL", "WAVE", "NO"))
    set_attr(pset, "kink_amplitude", PARAMS["fur_kink_amplitude"])
    set_attr(pset, "kink_frequency", PARAMS["fur_kink_frequency"])
    set_attr(pset, "kink_flat", PARAMS["fur_kink_flat"])

    # Assign Vertex Groups (leaves out eyes/keyhole, thins & shortens muzzle)
    psys.vertex_group_density = "fur_density"
    psys.vertex_group_length = "fur_length"

    # Keep plush velvet emitter visible under the fur
    set_attr(body_obj, "show_instancer_for_render", True)
    set_attr(body_obj, "show_instancer_for_viewport", True)

    # Assign Fur material (Slot 1 = 1-based index 2; also guard string material_slot)
    set_attr(pset, "material", 2)
    if hasattr(pset, "material_slot"):
        rna_prop = pset.bl_rna.properties.get("material_slot")
        if rna_prop is not None and rna_prop.type == "STRING":
            set_attr(pset, "material_slot", fur_mat.name)
        else:
            set_attr(pset, "material_slot", 2)

    return PARAMS["fur_parent_count"] * PARAMS["fur_children_render"]


# =============================================================================
# STUDIO LIGHTING, SHADOW CATCHER, CAMERA & CYCLES SETUP
# =============================================================================
def create_area_light(
    name: str,
    location: tuple[float, float, float],
    target: Vector,
    energy: float,
    color_hex: str,
    shape: str,
    size_x: float,
    size_y: float | None = None,
    glossy_visible: bool = True,
) -> bpy.types.Object:
    ldata = bpy.data.lights.new(name=f"{name}Data", type="AREA")
    ldata.energy = energy
    col = hex_to_linear(color_hex)
    ldata.color = (col[0], col[1], col[2])
    set_enum_if_exists(ldata, "shape", (shape, "RECTANGLE", "SQUARE"))
    ldata.size = size_x
    if size_y is not None and hasattr(ldata, "size_y"):
        ldata.size_y = size_y

    lobj = bpy.data.objects.new(name=name, object_data=ldata)
    bpy.context.collection.objects.link(lobj)
    lobj.location = Vector(location)
    direction = (target - lobj.location).normalized()
    lobj.rotation_mode = "QUATERNION"
    lobj.rotation_quaternion = direction.to_track_quat("-Z", "Y")

    # Guarded Blender 4/5 ray visibility (keep only key light catchlight in eyes)
    set_attr(lobj, "visible_camera", False)
    set_attr(lobj, "visible_glossy", glossy_visible)
    return lobj


def setup_world_and_lighting(target: Vector, bg_hex: str | None) -> None:
    scene = bpy.context.scene
    world = bpy.data.worlds.new("KeeperStudioWorld")
    scene.world = world
    world.cycles_visibility.glossy = False  # eyes stay black and mirror only the lamp
    nt = ensure_node_tree(world)
    nodes = nt.nodes
    links = nt.links
    nodes.clear()

    out = nodes.new("ShaderNodeOutputWorld")
    out.location = (420, 0)

    if bg_hex:
        # Show solid background color to camera while keeping soft studio ambient for shading
        light_path = nodes.new("ShaderNodeLightPath")
        light_path.location = (-160, 180)
        bg_cam = nodes.new("ShaderNodeBackground")
        bg_cam.location = (-120, 20)
        set_socket(bg_cam, "Color", hex_to_linear(bg_hex))
        set_socket(bg_cam, "Strength", 1.0)
        bg_env = nodes.new("ShaderNodeBackground")
        bg_env.location = (-120, -140)
        set_socket(bg_env, "Color", hex_to_linear(PARAMS["color_world"]))
        set_socket(bg_env, "Strength", PARAMS["world_strength"])
        mix = nodes.new("ShaderNodeMixShader")
        mix.location = (180, 0)
        links.new(light_path.outputs["Is Camera Ray"], mix.inputs["Fac"])
        links.new(bg_env.outputs["Background"], mix.inputs[1])
        links.new(bg_cam.outputs["Background"], mix.inputs[2])
        links.new(mix.outputs["Shader"], out.inputs["Surface"])
    else:
        bg = nodes.new("ShaderNodeBackground")
        bg.location = (120, 0)
        set_socket(bg, "Color", hex_to_linear(PARAMS["color_world"]))
        set_socket(bg, "Strength", PARAMS["world_strength"])
        links.new(bg.outputs["Background"], out.inputs["Surface"])

    # 1. Big soft key light from upper left (creates the single soft highlight in the eyes)
    create_area_light(
        name="KeyLight",
        location=PARAMS["key_pos"],
        target=target,
        energy=PARAMS["key_energy"],
        color_hex=PARAMS["color_key_light"],
        shape="DISK",
        size_x=PARAMS["key_size"],
        glossy_visible=True,
    )

    # 2. Warm bounce from below (glossy off so eyes never catch a bottom reflection)
    create_area_light(
        name="BounceLight",
        location=PARAMS["bounce_pos"],
        target=target,
        energy=PARAMS["bounce_energy"],
        color_hex=PARAMS["color_bounce_light"],
        shape="RECTANGLE",
        size_x=PARAMS["bounce_size_x"],
        size_y=PARAMS["bounce_size_y"],
        glossy_visible=False,
    )

    # 3. Thin rim light from behind right (makes the right plush fur outline glow!)
    create_area_light(
        name="RimLight",
        location=PARAMS["rim_pos"],
        target=target + Vector((0.0, 0.0, 0.12)),
        energy=PARAMS["rim_energy"],
        color_hex=PARAMS["color_rim_light"],
        shape="RECTANGLE",
        size_x=PARAMS["rim_size_x"],
        size_y=PARAMS["rim_size_y"],
        glossy_visible=True,
    )

    # 4. Gentle soft fill from right-front (glossy off -> keeps 1 clean highlight in eyes)
    create_area_light(
        name="FillLight",
        location=PARAMS["fill_pos"],
        target=target,
        energy=PARAMS["fill_energy"],
        color_hex=PARAMS["color_fill_light"],
        shape="DISK",
        size_x=PARAMS["fill_size"],
        glossy_visible=False,
    )


def build_shadow_catcher(mat: bpy.types.Material) -> bpy.types.Object:
    """Create the Z=0 soft contact-shadow catcher plane."""
    s = PARAMS["shadow_catcher_size"] * 0.5
    bm = bmesh.new()
    v0 = bm.verts.new(Vector((-s, -s, 0.0)))
    v1 = bm.verts.new(Vector((s, -s, 0.0)))
    v2 = bm.verts.new(Vector((s, s, 0.0)))
    v3 = bm.verts.new(Vector((-s, s, 0.0)))
    bm.faces.new((v0, v1, v2, v3))

    mesh = bpy.data.meshes.new("ShadowCatcherMesh")
    bm.to_mesh(mesh)
    bm.free()
    mesh.materials.append(mat)

    plane = bpy.data.objects.new("ShadowCatcher", mesh)
    bpy.context.collection.objects.link(plane)

    if not set_attr(plane, "is_shadow_catcher", True):
        if hasattr(plane, "cycles"):
            set_attr(plane.cycles, "is_shadow_catcher", True)
    return plane


def setup_camera_framed(subject_objs: list[bpy.types.Object]) -> tuple[bpy.types.Object, Vector]:
    """Place a long-lens camera slightly above eye level framing the character with exact 8% margin."""
    bpy.context.view_layer.update()

    min_v = Vector((1e9, 1e9, 1e9))
    max_v = Vector((-1e9, -1e9, -1e9))
    for obj in subject_objs:
        if obj is None or obj.type != "MESH":
            continue
        mw = obj.matrix_world
        for corner in obj.bound_box:
            wc = mw @ Vector(corner)
            min_v.x = min(min_v.x, wc.x)
            min_v.y = min(min_v.y, wc.y)
            min_v.z = min(min_v.z, wc.z)
            max_v.x = max(max_v.x, wc.x)
            max_v.y = max(max_v.y, wc.y)
            max_v.z = max(max_v.z, wc.z)

    # Pad bounding box for plush fur halo & soft floor contact shadow
    fur_pad = PARAMS["camera_fur_pad"]
    min_v.x -= fur_pad
    max_v.x += fur_pad
    min_v.y -= fur_pad
    max_v.y += fur_pad
    min_v.z = min(min_v.z - PARAMS["camera_shadow_pad_z"], -PARAMS["camera_shadow_pad_z"])
    max_v.z += fur_pad

    target = 0.5 * (min_v + max_v)
    elev = math.radians(PARAMS["camera_elevation_deg"])

    # Camera sits in -Y looking toward +Y, slightly elevated above center
    forward = Vector((0.0, math.cos(elev), -math.sin(elev))).normalized()
    world_up = Vector((0.0, 0.0, 1.0))
    right = forward.cross(world_up).normalized()
    up = right.cross(forward).normalized()

    lens = PARAMS["camera_lens_mm"]
    sensor = PARAMS["camera_sensor_mm"]
    half_fov_tan = (sensor * 0.5) / lens
    limit = 1.0 - 2.0 * PARAMS["camera_margin"]

    corners = [
        Vector((x, y, z))
        for x in (min_v.x, max_v.x)
        for y in (min_v.y, max_v.y)
        for z in (min_v.z, max_v.z)
    ]

    dist = 2.0
    for c in corners:
        rel = c - target
        rx = abs(rel.dot(right))
        ry = abs(rel.dot(up))
        rz = rel.dot(forward)
        d_req = max(rx, ry) / (limit * half_fov_tan) - rz
        if d_req > dist:
            dist = d_req

    cam_data = bpy.data.cameras.new("KeeperCameraData")
    cam_data.lens = lens
    cam_data.sensor_width = sensor
    cam_data.clip_start = 0.05
    cam_data.clip_end = 100.0

    cam_obj = bpy.data.objects.new("KeeperCamera", cam_data)
    bpy.context.collection.objects.link(cam_obj)
    cam_obj.location = target - forward * dist
    cam_obj.rotation_mode = "QUATERNION"
    cam_obj.rotation_quaternion = forward.to_track_quat("-Z", "Y")

    bpy.context.scene.camera = cam_obj
    return cam_obj, target


def configure_cycles_render(
    size: int,
    samples: int,
    out_path: Path,
    bg_hex: str | None,
    device_pref: str,
) -> str:
    """Configure Cycles, OptiX/CUDA/CPU device, denoiser, AgX color management, and RGBA PNG output."""
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"

    # Configure GPU compute in background mode (OptiX -> CUDA -> CPU fallback)
    active_backend = "CPU"
    if device_pref != "cpu":
        try:
            cprefs = bpy.context.preferences.addons["cycles"].preferences
            order = ("OPTIX", "CUDA") if device_pref == "auto" else (device_pref.upper(),)
            for backend in order:
                try:
                    cprefs.compute_device_type = backend
                    if hasattr(cprefs, "refresh_devices"):
                        cprefs.refresh_devices()
                    else:
                        cprefs.get_devices()
                    gpu_found = False
                    for dev in cprefs.devices:
                        if dev.type == backend:
                            dev.use = True
                            gpu_found = True
                        else:
                            dev.use = False
                    if gpu_found:
                        active_backend = backend
                        break
                except Exception:
                    continue
        except Exception:
            active_backend = "CPU"

    if active_backend != "CPU":
        set_enum_if_exists(scene.cycles, "device", ("GPU",))
    else:
        set_enum_if_exists(scene.cycles, "device", ("CPU",))

    # Samples, adaptive sampling, denoiser
    scene.cycles.samples = samples
    set_attr(scene.cycles, "use_adaptive_sampling", True)
    set_attr(scene.cycles, "adaptive_threshold", PARAMS["adaptive_threshold"])
    set_attr(scene.cycles, "use_denoising", True)
    if active_backend == "OPTIX":
        set_enum_if_exists(scene.cycles, "denoiser", ("OPTIX", "OPENIMAGEDENOISE"))
    else:
        set_enum_if_exists(scene.cycles, "denoiser", ("OPENIMAGEDENOISE", "OPTIX"))

    # Hair/curve rendering (Rounded Ribbons = fast & VRAM-friendly on 6 GB RTX 4050)
    set_enum_if_exists(scene.cycles, "curve_shape", ("RIBBON", "THICK"))
    set_attr(scene.cycles, "curve_subdivisions", 2)

    # Light path bounces (enough transparent bounces for dense plush fur + shadow catcher)
    set_attr(scene.cycles, "max_bounces", PARAMS["max_bounces"])
    set_attr(scene.cycles, "diffuse_bounces", PARAMS["diffuse_bounces"])
    set_attr(scene.cycles, "glossy_bounces", PARAMS["glossy_bounces"])
    set_attr(scene.cycles, "transmission_bounces", PARAMS["transmission_bounces"])
    set_attr(scene.cycles, "transparent_max_bounces", PARAMS["transparent_max_bounces"])
    set_attr(scene.cycles, "sample_clamp_indirect", PARAMS["sample_clamp_indirect"])

    # Color management: AgX Punchy keeps warm red-orange clean & saturated
    set_enum_if_exists(scene.view_settings, "view_transform", (PARAMS["view_transform"], "Standard"))
    set_enum_if_exists(scene.view_settings, "look", PARAMS["view_looks"])
    set_attr(scene.view_settings, "exposure", PARAMS["exposure"])
    set_attr(scene.view_settings, "gamma", 1.0)

    # Output image settings
    scene.render.film_transparent = bg_hex is None
    scene.render.resolution_x = size
    scene.render.resolution_y = size
    scene.render.resolution_percentage = 100
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.image_settings.color_depth = "8"
    scene.render.image_settings.compression = 15

    out_path.parent.mkdir(parents=True, exist_ok=True)
    scene.render.filepath = str(out_path)
    return active_backend


# =============================================================================
# SCENE ORCHESTRATION & CLI ENTRYPOINT
# =============================================================================
def build_and_render_pose(
    pose_name: str,
    size: int,
    samples: int,
    out_path: Path,
    bg_hex: str | None,
    device_pref: str,
) -> None:
    t0 = time.perf_counter()
    pose_cfg = PARAMS["poses"][pose_name]

    # Fresh empty Blender scene per pose
    bpy.ops.wm.read_factory_settings(use_empty=True)

    # Materials
    skin_mat = make_plush_skin_material()
    fur_mat = make_fur_hair_material()
    eye_mat = make_eye_material()
    keyhole_mat = make_felt_detail_material("KeyholeFeltMat", PARAMS["color_keyhole"])
    tile_mat = make_tile_material()
    catcher_mat = make_shadow_catcher_material()

    # Unified single-skin mesh (torso + shoulders + arms + feet + striped tail)
    body_mat = body_matrix_from_pose(pose_cfg)
    body_obj, _ = build_unified_body(pose_cfg, body_mat, skin_mat, fur_mat)

    # Face features raycast snugly onto the baked remeshed surface
    eye_objs = build_eyes(body_obj, pose_cfg, body_mat, eye_mat, keyhole_mat)
    kh_objs = build_keyhole_nose_mouth(body_obj, pose_cfg, body_mat, keyhole_mat)

    # Rounded-square violet app tile (for 'hug' and 'sleep')
    tile_obj = build_app_tile(pose_cfg, tile_mat)

    # Particle hair fur (< 250k strands)
    total_strands = attach_plush_fur(body_obj, fur_mat)

    # Shadow catcher ground plane
    None  # the app draws the shadow

    # Auto-framed long-lens camera (8% margin) & studio lighting
    subjects = [body_obj] + eye_objs + kh_objs + ([tile_obj] if tile_obj else [])
    _, target = setup_camera_framed(subjects)
    setup_world_and_lighting(target, bg_hex)

    # Configure Cycles & render
    backend = configure_cycles_render(size, samples, out_path, bg_hex, device_pref)
    bpy.context.view_layer.update()

    t_build = time.perf_counter() - t0
    print(
        f"[keeper] pose={pose_name} verts={len(body_obj.data.vertices)} "
        f"strands={total_strands} backend={backend} size={size} samples={samples} "
        f"build={t_build:.2f}s -> {out_path}"
    )

    t_ren0 = time.perf_counter()
    bpy.ops.render.render(write_still=True)
    t_ren = time.perf_counter() - t_ren0
    print(f"[keeper] done pose={pose_name} render={t_ren:.2f}s total={t_build + t_ren:.2f}s")


def parse_args() -> argparse.Namespace:
    argv = sys.argv
    if "--" in argv:
        user_args = argv[argv.index("--") + 1 :]
    else:
        user_args = []

    pose_choices = list(PARAMS["poses"].keys()) + ["all"]
    parser = argparse.ArgumentParser(description="Render The Keeper 3D plush mascot poses.")
    parser.add_argument("--pose", choices=pose_choices, default="idle", help="Pose to render.")
    parser.add_argument("--size", type=int, default=768, help="Output square resolution in px.")
    parser.add_argument("--samples", type=int, default=96, help="Cycles render samples.")
    parser.add_argument("--out", type=str, default=None, help="Optional explicit PNG output path.")
    parser.add_argument(
        "--bg",
        type=str,
        default=None,
        help="Optional hex background color (e.g. #F6F1EA). Default is transparent RGBA.",
    )
    parser.add_argument(
        "--device",
        choices=("auto", "optix", "cuda", "cpu"),
        default="auto",
        help="Cycles compute backend preference.",
    )
    return parser.parse_args(user_args)


def main() -> None:
    args = parse_args()
    script_dir = Path(__file__).resolve().parent
    out_dir = script_dir / "out"

    poses = list(PARAMS["poses"].keys()) if args.pose == "all" else [args.pose]
    for pose_name in poses:
        if args.out and len(poses) == 1:
            out_path = Path(args.out).resolve()
        else:
            out_path = out_dir / f"{pose_name}.png"
        build_and_render_pose(
            pose_name=pose_name,
            size=args.size,
            samples=args.samples,
            out_path=out_path,
            bg_hex=args.bg,
            device_pref=args.device,
        )


if __name__ == "__main__":
    main()
