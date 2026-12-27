"""python pack.py OUTDIR : makes the app's files from out/app. Every picture is cut to its content and saved as WebP.

keeper.bin holds: a line of JSON, then the pictures one after another. Lengths are in units of the app's stage: the
Keeper stands on (0, 0), up is negative, UNIT units are one unit of the 3D scene."""
import io
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageFilter

HERE = Path(__file__).resolve().parent
SRC = HERE / "out" / "app"
UNIT = 110.0
# From the middle of the app model to its edge, in halves of a unit.
TILE = 0.38 * 1.10
QUALITY = 84


def webp(im):
    b = io.BytesIO()
    im.save(b, "WEBP", quality=QUALITY, alpha_quality=90, method=6)
    return b.getvalue()


def main():
    meta = json.loads((SRC / "meta.json").read_text())
    fx, fy = meta["floor"]
    # The feet stand a little nearer to the camera than the middle of the body.
    fy += 18
    k = UNIT / meta["unit"]
    blobs, strips = [], {}

    def put(im, box):
        cut = im.crop(box)
        blobs.append(webp(cut))
        return [round((box[0] - fx) * k, 2), round((box[1] - fy) * k, 2), round((box[2] - fx) * k, 2), round((box[3] - fy) * k, 2)]

    at = lambda p: [round((p[0] - fx) * k, 2), round((p[1] - fy) * k, 2)]
    for name, strip in meta["strips"].items():
        rows = []
        for i, f in enumerate(strip["frames"]):
            im = Image.open(SRC / f"{name}-{i:02d}.png").convert("RGBA")
            a = np.array(im)
            a[a[..., 3] < 6] = 0
            im = Image.fromarray(a)
            row = {"n": len(blobs), "box": put(im, im.getchannel("A").getbbox()), "eyes": at(f["eyes"][0]) + at(f["eyes"][1]), "r": round(f["eye"] * k, 2)}
            if "app" in f:
                # What lies in front of the app: the Keeper wherever the app's own shape is not to be seen.
                seen = Image.open(SRC / f"{name}-{i:02d}-app.png").convert("RGBA").getchannel("A")
                c, x, z = (np.array(p) for p in f["app"])
                near = Image.new("L", im.size, 0)
                half = max(np.linalg.norm(x - c), np.linalg.norm(z - c)) * TILE * 1.5
                near.paste(255, tuple(int(v) for v in (c[0] - half, c[1] - half, c[0] + half, c[1] + half)))
                over = im.copy()
                over.putalpha(ImageChops.darker(ImageChops.multiply(im.getchannel("A"), ImageChops.invert(seen)), near))
                # The body beside the app is in "over" as well. It is the same picture twice, so nobody sees it.
                over.putalpha(over.getchannel("A").point(lambda v: v if v > 6 else 0))
                row["app"] = at(f["app"][0]) + [round(float(v) * k, 2) for v in (*((x - c) * TILE), *((z - c) * TILE))]
                box = over.getchannel("A").getbbox()
                if box:
                    row["m"] = len(blobs)
                    row["over"] = put(over, box)
            rows.append(row)
        strips[name] = rows
    # The key: its boxes count from the keyhole, not from the floor.
    fx, fy = meta["key"]["nose"]
    key = []
    for i in range(meta["key"]["count"]):
        im = Image.open(SRC / f"key-{i:02d}.png").convert("RGBA")
        key.append({"n": len(blobs), "box": put(im, im.getchannel("A").getbbox())})
    pos, table = 0, []
    for b in blobs:
        table.append([pos, len(b)])
        pos += len(b)
    head = json.dumps({"pictures": table, "strips": strips, "key": key}, separators=(",", ":")).encode()
    out = Path(sys.argv[1]) / "keeper.bin"
    out.write_bytes(head + b"\n" + b"".join(blobs))
    print(out, round(out.stat().st_size / 1e6, 2), "MB", len(blobs), "pictures")


main()
