#!/usr/bin/env python3
"""Programmatic asset generator for NethrLink ("Nether Portal" theme).

Generates master vector SVGs and renders high-DPI PNG, ICO, tray, Microsoft Store,
Google Play Store, and Android adaptive launcher assets.
"""

from __future__ import annotations

import os
import shutil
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

# Brand palette
OBSIDIAN_BG = "#0A0A0C"
OBSIDIAN_SURFACE = "#121218"
OBSIDIAN_BORDER = "#1E1E2A"
PORTAL_VIOLET = "#8B2FC9"
PORTAL_MAGENTA = "#C850FF"
ACTIVE_EMERALD = "#2EE6A6"
WARNING_CRIMSON = "#FF4D6D"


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
    accent_primary: str = PORTAL_VIOLET,
    accent_glow: str = PORTAL_MAGENTA,
    badge_color: str | None = None,
    include_bg: bool = True,
    include_cursor: bool = True,
) -> str:
    """Return master SVG for the NethrLink obsidian portal + crossing cursor."""
    bg_rect = (
        f'<rect x="24" y="24" width="464" height="464" rx="108" fill="{OBSIDIAN_BG}"/>'
        if include_bg
        else ""
    )
    badge_svg = ""
    if badge_color:
        badge_svg = (
            f'<circle cx="404" cy="404" r="64" fill="{OBSIDIAN_BG}"/>'
            f'<circle cx="404" cy="404" r="46" fill="{badge_color}"/>'
        )
    cursor_svg = ""
    if include_cursor:
        cursor_svg = f"""
  <!-- Cursor arrow crossing the portal threshold -->
  <g filter="url(#cursorShadow)">
    <path d="M 332 232 L 424 276 L 382 292 L 408 344 L 386 354 L 360 302 L 328 332 Z"
          fill="#FFFFFF" stroke="{OBSIDIAN_BG}" stroke-width="10" stroke-linejoin="round"/>
    <path d="M 294 256 L 340 256" stroke="{ACTIVE_EMERALD}" stroke-width="10" stroke-linecap="round" opacity="0.9"/>
    <path d="M 278 276 L 326 276" stroke="{accent_glow}" stroke-width="8" stroke-linecap="round" opacity="0.8"/>
  </g>"""

    return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
  <defs>
    <linearGradient id="obsidianFrame" x1="0%" y1="0%" x2="100%" y2="100%">
      <stop offset="0%" stop-color="#272738"/>
      <stop offset="50%" stop-color="{OBSIDIAN_BORDER}"/>
      <stop offset="100%" stop-color="#111119"/>
    </linearGradient>
    <radialGradient id="portalGlow" cx="50%" cy="50%" r="55%">
      <stop offset="0%" stop-color="#F1A7FF"/>
      <stop offset="38%" stop-color="{accent_glow}"/>
      <stop offset="78%" stop-color="{accent_primary}"/>
      <stop offset="100%" stop-color="#3B0F5C"/>
    </radialGradient>
    <linearGradient id="voxelWaveA" x1="0%" y1="0%" x2="100%" y2="100%">
      <stop offset="0%" stop-color="#FFFFFF" stop-opacity="0.48"/>
      <stop offset="100%" stop-color="{accent_glow}" stop-opacity="0.10"/>
    </linearGradient>
    <filter id="outerGlow" x="-20%" y="-20%" width="140%" height="140%">
      <feGaussianBlur stdDeviation="12" result="blur"/>
      <feMerge>
        <feMergeNode in="blur"/>
        <feMergeNode in="SourceGraphic"/>
      </feMerge>
    </filter>
    <filter id="cursorShadow" x="-25%" y="-25%" width="150%" height="150%">
      <feDropShadow dx="0" dy="6" stdDeviation="8" flood-color="#000000" flood-opacity="0.75"/>
    </filter>
    <clipPath id="portalInnerClip">
      <rect x="136" y="100" width="240" height="312" rx="34"/>
    </clipPath>
  </defs>

  {bg_rect}

  <!-- Subtle outer portal aura -->
  <rect x="96" y="64" width="320" height="384" rx="54" fill="none" stroke="{accent_glow}" stroke-opacity="0.28" stroke-width="14"/>

  <!-- Obsidian rectangular portal frame -->
  <rect x="104" y="72" width="304" height="368" rx="48" fill="url(#obsidianFrame)" stroke="#35354C" stroke-width="6"/>
  <!-- Corner obsidian block notches -->
  <rect x="116" y="84" width="44" height="44" rx="10" fill="#171722" stroke="#2D2D40" stroke-width="3"/>
  <rect x="352" y="84" width="44" height="44" rx="10" fill="#171722" stroke="#2D2D40" stroke-width="3"/>
  <rect x="116" y="384" width="44" height="44" rx="10" fill="#171722" stroke="#2D2D40" stroke-width="3"/>
  <rect x="352" y="384" width="44" height="44" rx="10" fill="#171722" stroke="#2D2D40" stroke-width="3"/>

  <!-- Portal energy field -->
  <rect x="136" y="100" width="240" height="312" rx="34" fill="url(#portalGlow)" filter="url(#outerGlow)"/>

  <!-- Swirling geometric portal voxels & waves -->
  <g clip-path="url(#portalInnerClip)">
    <path d="M 120 200 Q 210 140 270 210 T 390 190 L 390 270 Q 290 295 240 240 T 120 275 Z" fill="url(#voxelWaveA)"/>
    <path d="M 125 300 Q 220 250 280 315 T 395 295 L 395 370 Q 285 385 230 335 T 125 360 Z" fill="#FFFFFF" fill-opacity="0.18"/>
    <ellipse cx="256" cy="256" rx="78" ry="118" fill="none" stroke="#FFFFFF" stroke-opacity="0.28" stroke-width="6" stroke-dasharray="22 14"/>
    <ellipse cx="256" cy="256" rx="46" ry="72" fill="none" stroke="#FFE6FF" stroke-opacity="0.45" stroke-width="5"/>
    <!-- Geometric portal voxels -->
    <rect x="164" y="132" width="26" height="26" rx="5" fill="#FFFFFF" fill-opacity="0.30"/>
    <rect x="308" y="148" width="22" height="22" rx="5" fill="#FFE8FF" fill-opacity="0.34"/>
    <rect x="184" y="330" width="24" height="24" rx="5" fill="#FFFFFF" fill-opacity="0.26"/>
    <rect x="286" y="346" width="28" height="28" rx="6" fill="#E39EFF" fill-opacity="0.32"/>
    <rect x="236" y="236" width="40" height="40" rx="9" fill="#FFFFFF" fill-opacity="0.22" transform="rotate(45 256 256)"/>
  </g>

  <!-- Inner frame bevel -->
  <rect x="136" y="100" width="240" height="312" rx="34" fill="none" stroke="{accent_glow}" stroke-opacity="0.65" stroke-width="4"/>

  {cursor_svg}
  {badge_svg}
