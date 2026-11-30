#!/usr/bin/env python3
"""
Deterministic generator for hype studio v2.1 flat matte textures:
1) src/main/resources/assets/hype/textures/misc/white.png (16x16 pure opaque white for 3D quads)
2) src/main/resources/assets/hype/textures/block/avatar_default.png (64x64 matte obsidian monogram block)
3) 10 crisp outlined 16x16 HUD icons under src/main/resources/assets/hype/textures/gui/icons/
4) Built-in Fabric resource pack under src/main/resources/resourcepacks/hype_studio_pack/
   covering vanilla widgets, checkboxes, toasts, boss bars, menus, separators,
   hotbar, hearts/food/armor, XP bar, and crosshair.
   Never touches Video Options or Sodium/Iris textures.
"""

import json
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
ASSETS_HYPE = ROOT / "src" / "main" / "resources" / "assets" / "hype" / "textures"
ICONS_DIR = ASSETS_HYPE / "gui" / "icons"
MISC_DIR = ASSETS_HYPE / "misc"
BLOCK_DIR = ASSETS_HYPE / "block"
PACK_DIR = ROOT / "src" / "main" / "resources" / "resourcepacks" / "hype_studio_pack"
MC_GUI = PACK_DIR / "assets" / "minecraft" / "textures" / "gui"
SPRITES_WIDGET = MC_GUI / "sprites" / "widget"
SPRITES_HUD = MC_GUI / "sprites" / "hud"
SPRITES_HEART = SPRITES_HUD / "heart"
SPRITES_TOAST = MC_GUI / "sprites" / "toast"
SPRITES_BOSS = MC_GUI / "sprites" / "boss_bar"

# Strictly flat matte studio palette
C_BG_DARK = (17, 17, 21, 255)      # #111115
C_BG_ALT = (20, 20, 25, 255)       # #141419
C_PANEL = (26, 26, 32, 255)        # #1A1A20
C_PANEL_HOVER = (36, 36, 44, 255)  # #24242C
C_PANEL_DIS = (20, 20, 24, 220)
C_BORDER = (46, 46, 54, 255)       # #2E2E36
C_BORDER_HI = (201, 64, 64, 255)   # #C94040
C_BORDER_GOLD = (212, 163, 56, 255)# #D4A338
C_GREEN = (63, 163, 99, 255)       # #3FA363
C_CRIMSON = (201, 64, 64, 255)     # #C94040
C_CRIMSON_DARK = (128, 36, 40, 255)
C_TEXT = (240, 240, 242, 255)      # #F0F0F2
C_TEXT_MUTED = (158, 158, 168, 255)# #9E9EA8
C_CYAN_SOFT = (86, 174, 212, 255)
C_HIGHLIGHT_SUBTLE = (255, 255, 255, 24)
C_SHADOW_EDGE = (8, 8, 11, 255)
C_OUTLINE = (12, 12, 16, 255)
C_TRANSPARENT = (0, 0, 0, 0)


def ensure_dirs():
    for d in [
        ICONS_DIR, MISC_DIR, BLOCK_DIR,
        PACK_DIR, MC_GUI, SPRITES_WIDGET, SPRITES_HUD, SPRITES_HEART, SPRITES_TOAST, SPRITES_BOSS
    ]:
        d.mkdir(parents=True, exist_ok=True)


def save_mcmeta(png_path: Path, data: dict):
    meta_path = png_path.with_name(png_path.name + ".mcmeta")
    meta_path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def draw_rect_panel(w: int, h: int, fill, border, top_accent=None, bottom_accent=None, left_rail=None):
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
    if bottom_accent is not None and w > 2 and h > 3:
        for x in range(1, w - 1):
            px[x, h - 2] = bottom_accent
    if left_rail is not None and w > 4 and h > 2:
        for y in range(1, h - 1):
            px[1, y] = left_rail
            px[2, y] = left_rail
    return img


def generate_pack_mcmeta():
    pack = {
        "pack": {
            "pack_format": 34,
            "description": "hype studio flat matte UI"
        }
    }
    (PACK_DIR / "pack.mcmeta").write_text(json.dumps(pack, indent=2) + "\n", encoding="utf-8")


