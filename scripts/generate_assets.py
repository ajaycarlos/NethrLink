#!/usr/bin/env python3
"""Programmatic asset generator for NethrLink ("Obsidian & Nether Portal" theme).

Generates crisp pixel-authentic Obsidian + Nether Portal master SVGs, Android
VectorDrawables & adaptive/monochrome mipmaps, Desktop multi-size PNG/ICO/ICNS,
embedded SDL window RGBA header, seamless 32x32 OpenGL portal tile header,
tray icons, Microsoft Store assets, and Google Play Store assets.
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

# Unified Obsidian & Nether Portal Palette
OBSIDIAN_BG = "#09090B"
OBSIDIAN_STONE_DARK = "#0E0C15"
OBSIDIAN_STONE_MID = "#171324"
OBSIDIAN_STONE_HIGH = "#261E3B"
OBSIDIAN_BORDER = "#3B2D5E"
PORTAL_GLOW_PURPLE = "#A855F7"
PORTAL_BRIGHT_LAVENDER = "#C084FC"
PORTAL_DEEP_VIOLET = "#7E22CE"
ACTIVE_EMERALD = "#34D399"
ERROR_CRIMSON = "#EF4444"
INK_PRIMARY = "#FFFFFF"
INK_SECONDARY = "#E4E4E7"

# Authentic 8-shade purple palette sampled & refined from the Nether Portal texture
PORTAL_SHADES = [
    "#1C044E",  # 0: deepest shadow void
    "#290570",  # 1: dark indigo
    "#370B86",  # 2: royal nether purple
    "#4A1498",  # 3: mid portal violet
    "#5E21B2",  # 4: luminous violet
    "#7834CC",  # 5: bright amethyst
    "#9850E8",  # 6: swirling highlight
    "#C084FC",  # 7: radiant vortex core spark
]

# 16x16 canonical swirling Nether Portal vortex tile (seamless 4-way pinwheel swirl inspired by 65fd8976.png)
PORTAL_TILE_16 = [
    [1, 1, 2, 3, 2, 1, 0, 1, 2, 3, 4, 3, 2, 1, 0, 1],
    [1, 2, 4, 5, 4, 2, 1, 0, 1, 3, 5, 6, 4, 2, 1, 1],
    [2, 3, 5, 6, 5, 3, 1, 1, 2, 4, 6, 5, 3, 2, 1, 2],
    [2, 4, 4, 3, 5, 4, 2, 1, 2, 3, 4, 3, 2, 2, 3, 2],
    [1, 3, 2, 2, 4, 6, 5, 3, 1, 1, 2, 2, 3, 4, 5, 3],
    [0, 1, 2, 3, 5, 7, 6, 4, 2, 0, 1, 2, 4, 6, 4, 1],
    [1, 0, 1, 4, 6, 5, 4, 5, 3, 1, 0, 2, 5, 5, 3, 1],
    [2, 1, 2, 5, 4, 2, 2, 4, 5, 3, 1, 1, 3, 4, 2, 1],
    [3, 2, 3, 4, 3, 1, 2, 5, 6, 5, 2, 1, 2, 2, 1, 2],
    [2, 4, 5, 3, 1, 0, 2, 4, 7, 6, 4, 2, 1, 0, 1, 2],
    [1, 3, 6, 4, 2, 1, 1, 3, 5, 5, 5, 3, 2, 1, 2, 3],
    [1, 2, 4, 5, 3, 2, 1, 1, 2, 3, 4, 5, 4, 2, 1, 1],
    [2, 1, 2, 3, 4, 5, 3, 2, 1, 2, 3, 4, 5, 3, 1, 0],
    [2, 2, 1, 2, 4, 6, 5, 3, 1, 0, 1, 3, 5, 4, 2, 1],
    [1, 3, 2, 1, 2, 4, 5, 4, 2, 1, 1, 2, 4, 3, 2, 1],
    [1, 2, 3, 2, 1, 2, 3, 2, 1, 1, 2, 3, 3, 2, 1, 1],
]

# 12x12 centered swirling Nether Portal vortex for the obsidian-framed app icon
ICON_PORTAL_12 = [
    [1, 2, 2, 3, 4, 3, 2, 1, 1, 2, 3, 2],
    [1, 2, 4, 5, 6, 5, 3, 2, 1, 2, 4, 2],
    [2, 3, 5, 6, 5, 4, 3, 2, 2, 3, 5, 3],
    [2, 4, 5, 3, 2, 3, 4, 5, 4, 3, 4, 2],
    [1, 3, 4, 2, 4, 6, 7, 6, 5, 2, 2, 1],
    [1, 2, 3, 3, 6, 7, 6, 4, 4, 3, 1, 1],
    [1, 1, 3, 4, 5, 6, 7, 6, 3, 3, 2, 1],
    [1, 2, 2, 5, 6, 7, 6, 4, 2, 4, 3, 1],
    [2, 4, 3, 4, 5, 4, 3, 2, 3, 5, 4, 2],
    [3, 5, 3, 2, 2, 3, 4, 5, 6, 5, 3, 2],
    [2, 4, 2, 1, 2, 3, 5, 6, 5, 4, 2, 1],
    [2, 3, 2, 1, 1, 2, 3, 4, 3, 2, 2, 1],
]


def _hex_to_rgb(hex_col: str) -> tuple[int, int, int]:
    h = hex_col.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))


def _grouped_pixel_paths(
    grid: list[list[int]],
    origin_x: float,
    origin_y: float,
    cell_size: float,
    palette: list[str],
) -> list[tuple[str, str]]:
    """Group pixel grid cells by shade into single SVG/VectorDrawable path strings."""
    by_color: dict[str, list[str]] = {}
    for row_idx, row in enumerate(grid):
        y = origin_y + row_idx * cell_size
        for col_idx, shade in enumerate(row):
            x = origin_x + col_idx * cell_size
            col = palette[shade % len(palette)]
            by_color.setdefault(col, []).append(
                f"M{x:.2f},{y:.2f}h{cell_size:.2f}v{cell_size:.2f}h-{cell_size:.2f}z"
            )
    return [(col, "".join(cmds)) for col, cmds in by_color.items()]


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


# Tilted white mouse cursor polygon in 512x512 logo space (smaller, bottom-right corner, clear of vortex core).
# Tip at (308, 276), pointing up-left/inward at a crisp natural tilt; stays inside Android adaptive safe zone [96..416].
LOGO_CURSOR_PATH_512 = (
    "M308,276 L315,371 L340,347 L360,384 L379,374 L358,337 L392,334 Z"
)
# Tilted cursor polygon in 128x128 tray space (smaller, right side, matching master portal logo).
TRAY_CURSOR_PATH_128 = (
    "M76,68 L78,94 L85,87 L90,97 L95,94 L90,84 L99,83 Z"
)
MONO_CUTOUT_PATH_512 = (
    "M120,76 H392 A28,28 0 0,1 420,104 V316 L396,316 L372,272 L292,262 L298,382 "
    "L338,370 L358,402 L396,386 L420,386 V408 A28,28 0 0,1 392,436 H120 "
    "A28,28 0 0,1 92,408 V104 A28,28 0 0,1 120,76 Z "
    "M148,132 V380 H282 V252 H364 V132 Z"
)


def master_portal_svg(
    include_bg: bool = True,
    monochrome_color: str | None = None,
) -> str:
    """Return editable, layered Obsidian Frame + pixelated Nether Portal vortex SVG."""
    if monochrome_color is not None:
        return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
  <g id="layer-frame" data-layer="Obsidian Frame">
    <path d="{MONO_CUTOUT_PATH_512}" fill="{monochrome_color}" fill-rule="evenodd"/>
  </g>
  <g id="layer-portal" data-layer="Nether Portal Vortex">
    <path d="M190,176 H322 V246 H284 V308 H190 Z" fill="{monochrome_color}" fill-opacity="0.72"/>
  </g>
  <g id="layer-cursor" data-layer="Cursor">
    <path d="{LOGO_CURSOR_PATH_512}" fill="{monochrome_color}"/>
  </g>
</svg>
"""

    bg_layer = (
        f"""  <g id="layer-background" data-layer="Background Tile">
    <rect x="16" y="16" width="480" height="480" rx="108" fill="{OBSIDIAN_BG}" stroke="{OBSIDIAN_BORDER}" stroke-width="6"/>
  </g>"""
        if include_bg
        else ""
    )

    # Obsidian portal stone frame enclosing a 12x12 pixelated swirling Nether Portal cavity [124..388]
    # Cavity size = 264x264 (each pixel = 22x22)
    pixel_paths = _grouped_pixel_paths(
        ICON_PORTAL_12, origin_x=124.0, origin_y=124.0, cell_size=22.0, palette=PORTAL_SHADES
    )
    pixel_svg = "\n      ".join(
        f'<path d="{d}" fill="{col}"/>' for col, d in pixel_paths
    )

    return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
  <title>NethrLink Canonical Brand Mark</title>
  <defs>
    <radialGradient id="portalAura" cx="50%" cy="50%" r="54%">
      <stop offset="0%" stop-color="{PORTAL_GLOW_PURPLE}" stop-opacity="0.46"/>
      <stop offset="68%" stop-color="{PORTAL_DEEP_VIOLET}" stop-opacity="0.18"/>
      <stop offset="100%" stop-color="{OBSIDIAN_BG}" stop-opacity="0.0"/>
    </radialGradient>
    <linearGradient id="obsidianFrameGrad" x1="0%" y1="0%" x2="100%" y2="100%">
      <stop offset="0%" stop-color="{OBSIDIAN_STONE_HIGH}"/>
      <stop offset="48%" stop-color="{OBSIDIAN_STONE_MID}"/>
      <stop offset="100%" stop-color="{OBSIDIAN_STONE_DARK}"/>
    </linearGradient>
    <clipPath id="portalCavityClip">
      <rect x="124" y="124" width="264" height="264" rx="14"/>
    </clipPath>
  </defs>
{bg_layer}
  <g id="layer-aura" data-layer="Portal Aura">
    <circle cx="256" cy="256" r="218" fill="url(#portalAura)"/>
  </g>
  <g id="layer-frame" data-layer="Obsidian Frame">
    <!-- Obsidian outer monolith frame -->
    <rect x="76" y="76" width="360" height="360" rx="44" fill="url(#obsidianFrameGrad)" stroke="#4C3778" stroke-width="4"/>
    <!-- Stylized obsidian stone block facets -->
    <rect x="86" y="86" width="76" height="30" rx="4" fill="#2F234B" fill-opacity="0.65"/>
    <rect x="218" y="86" width="94" height="26" rx="4" fill="#231A38" fill-opacity="0.65"/>
    <rect x="350" y="86" width="76" height="32" rx="4" fill="#171226" fill-opacity="0.75"/>
    <rect x="86" y="394" width="84" height="32" rx="4" fill="#151022" fill-opacity="0.80"/>
    <rect x="236" y="396" width="96" height="30" rx="4" fill="#2B2044" fill-opacity="0.65"/>
    <rect x="86" y="176" width="28" height="106" rx="4" fill="#271D40" fill-opacity="0.65"/>
    <rect x="398" y="216" width="28" height="114" rx="4" fill="#231A38" fill-opacity="0.65"/>
  </g>
  <g id="layer-portal" data-layer="Nether Portal Vortex">
    <!-- Deep purple pixelated Nether Portal vortex interior -->
    <g clip-path="url(#portalCavityClip)">
      {pixel_svg}
      <!-- Subtle inner swirling highlight overlay -->
      <rect x="200" y="200" width="112" height="112" rx="56" fill="{PORTAL_BRIGHT_LAVENDER}" fill-opacity="0.16"/>
    </g>
    <!-- Crisp luminous portal rim inside obsidian frame -->
    <rect x="124" y="124" width="264" height="264" rx="14" fill="none" stroke="{PORTAL_BRIGHT_LAVENDER}" stroke-opacity="0.78" stroke-width="5"/>
  </g>
  <g id="layer-cursor" data-layer="Cursor">
    <!-- Tilted white cursor with bold black outline (smaller, right side) -->
    <path d="{LOGO_CURSOR_PATH_512}" fill="#FFFFFF" stroke="#000000" stroke-width="14" stroke-linejoin="round" stroke-linecap="round"/>
    <path d="{LOGO_CURSOR_PATH_512}" fill="#FFFFFF"/>
  </g>
