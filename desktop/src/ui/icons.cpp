#include "ui/icons.hpp"
#include "ui/theme.hpp"

#include <algorithm>
#include <cmath>

namespace nethrlink::desktop::ui {

namespace {

ImU32 to_u32(const ImVec4& c) {
    return ImGui::ColorConvertFloat4ToU32(c);
}

constexpr uint8_t kBrandPortal8[8][8] = {
    {1, 2, 3, 2, 1, 2, 3, 1},
    {1, 3, 5, 4, 2, 1, 3, 2},
    {2, 4, 5, 3, 4, 5, 4, 2},
    {2, 3, 3, 6, 7, 5, 2, 1},
    {1, 2, 5, 7, 6, 4, 3, 1},
    {1, 3, 4, 5, 3, 5, 4, 2},
    {2, 4, 2, 1, 3, 5, 4, 1},
    {1, 2, 2, 1, 2, 3, 2, 1},
};

constexpr ImU32 kPortalShadeU32[8] = {
    IM_COL32(28, 4, 78, 255),
    IM_COL32(41, 5, 112, 255),
    IM_COL32(55, 11, 134, 255),
    IM_COL32(74, 20, 152, 255),
    IM_COL32(94, 33, 178, 255),
    IM_COL32(120, 52, 204, 255),
    IM_COL32(152, 80, 232, 255),
    IM_COL32(192, 132, 252, 255),
};

} // namespace

void draw_nethrlink_brand_mark(ImDrawList* dl, ImVec2 pos, float size, bool draw_tile_bg) {
    if (!dl || size <= 2.0f) return;
    if (draw_tile_bg) {
        if (const unsigned int tex = brand_logo_texture_id(); tex != 0) {
            dl->AddImage(
                static_cast<ImTextureID>(static_cast<uintptr_t>(tex)),
                pos,
                ImVec2(pos.x + size, pos.y + size),
                ImVec2(0.0f, 0.0f),
                ImVec2(1.0f, 1.0f),
                IM_COL32(255, 255, 255, 255)
            );
            return;
        }
    }
    const float s = size / 32.0f;

    if (draw_tile_bg) {
        dl->AddRectFilled(pos, ImVec2(pos.x + size, pos.y + size), IM_COL32(9, 9, 12, 255), 7.0f * s);
        dl->AddRect(pos, ImVec2(pos.x + size, pos.y + size), IM_COL32(60, 44, 96, 255), 7.0f * s, 0, std::max(1.0f, s));
    }

    // Obsidian monolith frame
    const ImVec2 obs0(pos.x + 4.5f * s, pos.y + 4.5f * s);
    const ImVec2 obs1(pos.x + 27.5f * s, pos.y + 27.5f * s);
    dl->AddRectFilled(obs0, obs1, IM_COL32(22, 18, 36, 255), 4.0f * s);
    dl->AddRect(obs0, obs1, IM_COL32(84, 58, 136, 255), 4.0f * s, 0, std::max(1.0f, 1.1f * s));

    // Inner 8x8 pixelated Nether Portal swirling vortex
    const float cav0_x = pos.x + 8.0f * s;
    const float cav0_y = pos.y + 8.0f * s;
    const float cav_sz = 16.0f * s;
    const float cell = cav_sz / 8.0f;
    for (int r = 0; r < 8; ++r) {
        for (int c = 0; c < 8; ++c) {
            const float x0 = cav0_x + static_cast<float>(c) * cell;
            const float y0 = cav0_y + static_cast<float>(r) * cell;
            dl->AddRectFilled(
                ImVec2(x0, y0),
                ImVec2(x0 + cell + 0.35f, y0 + cell + 0.35f),
                kPortalShadeU32[kBrandPortal8[r][c]]
            );
        }
    }
    dl->AddRect(
        ImVec2(cav0_x, cav0_y),
        ImVec2(cav0_x + cav_sz, cav0_y + cav_sz),
        IM_COL32(192, 132, 252, 215),
        1.5f * s,
        0,
        std::max(1.0f, 1.1f * s)
    );

    // Tilted white cursor with black outline on the right side (smaller, matching generated logo)
    const ImVec2 cur_pts[7] = {
        ImVec2(pos.x + 19.25f * s, pos.y + 17.25f * s),
        ImVec2(pos.x + 19.69f * s, pos.y + 23.19f * s),
        ImVec2(pos.x + 21.25f * s, pos.y + 21.69f * s),
        ImVec2(pos.x + 22.50f * s, pos.y + 24.00f * s),
        ImVec2(pos.x + 23.69f * s, pos.y + 23.38f * s),
        ImVec2(pos.x + 22.38f * s, pos.y + 21.06f * s),
        ImVec2(pos.x + 24.50f * s, pos.y + 20.88f * s),
    };
    const ImU32 blk = IM_COL32(0, 0, 0, 255);
    const ImU32 wht = IM_COL32(255, 255, 255, 255);
    dl->AddPolyline(cur_pts, 7, blk, ImDrawFlags_Closed, std::max(1.8f, 1.8f * s));
    dl->AddConcavePolyFilled(cur_pts, 7, wht);
}

void draw_arrangement_mini_icon(
    ImDrawList* dl,
    ImVec2 center,
    float width_px,
    float height_px,
    PlacementSide side,
    ImU32 host_col,
    ImU32 dev_col,
    ImU32 arrow_col
) {
    if (!dl) return;
    const float scale = std::min(width_px / 44.0f, height_px / 24.0f);
    const float host_w = 18.0f * scale;
    const float host_h = 12.0f * scale;
    const float dev_w  = (side == PlacementSide::Top || side == PlacementSide::Bottom) ? 14.0f * scale : 9.0f * scale;
    const float dev_h  = (side == PlacementSide::Top || side == PlacementSide::Bottom) ? 8.0f * scale : 13.0f * scale;
    const float gap = 6.0f * scale;

    ImVec2 host_c = center;
    ImVec2 dev_c = center;
    switch (side) {
        case PlacementSide::Left:
            host_c.x = center.x + (dev_w + gap) * 0.45f;
            dev_c.x  = host_c.x - host_w * 0.5f - gap - dev_w * 0.5f;
            break;
        case PlacementSide::Right:
            host_c.x = center.x - (dev_w + gap) * 0.45f;
            dev_c.x  = host_c.x + host_w * 0.5f + gap + dev_w * 0.5f;
            break;
        case PlacementSide::Top:
            host_c.y = center.y + (dev_h + gap) * 0.42f;
            dev_c.y  = host_c.y - host_h * 0.5f - gap - dev_h * 0.5f;
            break;
        case PlacementSide::Bottom:
            host_c.y = center.y - (dev_h + gap) * 0.42f;
            dev_c.y  = host_c.y + host_h * 0.5f + gap + dev_h * 0.5f;
            break;
    }

    const ImVec2 h0(host_c.x - host_w * 0.5f, host_c.y - host_h * 0.5f);
    const ImVec2 h1(host_c.x + host_w * 0.5f, host_c.y + host_h * 0.5f);
    dl->AddRect(h0, h1, host_col, 2.0f * scale, 0, std::max(1.2f, 1.4f * scale));
    dl->AddLine(
        ImVec2(h0.x - 2.0f * scale, h1.y + 1.8f * scale),
        ImVec2(h1.x + 2.0f * scale, h1.y + 1.8f * scale),
        host_col,
        std::max(1.2f, 1.4f * scale)
    );

    const ImVec2 d0(dev_c.x - dev_w * 0.5f, dev_c.y - dev_h * 0.5f);
    const ImVec2 d1(dev_c.x + dev_w * 0.5f, dev_c.y + dev_h * 0.5f);
    dl->AddRect(d0, d1, dev_col, 2.0f * scale, 0, std::max(1.3f, 1.6f * scale));

    // Directional arrow from host edge toward connected device
    const float stroke = std::max(1.2f, 1.4f * scale);
    const float ah = 2.6f * scale;
    if (side == PlacementSide::Left) {
        const float y = center.y;
        dl->AddLine(ImVec2(h0.x - 1.5f * scale, y), ImVec2(d1.x + 1.5f * scale, y), arrow_col, stroke);
        dl->AddLine(ImVec2(d1.x + 1.5f * scale, y), ImVec2(d1.x + 1.5f * scale + ah, y - ah * 0.7f), arrow_col, stroke);
        dl->AddLine(ImVec2(d1.x + 1.5f * scale, y), ImVec2(d1.x + 1.5f * scale + ah, y + ah * 0.7f), arrow_col, stroke);
    } else if (side == PlacementSide::Right) {
        const float y = center.y;
        dl->AddLine(ImVec2(h1.x + 1.5f * scale, y), ImVec2(d0.x - 1.5f * scale, y), arrow_col, stroke);
        dl->AddLine(ImVec2(d0.x - 1.5f * scale, y), ImVec2(d0.x - 1.5f * scale - ah, y - ah * 0.7f), arrow_col, stroke);
        dl->AddLine(ImVec2(d0.x - 1.5f * scale, y), ImVec2(d0.x - 1.5f * scale - ah, y + ah * 0.7f), arrow_col, stroke);
    } else if (side == PlacementSide::Top) {
        const float x = center.x;
        dl->AddLine(ImVec2(x, h0.y - 1.2f * scale), ImVec2(x, d1.y + 1.2f * scale), arrow_col, stroke);
        dl->AddLine(ImVec2(x, d1.y + 1.2f * scale), ImVec2(x - ah * 0.7f, d1.y + 1.2f * scale + ah), arrow_col, stroke);
        dl->AddLine(ImVec2(x, d1.y + 1.2f * scale), ImVec2(x + ah * 0.7f, d1.y + 1.2f * scale + ah), arrow_col, stroke);
    } else {
        const float x = center.x;
        dl->AddLine(ImVec2(x, h1.y + 2.4f * scale), ImVec2(x, d0.y - 1.2f * scale), arrow_col, stroke);
        dl->AddLine(ImVec2(x, d0.y - 1.2f * scale), ImVec2(x - ah * 0.7f, d0.y - 1.2f * scale - ah), arrow_col, stroke);
        dl->AddLine(ImVec2(x, d0.y - 1.2f * scale), ImVec2(x + ah * 0.7f, d0.y - 1.2f * scale - ah), arrow_col, stroke);
    }
}

void draw_icon(ImDrawList* dl, IconKind kind, ImVec2 pos, float size, ImU32 color) {
    if (!dl || size <= 2.0f) return;
    const float s = size / 16.0f;
    const float t = std::max(1.25f, 1.45f * s);
    auto p = [&](float x, float y) { return ImVec2(pos.x + x * s, pos.y + y * s); };

    switch (kind) {
        case IconKind::Bridge: {
            // 4-tile Workspace Grid Icon
            dl->AddRect(p(2.2f, 2.2f), p(7.0f, 7.0f), color, 1.2f * s, 0, t);
            dl->AddRect(p(9.0f, 2.2f), p(13.8f, 7.0f), color, 1.2f * s, 0, t);
            dl->AddRect(p(2.2f, 9.0f), p(7.0f, 13.8f), color, 1.2f * s, 0, t);
            dl->AddRect(p(9.0f, 9.0f), p(13.8f, 13.8f), color, 1.2f * s, 0, t);
            break;
        }
        case IconKind::Usb: {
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
            dl->AddRect(p(1.5f, 3.0f), p(10.5f, 10.5f), color, 1.5f * s, 0, t);
            dl->AddLine(p(4.5f, 12.8f), p(8.5f, 12.8f), color, t);
            dl->AddLine(p(6.0f, 10.5f), p(6.0f, 12.8f), color, t);
            dl->AddRect(p(11.4f, 4.8f), p(14.8f, 12.8f), color, 1.2f * s, 0, t);
            break;
        }
        case IconKind::Input: {
            dl->AddCircle(p(5.0f, 5.0f), 3.0f * s, color, 16, t * 0.85f);
            const ImVec2 tri[4] = {p(6.0f, 5.5f), p(14.2f, 9.0f), p(10.5f, 10.5f), p(8.2f, 13.8f)};
            dl->AddConvexPolyFilled(tri, 4, color);
            dl->AddLine(p(10.2f, 10.2f), p(13.2f, 14.0f), color, t);
            break;
        }
        case IconKind::Transfers:
        case IconKind::Folder: {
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
            const ImVec2 shield_closed[6] = {
                p(8.0f, 1.8f), p(13.6f, 3.8f), p(12.8f, 9.8f), p(8.0f, 14.2f), p(3.2f, 9.8f), p(2.4f, 3.8f),
            };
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
            dl->AddCircle(p(10.5f, 8.0f), 3.6f * s, color, 16, t);
            dl->AddLine(p(2.0f, 8.0f), p(9.8f, 8.0f), color, t);
            const ImVec2 head[3] = {p(7.6f, 5.8f), p(10.4f, 8.0f), p(7.6f, 10.2f)};
            dl->AddPolyline(head, 3, color, 0, t);
            break;
        }
        case IconKind::Disconnect: {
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
        case IconKind::AlignLeft: {
            dl->AddRectFilled(p(2.0f, 4.0f), p(5.5f, 12.0f), color, 0.8f * s);
            dl->AddRect(p(7.5f, 3.5f), p(14.0f, 12.5f), color, 1.0f * s, 0, t);
            break;
        }
        case IconKind::AlignRight: {
            dl->AddRect(p(2.0f, 3.5f), p(8.5f, 12.5f), color, 1.0f * s, 0, t);
            dl->AddRectFilled(p(10.5f, 4.0f), p(14.0f, 12.0f), color, 0.8f * s);
            break;
        }
        case IconKind::AlignTop: {
            dl->AddRectFilled(p(4.5f, 2.0f), p(11.5f, 5.5f), color, 0.8f * s);
            dl->AddRect(p(3.0f, 7.5f), p(13.0f, 14.0f), color, 1.0f * s, 0, t);
            break;
        }
        case IconKind::AlignBottom: {
            dl->AddRect(p(3.0f, 2.0f), p(13.0f, 8.5f), color, 1.0f * s, 0, t);
            dl->AddRectFilled(p(4.5f, 10.5f), p(11.5f, 14.0f), color, 0.8f * s);
            break;
        }
        case IconKind::OpenExternal: {
            const ImVec2 box_pts[5] = {
                p(7.5f, 3.2f), p(3.0f, 3.2f), p(3.0f, 13.0f), p(12.8f, 13.0f), p(12.8f, 8.5f),
            };
            dl->AddPolyline(box_pts, 5, color, 0, t);
            dl->AddLine(p(7.6f, 8.4f), p(13.5f, 2.5f), color, t);
            const ImVec2 corner[3] = {p(9.6f, 2.5f), p(13.5f, 2.5f), p(13.5f, 6.4f)};
            dl->AddPolyline(corner, 3, color, 0, t);
            break;
        }
        case IconKind::History: {
            dl->PathArcTo(p(8.2f, 8.0f), 5.6f * s, 2.75f, 8.15f, 24);
            dl->PathStroke(color, 0, t);
            const ImVec2 tip[3] = {p(1.7f, 4.6f), p(3.2f, 8.0f), p(6.1f, 5.9f)};
            dl->AddTriangleFilled(tip[0], tip[1], tip[2], color);
            dl->AddLine(p(8.2f, 4.8f), p(8.2f, 8.2f), color, t);
            dl->AddLine(p(8.2f, 8.2f), p(10.8f, 9.7f), color, t);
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
    bool left_align,
    ImFont* font
) {
    if (font) ImGui::PushFont(font);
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
    if (font) ImGui::PopFont();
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

void render_status_pill(
    const char* label,
    const ImVec4& dot_color,
    ImFont* font,
    const ImVec4* text_color_override,
    const ImVec4* bg_color_override,
    const ImVec4* border_color_override
) {
    (void)dot_color;
    const auto& pal = current_palette();
    if (font) ImGui::PushFont(font);
    const ImVec2 text_sz = ImGui::CalcTextSize(label);
    const float pad_x = 10.0f;
    const float pad_y = 5.0f;
    const float w = pad_x * 2.0f + text_sz.x;
    const float h = std::max(24.0f, text_sz.y + pad_y * 2.0f);

    const ImVec2 p0 = ImGui::GetCursorScreenPos();
    ImGui::Dummy(ImVec2(w, h));
    const ImVec2 p1(p0.x + w, p0.y + h);
    ImDrawList* dl = ImGui::GetWindowDrawList();
    dl->AddRectFilled(p0, p1, to_u32(bg_color_override ? *bg_color_override : pal.surface_2), 8.0f);
    dl->AddRect(p0, p1, to_u32(border_color_override ? *border_color_override : pal.border_subtle), 8.0f, 0, 1.0f);
    dl->AddText(
        ImVec2(p0.x + pad_x, p0.y + (h - text_sz.y) * 0.5f),
        to_u32(text_color_override ? *text_color_override : pal.text_primary),
        label
    );
    if (font) ImGui::PopFont();
}

} // namespace nethrlink::desktop::ui
