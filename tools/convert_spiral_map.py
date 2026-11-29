#!/usr/bin/env python3
"""
Converts the Spiral Parkour Challenge Minecraft world zip into a compact
Minecraft 1.21.1-compatible gzipped binary map asset (`spiral_parkour.hmap.gz`).
"""

import gzip
import io
import os
import struct
import sys
import zipfile
import zlib

DEFAULT_ZIP = r"C:\Users\teto\Downloads\Spiral Parkour Challenge - v1.2.zip"
OUT_PATH = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "src", "main", "resources", "data", "hype", "maps", "spiral_parkour.hmap.gz"
)

SPAWN = (0, -11, 0)
FINISH = (-21, 149, 3)
FALL_Y = -28
CHECKPOINTS = [
    (-35, -3, 16),
    (-36, 15, 17),
    (-6, 21, -13),
    (-38, 33, 17),
    (-34, 50, 14),
    (-38, 69, 17),
    (-40, 88, 11),
    (-40, 107, 14),
]

REMAP_BLOCKS = {
    "minecraft:iron_chain": "minecraft:chain",
    # Replace vanilla command blocks so their /spawnpoint and /tp commands
    # don't conflict with hype's ParkourManager checkpoint/finish tracking.
    "minecraft:command_block": "minecraft:smooth_stone",
    "minecraft:chain_command_block": "minecraft:smooth_stone",
    "minecraft:repeating_command_block": "minecraft:smooth_stone",
}


def read_nbt(buf: io.BytesIO):
    def read_str():
        l = struct.unpack(">H", buf.read(2))[0]
        return buf.read(l).decode("utf-8", "replace")

    def read_payload(tid: int):
        if tid == 1:
            return struct.unpack(">b", buf.read(1))[0]
        if tid == 2:
            return struct.unpack(">h", buf.read(2))[0]
        if tid == 3:
            return struct.unpack(">i", buf.read(4))[0]
        if tid == 4:
            return struct.unpack(">q", buf.read(8))[0]
        if tid == 5:
            return struct.unpack(">f", buf.read(4))[0]
        if tid == 6:
            return struct.unpack(">d", buf.read(8))[0]
        if tid == 7:
            n = struct.unpack(">i", buf.read(4))[0]
            buf.read(n)
            return None
        if tid == 8:
            return read_str()
        if tid == 9:
            et = buf.read(1)[0]
            n = struct.unpack(">i", buf.read(4))[0]
            return [read_payload(et) for _ in range(n)]
        if tid == 10:
            d = {}
            while True:
                t = buf.read(1)
                if not t or t[0] == 0:
                    break
                name = read_str()
                d[name] = read_payload(t[0])
            return d
        if tid == 11:
            n = struct.unpack(">i", buf.read(4))[0]
            return list(struct.unpack(f">{n}i", buf.read(4 * n)))
        if tid == 12:
            n = struct.unpack(">i", buf.read(4))[0]
            return list(struct.unpack(f">{n}q", buf.read(8 * n)))
        raise ValueError(f"Unknown NBT tag {tid}")

    t = buf.read(1)[0]
    read_str()
    return read_payload(t)


def format_blockstate(entry: dict) -> str:
    name = REMAP_BLOCKS.get(entry["Name"], entry["Name"])
    props = entry.get("Properties")
    if not props:
        return name
    parts = [f"{k}={v}" for k, v in sorted(props.items())]
    return f"{name}[{','.join(parts)}]"


