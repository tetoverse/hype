#!/usr/bin/env python3
"""
Extracts and builds crisp alpha-transparent and dark/light-adapted brand logo assets
for hype from the user's two uploaded high-res master logo images:
  - uploaded_media_0_1796049913351.jpg : prism 'h' mark on light grey background
  - uploaded_media_1_1796049913351.jpg : '||hype' wordmark on black background

Outputs:
  1) src/main/resources/assets/hype/textures/gui/hype_wordmark.png  (1024x404 transparent white wordmark)
  2) src/main/resources/assets/hype/textures/gui/hype_badge.png     (256x256 studio tile preserving prism 'h' on light grey)
  3) src/main/resources/assets/hype/textures/gui/hype_mark_light.png(256x256 transparent light 'h' + prism for dark UIs)
  4) src/main/resources/assets/hype/textures/block/avatar_default.png (256x256 crisp framed tile for avatar & empty MVP slots)
  5) src/main/resources/assets/hype/icon.png                         (256x256 Fabric/ModMenu icon)
  6) src/main/resources/resourcepacks/hype_studio_pack/pack.png      (256x256 Built-in Resource Pack icon)
  7) src/main/resources/assets/hype/textures/icons/icon_<N>x<N>.png  (16, 32, 48, 128, 256 GLFW window icons)
"""

from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
ASSETS_HYPE = ROOT / "src" / "main" / "resources" / "assets" / "hype"
TEX_GUI = ASSETS_HYPE / "textures" / "gui"
TEX_BLOCK = ASSETS_HYPE / "textures" / "block"
TEX_WIN_ICONS = ASSETS_HYPE / "textures" / "icons"
PACK_DIR = ROOT / "src" / "main" / "resources" / "resourcepacks" / "hype_studio_pack"

SRC_MARK = Path(r"C:\Users\teto\.gemini\antigravity-cli\brain\61fa68c4-06d6-4811-922c-55c06af6aa1c\.user_uploaded\uploaded_media_0_1796049913351.jpg")
SRC_WORD = Path(r"C:\Users\teto\.gemini\antigravity-cli\brain\61fa68c4-06d6-4811-922c-55c06af6aa1c\.user_uploaded\uploaded_media_1_1796049913351.jpg")


def extract_wordmark() -> Image.Image:
    im = Image.open(SRC_WORD).convert("RGB")
    w, h = im.size
    px = im.load()

    rgba = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    opx = rgba.load()

    xs, ys = [], []
    for y in range(h):
        for x in range(w):
            r, g, b = px[x, y]
            lum = max(r, g, b)
            if lum <= 14:
                continue
            # Smooth luminance-to-alpha ramp so edges are anti-aliased and zero black halo remains
            alpha = 255 if lum >= 220 else int((lum - 14) / (220 - 14) * 255)
            alpha = max(0, min(255, alpha))
            if alpha > 0:
                opx[x, y] = (248, 248, 250, alpha)
                if alpha >= 40:
                    xs.append(x)
                    ys.append(y)

    pad = 12
    x0 = max(0, min(xs) - pad)
    y0 = max(0, min(ys) - pad)
    x1 = min(w, max(xs) + pad)
    y1 = min(h, max(ys) + pad)
    cropped = rgba.crop((x0, y0, x1, y1))

    # Preserve exact cropped aspect ratio into 1024px wide crisp image
    cw, ch = cropped.size
    target_w = 1024
    target_h = max(64, round(target_w * ch / cw))
    return cropped.resize((target_w, target_h), Image.Resampling.LANCZOS)


