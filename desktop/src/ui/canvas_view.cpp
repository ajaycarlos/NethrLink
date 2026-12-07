#include "ui/theme.hpp"

#include <algorithm>
#include <cmath>
#include <cstdio>

namespace nethrlink::desktop::ui {

namespace {

ImU32 col_u32(const ImVec4& c, float alpha_mul = 1.0f) {
    return ImGui::ColorConvertFloat4ToU32(ImVec4(c.x, c.y, c.z, c.w * alpha_mul));
}

} // namespace

void render_workspace_canvas(
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    const PortalGlowState& glow,
    std::string& selected_screen_id,
    const UiFonts& fonts,
    const UiActions& actions,
    float dt_sec,
    bool os_file_drag_active,
    std::vector<ScreenTileHitbox>* out_hitboxes
) {
    static float anim_time = 0.0f;
    anim_time += dt_sec;
    if (out_hitboxes) out_hitboxes->clear();

    ImGui::BeginChild("WorkspaceCanvasCard", ImVec2(0, 0), true, ImGuiWindowFlags_NoScrollbar);

    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(kColTextPrimary, "2D Portal Workspace");
    ImGui::PopFont();
    ImGui::SameLine();
    ImGui::TextColored(kColTextMuted, "  Drag Android tiles to any monitor edge. Cursor crosses smoothly across glowing edges.");

    // Canvas viewport
    ImVec2 avail = ImGui::GetContentRegionAvail();
    float footer_h = 54.0f;
    ImVec2 canvas_size(avail.x, std::max(240.0f, avail.y - footer_h));
    ImVec2 canvas_p0 = ImGui::GetCursorScreenPos();
    ImVec2 canvas_p1(canvas_p0.x + canvas_size.x, canvas_p0.y + canvas_size.y);

    ImDrawList* dl = ImGui::GetWindowDrawList();
    dl->AddRectFilled(canvas_p0, canvas_p1, col_u32(kColObsidianBg), 10.0f);
    dl->AddRect(canvas_p0, canvas_p1, col_u32(kColObsidianBorder), 10.0f, 0, 1.5f);

    dl->PushClipRect(canvas_p0, canvas_p1, true);

    static float zoom = 0.20f;
    static ImVec2 pan(110.0f, 120.0f);

    // Subtle grid
    const float grid_step = 48.0f;
    for (float gx = std::fmod(pan.x, grid_step); gx < canvas_size.x; gx += grid_step) {
        dl->AddLine(ImVec2(canvas_p0.x + gx, canvas_p0.y), ImVec2(canvas_p0.x + gx, canvas_p1.y), IM_COL32(28, 28, 42, 110));
    }
    for (float gy = std::fmod(pan.y, grid_step); gy < canvas_size.y; gy += grid_step) {
        dl->AddLine(ImVec2(canvas_p0.x, canvas_p0.y + gy), ImVec2(canvas_p1.x, canvas_p0.y + gy), IM_COL32(28, 28, 42, 110));
    }

    ImGui::InvisibleButton("CanvasArea", canvas_size, ImGuiButtonFlags_MouseButtonLeft | ImGuiButtonFlags_MouseButtonMiddle);
    const bool canvas_hovered = ImGui::IsItemHovered();
    if (canvas_hovered && ImGui::GetIO().MouseWheel != 0.0f) {
        zoom = std::clamp(zoom + ImGui::GetIO().MouseWheel * 0.02f, 0.08f, 0.55f);
    }

    static std::string dragging_id;
    static ImVec2 drag_start_screen_xy(0, 0);

    const ImVec2 mouse_pos = ImGui::GetIO().MousePos;
    auto to_canvas = [&](double wx, double wy) -> ImVec2 {
        return ImVec2(
            canvas_p0.x + pan.x + static_cast<float>(wx) * zoom,
            canvas_p0.y + pan.y + static_cast<float>(wy) * zoom
        );
    };

    // Panning with middle button
    if (canvas_hovered && ImGui::IsMouseDragging(ImGuiMouseButton_Middle)) {
        ImVec2 d = ImGui::GetIO().MouseDelta;
        pan.x += d.x;
        pan.y += d.y;
    }

    // Draw & interact with each screen node
    auto screens_copy = workspace.screens();
    for (const auto& s : screens_copy) {
        ImVec2 r0 = to_canvas(s.x, s.y);
        ImVec2 r1 = to_canvas(s.right(), s.bottom());
        if (out_hitboxes) {
            out_hitboxes->push_back(ScreenTileHitbox{s.id, s.is_pc, s.connected, r0, r1});
        }
        bool is_active_target = (state_machine.active_screen_id() == s.id);
        bool is_selected = (selected_screen_id == s.id);

        bool hovered_tile = canvas_hovered &&
                            mouse_pos.x >= r0.x && mouse_pos.x <= r1.x &&
                            mouse_pos.y >= r0.y && mouse_pos.y <= r1.y;
        bool drop_highlight = os_file_drag_active && !s.is_pc && s.connected &&
                              mouse_pos.x >= r0.x && mouse_pos.x <= r1.x &&
                              mouse_pos.y >= r0.y && mouse_pos.y <= r1.y;

        if (hovered_tile && ImGui::IsMouseClicked(ImGuiMouseButton_Left)) {
            selected_screen_id = s.id;
            if (!s.is_pc) {
                dragging_id = s.id;
                drag_start_screen_xy = ImVec2(static_cast<float>(s.x), static_cast<float>(s.y));
            }
        }

        // Tile shadow & surface
        ImU32 fill_col = s.is_pc
            ? IM_COL32(22, 24, 34, 245)
            : (s.connected ? IM_COL32(34, 18, 48, 245) : IM_COL32(22, 22, 28, 200));
        dl->AddRectFilled(r0, r1, fill_col, 8.0f);

        // Nether Portal glow aura when active target or OS file drop hover
        if (drop_highlight) {
            dl->AddRect(
                ImVec2(r0.x - 5, r0.y - 5), ImVec2(r1.x + 5, r1.y + 5),
                col_u32(kColActiveEmerald, 0.55f), 10.0f, 0, 7.0f
            );
            dl->AddRect(r0, r1, col_u32(kColActiveEmerald, 1.0f), 8.0f, 0, 3.0f);
        } else if (is_active_target) {
            float pulse = 0.55f + 0.35f * std::sin(anim_time * 4.2f);
            ImVec4 aura = s.is_pc ? kColActiveEmerald : kColPortalMagenta;
            dl->AddRect(
                ImVec2(r0.x - 4, r0.y - 4), ImVec2(r1.x + 4, r1.y + 4),
                col_u32(aura, 0.35f * pulse), 10.0f, 0, 6.0f
            );
            dl->AddRect(r0, r1, col_u32(aura, 0.95f), 8.0f, 0, 2.5f);
        } else {
            dl->AddRect(
                r0, r1,
                is_selected ? col_u32(kColPortalMagenta) : col_u32(kColObsidianBorder),
                8.0f, 0, is_selected ? 2.0f : 1.5f
            );
        }

        // Active portal edge highlights
        auto draw_edge_strip = [&](Edge e, ImVec2 a, ImVec2 b) {
            if (!has_edge(s.active_edges, e)) return;
            ImU32 ec = s.connected ? col_u32(kColPortalViolet, 0.85f) : IM_COL32(70, 70, 90, 120);
            if (glow.intensity > 0.01f && is_active_target && glow.edge == e) {
                ec = col_u32(kColActiveEmerald, glow.intensity);
            }
            dl->AddLine(a, b, ec, 3.0f);
        };
        draw_edge_strip(Edge::Left,   ImVec2(r0.x + 1, r0.y + 8), ImVec2(r0.x + 1, r1.y - 8));
        draw_edge_strip(Edge::Right,  ImVec2(r1.x - 1, r0.y + 8), ImVec2(r1.x - 1, r1.y - 8));
        draw_edge_strip(Edge::Top,    ImVec2(r0.x + 8, r0.y + 1), ImVec2(r1.x - 8, r0.y + 1));
        draw_edge_strip(Edge::Bottom, ImVec2(r0.x + 8, r1.y - 1), ImVec2(r1.x - 8, r1.y - 1));

        // Labels
        if ((r1.x - r0.x) > 55.0f && (r1.y - r0.y) > 45.0f) {
            dl->AddText(ImVec2(r0.x + 10, r0.y + 8), col_u32(kColTextPrimary), s.name.c_str());

            char dim_buf[64]{};
            std::snprintf(dim_buf, sizeof(dim_buf), "%dx%d", s.oriented_width_px(), s.oriented_height_px());
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            dl->AddText(ImVec2(r0.x + 10, r0.y + 28), col_u32(kColTextMuted), dim_buf);

            const char* badge = drop_highlight
                ? "DROP TO SEND"
                : (s.is_pc ? "PC" : (s.transport == TransportType::UsbAdb ? "USB" : "WI-FI"));
            ImU32 badge_col = (s.is_pc || drop_highlight) ? col_u32(kColActiveEmerald) : col_u32(kColPortalMagenta);
            dl->AddText(ImVec2(r0.x + 10, r1.y - 24), badge_col, badge);
            if (fonts.mono) ImGui::PopFont();
        }
    }

    // Handle active tile drag + edge snap on release
    if (!dragging_id.empty()) {
        if (ImGui::IsMouseDragging(ImGuiMouseButton_Left)) {
            if (auto* node = workspace.find_screen(dragging_id)) {
                ImVec2 d = ImGui::GetMouseDragDelta(ImGuiMouseButton_Left);
                node->x = drag_start_screen_xy.x + d.x / zoom;
                node->y = drag_start_screen_xy.y + d.y / zoom;
            }
        }
        if (ImGui::IsMouseReleased(ImGuiMouseButton_Left)) {
            workspace.snap_to_nearest_edge(dragging_id, std::max(120.0, 32.0 / static_cast<double>(zoom)));
            if (actions.on_save_layout) actions.on_save_layout();
            dragging_id.clear();
        }
    }

    // Live cursor marker on active screen
    if (const auto* active = workspace.find_screen(state_machine.active_screen_id())) {
        ImVec2 cur_pt = to_canvas(active->x + state_machine.cursor_x(), active->y + state_machine.cursor_y());
        dl->AddCircleFilled(cur_pt, 6.0f, col_u32(kColActiveEmerald));
        dl->AddCircle(cur_pt, 10.0f, col_u32(kColPortalMagenta, 0.8f), 16, 2.0f);
    }

    dl->PopClipRect();

    // Footer bar: selected screen edge toggles + status
    ImGui::Spacing();
    if (auto* sel = workspace.find_screen(selected_screen_id)) {
        ImGui::TextColored(kColTextMuted, "Selected:");
        ImGui::SameLine();
        ImGui::TextColored(kColTextPrimary, "%s", sel->name.c_str());
        ImGui::SameLine();
        ImGui::TextColored(kColTextMuted, " | Active Portal Edges:");

        auto edge_toggle = [&](const char* label, Edge e) {
            ImGui::SameLine();
            bool enabled = has_edge(sel->active_edges, e);
            if (ImGui::Checkbox(label, &enabled)) {
                if (enabled) {
                    sel->active_edges = sel->active_edges | e;
                } else {
                    sel->active_edges = static_cast<Edge>(
                        static_cast<uint8_t>(sel->active_edges) & ~static_cast<uint8_t>(e)
                    );
                }
                if (actions.on_edge_toggled) actions.on_edge_toggled(sel->id, e, enabled);
                if (actions.on_save_layout) actions.on_save_layout();
            }
        };
        edge_toggle("Left", Edge::Left);
        edge_toggle("Right", Edge::Right);
        edge_toggle("Top", Edge::Top);
        edge_toggle("Bottom", Edge::Bottom);
        if (!sel->is_pc) {
            ImGui::SameLine();
            if (ImGui::SmallButton("Snap to PC")) {
                if (actions.on_snap_screen) actions.on_snap_screen(sel->id);
            }
        }
    } else {
        ImGui::TextColored(kColTextMuted, "Tip: Click any monitor or Android screen to configure its active portal edges. Middle-drag to pan, scroll to zoom.");
    }

    ImGui::EndChild();
}

} // namespace nethrlink::desktop::ui