def convert(zip_path: str, out_path: str):
    blocks = []  # (x, y, z, state_str)
    signs = []   # (x, y, z, [lines])

    with zipfile.ZipFile(zip_path) as z:
        mcas = [
            n for n in z.namelist()
            if n.startswith("Spiral Parkour Challenge/region/") and n.endswith(".mca")
        ]
        for mca in mcas:
            raw = z.read(mca)
            if len(raw) < 8192:
                continue
            for i in range(1024):
                off_entry = struct.unpack(">I", raw[i * 4 : i * 4 + 4])[0]
                offset = (off_entry >> 8) * 4096
                sectors = off_entry & 0xFF
                if offset == 0 or sectors == 0:
                    continue
                length = struct.unpack(">I", raw[offset : offset + 4])[0]
                ctype = raw[offset + 4]
                cdata = raw[offset + 5 : offset + 4 + length]
                if ctype != 2:
                    continue
                nbt = read_nbt(io.BytesIO(zlib.decompress(cdata)))
                cx, cz = nbt.get("xPos", 0), nbt.get("zPos", 0)

                for be in nbt.get("block_entities", []):
                    if "sign" in be.get("id", ""):
                        ft = be.get("front_text") or {}
                        msgs = [str(m) for m in ft.get("messages", [])]
                        if any(m.strip() for m in msgs):
                            signs.append((be["x"], be["y"], be["z"], msgs))

                for sec in nbt.get("sections", []):
                    sy = sec.get("Y", 0)
                    bs = sec.get("block_states", {})
                    pal = bs.get("palette", [])
                    if not pal:
                        continue
                    state_strs = [format_blockstate(p) for p in pal]
                    if all(
                        s in ("minecraft:air", "minecraft:cave_air", "minecraft:void_air")
                        for s in state_strs
                    ):
                        continue

                    if len(pal) == 1:
                        s = state_strs[0]
                        for idx in range(4096):
                            ly = (idx >> 8) & 15
                            lz = (idx >> 4) & 15
                            lx = idx & 15
                            blocks.append((cx * 16 + lx, sy * 16 + ly, cz * 16 + lz, s))
                        continue

                    data = bs.get("data", [])
                    bits = max(4, (len(pal) - 1).bit_length())
                    per_long = 64 // bits
                    mask = (1 << bits) - 1
                    for idx in range(4096):
                        li = idx // per_long
                        bi = (idx % per_long) * bits
                        if li >= len(data):
                            break
                        val = ((data[li] & 0xFFFFFFFFFFFFFFFF) >> bi) & mask
                        if val >= len(state_strs):
                            continue
                        s = state_strs[val]
                        if s in ("minecraft:air", "minecraft:cave_air", "minecraft:void_air"):
                            continue
                        ly = (idx >> 8) & 15
                        lz = (idx >> 4) & 15
                        lx = idx & 15
                        blocks.append((cx * 16 + lx, sy * 16 + ly, cz * 16 + lz, s))

    min_x = min(b[0] for b in blocks)
    min_y = min(b[1] for b in blocks)
    min_z = min(b[2] for b in blocks)
    max_x = max(b[0] for b in blocks)
    max_y = max(b[1] for b in blocks)
    max_z = max(b[2] for b in blocks)
    size_x = max_x - min_x + 1
    size_y = max_y - min_y + 1
    size_z = max_z - min_z + 1
    assert size_x <= 255 and size_z <= 255 and size_y <= 65535

    # Sort bottom-to-top so supporting blocks place cleanly before attachments
    blocks.sort(key=lambda b: (b[1], b[2], b[0]))

    palette_map = {}
    palette_list = []
    for _, _, _, s in blocks:
        if s not in palette_map:
            palette_map[s] = len(palette_list)
            palette_list.append(s)

    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    buf = io.BytesIO()
    buf.write(b"HMAP")
    buf.write(struct.pack(">H", 1))
    buf.write(struct.pack(">6i", min_x, min_y, min_z, size_x, size_y, size_z))
    buf.write(struct.pack(">3i", *SPAWN))
    buf.write(struct.pack(">3i", *FINISH))
    buf.write(struct.pack(">i", FALL_Y))
    buf.write(struct.pack(">H", len(CHECKPOINTS)))
    for cp in CHECKPOINTS:
        buf.write(struct.pack(">3i", *cp))

    buf.write(struct.pack(">H", len(palette_list)))
    for s in palette_list:
        enc = s.encode("utf-8")
        buf.write(struct.pack(">H", len(enc)))
        buf.write(enc)

    buf.write(struct.pack(">I", len(blocks)))
    for x, y, z, s in blocks:
        buf.write(struct.pack(">BHBH", x - min_x, y - min_y, z - min_z, palette_map[s]))

    buf.write(struct.pack(">H", len(signs)))
    for sx, sy, sz, lines in signs:
        buf.write(struct.pack(">3iB", sx, sy, sz, len(lines)))
        for line in lines:
            enc = line.encode("utf-8")
            buf.write(struct.pack(">H", len(enc)))
            buf.write(enc)

    with gzip.open(out_path, "wb", compresslevel=9) as f:
        f.write(buf.getvalue())

    out_size = os.path.getsize(out_path)
    print(f"Wrote {out_path} ({out_size:,} bytes)")
    print(f"Bounds: min=({min_x},{min_y},{min_z}) size=({size_x},{size_y},{size_z})")
    print(f"Blocks: {len(blocks):,}, Palette states: {len(palette_list)}, Signs: {len(signs)}")


if __name__ == "__main__":
    zp = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_ZIP
    op = sys.argv[2] if len(sys.argv) > 2 else OUT_PATH
    convert(zp, op)