def extract_prism_mark():
    im = Image.open(SRC_MARK).convert("RGB")
    w, h = im.size
    px = im.load()

    # Background of uploaded_media_0 is ~ (247, 247, 247)
    xs, ys = [], []
    for y in range(0, h, 2):
        for x in range(0, w, 2):
            r, g, b = px[x, y]
            dist_bg = (247 - r) + (247 - g) + (247 - b)
            chroma = max(r, g, b) - min(r, g, b)
            if dist_bg > 38 or chroma > 18:
                xs.append(x)
                ys.append(y)

    pad = 18
    x0 = max(0, min(xs) - pad)
    y0 = max(0, min(ys) - pad)
    x1 = min(w, max(xs) + pad)
    y1 = min(h, max(ys) + pad)
    mark_crop = im.crop((x0, y0, x1, y1))

    # Fit cleanly inside a square canvas matching exact master canvas color (247, 247, 247)
    mw, mh = mark_crop.size
    side = max(mw, mh)
    sq_light = Image.new("RGB", (side, side), (247, 247, 247))
    sq_light.paste(mark_crop, ((side - mw) // 2, (side - mh) // 2))

    # 1) Create transparent dark-mode mark: black ink -> pure crisp off-white, prism rainbow preserved, ZERO dark seams
    trans = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    spx = sq_light.load()
    tpx = trans.load()
    for y in range(side):
        for x in range(side):
            r, g, b = spx[x, y]
            lum = (r + g + b) / 3.0
            chroma = max(r, g, b) - min(r, g, b)
            # Treat near-neutral anti-aliased edge pixels cleanly as white ink, never dark gray fringe
            if chroma <= 34 or (lum < 150 and chroma < 65):
                if lum < 236:
                    ink_alpha = 255 if lum <= 90 else int((236 - lum) / (236 - 90) * 255)
                    ink_alpha = max(0, min(255, ink_alpha))
                    if ink_alpha > 0:
                        tpx[x, y] = (246, 246, 249, ink_alpha)
            else:
                # Prism wedge color (alpha fades near near-white top diagonal edge)
                whiteness = min(r, g, b)
                a = 255 if whiteness <= 228 else int((247 - whiteness) / 19.0 * 255)
                a = max(0, min(255, a))
                if a > 0:
                    # Lift slightly if darkened on edge adjacent to black bars so prism never grays out
                    if lum < 170:
                        boost = 215.0 / max(1.0, lum)
                        sr = min(255, int(r * boost))
                        sg = min(255, int(g * boost))
                        sb = min(255, int(b * boost))
                    else:
                        sr, sg, sb = r, g, b
                    tpx[x, y] = (sr, sg, sb, a)

    # 2) Build 256x256 crisp studio tile preserving original black + prism look seamlessly on (247, 247, 247)
    badge = Image.new("RGBA", (256, 256), (247, 247, 247, 255))
    inner = sq_light.resize((196, 196), Image.Resampling.LANCZOS)
    badge.paste(inner, (30, 30))
    bd = ImageDraw.Draw(badge)
    bd.rectangle([0, 0, 255, 255], outline=(32, 32, 38, 255), width=6)
    bd.rectangle([0, 0, 38, 6], fill=(201, 64, 64, 255))
    bd.rectangle([0, 0, 6, 38], fill=(201, 64, 64, 255))

    mark_light = trans.resize((256, 256), Image.Resampling.LANCZOS)
    return badge, mark_light, sq_light


def main():
    TEX_GUI.mkdir(parents=True, exist_ok=True)
    TEX_BLOCK.mkdir(parents=True, exist_ok=True)
    TEX_WIN_ICONS.mkdir(parents=True, exist_ok=True)
    PACK_DIR.mkdir(parents=True, exist_ok=True)

    wordmark = extract_wordmark()
    wordmark.save(TEX_GUI / "hype_wordmark.png")

    badge, mark_light, sq_light = extract_prism_mark()
    badge.save(TEX_GUI / "hype_badge.png")
    mark_light.save(TEX_GUI / "hype_mark_light.png")

    # Default block / empty MVP slot texture (clean matte dark obsidian frame + emblem inset)
    block_tex = Image.new("RGBA", (256, 256), (20, 20, 25, 255))
    tile = sq_light.resize((192, 192), Image.Resampling.LANCZOS)
    block_tex.paste(tile, (32, 32))
    bdraw = ImageDraw.Draw(block_tex)
    bdraw.rectangle([0, 0, 255, 255], outline=(46, 46, 56, 255), width=8)
    bdraw.rectangle([28, 28, 227, 227], outline=(212, 163, 56, 255), width=3)
    block_tex.save(TEX_BLOCK / "avatar_default.png")

    # Mod icon & resource pack icon
    badge.save(ASSETS_HYPE / "icon.png")
    badge.save(PACK_DIR / "pack.png")

    # Multi-size window icons for Windows taskbar & top-left title bar
    for sz in (16, 32, 48, 128, 256):
        badge.resize((sz, sz), Image.Resampling.LANCZOS).save(TEX_WIN_ICONS / f"icon_{sz}x{sz}.png")

    print(f"Wordmark size: {wordmark.size}")
    print("All hype brand assets extracted and saved cleanly.")


if __name__ == "__main__":
    main()
