#!/usr/bin/env python3
"""
Deterministic generator for hype studio flat matte textures:
1) 10 crisp 16x16 HUD icons under src/main/resources/assets/hype/textures/gui/icons/
2) Built-in Fabric resource pack under src/main/resources/resourcepacks/hype_studio_pack/
   covering vanilla widgets, menus, separators, hotbar, XP bar, and crosshair.
   Never touches Video Options or Sodium/Iris textures.
"""

import json
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
ICONS_DIR = ROOT / "src" / "main" / "resources" / "assets" / "hype" / "textures" / "gui" / "icons"
PACK_DIR = ROOT / "src" / "main" / "resources" / "resourcepacks" / "hype_studio_pack"
MC_GUI = PACK_DIR / "assets" / "minecraft" / "textures" / "gui"
SPRITES_WIDGET = MC_GUI / "sprites" / "widget"
SPRITES_HUD = MC_GUI / "sprites" / "hud"

# Strictly flat matte studio palette
C_BG_DARK = (17, 17, 21, 255)      # #111115
C_BG_ALT = (20, 20, 25, 255)       # #141419
C_PANEL = (27, 27, 32, 255)        # #1B1B20
C_PANEL_HOVER = (36, 36, 44, 255)  # #24242C
C_PANEL_DIS = (21, 21, 25, 220)
C_BORDER = (46, 46, 54, 255)       # #2E2E36
C_BORDER_HI = (201, 64, 64, 255)   # #C94040
C_BORDER_GOLD = (201, 146, 58, 255)# #C9923A
C_GREEN = (63, 163, 99, 255)       # #3FA363
C_CRIMSON = (201, 64, 64, 255)     # #C94040
C_TEXT = (240, 240, 242, 255)      # #F0F0F2
C_TEXT_MUTED = (158, 158, 168, 255)# #9E9EA8
C_CYAN_SOFT = (86, 174, 212, 255)
C_TRANSPARENT = (0, 0, 0, 0)


def ensure_dirs():
    for d in [ICONS_DIR, PACK_DIR, MC_GUI, SPRITES_WIDGET, SPRITES_HUD]:
        d.mkdir(parents=True, exist_ok=True)


def save_mcmeta(png_path: Path, data: dict):
    meta_path = png_path.with_name(png_path.name + ".mcmeta")
    meta_path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def draw_rect_panel(w: int, h: int, fill, border, top_accent=None, bottom_accent=None):
    img = Image.new("RGBA", (w, h), fill)
    px = img.load()
    for x in range(w):
        px[x, 0] = border
        px[x, h - 1] = border
    for y in range(h):
        px[0, y] = border
        px[w - 1, y] = border
    if top_accent is not None and w > 2 and h > 2:
        for x in range(1, w - 1):
            px[x, 1] = top_accent
    if bottom_accent is not None and w > 2 and h > 2:
        for x in range(1, w - 1):
            px[x, h - 2] = bottom_accent
    return img


def generate_pack_mcmeta():
    pack = {
        "pack": {
            "pack_format": 34,
            "description": "hype studio flat matte UI"
        }
    }
    (PACK_DIR / "pack.mcmeta").write_text(json.dumps(pack, indent=2) + "\n", encoding="utf-8")


