#!/usr/bin/env python3
"""Programmatic asset generator for NethrLink ("Obsidian Desk Portal" theme).

Generates crisp geometric master SVGs, Android VectorDrawables & adaptive/monochrome
mipmaps, Desktop multi-size PNG/ICO/ICNS, embedded SDL window RGBA header, tray icons,
Microsoft Store assets, and Google Play Store assets.
"""

from __future__ import annotations

import shutil
import struct
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "assets"
ICONS_DIR = ASSETS / "icons"
MS_STORE_DIR = ASSETS / "store" / "microsoft"
PLAY_STORE_DIR = ASSETS / "store" / "play"
ANDROID_RES_DIR = ROOT / "android" / "app" / "src" / "main" / "res"
DESKTOP_RES_DIR = ROOT / "desktop" / "resources"
DESKTOP_UI_DIR = ROOT / "desktop" / "src" / "ui"

# Obsidian Desk Palette (aligned across Android M3 & Desktop Fluent/ImGui)
OBSIDIAN_BG = "#09090B"
OBSIDIAN_SURFACE = "#111114"
OBSIDIAN_SURFACE_2 = "#18181C"
OBSIDIAN_BORDER = "#27272D"
PORTAL_BLUE = "#3B82F6"
PORTAL_BLUE_BRIGHT = "#60A5FA"
PORTAL_VIOLET = "#8B5CF6"
ACTIVE_EMERALD = "#34D399"
WARNING_AMBER = "#FBBF24"
ERROR_CRIMSON = "#EF4444"
INK_PRIMARY = "#F4F4F6"

# Crisp geometric vector paths on a 512x512 canvas (safe zone [100..412]).
# 1. Left host bracket / portal frame
PATH_PORTAL_BRACKET = (
    "M 244 126 H 158 A 36 36 0 0 0 122 162 V 350 A 36 36 0 0 0 158 386 "
    "H 244 A 20 20 0 0 0 244 346 H 170 A 8 8 0 0 1 162 338 V 174 "
    "A 8 8 0 0 1 170 166 H 244 A 20 20 0 0 0 244 126 Z"
)
# 2. Portal threshold seam (cleanly visible above & below the crossing cursor)
PATH_THRESHOLD_TOP = (
    "M 250 176 A 14 14 0 0 1 278 176 V 202 A 14 14 0 0 1 250 202 Z"
)
PATH_THRESHOLD_BOTTOM = (
    "M 250 306 A 14 14 0 0 1 278 306 V 336 A 14 14 0 0 1 250 336 Z"
)
# Unified portal threshold bar (for full-color icon under cursor cutout)
PATH_THRESHOLD_FULL = (
    "M 250 172 A 14 14 0 0 1 278 172 V 340 A 14 14 0 0 1 250 340 Z"
)
# 3. Bold crossing pointer arrow (crosses portal threshold cleanly without nicking bracket)
PATH_CURSOR_OUTER_CUTOUT = (
    "M 230 190 L 398 252 L 340 278 L 372 330 L 330 356 L 298 304 L 250 336 Z"
)
PATH_CURSOR_ARROW = (
    "M 244 204 L 380 254 L 324 278 L 356 330 L 332 344 L 300 292 L 262 322 Z"
)
# 4. Crisp host pulse dot inside the portal cavity (aligned vertically at center)
PATH_LINK_PULSE = (
    "M 192 256 A 14 14 0 1 0 220 256 A 14 14 0 1 0 192 256 Z"
)


def render_svg_to_png(svg_path: Path, png_path: Path, width: int, height: int) -> None:
    """Render an SVG file to a crisp RGBA PNG at exact pixel dimensions."""
    png_path.parent.mkdir(parents=True, exist_ok=True)
    try:
        import cairosvg  # type: ignore

        cairosvg.svg2png(
            url=str(svg_path),
            write_to=str(png_path),
            output_width=width,
            output_height=height,
        )
        return
    except ImportError:
        pass

    rsvg = shutil.which("rsvg-convert")
    if rsvg:
        subprocess.run(
            [
                rsvg,
                "-w",
                str(width),
                "-h",
                str(height),
                "-f",
                "png",
                "-o",
                str(png_path),
                str(svg_path),
            ],
            check=True,
        )
        return

    raise RuntimeError("Neither cairosvg nor rsvg-convert is available to render SVGs.")


