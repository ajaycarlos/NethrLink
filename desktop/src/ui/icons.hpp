#pragma once

#include "imgui.h"
#include "nethrlink/workspace.hpp"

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
    AlignLeft,
    AlignRight,
    AlignTop,
    AlignBottom,
    OpenExternal,
    History,
};

/**
 * Draw the refreshed Obsidian monolith frame + pixelated purple Nether Portal swirling vortex emblem.
 */
void draw_nethrlink_brand_mark(ImDrawList* dl, ImVec2 pos, float size, bool draw_tile_bg = true);

/**
 * Draw a miniature Laptop + Tablet arrangement icon for the Position Guide buttons & diagram.
 */
void draw_arrangement_mini_icon(
    ImDrawList* dl,
    ImVec2 center,
    float width_px,
    float height_px,
    PlacementSide side,
    ImU32 host_col,
    ImU32 dev_col,
    ImU32 arrow_col
);

/**
 * Draw a crisp geometric vector icon into `dl` at `pos` with bounding box `size x size`.
 */
void draw_icon(ImDrawList* dl, IconKind kind, ImVec2 pos, float size, ImU32 color);

/**
 * Draw a section header with a vector icon and crisp spacing.
 */
void render_icon_heading(IconKind icon, const char* title, ImFont* font, const ImVec4& icon_col, const ImVec4& text_col);

/**
 * Render a button with a crisp leading vector icon + label (using `font` when supplied).
 */
bool icon_button(
    const char* id,
    IconKind icon,
    const char* label,
    ImVec2 size = ImVec2(0.0f, 0.0f),
    bool left_align = false,
    ImFont* font = nullptr
);

/**
 * Render a compact icon-only square button with tooltip.
 */
bool icon_only_button(const char* id, IconKind icon, float side_px, const char* tooltip = nullptr);

/**
 * Render a high-contrast bold status pill badge without status dots.
 */
void render_status_pill(
    const char* label,
    const ImVec4& dot_color,
    ImFont* font = nullptr,
    const ImVec4* text_color_override = nullptr,
    const ImVec4* bg_color_override = nullptr,
    const ImVec4* border_color_override = nullptr
);

} // namespace nethrlink::desktop::ui