</svg>
"""


def tray_svg(accent_color: str, dot_color: str, muted: bool = False) -> str:
    """High-contrast pixelated Obsidian Portal SVG for system tray rendering without status dots."""
    (void_dot := dot_color)
    del void_dot
    tray_palette = (
        ["#1A102B", "#261842", "#352259", "#462E73", "#583B8E", "#6B4BA6", "#7F5DC0", "#9574DB"]
        if muted
        else PORTAL_SHADES
    )
    tray_grid_6 = [row[::2] for row in ICON_PORTAL_12[::2]]
    pixel_paths = _grouped_pixel_paths(
        tray_grid_6, origin_x=30.0, origin_y=30.0, cell_size=11.3333, palette=tray_palette
    )
    pixel_svg = "\n    ".join(f'<path d="{d}" fill="{col}"/>' for col, d in pixel_paths)
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128" width="128" height="128">
  <defs>
    <clipPath id="trayPortalClip">
      <rect x="30" y="30" width="68" height="68" rx="6"/>
    </clipPath>
  </defs>
  <rect x="6" y="6" width="116" height="116" rx="28" fill="{OBSIDIAN_BG}" stroke="{accent_color}" stroke-width="6"/>
  <rect x="18" y="18" width="92" height="92" rx="14" fill="{OBSIDIAN_STONE_MID}" stroke="{accent_color}" stroke-width="4"/>
  <g clip-path="url(#trayPortalClip)">
    {pixel_svg}
  </g>
  <rect x="30" y="30" width="68" height="68" rx="6" fill="none" stroke="{PORTAL_BRIGHT_LAVENDER}" stroke-opacity="0.72" stroke-width="2.5"/>
  <path d="{TRAY_CURSOR_PATH_128}" fill="#FFFFFF" stroke="#000000" stroke-width="5.5" stroke-linejoin="round" stroke-linecap="round"/>
  <path d="{TRAY_CURSOR_PATH_128}" fill="#FFFFFF"/>
</svg>
"""