def master_portal_svg(
    include_bg: bool = True,
    monochrome_color: str | None = None,
) -> str:
    """Return crisp geometric SVG for the NethrLink portal+cursor mark."""
    if monochrome_color is not None:
        return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
  <path d="{PATH_PORTAL_BRACKET}" fill="{monochrome_color}"/>
  <path d="{PATH_THRESHOLD_TOP}" fill="{monochrome_color}" fill-opacity="0.72"/>
  <path d="{PATH_THRESHOLD_BOTTOM}" fill="{monochrome_color}" fill-opacity="0.72"/>
  <path d="{PATH_CURSOR_ARROW}" fill="{monochrome_color}"/>
</svg>
"""

    bg_svg = (
        f'<rect x="16" y="16" width="480" height="480" rx="112" fill="{OBSIDIAN_BG}" '
        f'stroke="{OBSIDIAN_BORDER}" stroke-width="8"/>'
        if include_bg
        else ""
    )
    cutout_fill = OBSIDIAN_BG
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
  <defs>
    <linearGradient id="portalSeamGrad" x1="0%" y1="0%" x2="0%" y2="100%">
      <stop offset="0%" stop-color="{PORTAL_BLUE_BRIGHT}"/>
      <stop offset="52%" stop-color="{PORTAL_VIOLET}"/>
      <stop offset="100%" stop-color="{ACTIVE_EMERALD}"/>
    </linearGradient>
    <linearGradient id="bracketGrad" x1="0%" y1="0%" x2="100%" y2="100%">
      <stop offset="0%" stop-color="#FFFFFF"/>
      <stop offset="100%" stop-color="#C8CCD6"/>
    </linearGradient>
  </defs>
  {bg_svg}
  <path d="{PATH_PORTAL_BRACKET}" fill="url(#bracketGrad)"/>
  <path d="{PATH_THRESHOLD_FULL}" fill="url(#portalSeamGrad)"/>
  <path d="{PATH_LINK_PULSE}" fill="{ACTIVE_EMERALD}"/>
  <path d="{PATH_CURSOR_OUTER_CUTOUT}" fill="{cutout_fill}"/>
  <path d="{PATH_CURSOR_ARROW}" fill="#FFFFFF"/>
</svg>
"""


def tray_svg(accent_color: str, dot_color: str, muted: bool = False) -> str:
    """High-contrast simplified SVG suited for 16-32px system tray rendering."""
    bracket_fill = "#9CA3B0" if muted else INK_PRIMARY
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128" width="128" height="128">
  <rect x="6" y="6" width="116" height="116" rx="28" fill="{OBSIDIAN_BG}" stroke="{OBSIDIAN_BORDER}" stroke-width="6"/>
  <path d="M 68 26 H 38 A 12 12 0 0 0 26 38 V 90 A 12 12 0 0 0 38 102 H 68 A 6 6 0 0 0 68 90 H 40 V 38 H 68 A 6 6 0 0 0 68 26 Z" fill="{bracket_fill}"/>
  <rect x="62" y="42" width="10" height="44" rx="5" fill="{accent_color}"/>
  <path d="M 56 50 L 102 68 L 83 76 L 94 94 L 84 100 L 73 82 L 60 92 Z" fill="{OBSIDIAN_BG}"/>
  <path d="M 60 54 L 96 68 L 80 74 L 90 91 L 84 95 L 74 78 L 63 87 Z" fill="#FFFFFF"/>
  <circle cx="102" cy="100" r="18" fill="{OBSIDIAN_BG}"/>
  <circle cx="102" cy="100" r="12" fill="{dot_color}"/>