def generate_hype_misc_and_block():
    # Pure 16x16 white for crisp 3D quad tinting
    white = Image.new("RGBA", (16, 16), (255, 255, 255, 255))
    white.save(MISC_DIR / "white.png")

    # 64x64 studio obsidian monogram tile for unloaded avatar blocks
    av = Image.new("RGBA", (64, 64), (22, 22, 28, 255))
    d = ImageDraw.Draw(av)
    d.rectangle([0, 0, 63, 63], outline=(46, 46, 56, 255), width=2)
    d.rectangle([5, 5, 58, 58], outline=(34, 34, 42, 255), width=1)
    # Crimson corner ticks
    d.rectangle([2, 2, 10, 4], fill=C_CRIMSON)
    d.rectangle([2, 2, 4, 10], fill=C_CRIMSON)
    d.rectangle([53, 59, 61, 61], fill=C_BORDER_GOLD)
    d.rectangle([59, 53, 61, 61], fill=C_BORDER_GOLD)
    # Clean crisp geometric lowercase 'h' monogram centered
    d.rectangle([22, 16, 27, 47], fill=C_TEXT)
    d.rectangle([27, 29, 39, 33], fill=C_TEXT)
    d.rectangle([37, 29, 42, 47], fill=C_TEXT)
    d.rectangle([22, 16, 27, 19], fill=C_CRIMSON)
    av.save(BLOCK_DIR / "avatar_default.png")


def generate_widget_sprites():
    btn_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 200, "height": 20, "border": 3}}}
    for name, fill, border, top_acc, bot_acc, rail in [
        ("button.png", C_PANEL, C_BORDER, (38, 38, 46, 255), (16, 16, 20, 255), None),
        ("button_highlighted.png", C_PANEL_HOVER, C_BORDER_HI, (70, 42, 46, 255), (18, 16, 20, 255), C_CRIMSON),
        ("button_disabled.png", C_PANEL_DIS, (34, 34, 40, 220), None, None, None),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(200, 20, fill, border, top_accent=top_acc, bottom_accent=bot_acc, left_rail=rail).save(p)
        save_mcmeta(p, btn_meta)

    slider_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 200, "height": 20, "border": 1}}}
    for name, fill, border in [
        ("slider.png", (15, 15, 19, 255), C_BORDER),
        ("slider_highlighted.png", (19, 19, 25, 255), C_BORDER_HI),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(200, 20, fill, border, top_accent=C_SHADOW_EDGE).save(p)
        save_mcmeta(p, slider_meta)

    handle_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 8, "height": 20, "border": {"left": 2, "top": 2, "right": 2, "bottom": 3}}}}
    for name, fill, border in [
        ("slider_handle.png", (82, 82, 96, 255), (126, 126, 142, 255)),
        ("slider_handle_highlighted.png", C_CRIMSON, C_TEXT),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(8, 20, fill, border).save(p)
        save_mcmeta(p, handle_meta)

    tf_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 200, "height": 20, "border": 1}}}
    for name, fill, border in [
        ("text_field.png", (13, 13, 17, 255), C_BORDER),
        ("text_field_highlighted.png", (17, 17, 23, 255), C_BORDER_HI),
    ]:
        p = SPRITES_WIDGET / name
        draw_rect_panel(200, 20, fill, border, top_accent=C_SHADOW_EDGE).save(p)
        save_mcmeta(p, tf_meta)

    scr_meta = {"gui": {"scaling": {"type": "nine_slice", "width": 6, "height": 32, "border": 1}}}
    p_scr = SPRITES_WIDGET / "scroller.png"
    draw_rect_panel(6, 32, (92, 92, 108, 255), (132, 132, 148, 255)).save(p_scr)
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

    # 20x20 flat matte checkboxes
    for name, checked, hover in [
        ("checkbox.png", False, False),
        ("checkbox_highlighted.png", False, True),
        ("checkbox_selected.png", True, False),
        ("checkbox_selected_highlighted.png", True, True),
    ]:
        cb = draw_rect_panel(20, 20, C_PANEL_HOVER if hover else (16, 16, 21, 255), C_BORDER_HI if hover else C_BORDER)
        if checked:
            cd = ImageDraw.Draw(cb)
            cd.rectangle([3, 3, 16, 16], fill=(24, 50, 34, 255), outline=C_GREEN, width=1)
            cd.line([(5, 10), (8, 13), (14, 6)], fill=C_GREEN, width=2)
        cb.save(SPRITES_WIDGET / name)