def write_android_vector_drawables() -> None:
    """Write crisp Android VectorDrawable XMLs for brand mark, monochrome themed icon, and notification icon."""
    drawable_dir = ANDROID_RES_DIR / "drawable"
    drawable_dir.mkdir(parents=True, exist_ok=True)

    pixel_paths = _grouped_pixel_paths(
        ICON_PORTAL_12, origin_x=124.0, origin_y=124.0, cell_size=22.0, palette=PORTAL_SHADES
    )
    pixel_vector_nodes = "\n".join(
        f'    <path\n        android:fillColor="{col}"\n        android:pathData="{d}" />'
        for col, d in pixel_paths
    )

    full_logo_xml = f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="512"
    android:viewportHeight="512">
    <path
        android:fillColor="#09090B"
        android:pathData="M124,16H388A108,108 0 0,1 496,124V388A108,108 0 0,1 388,496H124A108,108 0 0,1 16,388V124A108,108 0 0,1 124,16Z" />
    <path
        android:fillColor="#171324"
        android:strokeColor="#4C3778"
        android:strokeWidth="6"
        android:pathData="M120,76H392A44,44 0 0,1 436,120V392A44,44 0 0,1 392,436H120A44,44 0 0,1 76,392V120A44,44 0 0,1 120,76Z" />
    <path
        android:fillColor="#2F234B"
        android:pathData="M88,88h74v28h-74zM220,88h92v24h-92zM236,396h96v28h-96zM88,180h26v104h-26zM398,216h26v110h-26z" />
{pixel_vector_nodes}
    <path
        android:fillColor="#00000000"
        android:strokeColor="#C084FC"
        android:strokeAlpha="0.82"
        android:strokeWidth="6"
        android:pathData="M136,124H376A12,12 0 0,1 388,136V376A12,12 0 0,1 376,388H136A12,12 0 0,1 124,376V136A12,12 0 0,1 136,124Z" />
    <path
        android:fillColor="#FFFFFF"
        android:strokeColor="#000000"
        android:strokeWidth="14"
        android:strokeLineJoin="round"
        android:strokeLineCap="round"
        android:pathData="{LOGO_CURSOR_PATH_512}" />
    <path
        android:fillColor="#FFFFFF"
        android:pathData="{LOGO_CURSOR_PATH_512}" />