</svg>
"""


def tray_svg(primary: str, glow: str, ring: str) -> str:
    """High-contrast simplified SVG suited for 16-64px system tray rendering."""
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128" width="128" height="128">
  <rect x="18" y="10" width="92" height="108" rx="22" fill="{OBSIDIAN_SURFACE}" stroke="{ring}" stroke-width="10"/>
  <rect x="34" y="26" width="60" height="76" rx="12" fill="{primary}"/>
  <rect x="44" y="38" width="40" height="52" rx="8" fill="{glow}" fill-opacity="0.85"/>
  <circle cx="96" cy="96" r="20" fill="{OBSIDIAN_BG}"/>
  <circle cx="96" cy="96" r="13" fill="{ring}"/>
</svg>
"""


def load_font(name: str, size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    font_path = ASSETS / "fonts" / name
    if font_path.exists():
        return ImageFont.truetype(str(font_path), size=size)
    return ImageFont.load_default()


def generate_wide_tile(icon_png: Path, out_path: Path, width: int, height: int) -> None:
    """Generate Wide310x150Logo style wide banner with Nether Portal glow + wordmark."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img = Image.new("RGBA", (width, height), OBSIDIAN_BG)
    draw = ImageDraw.Draw(img)

    # Subtle portal radial glow behind icon
    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    gdraw = ImageDraw.Draw(glow)
    cx, cy = int(width * 0.25), height // 2
    r = int(height * 0.65)
    gdraw.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(139, 47, 201, 110))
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
    draw.text((tx, int(height * 0.30)), "NethrLink", font=title_font, fill="#F5F5FA")
    draw.text((tx, int(height * 0.60)), "WIRED USB BRIDGE", font=sub_font, fill=ACTIVE_EMERALD)

    # Border line
    draw.rectangle((0, 0, width - 1, height - 1), outline=OBSIDIAN_BORDER, width=max(1, height // 80))
    img.save(out_path)


def generate_play_feature_graphic(icon_png: Path, out_path: Path) -> None:
    """Generate 1024x500 Google Play Feature Graphic."""
    width, height = 1024, 500
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img = Image.new("RGBA", (width, height), OBSIDIAN_BG)

    # Background grid & atmospheric Nether Portal glow
    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    gdraw = ImageDraw.Draw(glow)
    gdraw.ellipse((-60, -80, 560, 560), fill=(139, 47, 201, 125))
    gdraw.ellipse((460, 60, 1080, 580), fill=(46, 230, 166, 45))
    glow = glow.filter(ImageFilter.GaussianBlur(radius=56))
    img = Image.alpha_composite(img, glow)

    draw = ImageDraw.Draw(img)
    for x in range(0, width, 48):
        draw.line([(x, 0), (x, height)], fill=(30, 30, 42, 90), width=1)
    for y in range(0, height, 48):
        draw.line([(0, y), (width, y)], fill=(30, 30, 42, 90), width=1)

    # Portal icon on left
    icon = Image.open(icon_png).convert("RGBA").resize((290, 290), Image.Resampling.LANCZOS)
    img.paste(icon, (78, 105), icon)

    # Bridge line representing PC -> Android handoff
    card = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    cdraw = ImageDraw.Draw(card)
    cdraw.rounded_rectangle((410, 108, 962, 392), radius=24, fill=(18, 18, 24, 240), outline=(42, 42, 60, 255), width=2)
    cdraw.rounded_rectangle((448, 294, 676, 340), radius=10, fill=(18, 52, 44, 255), outline=ACTIVE_EMERALD, width=2)
    cdraw.rounded_rectangle((694, 294, 932, 340), radius=10, fill=(46, 20, 66, 255), outline=PORTAL_MAGENTA, width=2)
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
    draw_centered_pill_text((694, 294, 932, 340), "DIRECT INPUT BRIDGE", PORTAL_MAGENTA)

    img.save(out_path)


def generate_android_adaptive_icons(fg_svg: Path) -> None:
    """Generate Android mipmap PNGs and adaptive icon XML descriptors."""
    anydpi_dir = ANDROID_RES_DIR / "mipmap-anydpi-v26"
    anydpi_dir.mkdir(parents=True, exist_ok=True)
    adaptive_xml = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background"/>
    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>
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
        # Adaptive foreground (centered inside 108dp safe zone)
        render_svg_to_png(fg_svg, d_dir / "ic_launcher_foreground.png", fg_px, fg_px)
        # Legacy square & round launcher icons
        sq = master_img.resize((legacy_px, legacy_px), Image.Resampling.LANCZOS)
        sq.save(d_dir / "ic_launcher.png")

        mask = Image.new("L", (legacy_px, legacy_px), 0)
        mdraw = ImageDraw.Draw(mask)
        mdraw.ellipse((0, 0, legacy_px - 1, legacy_px - 1), fill=255)
        rnd = Image.new("RGBA", (legacy_px, legacy_px), (0, 0, 0, 0))
        rnd.paste(sq, (0, 0), mask)
        rnd.save(d_dir / "ic_launcher_round.png")


def main() -> int:
    for d in (ICONS_DIR, MS_STORE_DIR, PLAY_STORE_DIR, DESKTOP_RES_DIR):
        d.mkdir(parents=True, exist_ok=True)

    # 1. Master SVGs
    master_svg_path = ICONS_DIR / "nethrlink_master.svg"
    master_svg_path.write_text(master_portal_svg(), encoding="utf-8")

    adaptive_fg_svg_path = ICONS_DIR / "nethrlink_adaptive_fg.svg"
    adaptive_fg_svg_path.write_text(
        master_portal_svg(include_bg=False, include_cursor=True), encoding="utf-8"
    )

    tray_defs = {
        "tray_idle": (PORTAL_VIOLET, PORTAL_MAGENTA, "#8B2FC9"),
        "tray_active": (PORTAL_VIOLET, PORTAL_MAGENTA, ACTIVE_EMERALD),
        "tray_disconnected": ("#2C2C3A", "#505068", WARNING_CRIMSON),
    }
    for name, (p, g, r) in tray_defs.items():
        svg_p = ICONS_DIR / f"{name}.svg"
        svg_p.write_text(tray_svg(p, g, r), encoding="utf-8")
        render_svg_to_png(svg_p, ICONS_DIR / f"{name}.png", 64, 64)
        render_svg_to_png(svg_p, ICONS_DIR / f"{name}_32.png", 32, 32)

    # 2. Desktop PNGs & Multi-size Windows ICO
    for sz in (512, 256, 128, 64, 48, 32, 24, 16):
        render_svg_to_png(master_svg_path, ICONS_DIR / f"nethrlink_{sz}.png", sz, sz)
    shutil.copy2(ICONS_DIR / "nethrlink_512.png", ICONS_DIR / "nethrlink.png")
    shutil.copy2(ICONS_DIR / "nethrlink_256.png", DESKTOP_RES_DIR / "nethrlink.png")

    base_ico_img = Image.open(ICONS_DIR / "nethrlink_256.png").convert("RGBA")
    ico_sizes = [(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]
    base_ico_img.save(ICONS_DIR / "nethrlink.ico", format="ICO", sizes=ico_sizes)
    shutil.copy2(ICONS_DIR / "nethrlink.ico", DESKTOP_RES_DIR / "nethrlink.ico")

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

    # 4. Google Play Store & Android Adaptive Assets
    shutil.copy2(ICONS_DIR / "nethrlink_512.png", PLAY_STORE_DIR / "play_store_icon_512.png")
    generate_play_feature_graphic(ICONS_DIR / "nethrlink_512.png", PLAY_STORE_DIR / "feature_graphic_1024x500.png")
    generate_android_adaptive_icons(adaptive_fg_svg_path)

    print("NethrLink assets generated successfully.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