def generate_hud_sprites():
    # 182x22 obsidian studio hotbar dock
    hotbar = Image.new("RGBA", (182, 22), (16, 16, 21, 232))
    px = hotbar.load()
    for x in range(182):
        px[x, 0] = C_BORDER
        px[x, 1] = (34, 34, 42, 240)
        px[x, 21] = C_SHADOW_EDGE
    for y in range(22):
        px[0, y] = C_BORDER
        px[181, y] = C_BORDER
    for slot in range(1, 9):
        sx = slot * 20 + 1
        for y in range(2, 21):
            px[sx, y] = (34, 34, 42, 235)
    hotbar.save(SPRITES_HUD / "hotbar.png")

    # 24x23 pro crimson frame + crisp white corner brackets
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
    for cx, cy in [
        (0, 0), (1, 0), (0, 1),
        (22, 0), (23, 0), (23, 1),
        (0, 21), (0, 22), (1, 22),
        (23, 21), (22, 22), (23, 22),
    ]:
        spx[cx, cy] = C_TEXT
    sel.save(SPRITES_HUD / "hotbar_selection.png")

    # Offhand 29x24
    for side in ("hotbar_offhand_left.png", "hotbar_offhand_right.png"):
        off = Image.new("RGBA", (29, 24), C_TRANSPARENT)
        ox = 1 if "left" in side else 6
        box = draw_rect_panel(22, 22, (16, 16, 21, 232), C_BORDER, top_accent=(34, 34, 42, 240))
        off.paste(box, (ox, 1))
        off.save(SPRITES_HUD / side)

    # Experience bar 182x5
    xp_bg = draw_rect_panel(182, 5, (14, 14, 18, 230), C_BORDER)
    xp_bg.save(SPRITES_HUD / "experience_bar_background.png")
    xp_fg = Image.new("RGBA", (182, 5), C_TRANSPARENT)
    xpx = xp_fg.load()
    for x in range(1, 181):
        for y in range(1, 4):
            xpx[x, y] = (72, 184, 112, 255) if y == 1 else C_GREEN
    xp_fg.save(SPRITES_HUD / "experience_bar_progress.png")

    # 15x15 minimal flat crosshair with crisp center dot & outer arms
    ch = Image.new("RGBA", (15, 15), C_TRANSPARENT)
    cpx = ch.load()
    for d in range(3, 6):
        cpx[7, 7 - d] = C_TEXT
        cpx[7, 7 + d] = C_TEXT
        cpx[7 - d, 7] = C_TEXT
        cpx[7 + d, 7] = C_TEXT
    cpx[7, 7] = (240, 240, 242, 200)
    ch.save(SPRITES_HUD / "crosshair.png")

    # Minimal matte HUD vitals (9x9)
    heart_mask = [
        "011000110",
        "111101111",
        "111111111",
        "111111111",
        "111111111",
        "011111110",
        "001111100",
        "000111000",
        "000010000",
    ]
    def is_edge(grid, x, y):
        if grid[y][x] == "0":
            return False
        for dx, dy in [(-1, 0), (1, 0), (0, -1), (0, 1)]:
            nx, ny = x + dx, y + dy
            if nx < 0 or ny < 0 or nx >= 9 or ny >= 9 or grid[ny][nx] == "0":
                return True
        return False

    for hname, fill_mode in [("container.png", "empty"), ("full.png", "full"), ("half.png", "half")]:
        im = Image.new("RGBA", (9, 9), C_TRANSPARENT)
        ipx = im.load()
        for y in range(9):
            for x in range(9):
                if heart_mask[y][x] == "0":
                    continue
                if is_edge(heart_mask, x, y):
                    ipx[x, y] = C_OUTLINE
                else:
                    if fill_mode == "empty":
                        ipx[x, y] = (24, 24, 30, 220)
                    elif fill_mode == "half" and x > 4:
                        ipx[x, y] = (24, 24, 30, 220)
                    else:
                        ipx[x, y] = (224, 86, 86, 255) if y <= 2 and x <= 3 else C_CRIMSON
        im.save(SPRITES_HEART / hname)

    armor_mask = [
        "011101110",
        "111111111",
        "111111111",
        "111111111",
        "111111111",
        "011111110",
        "011111110",
        "001111100",
        "000111000",
    ]
    for aname, fill_mode in [("armor_empty.png", "empty"), ("armor_full.png", "full"), ("armor_half.png", "half")]:
        im = Image.new("RGBA", (9, 9), C_TRANSPARENT)
        ipx = im.load()
        for y in range(9):
            for x in range(9):
                if armor_mask[y][x] == "0":
                    continue
                if is_edge(armor_mask, x, y):
                    ipx[x, y] = C_OUTLINE
                else:
                    if fill_mode == "empty":
                        ipx[x, y] = (24, 24, 30, 200)
                    elif fill_mode == "half" and x > 4:
                        ipx[x, y] = (24, 24, 30, 200)
                    else:
                        ipx[x, y] = (176, 184, 198, 255) if y <= 3 else (130, 138, 152, 255)
        im.save(SPRITES_HUD / aname)

    food_mask = [
        "000111000",
        "001111100",
        "011111110",
        "011111110",
        "001111110",
        "000111100",
        "000011000",
        "000001100",
        "000000000",
    ]
    for fname, fill_mode in [("food_empty.png", "empty"), ("food_full.png", "full"), ("food_half.png", "half")]:
        im = Image.new("RGBA", (9, 9), C_TRANSPARENT)
        ipx = im.load()
        for y in range(9):
            for x in range(9):
                if food_mask[y][x] == "0":
                    continue
                if is_edge(food_mask, x, y):
                    ipx[x, y] = C_OUTLINE
                else:
                    if fill_mode == "empty":
                        ipx[x, y] = (24, 24, 30, 210)
                    elif fill_mode == "half" and x > 4:
                        ipx[x, y] = (24, 24, 30, 210)
                    else:
                        ipx[x, y] = C_BORDER_GOLD if y <= 5 else (210, 204, 194, 255)
        im.save(SPRITES_HUD / fname)


