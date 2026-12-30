#pragma once

#include "imgui.h"

namespace nethrlink::desktop::ui {

enum class IconKind {
    Bridge,
    Displays,
    Input,
    Transfers,
    Settings,
    About,
    Privacy,
    Usb,
    QrCode,
    ThemeDark,
    ThemeLight,
    ThemeSystem,
    Help,
    Quit,
    Connect,
    Disconnect,
    Rotate,
    Snap,
    DragMove,
    Refresh,
    CheckCircle,
    Warning,
    Error,
    Info,
    Copy,
    Trash,
    ZoomIn,
    ZoomOut,
    ResetView,
    DevCode,
    Shield,
    Clipboard,
    Folder,
    Cancel,
    ReturnPc,
    ChevronRight,
};

/**
 * Draw the crisp geometric NethrLink portal + crossing cursor emblem.
 * Uses pure vector primitives aligned to the 4px/8px Fluent 2 grid with zero bitmaps.
 */
void draw_nethrlink_brand_mark(ImDrawList* dl, ImVec2 pos, float size, bool draw_tile_bg = true);

/**
 * Draw a crisp geometric vector icon into `dl` at `pos` with bounding box `size x size`.
 */
void draw_icon(ImDrawList* dl, IconKind kind, ImVec2 pos, float size, ImU32 color);

/**
 * Draw a section header with a vector icon and crisp spacing.
 */
void render_icon_heading(IconKind icon, const char* title, ImFont* font, const ImVec4& icon_col, const ImVec4& text_col);

/**
 * Render a button with a crisp leading vector icon + label.
 * Returns true when clicked.
 */
bool icon_button(
    const char* id,
    IconKind icon,
    const char* label,
    ImVec2 size = ImVec2(0.0f, 0.0f),
    bool left_align = false
);

/**
 * Render a compact icon-only square button with tooltip.
 */
bool icon_only_button(const char* id, IconKind icon, float side_px, const char* tooltip = nullptr);

/**
 * Render a compact pill badge with status dot or icon + label.
 */
void render_status_pill(const char* label, const ImVec4& dot_color, ImFont* font = nullptr);

} // namespace nethrlink::desktop::ui