</svg>
"""


def write_android_vector_drawables() -> None:
    """Write crisp Android VectorDrawable XMLs for brand mark, monochrome themed icon, and notification icon."""
    drawable_dir = ANDROID_RES_DIR / "drawable"
    drawable_dir.mkdir(parents=True, exist_ok=True)

    full_logo_xml = f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="512"
    android:viewportHeight="512">
    <path
        android:fillColor="#09090B"
        android:pathData="M128,16H384A112,112 0 0,1 496,128V384A112,112 0 0,1 384,496H128A112,112 0 0,1 16,384V128A112,112 0 0,1 128,16Z" />
    <path
        android:fillColor="#F4F4F6"
        android:pathData="{PATH_PORTAL_BRACKET}" />
    <path
        android:fillColor="#3B82F6"
        android:pathData="{PATH_THRESHOLD_FULL}" />
    <path
        android:fillColor="#34D399"
        android:pathData="{PATH_LINK_PULSE}" />
    <path
        android:fillColor="#09090B"
        android:pathData="{PATH_CURSOR_OUTER_CUTOUT}" />
    <path
        android:fillColor="#FFFFFF"
        android:pathData="{PATH_CURSOR_ARROW}" />
</vector>
"""
    (drawable_dir / "ic_nethrlink_logo.xml").write_text(full_logo_xml, encoding="utf-8")

    mono_xml = f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="512"
    android:viewportHeight="512">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{PATH_PORTAL_BRACKET}" />
    <path
        android:fillColor="#FFFFFFFF"
        android:fillAlpha="0.72"
        android:pathData="{PATH_THRESHOLD_TOP}" />
    <path
        android:fillColor="#FFFFFFFF"
        android:fillAlpha="0.72"
        android:pathData="{PATH_THRESHOLD_BOTTOM}" />
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{PATH_CURSOR_ARROW}" />
</vector>
"""
    (drawable_dir / "ic_nethrlink_monochrome.xml").write_text(mono_xml, encoding="utf-8")

    stat_xml = f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="512"
    android:viewportHeight="512">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{PATH_PORTAL_BRACKET}" />
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{PATH_THRESHOLD_TOP}" />
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{PATH_THRESHOLD_BOTTOM}" />
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{PATH_CURSOR_ARROW}" />
</vector>
"""
    (drawable_dir / "ic_stat_nethrlink.xml").write_text(stat_xml, encoding="utf-8")


def write_icns(png_paths: dict[int, Path], out_icns: Path) -> None:
    """Assemble a standard Apple .icns container wrapping PNG icons (16..512px)."""
    chunk_types = {
        16: b"icp4",
        32: b"icp5",
        64: b"icp6",
        128: b"ic07",
        256: b"ic08",
        512: b"ic09",
    }
    chunks = bytearray()
    for sz, ctype in chunk_types.items():
        p = png_paths.get(sz)
        if not p or not p.exists():
            continue
        data = p.read_bytes()
        chunks.extend(ctype)
        chunks.extend(struct.pack(">I", len(data) + 8))
        chunks.extend(data)
    total_len = 8 + len(chunks)
    out_icns.parent.mkdir(parents=True, exist_ok=True)
    out_icns.write_bytes(b"icns" + struct.pack(">I", total_len) + bytes(chunks))


def write_desktop_logo_rgba_header(png_64: Path, out_hpp: Path) -> None:
    """Emit a compact 64x64 RGBA byte array header for SDL_SetWindowIcon on Linux/Windows."""
    img = Image.open(png_64).convert("RGBA").resize((64, 64), Image.Resampling.LANCZOS)
    raw = img.tobytes()
    lines = [
        "#pragma once",
        "// Auto-generated by scripts/generate_assets.py — do not edit manually.",
        "#include <cstdint>",
        "",
        "namespace nethrlink::desktop::ui {",
        "inline constexpr int kAppIconSize = 64;",
        "inline constexpr uint8_t kAppIconRgba64[64 * 64 * 4] = {",
    ]
    for i in range(0, len(raw), 16):
        chunk = ", ".join(f"0x{b:02x}" for b in raw[i : i + 16])
        lines.append(f"    {chunk},")
    lines.append("};")
    lines.append("} // namespace nethrlink::desktop::ui")
    lines.append("")
    out_hpp.parent.mkdir(parents=True, exist_ok=True)
    out_hpp.write_text("\n".join(lines), encoding="utf-8")