def generate_toasts_and_boss_bars():
    for name, rail in [
        ("advancement.png", C_BORDER_GOLD),
        ("recipe.png", C_GREEN),
        ("system.png", C_CRIMSON),
        ("tutorial.png", C_CYAN_SOFT),
    ]:
        draw_rect_panel(160, 32, (20, 20, 26, 244), C_BORDER, top_accent=(38, 38, 46, 255), left_rail=rail).save(SPRITES_TOAST / name)

    colors = {
        "red": C_CRIMSON,
        "green": C_GREEN,
        "yellow": C_BORDER_GOLD,
        "blue": (66, 134, 196, 255),
        "purple": (146, 92, 186, 255),
        "pink": (208, 102, 152, 255),
        "white": C_TEXT,
    }
    for cname, rgb in colors.items():
        draw_rect_panel(182, 5, (14, 14, 18, 228), C_BORDER).save(SPRITES_BOSS / f"{cname}_background.png")
        fg = Image.new("RGBA", (182, 5), C_TRANSPARENT)
        fpx = fg.load()
        for x in range(1, 181):
            for y in range(1, 4):
                fpx[x, y] = rgb
        fg.save(SPRITES_BOSS / f"{cname}_progress.png")


def generate_menu_backgrounds():
    for name, c1, c2 in [
        ("menu_background.png", (17, 17, 21, 255), (21, 21, 27, 255)),
        ("inworld_menu_background.png", (16, 16, 20, 225), (20, 20, 26, 225)),
        ("menu_list_background.png", (13, 13, 17, 255), (16, 16, 21, 255)),
        ("inworld_menu_list_background.png", (13, 13, 17, 212), (17, 17, 22, 212)),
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
            spx[x, 1] = C_SHADOW_EDGE
        sep.save(MC_GUI / name)


def make_icon(filename: str, drawer_fn):
    img = Image.new("RGBA", (16, 16), C_TRANSPARENT)
    d = ImageDraw.Draw(img)
    drawer_fn(img, d)
    img.save(ICONS_DIR / filename)


def generate_hud_icons():
    def draw_live(img, d):
        d.ellipse([1, 1, 14, 14], fill=C_OUTLINE, outline=(201, 64, 64, 220), width=2)
        d.ellipse([4, 4, 11, 11], fill=C_CRIMSON)
        d.rectangle([6, 6, 7, 7], fill=(245, 130, 130, 255))

    def draw_viewers(img, d):
        d.polygon([(0, 8), (5, 3), (10, 3), (15, 8), (10, 13), (5, 13)], fill=C_OUTLINE)
        d.polygon([(1, 8), (5, 4), (10, 4), (14, 8), (10, 12), (5, 12)], fill=C_TEXT)
        d.ellipse([5, 5, 10, 10], fill=(32, 32, 42, 255))
        d.rectangle([7, 7, 8, 8], fill=C_TEXT)

    def draw_like(img, d):
        d.polygon([(8, 15), (1, 8), (1, 4), (4, 2), (6, 2), (8, 4), (10, 2), (12, 2), (15, 4), (15, 8)], fill=C_OUTLINE)
        pts = [(8, 14), (2, 8), (2, 5), (4, 3), (6, 3), (8, 5), (10, 3), (12, 3), (14, 5), (14, 8)]
        d.polygon(pts, fill=C_CRIMSON)
        d.rectangle([4, 5, 5, 6], fill=(245, 145, 145, 255))

    def draw_diamond(img, d):
        d.polygon([(4, 1), (11, 1), (15, 6), (8, 15), (0, 6)], fill=C_OUTLINE)
        d.polygon([(4, 2), (11, 2), (14, 6), (8, 14), (1, 6)], fill=C_CYAN_SOFT)
        d.line([(2, 6), (13, 6)], fill=(220, 245, 255, 255), width=1)
        d.line([(6, 2), (8, 13)], fill=(54, 132, 168, 255), width=1)

    def draw_tnt(img, d):
        d.rectangle([1, 2, 14, 14], fill=C_OUTLINE)
        d.rectangle([2, 3, 13, 13], fill=C_CRIMSON)
        d.rectangle([2, 6, 13, 9], fill=C_TEXT)
        d.rectangle([3, 7, 4, 8], fill=C_BG_DARK)
        d.rectangle([7, 7, 8, 8], fill=C_BG_DARK)
        d.rectangle([11, 7, 12, 8], fill=C_BG_DARK)
        d.rectangle([7, 0, 8, 2], fill=C_BORDER_GOLD)

    def draw_crown(img, d):
        d.polygon([(0, 14), (0, 4), (5, 7), (8, 2), (11, 7), (15, 4), (15, 14)], fill=C_OUTLINE)
        d.polygon([(1, 13), (1, 5), (5, 8), (8, 3), (11, 8), (14, 5), (14, 13)], fill=C_BORDER_GOLD)
        d.rectangle([1, 11, 14, 13], fill=(238, 192, 86, 255))

    def draw_clock(img, d):
        d.ellipse([0, 0, 15, 15], fill=C_OUTLINE)
        d.ellipse([1, 1, 14, 14], fill=C_PANEL_HOVER, outline=C_TEXT_MUTED, width=1)
        d.line([(7, 7), (7, 4)], fill=C_TEXT, width=1)
        d.line([(7, 7), (11, 7)], fill=C_BORDER_GOLD, width=1)

    def draw_flag(img, d):
        d.rectangle([2, 1, 5, 15], fill=C_OUTLINE)
        d.polygon([(5, 1), (15, 5), (5, 10)], fill=C_OUTLINE)
        d.rectangle([3, 2, 4, 14], fill=C_TEXT)
        d.polygon([(5, 2), (14, 5), (5, 9)], fill=C_GREEN)

    def draw_queue(img, d):
        d.rectangle([1, 2, 14, 6], fill=C_OUTLINE)
        d.rectangle([1, 6, 14, 10], fill=C_OUTLINE)
        d.rectangle([1, 10, 11, 14], fill=C_OUTLINE)
        d.rectangle([2, 3, 13, 5], fill=C_BORDER_GOLD)
        d.rectangle([2, 7, 13, 9], fill=C_TEXT)
        d.rectangle([2, 11, 10, 13], fill=C_TEXT_MUTED)

    def draw_bolt(img, d):
        d.polygon([(9, 0), (3, 8), (7, 8), (5, 15), (13, 6), (9, 6)], fill=C_OUTLINE)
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
    generate_hype_misc_and_block()
    generate_widget_sprites()
    generate_hud_sprites()
    generate_toasts_and_boss_bars()
    generate_menu_backgrounds()
    generate_hud_icons()
    print(f"Generated hype visual assets in {ASSETS_HYPE}")
    print(f"Generated built-in resource pack in {PACK_DIR}")


if __name__ == "__main__":
    main()
