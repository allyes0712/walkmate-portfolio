#!/usr/bin/env python3
"""Bake exact Korean lettering onto the existing arrow faces; geometry and node names stay intact.

Run with Python + Pillow on macOS, or pass --font /path/to/a/Korean/font.ttf.
The unmodified Blender export lives in source/ArrowSignpost.glb for easy replacement/restoration.
This sets up the UV atlas and fallback lettering used by static shop previews. Home and garden
scenes replace the lettering at runtime via GardenSignpostTextures using the selected AppFonts font.
Keep the UV layout and arrow bounds in sync with that renderer when replacing the model.
"""
import argparse
import io
import json
import struct
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
SOURCE = Path(__file__).parent / "source/ArrowSignpost.glb"
DEST = ROOT / "app/src/main/assets/models/items/ArrowSignpost.glb"


def bake(font_path, font_index):
    raw = SOURCE.read_bytes()
    json_size = struct.unpack_from("<I", raw, 12)[0]
    doc = json.loads(raw[20:20 + json_size])
    binary = bytearray(raw[28 + json_size:])
    assert len(doc["buffers"]) == 1 and not doc.get("images")
    binary = binary[:doc["buffers"][0]["byteLength"]]

    def accessor(index, dimensions):
        a = doc["accessors"][index]
        view = doc["bufferViews"][a["bufferView"]]
        assert a["componentType"] == 5126
        offset = view.get("byteOffset", 0) + a.get("byteOffset", 0)
        stride = view.get("byteStride", 4 * dimensions)
        values = [struct.unpack_from("<" + "f" * dimensions, binary, offset + i * stride) for i in range(a["count"])]
        return values, offset, stride

    doc["images"], doc["textures"] = [], []
    doc["samplers"] = [{"magFilter": 9729, "minFilter": 9987, "wrapS": 33071, "wrapT": 33071}]
    labels = {"ArrowSignpost_ArrowRight": "산책가기", "ArrowSignpost_ArrowLeft": "게임하기"}
    for node in doc["nodes"]:
        if node.get("name", "").removesuffix("__export") not in labels:
            continue
        primitive = doc["meshes"][node["mesh"]]["primitives"][0]
        points, _, _ = accessor(primitive["attributes"]["POSITION"], 3)
        normals, _, _ = accessor(primitive["attributes"]["NORMAL"], 3)
        _, uv_offset, uv_stride = accessor(primitive["attributes"]["TEXCOORD_0"], 2)
        lo = [min(p[a] for p in points) for a in range(3)]
        hi = [max(p[a] for p in points) for a in range(3)]
        # Each face has its own vertices. Give front and back separate atlas halves so neither
        # side reads backwards; bevels and edge faces sample the untouched white corner.
        for i, (point, normal) in enumerate(zip(points, normals)):
            u, v = 0.001, 0.001
            if abs(normal[2]) > 0.99:
                x = (point[0] - lo[0]) / (hi[0] - lo[0])
                back = point[2] < (lo[2] + hi[2]) / 2
                u = (1 - x if back else x) * 0.5 + (0.5 if back else 0)
                v = (hi[1] - point[1]) / (hi[1] - lo[1])
            struct.pack_into("<ff", binary, uv_offset + i * uv_stride, u, v)

        image = Image.new("RGB", (2048, 512), "white")
        draw = ImageDraw.Draw(image)
        label = labels[node["name"].removesuffix("__export")]
        font_size = 170
        while True:
            font = ImageFont.truetype(font_path, font_size, index=font_index)
            box = draw.textbbox((0, 0), label, font=font)
            if box[2] - box[0] <= 0.39 / (hi[0] - lo[0]) * 1024 and box[3] - box[1] <= 0.082 / (hi[1] - lo[1]) * 512:
                break
            font_size -= 1
        for back in (False, True):
            # Leave a word space around the physical peg instead of painting a glyph beneath it.
            center_u = (0.012 / 0.6523094177 * (hi[0] - lo[0]) - lo[0]) / (hi[0] - lo[0])
            if back:
                center_u = 1 - center_u
            center_x = center_u * 1024 + (1024 if back else 0)
            y = 256 - (box[1] + box[3]) / 2
            for character, offset in zip(label, (-0.17, -0.085, 0.085, 0.17)):
                glyph = draw.textbbox((0, 0), character, font=font)
                x = center_x + offset / 0.6523094177 * 1024 - (glyph[0] + glyph[2]) / 2
                draw.text((x, y), character, font=font, fill=(24, 26, 20))
        png = io.BytesIO()
        image.save(png, format="PNG", optimize=True)
        while len(binary) % 4:
            binary.append(0)
        view_index = len(doc["bufferViews"])
        doc["bufferViews"].append({"buffer": 0, "byteOffset": len(binary), "byteLength": len(png.getvalue())})
        binary.extend(png.getvalue())
        texture_index = len(doc["textures"])
        doc["images"].append({"bufferView": view_index, "mimeType": "image/png", "name": label})
        doc["textures"].append({"source": texture_index, "sampler": 0})
        doc["materials"][primitive["material"]]["pbrMetallicRoughness"]["baseColorTexture"] = {"index": texture_index}
    doc["buffers"][0]["byteLength"] = len(binary)
    encoded = json.dumps(doc, ensure_ascii=False, separators=(",", ":")).encode()
    encoded += b" " * (-len(encoded) % 4)
    binary.extend(b"\0" * (-len(binary) % 4))
    total = 12 + 8 + len(encoded) + 8 + len(binary)
    DEST.write_bytes(struct.pack("<4sII", b"glTF", 2, total) + struct.pack("<I4s", len(encoded), b"JSON") +
                    encoded + struct.pack("<I4s", len(binary), b"BIN\0") + binary)
    print(f"Wrote {DEST.name}: {len(doc['textures'])} embedded lettering textures, {total} bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--font", default="/System/Library/Fonts/AppleSDGothicNeo.ttc")
    parser.add_argument("--font-index", type=int, default=6, help="Apple SD Gothic Neo Bold is index 6")
    args = parser.parse_args()
    bake(args.font, args.font_index)