def generate_widget_sprites():
    btn_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 200, "height": 20, "border": 3}}}
    for name, fill, border, accent in [
        ("button.png", C_PANEL, C_BORDER, (34, 34, 41, 255)),
        ("button_highlighted.png", C_PANEL_HOVER, C_BORDER_HI, (72, 34, 38, 255)),
        ("button_disabled.png", C_PANEL_DIS, (34, 34, 40, 220), None),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(200, 20, fill, border, top_accent=accent).save(p)
        save_mcmeta(p, btn_meta)

    slider_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 200, "height": 20, "border": 1}}}
    for name, fill, border in [
        ("slider.png", (16, 16, 20, 255), C_BORDER),
        ("slider_highlighted.png", (20, 20, 26, 255), C_BORDER_HI),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(200, 20, fill, border).save(p)
        save_mcmeta(p, slider_meta)

    handle_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 8, "height": 20, "border": {"left": 2, "top": 2, "right": 2, "bottom": 3}}}}
    for name, fill, border in [
        ("slider_handle.png", (76, 76, 88, 255), (120, 120, 134, 255)),
        ("slider_handle_highlighted.png", C_CRIMSON, C_TEXT),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(8, 20, fill, border).save(p)
        save_mcmeta(p, handle_meta)

    tf_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 200, "height": 20, "border": 1}}}
    for name, fill, border in [
        ("text_field.png", (14, 14, 18, 255), C_BORDER),
        ("text_field_highlighted.png", (18, 18, 23, 255), C_BORDER_HI),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(200, 20, fill, border).save(p)
        save_mcmeta(p, tf_meta)

    scr_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 6, "height": 32, "border": 1}}}
    p_scr = SPRITES_WIDGET / "scroller.png"
    draw_rect_panel(6, 32, (88, 88, 102, 255), (124, 124, 140, 255)).save(p_scr)
    save_mcmeta(p_scr, scr_meta)
    p_scrb = SPRITES_WIDGET / "scroller_background.png"
    draw_rect_panel(6, 32, (15, 15, 19, 255), C_BORDER).save(p_scrb)
    save_mcmeta(p_scrb, scr_meta)

    tab_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 130, "height": 24, "border": {"left": 2, "top": 2, "right": 2, "bottom": 0}}}}
    for name, fill, border, accent in [
        ("tab.png", (20, 20, 25, 255), C_BORDER, None),
        ("tab_highlighted.png", C_PANEL_HOVER, C_BORDER_HI, None),
        ("tab_selected.png", (28, 28, 35, 255), C_BORDER, C_CRIMSON),
        ("tab_selected_highlighted.png", (34, 34, 42, 255), C_BORDER_HI, C_CRIMSON),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(130, 24, fill, border, top_accent=accent).save(p)
        save_mcmeta(p, tab_meta)


def generate_hud_sprites():
    # 182x22 flat matte obsidian hotbar with 1px inner slot dividers
    hotbar = Image.new("RGBA", (182, 22), (18, 18, 23, 225))
    px = hotbar.load()
    for x in range(182):
        px[x, 0] = C_BORDER
        px[x, 21] = C_BORDER
    for y in range(22):
        px[0, y] = C_BORDER
        px[181, y] = C_BORDER
    for slot in range(1, 9):
        sx = slot * 20 + 1
        for y in range(2, 20):
            px[sx, y] = (34, 34, 42, 235)
    hotbar.save(SPRITES_HUD / "hotbar.png")

    # 24x23 crisp crimson selection frame
    sel = Image.new("RGBA", (24, 23), C_TRANSPARENT)
    spx = sel.load()
    for x in range(24):
        spx[x, 0] = C_CRIMSON
        spx[x, 1] = C_CRIMSON
        spx[x, 21] = C_CRIMSON
        spx[x, 22] = C_CRIMSON
    for y in range(23):
        spx[0, y] = C_CRIMSON
        spx[1, y] = C_CRIMSON
        spx[22, y] = C_CRIMSON
        spx[23, y] = C_CRIMSON
    # Small corner accent dots
    for cx, cy in [(2, 2), (21, 2), (2, 20), (21, 20)]:
        spx[cx, cy] = C_TEXT
    sel.save(SPRITES_HUD / "hotbar_selection.png")

    # Offhand 29x24
    for side in ("hotbar_offhand_left.png", "hotbar_offhand_right.png"):
        off = Image.new("RGBA", (29, 24), C_TRANSPARENT)
        ox = 1 if "left" in side else 6
        box = draw_rect_panel(22, 22, (18, 18, 23, 225), C_BORDER)
        off.paste(box, (ox, 1))
        off.save(SPRITES_HUD / side)

    # Experience bar 182x5
    xp_bg = draw_rect_panel(182, 5, (14, 14, 18, 230), C_BORDER)
    xp_bg.save(SPRITES_HUD / "experience_bar_background.png")
    xp_fg = Image.new("RGBA", (182, 5), C_TRANSPARENT)
    xpx = xp_fg.load()
    for x in range(1, 181):
        for y in range(1, 4):
            xpx[x, y] = C_GREEN
    xp_fg.save(SPRITES_HUD / "experience_bar_progress.png")

    # 15x15 minimal flat crosshair with crisp center gap
    ch = Image.new("RGBA", (15, 15), C_TRANSPARENT)
    cpx = ch.load()
    for d in range(3, 6):
        cpx[7, 7 - d] = C_TEXT
        cpx[7, 7 + d] = C_TEXT
        cpx[7 - d, 7] = C_TEXT
        cpx[7 + d, 7] = C_TEXT
    cpx[7, 7] = (240, 240, 242, 180)
    ch.save(SPRITES_HUD / "crosshair.png")


def generate_menu_backgrounds():
    for name, c1, c2 in [
        ("menu_background.png", (17, 17, 21, 255), (20, 20, 25, 255)),
        ("inworld_menu_background.png", (16, 16, 20, 225), (19, 19, 24, 225)),
        ("menu_list_background.png", (14, 14, 18, 255), (16, 16, 21, 255)),
        ("inworld_menu_list_background.png", (14, 14, 18, 210), (17, 17, 22, 210)),
    ]:
        img = Image.new("RGBA", (16, 16), c1)
        px = img.load()
        for i in range(16):
            px[i, 0] = c2
            px[0, i] = c2
        img.save(MC_GUI / name)

    for name in (
        "header_separator.png",
        "footer_separator.png",
        "inworld_header_separator.png",
        "inworld_footer_separator.png",
    ):
        sep = Image.new("RGBA", (32, 2), C_BORDER)
        spx = sep.load()
        for x in range(32):
            spx[x, 1] = (10, 10, 13, 255)
        sep.save(MC_GUI / name)


def make_icon(filename: str, drawer_fn):
    img = Image.new("RGBA", (16, 16), C_TRANSPARENT)
    d = ImageDraw.Draw(img)
    drawer_fn(img, d)
    img.save(ICONS_DIR / filename)


def generate_hud_icons():
    # live.png: crimson broadcast dot + clean outer ring
    def draw_live(img, d):
        d.ellipse([1, 1, 14, 14], outline=(201, 64, 64, 190), width=2)
        d.ellipse([4, 4, 11, 11], fill=C_CRIMSON)

    # viewers.png: clean eye silhouette
    def draw_viewers(img, d):
        d.polygon([(1, 8), (5, 4), (10, 4), (14, 8), (10, 12), (5, 12)], fill=C_TEXT)
        d.ellipse([5, 5, 10, 10], fill=(32, 32, 40, 255))
        d.rectangle([7, 7, 8, 8], fill=C_TEXT)

    # like.png: crisp geometric heart
    def draw_like(img, d):
        pts = [(8, 14), (2, 8), (2, 5), (4, 3), (6, 3), (8, 5), (10, 3), (12, 3), (14, 5), (14, 8)]
        d.polygon(pts, fill=C_CRIMSON)

    # diamond.png: sharp cut gem
    def draw_diamond(img, d):
        d.polygon([(4, 2), (11, 2), (14, 6), (8, 14), (1, 6)], fill=C_CYAN_SOFT)
        d.line([(2, 6), (13, 6)], fill=(210, 240, 255, 255), width=1)
        d.line([(6, 2), (8, 13)], fill=(54, 132, 168, 255), width=1)

    # tnt.png: flat studio TNT block
    def draw_tnt(img, d):
        d.rectangle([2, 2, 13, 13], fill=C_CRIMSON)
        d.rectangle([2, 6, 13, 9], fill=C_TEXT)
        d.rectangle([3, 7, 4, 8], fill=C_BG_DARK)
        d.rectangle([7, 7, 8, 8], fill=C_BG_DARK)
        d.rectangle([11, 7, 12, 8], fill=C_BG_DARK)
        d.rectangle([7, 0, 8, 2], fill=C_BORDER_GOLD)

    # crown.png: flat 3-point MVP crown
    def draw_crown(img, d):
        d.polygon([(1, 13), (1, 5), (5, 8), (8, 3), (11, 8), (14, 5), (14, 13)], fill=C_BORDER_GOLD)
        d.rectangle([1, 11, 14, 13], fill=(235, 180, 74, 255))

    # clock.png: crisp circular clock
    def draw_clock(img, d):
        d.ellipse([1, 1, 14, 14], fill=C_PANEL_HOVER, outline=C_TEXT_MUTED, width=2)
        d.line([(7, 7), (7, 4)], fill=C_TEXT, width=1)
        d.line([(7, 7), (11, 7)], fill=C_BORDER_GOLD, width=1)

    # flag.png: parkour checkpoint pennant
    def draw_flag(img, d):
        d.rectangle([3, 2, 4, 14], fill=C_TEXT)
        d.polygon([(5, 2), (14, 5), (5, 9)], fill=C_GREEN)

    # queue.png: stacked 3 bars
    def draw_queue(img, d):
        d.rectangle([2, 3, 13, 5], fill=C_BORDER_GOLD)
        d.rectangle([2, 7, 13, 9], fill=C_TEXT)
        d.rectangle([2, 11, 10, 13], fill=C_TEXT_MUTED)

    # bolt.png: crisp lightning trigger icon
    def draw_bolt(img, d):
        d.polygon([(9, 1), (4, 8), (8, 8), (6, 14), (12, 6), (8, 6)], fill=C_BORDER_GOLD)

    make_icon("live.png", draw_live)
    make_icon("viewers.png", draw_viewers)
    make_icon("like.png", draw_like)
    make_icon("diamond.png", draw_diamond)
    make_icon("tnt.png", draw_tnt)
    make_icon("crown.png", draw_crown)
    make_icon("clock.png", draw_clock)
    make_icon("flag.png", draw_flag)
    make_icon("queue.png", draw_queue)
    make_icon("bolt.png", draw_bolt)


def main():
    ensure_dirs()
    generate_pack_mcmeta()
    generate_widget_sprites()
    generate_hud_sprites()
    generate_menu_backgrounds()
    generate_hud_icons()
    print(f"Generated icons in {ICONS_DIR}")
    print(f"Generated built-in resource pack in {PACK_DIR}")


if __name__ == "__main__":
    main()
