#include "ui/icons.hpp"
#include "ui/theme.hpp"

#include <algorithm>
#include <cmath>

namespace nethrlink::desktop::ui {

namespace {

ImU32 to_u32(const ImVec4& c) {
    return ImGui::ColorConvertFloat4ToU32(c);
}

} // namespace

void draw_nethrlink_brand_mark(ImDrawList* dl, ImVec2 pos, float size, bool draw_tile_bg) {
    if (!dl || size <= 2.0f) return;
    const auto& pal = current_palette();
    const float s = size / 32.0f;
    auto pt = [&](float x, float y) {
        return ImVec2(pos.x + x * s, pos.y + y * s);
    };

    if (draw_tile_bg) {
        dl->AddRectFilled(pos, ImVec2(pos.x + size, pos.y + size), IM_COL32(9, 9, 11, 255), 7.0f * s);
        dl->AddRect(pos, ImVec2(pos.x + size, pos.y + size), IM_COL32(39, 39, 45, 255), 7.0f * s, 0, std::max(1.0f, s));
    }

    // Left architectural portal C-bracket
    const float stroke = std::max(2.0f, 3.0f * s);
    const ImU32 bracket_col = draw_tile_bg ? IM_COL32(244, 244, 246, 255) : to_u32(pal.text_primary);
    const ImVec2 bracket_pts[4] = {
        pt(15.2f, 8.2f),
        pt(9.2f, 8.2f),
        pt(9.2f, 23.8f),
        pt(15.2f, 23.8f),
    };
    dl->AddPolyline(bracket_pts, 4, bracket_col, 0, stroke);

    // Portal seam accent (top blue + bottom emerald)
    const ImU32 seam_top = to_u32(pal.accent_primary);
    const ImU32 seam_bot = to_u32(pal.success_emerald);
    dl->AddLine(pt(16.6f, 10.6f), pt(16.6f, 14.2f), seam_top, std::max(1.5f, 2.0f * s));
    dl->AddLine(pt(16.6f, 19.6f), pt(16.6f, 21.8f), seam_bot, std::max(1.5f, 2.0f * s));

    // Host pulse dot
    dl->AddCircleFilled(pt(12.8f, 16.0f), std::max(1.2f, 1.35f * s), seam_bot);

    // Crossing cursor arrow (dark cutout + crisp arrow)
    const ImVec2 cut_pts[5] = {
        pt(14.8f, 12.2f),
        pt(25.2f, 16.0f),
        pt(20.6f, 18.0f),
        pt(19.0f, 19.4f),
        pt(16.0f, 22.0f),
    };
    if (draw_tile_bg) {
        dl->AddConvexPolyFilled(cut_pts, 5, IM_COL32(9, 9, 11, 255));
    }
    const ImVec2 arrow_pts[5] = {
        pt(15.6f, 13.0f),
        pt(24.0f, 16.1f),
        pt(20.4f, 17.6f),
        pt(22.6f, 21.2f),
        pt(16.8f, 20.8f),
    };
    // Crisp arrow body + stem
    const ImVec2 head_pts[4] = {
        pt(15.6f, 13.0f),
        pt(24.0f, 16.1f),
        pt(20.2f, 17.7f),
        pt(16.8f, 20.8f),
    };
    const ImU32 arrow_col = draw_tile_bg ? IM_COL32(255, 255, 255, 255) : to_u32(pal.text_primary);
    dl->AddConvexPolyFilled(head_pts, 4, arrow_col);
    dl->AddLine(pt(19.2f, 17.5f), pt(22.2f, 22.0f), arrow_col, std::max(1.6f, 1.9f * s));
    (void)arrow_pts;
}

void draw_icon(ImDrawList* dl, IconKind kind, ImVec2 pos, float size, ImU32 color) {
    if (!dl || size <= 2.0f) return;
    const float s = size / 16.0f;
    const float t = std::max(1.25f, 1.45f * s);
    auto p = [&](float x, float y) { return ImVec2(pos.x + x * s, pos.y + y * s); };

    switch (kind) {
        case IconKind::Bridge:
        case IconKind::Usb: {
            // Link / USB trident symbol
            dl->AddLine(p(8.0f, 13.5f), p(8.0f, 3.0f), color, t);
            dl->AddCircleFilled(p(8.0f, 13.0f), 1.8f * s, color);
            const ImVec2 tip[3] = {p(6.2f, 4.2f), p(8.0f, 1.6f), p(9.8f, 4.2f)};
            dl->AddTriangleFilled(tip[0], tip[1], tip[2], color);
            const ImVec2 left_arm[3] = {p(8.0f, 10.2f), p(4.0f, 8.2f), p(4.0f, 5.5f)};
            dl->AddPolyline(left_arm, 3, color, 0, t);
            dl->AddCircleFilled(p(4.0f, 5.0f), 1.35f * s, color);
            const ImVec2 right_arm[3] = {p(8.0f, 9.0f), p(12.0f, 7.0f), p(12.0f, 4.8f)};
            dl->AddPolyline(right_arm, 3, color, 0, t);
            dl->AddRectFilled(p(10.8f, 3.6f), p(13.2f, 6.0f), color, 0.5f * s);
            break;
        }
        case IconKind::Displays: {
            // Desktop monitor + companion phone tile
            dl->AddRect(p(1.5f, 3.0f), p(10.5f, 10.5f), color, 1.5f * s, 0, t);
            dl->AddLine(p(4.5f, 12.8f), p(8.5f, 12.8f), color, t);
            dl->AddLine(p(6.0f, 10.5f), p(6.0f, 12.8f), color, t);
            dl->AddRect(p(11.4f, 4.8f), p(14.8f, 12.8f), color, 1.2f * s, 0, t);
            break;
        }
        case IconKind::Input: {
            // Cursor arrow + tap ring
            dl->AddCircle(p(5.0f, 5.0f), 3.0f * s, color, 16, t * 0.85f);
            const ImVec2 tri[4] = {p(6.0f, 5.5f), p(14.2f, 9.0f), p(10.5f, 10.5f), p(8.2f, 13.8f)};
            dl->AddConvexPolyFilled(tri, 4, color);
            dl->AddLine(p(10.2f, 10.2f), p(13.2f, 14.0f), color, t);
            break;
        }
        case IconKind::Transfers:
        case IconKind::Folder: {
            // Folder + transfer arrow
            const ImVec2 fpts[6] = {
                p(1.8f, 3.5f), p(6.2f, 3.5f), p(7.6f, 5.2f),
                p(14.2f, 5.2f), p(14.2f, 12.8f), p(1.8f, 12.8f),
            };
            dl->AddPolyline(fpts, 6, color, ImDrawFlags_Closed, t);
            dl->AddLine(p(5.5f, 9.0f), p(10.5f, 9.0f), color, t);
            const ImVec2 arrow_pts[3] = {p(8.6f, 7.2f), p(10.7f, 9.0f), p(8.6f, 10.8f)};
            dl->AddPolyline(arrow_pts, 3, color, 0, t);
            break;
        }
        case IconKind::Settings: {
            // Sliders / Gear (3 clean equalizer tracks or 6-tooth gear)
            dl->AddCircle(p(8.0f, 8.0f), 2.5f * s, color, 16, t);
            dl->AddCircle(p(8.0f, 8.0f), 5.2f * s, color, 16, t * 0.85f);
            for (int i = 0; i < 6; ++i) {
                float a = static_cast<float>(i) * 1.04719755f;
                float cx = 8.0f + std::cos(a) * 5.2f;
                float cy = 8.0f + std::sin(a) * 5.2f;
                float ox = 8.0f + std::cos(a) * 6.9f;
                float oy = 8.0f + std::sin(a) * 6.9f;
                dl->AddLine(p(cx, cy), p(ox, oy), color, t * 1.25f);
            }
            break;
        }
        case IconKind::About:
        case IconKind::Info: {
            dl->AddCircle(p(8.0f, 8.0f), 6.2f * s, color, 20, t);
            dl->AddCircleFilled(p(8.0f, 4.9f), 1.0f * s, color);
            dl->AddLine(p(8.0f, 7.2f), p(8.0f, 11.6f), color, t);
            break;
        }
        case IconKind::Privacy:
        case IconKind::Shield: {
            const ImVec2 shield[5] = {
                p(8.0f, 1.8f), p(13.6f, 3.8f), p(12.8f, 9.8f), p(8.0f, 14.2f), p(3.2f, 9.8f),
            };
            const ImVec2 shield_closed[6] = {
                p(8.0f, 1.8f), p(13.6f, 3.8f), p(12.8f, 9.8f), p(8.0f, 14.2f), p(3.2f, 9.8f), p(2.4f, 3.8f),
            };
            (void)shield;
            dl->AddPolyline(shield_closed, 6, color, ImDrawFlags_Closed, t);
            const ImVec2 chk[3] = {p(5.5f, 8.0f), p(7.4f, 10.0f), p(10.8f, 6.2f)};
            dl->AddPolyline(chk, 3, color, 0, t);
            break;
        }
        case IconKind::QrCode: {
            dl->AddRect(p(2.0f, 2.0f), p(6.6f, 6.6f), color, 0.5f * s, 0, t);
            dl->AddRectFilled(p(3.6f, 3.6f), p(5.0f, 5.0f), color);
            dl->AddRect(p(9.4f, 2.0f), p(14.0f, 6.6f), color, 0.5f * s, 0, t);
            dl->AddRectFilled(p(11.0f, 3.6f), p(12.4f, 5.0f), color);
            dl->AddRect(p(2.0f, 9.4f), p(6.6f, 14.0f), color, 0.5f * s, 0, t);
            dl->AddRectFilled(p(3.6f, 11.0f), p(5.0f, 12.4f), color);
            dl->AddRectFilled(p(9.5f, 9.5f), p(11.4f, 11.4f), color);
            dl->AddRectFilled(p(12.2f, 12.2f), p(14.0f, 14.0f), color);
            dl->AddRectFilled(p(12.2f, 9.5f), p(14.0f, 11.0f), color);
            break;
        }
        case IconKind::ThemeDark: {
            // Crescent moon
            dl->AddCircle(p(8.2f, 8.0f), 5.4f * s, color, 20, t);
            dl->AddCircleFilled(p(10.6f, 6.2f), 2.4f * s, color);
            break;
        }
        case IconKind::ThemeLight: {
            dl->AddCircle(p(8.0f, 8.0f), 3.1f * s, color, 16, t);
            for (int i = 0; i < 8; ++i) {
                float a = static_cast<float>(i) * 0.785398f;
                dl->AddLine(
                    p(8.0f + std::cos(a) * 4.8f, 8.0f + std::sin(a) * 4.8f),
                    p(8.0f + std::cos(a) * 6.6f, 8.0f + std::sin(a) * 6.6f),
                    color, t
                );
            }
            break;
        }
        case IconKind::ThemeSystem: {
            dl->AddCircle(p(8.0f, 8.0f), 5.8f * s, color, 20, t);
            dl->AddCircleFilled(p(8.0f, 8.0f), 3.4f * s, color);
            break;
        }
        case IconKind::Help: {
            dl->AddCircle(p(8.0f, 8.0f), 6.2f * s, color, 20, t);
            const ImVec2 q[4] = {p(6.0f, 6.0f), p(8.0f, 4.4f), p(10.0f, 6.0f), p(8.0f, 8.6f)};
            dl->AddPolyline(q, 4, color, 0, t);
            dl->AddCircleFilled(p(8.0f, 11.4f), 0.95f * s, color);
            break;
        }
        case IconKind::Quit:
        case IconKind::Cancel: {
            dl->AddLine(p(4.0f, 4.0f), p(12.0f, 12.0f), color, t);
            dl->AddLine(p(12.0f, 4.0f), p(4.0f, 12.0f), color, t);
            break;
        }
        case IconKind::Connect: {
            // Link arrow into circle
            dl->AddCircle(p(10.5f, 8.0f), 3.6f * s, color, 16, t);
            dl->AddLine(p(2.0f, 8.0f), p(9.8f, 8.0f), color, t);
            const ImVec2 head[3] = {p(7.6f, 5.8f), p(10.4f, 8.0f), p(7.6f, 10.2f)};
            dl->AddPolyline(head, 3, color, 0, t);
            break;
        }
        case IconKind::Disconnect: {
            // Unlink / broken chain
            dl->AddLine(p(2.2f, 8.0f), p(6.0f, 8.0f), color, t);
            dl->AddLine(p(10.0f, 8.0f), p(13.8f, 8.0f), color, t);
            dl->AddLine(p(6.2f, 4.5f), p(9.8f, 11.5f), color, t);
            break;
        }
        case IconKind::Rotate:
        case IconKind::Refresh: {
            dl->PathArcTo(p(8.0f, 8.0f), 5.2f * s, 0.35f, 5.35f, 20);
            dl->PathStroke(color, 0, t);
            const ImVec2 tip[3] = {p(10.4f, 2.2f), p(13.2f, 5.0f), p(9.4f, 5.8f)};
            dl->AddTriangleFilled(tip[0], tip[1], tip[2], color);
            break;
        }
        case IconKind::Snap: {
            // Target snap crosshairs
            dl->AddRect(p(2.5f, 2.5f), p(7.2f, 13.5f), color, 1.0f * s, 0, t);
            dl->AddRectFilled(p(8.8f, 4.5f), p(13.5f, 11.5f), color, 1.0f * s);
            break;
        }
        case IconKind::DragMove: {
            dl->AddLine(p(8.0f, 2.0f), p(8.0f, 14.0f), color, t);
            dl->AddLine(p(2.0f, 8.0f), p(14.0f, 8.0f), color, t);
            const ImVec2 u[3] = {p(6.0f, 4.0f), p(8.0f, 2.0f), p(10.0f, 4.0f)};
            const ImVec2 d[3] = {p(6.0f, 12.0f), p(8.0f, 14.0f), p(10.0f, 12.0f)};
            const ImVec2 l[3] = {p(4.0f, 6.0f), p(2.0f, 8.0f), p(4.0f, 10.0f)};
            const ImVec2 r[3] = {p(12.0f, 6.0f), p(14.0f, 8.0f), p(12.0f, 10.0f)};
            dl->AddPolyline(u, 3, color, 0, t);
            dl->AddPolyline(d, 3, color, 0, t);
            dl->AddPolyline(l, 3, color, 0, t);
            dl->AddPolyline(r, 3, color, 0, t);
            break;
        }
        case IconKind::CheckCircle: {
            dl->AddCircle(p(8.0f, 8.0f), 6.2f * s, color, 20, t);
            const ImVec2 chk[3] = {p(5.0f, 8.2f), p(7.2f, 10.4f), p(11.2f, 5.8f)};
            dl->AddPolyline(chk, 3, color, 0, t);
            break;
        }
        case IconKind::Warning: {
            const ImVec2 tri[3] = {p(8.0f, 2.2f), p(14.2f, 13.4f), p(1.8f, 13.4f)};
            dl->AddPolyline(tri, 3, color, ImDrawFlags_Closed, t);
            dl->AddLine(p(8.0f, 6.2f), p(8.0f, 9.6f), color, t);
            dl->AddCircleFilled(p(8.0f, 11.4f), 0.9f * s, color);
            break;
        }
        case IconKind::Error: {
            dl->AddCircle(p(8.0f, 8.0f), 6.2f * s, color, 20, t);
            dl->AddLine(p(5.5f, 5.5f), p(10.5f, 10.5f), color, t);
            dl->AddLine(p(10.5f, 5.5f), p(5.5f, 10.5f), color, t);
            break;
        }
        case IconKind::Copy: {
            dl->AddRect(p(5.5f, 5.0f), p(13.2f, 13.8f), color, 1.0f * s, 0, t);
            const ImVec2 back[3] = {p(4.0f, 10.5f), p(2.8f, 10.5f), p(2.8f, 2.5f)};
            const ImVec2 top[2] = {p(2.8f, 2.5f), p(10.5f, 2.5f)};
            dl->AddPolyline(back, 3, color, 0, t);
            dl->AddLine(top[0], top[1], color, t);
            break;
        }
        case IconKind::Trash: {
            dl->AddLine(p(2.8f, 4.4f), p(13.2f, 4.4f), color, t);
            dl->AddLine(p(6.0f, 2.6f), p(10.0f, 2.6f), color, t);
            dl->AddRect(p(4.2f, 4.4f), p(11.8f, 13.6f), color, 1.0f * s, 0, t);
            dl->AddLine(p(6.8f, 6.8f), p(6.8f, 11.5f), color, t * 0.9f);
            dl->AddLine(p(9.2f, 6.8f), p(9.2f, 11.5f), color, t * 0.9f);
            break;
        }
        case IconKind::ZoomIn: {
            dl->AddCircle(p(6.6f, 6.6f), 4.6f * s, color, 16, t);
            dl->AddLine(p(10.0f, 10.0f), p(14.0f, 14.0f), color, t * 1.15f);
            dl->AddLine(p(4.4f, 6.6f), p(8.8f, 6.6f), color, t * 1.1f);
            dl->AddLine(p(6.6f, 4.4f), p(6.6f, 8.8f), color, t * 1.1f);
            break;
        }
        case IconKind::ZoomOut: {
            dl->AddCircle(p(6.6f, 6.6f), 4.6f * s, color, 16, t);
            dl->AddLine(p(10.0f, 10.0f), p(14.0f, 14.0f), color, t * 1.15f);
            dl->AddLine(p(4.4f, 6.6f), p(8.8f, 6.6f), color, t * 1.1f);
            break;
        }
        case IconKind::ResetView: {
            dl->AddRect(p(2.5f, 2.5f), p(13.5f, 13.5f), color, 1.5f * s, 0, t);
            dl->AddCircleFilled(p(8.0f, 8.0f), 1.8f * s, color);
            break;
        }
        case IconKind::DevCode: {
            const ImVec2 l[3] = {p(5.5f, 4.5f), p(2.0f, 8.0f), p(5.5f, 11.5f)};
            const ImVec2 r[3] = {p(10.5f, 4.5f), p(14.0f, 8.0f), p(10.5f, 11.5f)};
            dl->AddPolyline(l, 3, color, 0, t);
            dl->AddPolyline(r, 3, color, 0, t);
            dl->AddLine(p(9.0f, 3.6f), p(7.0f, 12.4f), color, t);
            break;
        }
        case IconKind::Clipboard: {
            dl->AddRect(p(3.2f, 3.4f), p(12.8f, 13.8f), color, 1.2f * s, 0, t);
            dl->AddRectFilled(p(5.6f, 2.0f), p(10.4f, 4.2f), color, 0.8f * s);
            dl->AddLine(p(5.5f, 7.6f), p(10.5f, 7.6f), color, t);
            dl->AddLine(p(5.5f, 10.6f), p(9.2f, 10.6f), color, t);
            break;
        }
        case IconKind::ReturnPc: {
            const ImVec2 arc[3] = {p(12.5f, 11.5f), p(12.5f, 6.0f), p(4.0f, 6.0f)};
            dl->AddPolyline(arc, 3, color, 0, t);
            const ImVec2 tip[3] = {p(6.4f, 3.6f), p(3.4f, 6.0f), p(6.4f, 8.4f)};
            dl->AddPolyline(tip, 3, color, 0, t);
            break;
        }
        case IconKind::ChevronRight: {
            const ImVec2 chev[3] = {p(6.0f, 3.8f), p(10.4f, 8.0f), p(6.0f, 12.2f)};
            dl->AddPolyline(chev, 3, color, 0, t);
            break;
        }
    }
}

void render_icon_heading(IconKind icon, const char* title, ImFont* font, const ImVec4& icon_col, const ImVec4& text_col) {
    ImDrawList* dl = ImGui::GetWindowDrawList();
    const float icon_sz = 18.0f;
    ImVec2 p = ImGui::GetCursorScreenPos();
    const float row_h = std::max(icon_sz, font ? font->FontSize : ImGui::GetFontSize());
    draw_icon(dl, icon, ImVec2(p.x, p.y + (row_h - icon_sz) * 0.5f), icon_sz, to_u32(icon_col));
    ImGui::SetCursorScreenPos(ImVec2(p.x + icon_sz + 8.0f, p.y));
    if (font) ImGui::PushFont(font);
    ImGui::TextColored(text_col, "%s", title);
    if (font) ImGui::PopFont();
}

bool icon_button(
    const char* id,
    IconKind icon,
    const char* label,
    ImVec2 size,
    bool left_align
) {
    ImGuiStyle& style = ImGui::GetStyle();
    const float icon_sz = 15.0f;
    const float gap = (label && label[0] != '\0') ? 7.0f : 0.0f;
    const ImVec2 text_sz = (label && label[0] != '\0') ? ImGui::CalcTextSize(label) : ImVec2(0.0f, 0.0f);
    const float content_w = icon_sz + gap + text_sz.x;
    const float auto_w = content_w + style.FramePadding.x * 2.0f;
    const float auto_h = std::max(icon_sz, ImGui::GetFontSize()) + style.FramePadding.y * 2.0f;

    ImVec2 btn_sz = size;
    if (btn_sz.x == 0.0f) btn_sz.x = auto_w;
    if (btn_sz.y == 0.0f) btn_sz.y = auto_h;

    const bool clicked = ImGui::Button(id, btn_sz);
    const ImVec2 r0 = ImGui::GetItemRectMin();
    const ImVec2 r1 = ImGui::GetItemRectMax();
    const float actual_w = r1.x - r0.x;
    const float actual_h = r1.y - r0.y;

    ImDrawList* dl = ImGui::GetWindowDrawList();
    const ImU32 fg = ImGui::GetColorU32(ImGuiCol_Text);

    float start_x = left_align
        ? (r0.x + style.FramePadding.x)
        : (r0.x + std::max(style.FramePadding.x, (actual_w - content_w) * 0.5f));
    const float icon_y = r0.y + (actual_h - icon_sz) * 0.5f;
    draw_icon(dl, icon, ImVec2(start_x, icon_y), icon_sz, fg);

    if (label && label[0] != '\0') {
        const float text_x = start_x + icon_sz + gap;
        const float text_y = r0.y + (actual_h - text_sz.y) * 0.5f;
        dl->PushClipRect(r0, ImVec2(r1.x - 4.0f, r1.y), true);
        dl->AddText(ImVec2(text_x, text_y), fg, label);
        dl->PopClipRect();
    }
    return clicked;
}

bool icon_only_button(const char* id, IconKind icon, float side_px, const char* tooltip) {
    const bool clicked = ImGui::Button(id, ImVec2(side_px, side_px));
    const ImVec2 r0 = ImGui::GetItemRectMin();
    const ImVec2 r1 = ImGui::GetItemRectMax();
    const float icon_sz = std::max(12.0f, side_px * 0.52f);
    draw_icon(
        ImGui::GetWindowDrawList(),
        icon,
        ImVec2(r0.x + (r1.x - r0.x - icon_sz) * 0.5f, r0.y + (r1.y - r0.y - icon_sz) * 0.5f),
        icon_sz,
        ImGui::GetColorU32(ImGuiCol_Text)
    );
    if (tooltip && ImGui::IsItemHovered(ImGuiHoveredFlags_DelayShort)) {
        ImGui::SetTooltip("%s", tooltip);
    }
    return clicked;
}

void render_status_pill(const char* label, const ImVec4& dot_color, ImFont* font) {
    const auto& pal = current_palette();
    if (font) ImGui::PushFont(font);
    const ImVec2 text_sz = ImGui::CalcTextSize(label);
    const float dot_r = 3.5f;
    const float pad_x = 10.0f;
    const float pad_y = 5.0f;
    const float w = pad_x * 2.0f + dot_r * 2.0f + 7.0f + text_sz.x;
    const float h = std::max(24.0f, text_sz.y + pad_y * 2.0f);

    const ImVec2 p0 = ImGui::GetCursorScreenPos();
    ImGui::Dummy(ImVec2(w, h));
    const ImVec2 p1(p0.x + w, p0.y + h);
    ImDrawList* dl = ImGui::GetWindowDrawList();
    dl->AddRectFilled(p0, p1, to_u32(pal.surface_2), 8.0f);
    dl->AddRect(p0, p1, to_u32(pal.border_subtle), 8.0f, 0, 1.0f);
    dl->AddCircleFilled(ImVec2(p0.x + pad_x + dot_r, p0.y + h * 0.5f), dot_r, to_u32(dot_color));
    dl->AddText(ImVec2(p0.x + pad_x + dot_r * 2.0f + 7.0f, p0.y + (h - text_sz.y) * 0.5f), to_u32(pal.text_secondary), label);
    if (font) ImGui::PopFont();
}

} // namespace nethrlink::desktop::ui