def load_font(name: str, size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    font_path = ASSETS / "fonts" / name
    if font_path.exists():
        return ImageFont.truetype(str(font_path), size=size)
    return ImageFont.load_default()


def generate_wide_tile(icon_png: Path, out_path: Path, width: int, height: int) -> None:
    """Generate Wide310x150Logo style wide banner with crisp portal icon + wordmark."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img = Image.new("RGBA", (width, height), OBSIDIAN_BG)

    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    gdraw = ImageDraw.Draw(glow)
    cx, cy = int(width * 0.23), height // 2
    r = int(height * 0.58)
    gdraw.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(59, 130, 246, 75))
    glow = glow.filter(ImageFilter.GaussianBlur(radius=max(8, height // 10)))
    img = Image.alpha_composite(img, glow)

    icon = Image.open(icon_png).convert("RGBA")
    icon_sz = int(height * 0.68)
    icon = icon.resize((icon_sz, icon_sz), Image.Resampling.LANCZOS)
    img.paste(icon, (int(width * 0.10), (height - icon_sz) // 2), icon)

    draw = ImageDraw.Draw(img)
    title_font = load_font("Inter-Regular.ttf", max(18, int(height * 0.23)))
    sub_font = load_font("JetBrainsMono-Regular.ttf", max(10, int(height * 0.095)))

    tx = int(width * 0.14) + icon_sz
    draw.text((tx, int(height * 0.30)), "NethrLink", font=title_font, fill=INK_PRIMARY)
    draw.text((tx, int(height * 0.60)), "WIRED USB BRIDGE", font=sub_font, fill=ACTIVE_EMERALD)

    draw.rectangle((0, 0, width - 1, height - 1), outline=OBSIDIAN_BORDER, width=max(1, height // 80))
    img.save(out_path)


def generate_play_feature_graphic(icon_png: Path, out_path: Path) -> None:
    """Generate 1024x500 Google Play Feature Graphic."""
    width, height = 1024, 500
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img = Image.new("RGBA", (width, height), OBSIDIAN_BG)

    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    gdraw = ImageDraw.Draw(glow)
    gdraw.ellipse((-60, -80, 540, 540), fill=(59, 130, 246, 90))
    gdraw.ellipse((460, 60, 1080, 580), fill=(52, 211, 153, 45))
    glow = glow.filter(ImageFilter.GaussianBlur(radius=56))
    img = Image.alpha_composite(img, glow)

    draw = ImageDraw.Draw(img)
    for x in range(0, width, 48):
        draw.line([(x, 0), (x, height)], fill=(39, 39, 45, 70), width=1)
    for y in range(0, height, 48):
        draw.line([(0, y), (width, y)], fill=(39, 39, 45, 70), width=1)

    icon = Image.open(icon_png).convert("RGBA").resize((290, 290), Image.Resampling.LANCZOS)
    img.paste(icon, (78, 105), icon)

    card = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    cdraw = ImageDraw.Draw(card)
    cdraw.rounded_rectangle((410, 108, 962, 392), radius=24, fill=(17, 17, 20, 242), outline=(39, 39, 45, 255), width=2)
    cdraw.rounded_rectangle((448, 294, 676, 340), radius=10, fill=(16, 48, 38, 255), outline=ACTIVE_EMERALD, width=2)
    cdraw.rounded_rectangle((694, 294, 932, 340), radius=10, fill=(22, 38, 68, 255), outline=PORTAL_BLUE, width=2)
    img = Image.alpha_composite(img, card)

    draw = ImageDraw.Draw(img)
    title_font = load_font("Inter-Regular.ttf", 66)
    tag_font = load_font("Inter-Regular.ttf", 24)
    mono_font = load_font("JetBrainsMono-Regular.ttf", 17)

    def draw_centered_pill_text(rect: tuple[int, int, int, int], text: str, fill: str) -> None:
        bbox = draw.textbbox((0, 0), text, font=mono_font)
        tw = bbox[2] - bbox[0]
        th = bbox[3] - bbox[1]
        px = rect[0] + (rect[2] - rect[0] - tw) // 2 - bbox[0]
        py = rect[1] + (rect[3] - rect[1] - th) // 2 - bbox[1]
        draw.text((px, py), text, font=mono_font, fill=fill)

    draw.text((448, 142), "NethrLink", font=title_font, fill="#FFFFFF")
    draw.text((448, 228), "Seamless PC <-> Android Cursor & Keyboard", font=tag_font, fill="#D5D5E2")
    draw_centered_pill_text((448, 294, 676, 340), "WIRED USB (ADB)", ACTIVE_EMERALD)
    draw_centered_pill_text((694, 294, 932, 340), "DIRECT INPUT BRIDGE", PORTAL_BLUE_BRIGHT)

    img.save(out_path)


def generate_android_adaptive_icons(fg_svg: Path) -> None:
    """Generate Android mipmap PNGs and adaptive/monochrome icon XML descriptors."""
    anydpi_dir = ANDROID_RES_DIR / "mipmap-anydpi-v26"
    anydpi_dir.mkdir(parents=True, exist_ok=True)
    adaptive_xml = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background"/>
    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>
    <monochrome android:drawable="@drawable/ic_nethrlink_monochrome"/>
</adaptive-icon>
"""
    (anydpi_dir / "ic_launcher.xml").write_text(adaptive_xml, encoding="utf-8")
    (anydpi_dir / "ic_launcher_round.xml").write_text(adaptive_xml, encoding="utf-8")

    values_dir = ANDROID_RES_DIR / "values"
    values_dir.mkdir(parents=True, exist_ok=True)
    (values_dir / "ic_launcher_background.xml").write_text(
        f'<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">{OBSIDIAN_BG}</color>\n</resources>\n',
        encoding="utf-8",
    )

    densities = {
        "mdpi": (48, 108),
        "hdpi": (72, 162),
        "xhdpi": (96, 216),
        "xxhdpi": (144, 324),
        "xxxhdpi": (192, 432),
    }
    master_512 = ICONS_DIR / "nethrlink_512.png"
    master_img = Image.open(master_512).convert("RGBA")

    for density, (legacy_px, fg_px) in densities.items():
        d_dir = ANDROID_RES_DIR / f"mipmap-{density}"
        d_dir.mkdir(parents=True, exist_ok=True)
        render_svg_to_png(fg_svg, d_dir / "ic_launcher_foreground.png", fg_px, fg_px)
        sq = master_img.resize((legacy_px, legacy_px), Image.Resampling.LANCZOS)
        sq.save(d_dir / "ic_launcher.png")

        mask = Image.new("L", (legacy_px, legacy_px), 0)
        mdraw = ImageDraw.Draw(mask)
        mdraw.ellipse((0, 0, legacy_px - 1, legacy_px - 1), fill=255)
        rnd = Image.new("RGBA", (legacy_px, legacy_px), (0, 0, 0, 0))
        rnd.paste(sq, (0, 0), mask)
        rnd.save(d_dir / "ic_launcher_round.png")


def main() -> int:
    for d in (ICONS_DIR, MS_STORE_DIR, PLAY_STORE_DIR, DESKTOP_RES_DIR, DESKTOP_UI_DIR):
        d.mkdir(parents=True, exist_ok=True)

    # 1. Master SVGs
    master_svg_path = ICONS_DIR / "nethrlink_master.svg"
    master_svg_path.write_text(master_portal_svg(include_bg=True), encoding="utf-8")

    adaptive_fg_svg_path = ICONS_DIR / "nethrlink_adaptive_fg.svg"
    adaptive_fg_svg_path.write_text(master_portal_svg(include_bg=False), encoding="utf-8")

    mono_svg_path = ICONS_DIR / "nethrlink_monochrome.svg"
    mono_svg_path.write_text(
        master_portal_svg(include_bg=False, monochrome_color="#FFFFFF"), encoding="utf-8"
    )

    tray_defs = {
        "tray_idle": (PORTAL_BLUE, PORTAL_BLUE_BRIGHT, False),
        "tray_active": (PORTAL_BLUE, ACTIVE_EMERALD, False),
        "tray_disconnected": ("#52525B", ERROR_CRIMSON, True),
    }
    for name, (accent, dot, muted) in tray_defs.items():
        svg_p = ICONS_DIR / f"{name}.svg"
        svg_p.write_text(tray_svg(accent, dot, muted), encoding="utf-8")
        render_svg_to_png(svg_p, ICONS_DIR / f"{name}.png", 64, 64)
        render_svg_to_png(svg_p, ICONS_DIR / f"{name}_32.png", 32, 32)

    # 2. Desktop PNGs, ICO, ICNS, and embedded SDL icon header
    png_by_size: dict[int, Path] = {}
    for sz in (512, 256, 128, 64, 48, 32, 24, 16):
        out_p = ICONS_DIR / f"nethrlink_{sz}.png"
        render_svg_to_png(master_svg_path, out_p, sz, sz)
        png_by_size[sz] = out_p
    shutil.copy2(ICONS_DIR / "nethrlink_512.png", ICONS_DIR / "nethrlink.png")
    shutil.copy2(ICONS_DIR / "nethrlink_256.png", DESKTOP_RES_DIR / "nethrlink.png")

    base_ico_img = Image.open(ICONS_DIR / "nethrlink_256.png").convert("RGBA")
    ico_sizes = [(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]
    base_ico_img.save(ICONS_DIR / "nethrlink.ico", format="ICO", sizes=ico_sizes)
    shutil.copy2(ICONS_DIR / "nethrlink.ico", DESKTOP_RES_DIR / "nethrlink.ico")

    write_icns(png_by_size, ICONS_DIR / "nethrlink.icns")
    shutil.copy2(ICONS_DIR / "nethrlink.icns", DESKTOP_RES_DIR / "nethrlink.icns")

    write_desktop_logo_rgba_header(ICONS_DIR / "nethrlink_64.png", DESKTOP_UI_DIR / "logo_rgba.hpp")

    # 3. Microsoft Store Assets
    ms_squares = {
        "StoreLogo.png": 50,
        "StoreLogo.scale-100.png": 50,
        "StoreLogo.scale-200.png": 100,
        "StoreLogo.scale-400.png": 200,
        "Square44x44Logo.png": 44,
        "Square44x44Logo.scale-200.png": 88,
        "Square150x150Logo.png": 150,
        "Square150x150Logo.scale-200.png": 300,
    }
    for fname, px in ms_squares.items():
        render_svg_to_png(master_svg_path, MS_STORE_DIR / fname, px, px)

    generate_wide_tile(ICONS_DIR / "nethrlink_512.png", MS_STORE_DIR / "Wide310x150Logo.png", 310, 150)
    generate_wide_tile(ICONS_DIR / "nethrlink_512.png", MS_STORE_DIR / "Wide310x150Logo.scale-200.png", 620, 300)

    # 4. Google Play Store & Android Vector + Adaptive Assets
    shutil.copy2(ICONS_DIR / "nethrlink_512.png", PLAY_STORE_DIR / "play_store_icon_512.png")
    generate_play_feature_graphic(ICONS_DIR / "nethrlink_512.png", PLAY_STORE_DIR / "feature_graphic_1024x500.png")
    write_android_vector_drawables()
    generate_android_adaptive_icons(adaptive_fg_svg_path)

    print("NethrLink assets generated successfully.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