</vector>
"""
    (drawable_dir / "ic_nethrlink_logo.xml").write_text(full_logo_xml, encoding="utf-8")

    # For Android monochrome / status bar notification icon (where OS tints non-transparent pixels),
    # draw the portal frame clipped around the right-side cursor cutout + crisp tilted cursor inside.
    mono_xml = f"""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="512"
    android:viewportHeight="512">
    <path
        android:fillColor="#FFFFFFFF"
        android:fillType="evenOdd"
        android:pathData="{MONO_CUTOUT_PATH_512}" />
    <path
        android:fillColor="#FFFFFFFF"
        android:fillAlpha="0.72"
        android:pathData="M190,176H322V246H284V308H190Z" />
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{LOGO_CURSOR_PATH_512}" />
</vector>
"""
    (drawable_dir / "ic_nethrlink_monochrome.xml").write_text(mono_xml, encoding="utf-8")
    (drawable_dir / "ic_stat_nethrlink.xml").write_text(mono_xml, encoding="utf-8")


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


def write_desktop_portal_texture_header(out_hpp: Path) -> None:
    """Emit a seamless 32x32 Nether Portal pixel-art RGBA tile for ImGui GPU texture upload."""
    # Build 32x32 seamless 2x2 grid of the 16x16 vortex with subtle quadrant twist
    size = 32
    raw = bytearray()
    palette_rgb = [_hex_to_rgb(c) for c in PORTAL_SHADES]
    for y in range(size):
        for x in range(size):
            tx = x % 16
            ty = y % 16
            quad = ((x // 16) ^ (y // 16)) & 1
            if quad:
                # Mirror slightly across diagonal for rich multi-vortex look while keeping 32x32 seamless
                idx = PORTAL_TILE_16[(15 - ty) % 16][(tx + 3) % 16]
            else:
                idx = PORTAL_TILE_16[ty][tx]
            r, g, b = palette_rgb[idx]
            raw.extend((r, g, b, 255))

    lines = [
        "#pragma once",
        "// Auto-generated by scripts/generate_assets.py — do not edit manually.",
        "#include <cstdint>",
        "",
        "namespace nethrlink::desktop::ui {",
        f"inline constexpr int kPortalTileSize = {size};",
        f"inline constexpr uint8_t kPortalTileRgba32[{size} * {size} * 4] = {{",
    ]
    for i in range(0, len(raw), 16):
        chunk = ", ".join(f"0x{b:02x}" for b in raw[i : i + 16])
        lines.append(f"    {chunk},")
    lines.append("};")
    lines.append("} // namespace nethrlink::desktop::ui")
    lines.append("")
    out_hpp.parent.mkdir(parents=True, exist_ok=True)
    out_hpp.write_text("\n".join(lines), encoding="utf-8")


def _paint_portal_banner_bg(width: int, height: int, block_px: int = 16) -> Image.Image:
    """Create a rich dark Nether Portal tiled pixel backdrop for store graphics."""
    img = Image.new("RGBA", (width, height), OBSIDIAN_BG)
    palette_rgb = [_hex_to_rgb(c) for c in PORTAL_SHADES]
    draw = ImageDraw.Draw(img)
    cols = (width + block_px - 1) // block_px
    rows = (height + block_px - 1) // block_px
    for r in range(rows):
        for c in range(cols):
            idx = PORTAL_TILE_16[r % 16][c % 16]
            pr, pg, pb = palette_rgb[idx]
            x0, y0 = c * block_px, r * block_px
            draw.rectangle((x0, y0, x0 + block_px - 1, y0 + block_px - 1), fill=(pr, pg, pb, 96))

    # Dark obsidian vignette so text & foreground icon pop cleanly
    vignette = Image.new("RGBA", (width, height), (9, 9, 13, 165))
    img = Image.alpha_composite(img, vignette)
    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    gdraw = ImageDraw.Draw(glow)
    gdraw.ellipse((-width // 8, -height // 4, int(width * 0.52), int(height * 1.1)), fill=(147, 51, 234, 88))
    glow = glow.filter(ImageFilter.GaussianBlur(radius=max(12, height // 8)))
    return Image.alpha_composite(img, glow)


def load_font(name: str, size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    font_path = ASSETS / "fonts" / name
    if font_path.exists():
        return ImageFont.truetype(str(font_path), size=size)
    fallback = ASSETS / "fonts" / "Inter-Regular.ttf"
    if fallback.exists():
        return ImageFont.truetype(str(fallback), size=size)
    return ImageFont.load_default()


def generate_wide_tile(icon_png: Path, out_path: Path, width: int, height: int) -> None:
    """Generate Wide310x150Logo style wide banner with Nether Portal backdrop + bold typography."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img = _paint_portal_banner_bg(width, height, block_px=max(8, height // 14))

    icon = Image.open(icon_png).convert("RGBA")
    icon_sz = int(height * 0.64)
    icon = icon.resize((icon_sz, icon_sz), Image.Resampling.LANCZOS)
    icon_x = int(width * 0.08)
    img.paste(icon, (icon_x, (height - icon_sz) // 2), icon)

    draw = ImageDraw.Draw(img)
    title_font = load_font("PlusJakartaSans-ExtraBold.ttf", max(15, int(height * 0.19)))
    sub_font = load_font("JetBrainsMono-Bold.ttf", max(9, int(height * 0.088)))

    tx = icon_x + icon_sz + max(10, int(width * 0.04))
    draw.text((tx, int(height * 0.30)), "NethrLink", font=title_font, fill=INK_PRIMARY)
    draw.text((tx, int(height * 0.59)), "WIRED USB PORTAL", font=sub_font, fill=PORTAL_BRIGHT_LAVENDER)

    draw.rectangle((0, 0, width - 1, height - 1), outline=OBSIDIAN_BORDER, width=max(1, height // 80))
    img.save(out_path)


def generate_play_feature_graphic(icon_png: Path, out_path: Path) -> None:
    """Generate 1024x500 Google Play Feature Graphic with Obsidian & Nether Portal motif."""
    width, height = 1024, 500
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img = _paint_portal_banner_bg(width, height, block_px=24)

    icon = Image.open(icon_png).convert("RGBA").resize((290, 290), Image.Resampling.LANCZOS)
    img.paste(icon, (78, 105), icon)

    card = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    cdraw = ImageDraw.Draw(card)
    cdraw.rounded_rectangle((410, 104, 962, 396), radius=24, fill=(14, 12, 22, 236), outline=(147, 51, 234, 210), width=3)
    cdraw.rounded_rectangle((448, 294, 676, 342), radius=10, fill=(16, 48, 38, 255), outline=ACTIVE_EMERALD, width=2)
    cdraw.rounded_rectangle((694, 294, 932, 342), radius=10, fill=(44, 18, 76, 255), outline=PORTAL_GLOW_PURPLE, width=2)
    img = Image.alpha_composite(img, card)

    draw = ImageDraw.Draw(img)
    title_font = load_font("PlusJakartaSans-ExtraBold.ttf", 64)
    tag_font = load_font("PlusJakartaSans-SemiBold.ttf", 23)
    mono_font = load_font("JetBrainsMono-Bold.ttf", 16)

    def draw_centered_pill_text(rect: tuple[int, int, int, int], text: str, fill: str) -> None:
        bbox = draw.textbbox((0, 0), text, font=mono_font)
        tw = bbox[2] - bbox[0]
        th = bbox[3] - bbox[1]
        px = rect[0] + (rect[2] - rect[0] - tw) // 2 - bbox[0]
        py = rect[1] + (rect[3] - rect[1] - th) // 2 - bbox[1]
        draw.text((px, py), text, font=mono_font, fill=fill)

    draw.text((448, 138), "NethrLink", font=title_font, fill="#FFFFFF")
    draw.text((448, 226), "Seamless PC <-> Android Cursor & Keyboard", font=tag_font, fill=INK_SECONDARY)
    draw_centered_pill_text((448, 294, 676, 342), "WIRED USB (ADB)", ACTIVE_EMERALD)
    draw_centered_pill_text((694, 294, 932, 342), "NETHER PORTAL UI", PORTAL_BRIGHT_LAVENDER)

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
        "tray_idle": (PORTAL_BRIGHT_LAVENDER, PORTAL_BRIGHT_LAVENDER, False),
        "tray_active": (ACTIVE_EMERALD, ACTIVE_EMERALD, False),
        "tray_disconnected": ("#71717A", ERROR_CRIMSON, True),
    }
    for name, (accent, dot, muted) in tray_defs.items():
        svg_p = ICONS_DIR / f"{name}.svg"
        svg_p.write_text(tray_svg(accent, dot, muted), encoding="utf-8")
        render_svg_to_png(svg_p, ICONS_DIR / f"{name}.png", 64, 64)
        render_svg_to_png(svg_p, ICONS_DIR / f"{name}_32.png", 32, 32)

    # 2. Desktop PNGs, ICO, ICNS, and embedded SDL/OpenGL headers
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
    write_desktop_portal_texture_header(DESKTOP_UI_DIR / "portal_texture.hpp")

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
