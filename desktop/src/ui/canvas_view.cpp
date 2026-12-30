#include "ui/canvas_viewport.hpp"
#include "ui/icons.hpp"
#include "ui/theme.hpp"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <limits>

namespace nethrlink::desktop::ui {

namespace {

ImU32 col_u32(const ImVec4& c, float alpha_mul = 1.0f) {
    return ImGui::ColorConvertFloat4ToU32(ImVec4(c.x, c.y, c.z, c.w * alpha_mul));
}

std::string format_edges(Edge edges) {
    std::string out;
    auto add = [&](Edge e, const char* name) {
        if (!has_edge(edges, e)) return;
        if (!out.empty()) out += ", ";
        out += name;
    };
    add(Edge::Left, "L");
    add(Edge::Right, "R");
    add(Edge::Top, "T");
    add(Edge::Bottom, "B");
    return out.empty() ? "None" : out;
}

void frame_workspace_screens(
    const WorkspaceEngine& workspace,
    CanvasViewport& viewport,
    float canvas_w,
    float canvas_h
) {
    const auto& screens = workspace.screens();
    if (screens.empty()) {
        viewport.reset();
        return;
    }

    double min_wx = std::numeric_limits<double>::max();
    double min_wy = std::numeric_limits<double>::max();
    double max_wx = std::numeric_limits<double>::lowest();
    double max_wy = std::numeric_limits<double>::lowest();
    bool any = false;

    for (const auto& s : screens) {
        if (!s.is_pc && !s.connected) continue;
        min_wx = std::min(min_wx, s.x);
        min_wy = std::min(min_wy, s.y);
        max_wx = std::max(max_wx, s.right());
        max_wy = std::max(max_wy, s.bottom());
        any = true;
    }
    if (!any) {
        for (const auto& s : screens) {
            min_wx = std::min(min_wx, s.x);
            min_wy = std::min(min_wy, s.y);
            max_wx = std::max(max_wx, s.right());
            max_wy = std::max(max_wy, s.bottom());
            any = true;
        }
    }
    if (any) {
        viewport.frame_bounds(min_wx, min_wy, max_wx, max_wy, canvas_w, canvas_h, 52.0f);
    }
}

} // namespace

void render_workspace_canvas(
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    const TransitionGlowState& glow,
    std::string& selected_screen_id,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions,
    float dt_sec,
    bool os_file_drag_active,
    std::vector<ScreenTileHitbox>* out_hitboxes
) {
    (void)dt_sec;
    const ThemePalette& pal = current_palette();
    if (out_hitboxes) out_hitboxes->clear();

    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("WorkspaceCanvasCard", ImVec2(0, 0), true, ImGuiWindowFlags_NoScrollbar);
    ImGui::PopStyleVar();

    CanvasViewport viewport;
    viewport.zoom = config.canvas_zoom;
    viewport.pan_x = config.canvas_pan_x;
    viewport.pan_y = config.canvas_pan_y;

    static float last_canvas_w = 600.0f;
    static float last_canvas_h = 360.0f;
    static std::string dragging_id;
    static ImVec2 drag_start_screen_xy(0, 0);
    static bool panning_canvas = false;
    static int pan_button = -1;

    // Canvas header row + icon zoom controls
    render_icon_heading(
        IconKind::Displays,
        "Display Arrangement",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    if (ImGui::GetContentRegionAvail().x > 540.0f) {
        ImGui::SameLine();
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 2.0f);
        ImGui::TextColored(pal.text_muted, "  Fine-tune tile offset or use the Position Guide above.");
    }

    const float right_controls_w = 216.0f;
    float avail_header = ImGui::GetContentRegionAvail().x;
    if (avail_header > right_controls_w) {
        ImGui::SameLine(ImGui::GetCursorPosX() + avail_header - right_controls_w);
    } else {
        ImGui::SameLine();
    }
    if (icon_only_button("##ZoomOutBtn", IconKind::ZoomOut, 28.0f, "Zoom out")) {
        viewport.zoom_around_local(last_canvas_w * 0.5f, last_canvas_h * 0.5f, -0.03f);
    }
    ImGui::SameLine(0.0f, kSpace4);
    if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
    ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
    ImGui::TextColored(pal.text_secondary, "%3d%%", static_cast<int>(std::llround(viewport.zoom * 500.0f)));
    ImGui::SetCursorPosY(ImGui::GetCursorPosY() - 4.0f);
    if (fonts.mono_bold) ImGui::PopFont();
    ImGui::SameLine(0.0f, kSpace4);
    if (icon_only_button("##ZoomInBtn", IconKind::ZoomIn, 28.0f, "Zoom in")) {
        viewport.zoom_around_local(last_canvas_w * 0.5f, last_canvas_h * 0.5f, 0.03f);
    }
    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##ResetViewBtn", IconKind::ResetView, "Reset", ImVec2(84.0f, 28.0f), false, fonts.sans_semibold)) {
        config.canvas_needs_frame = true;
        panning_canvas = false;
        pan_button = -1;
    }

    ImGui::Dummy(ImVec2(0.0f, kSpace4));

    // Canvas viewport
    ImVec2 avail = ImGui::GetContentRegionAvail();
    float footer_h = 44.0f;
    ImVec2 canvas_size(std::max(200.0f, avail.x), std::max(200.0f, avail.y - footer_h));
    last_canvas_w = canvas_size.x;
    last_canvas_h = canvas_size.y;

    if (config.canvas_needs_frame) {
        frame_workspace_screens(workspace, viewport, canvas_size.x, canvas_size.y);
        config.canvas_needs_frame = false;
    }

    ImVec2 canvas_p0 = ImGui::GetCursorScreenPos();
    ImVec2 canvas_p1(canvas_p0.x + canvas_size.x, canvas_p0.y + canvas_size.y);

    ImDrawList* dl = ImGui::GetWindowDrawList();
    dl->AddRectFilled(canvas_p0, canvas_p1, col_u32(pal.canvas_bg), kRadiusMd);
    dl->AddRect(canvas_p0, canvas_p1, col_u32(pal.border_subtle), kRadiusMd, 0, 1.0f);

    dl->PushClipRect(canvas_p0, canvas_p1, true);

    // Subtle 40px dot-matrix grid aligned cleanly with pan offset
    const float grid_step = 40.0f;
    float grid_start_x = std::fmod(viewport.pan_x, grid_step);
    if (grid_start_x < 0.0f) grid_start_x += grid_step;
    float grid_start_y = std::fmod(viewport.pan_y, grid_step);
    if (grid_start_y < 0.0f) grid_start_y += grid_step;
    const ImU32 grid_col = col_u32(pal.grid_dot);
    for (float gx = grid_start_x; gx < canvas_size.x; gx += grid_step) {
        for (float gy = grid_start_y; gy < canvas_size.y; gy += grid_step) {
            dl->AddCircleFilled(
                ImVec2(canvas_p0.x + gx, canvas_p0.y + gy),
                1.0f,
                grid_col
            );
        }
    }

    ImGui::InvisibleButton("CanvasArea", canvas_size, ImGuiButtonFlags_MouseButtonLeft | ImGuiButtonFlags_MouseButtonMiddle);
    const bool canvas_hovered = ImGui::IsItemHovered();
    const ImVec2 mouse_pos = ImGui::GetIO().MousePos;
    if (canvas_hovered && ImGui::GetIO().MouseWheel != 0.0f) {
        viewport.zoom_around_local(
            mouse_pos.x - canvas_p0.x,
            mouse_pos.y - canvas_p0.y,
            ImGui::GetIO().MouseWheel * 0.02f
        );
    }

    auto to_canvas = [&](double wx, double wy) -> ImVec2 {
        float lx = 0.0f, ly = 0.0f;
        viewport.world_to_local(wx, wy, lx, ly);
        return ImVec2(canvas_p0.x + lx, canvas_p0.y + ly);
    };

    auto screens_copy = workspace.screens();
    bool has_connected_android = false;
    bool any_tile_hovered = false;
    for (const auto& s : screens_copy) {
        if (!s.is_pc && s.connected) {
            has_connected_android = true;
        }
        ImVec2 r0 = to_canvas(s.x, s.y);
        ImVec2 r1 = to_canvas(s.right(), s.bottom());
        if (out_hitboxes) {
            out_hitboxes->push_back(ScreenTileHitbox{s.id, s.is_pc, s.connected, r0, r1});
        }
        if (canvas_hovered && CanvasViewport::hit_test_rect(mouse_pos.x, mouse_pos.y, r0.x, r0.y, r1.x, r1.y)) {
            any_tile_hovered = true;
        }
    }

    const bool space_held = ImGui::IsKeyDown(ImGuiKey_Space);

    // Double-click empty background to auto-frame all displays
    if (canvas_hovered && !any_tile_hovered && !space_held && ImGui::IsMouseDoubleClicked(ImGuiMouseButton_Left)) {
        frame_workspace_screens(workspace, viewport, canvas_size.x, canvas_size.y);
        panning_canvas = false;
        pan_button = -1;
        dragging_id.clear();
    }

    // Start background panning: Middle-drag anywhere, Space+Left-drag anywhere, or Left-drag on empty background
    if (canvas_hovered && ImGui::IsMouseClicked(ImGuiMouseButton_Middle)) {
        panning_canvas = true;
        pan_button = ImGuiMouseButton_Middle;
    } else if (canvas_hovered && dragging_id.empty() && ImGui::IsMouseClicked(ImGuiMouseButton_Left) &&
               (space_held || !any_tile_hovered)) {
        panning_canvas = true;
        pan_button = ImGuiMouseButton_Left;
    }

    if (panning_canvas) {
        if (pan_button >= 0 && ImGui::IsMouseDragging(pan_button, 0.0f)) {
            ImVec2 d = ImGui::GetIO().MouseDelta;
            viewport.pan_by(d.x, d.y);
        }
        ImGui::SetMouseCursor(ImGuiMouseCursor_ResizeAll);
        if (pan_button < 0 || ImGui::IsMouseReleased(pan_button) || !ImGui::IsMouseDown(pan_button)) {
            panning_canvas = false;
            pan_button = -1;
        }
    } else if (canvas_hovered && space_held && dragging_id.empty()) {
        ImGui::SetMouseCursor(ImGuiMouseCursor_ResizeAll);
    }

    // Draw & interact with each screen node
    for (const auto& s : screens_copy) {
        ImVec2 r0 = to_canvas(s.x, s.y);
        ImVec2 r1 = to_canvas(s.right(), s.bottom());
        bool is_active_target = (state_machine.active_screen_id() == s.id);
        bool is_selected = (selected_screen_id == s.id);

        bool hovered_tile = canvas_hovered &&
                            CanvasViewport::hit_test_rect(mouse_pos.x, mouse_pos.y, r0.x, r0.y, r1.x, r1.y);
        bool drop_highlight = os_file_drag_active && !s.is_pc && s.connected &&
                              CanvasViewport::hit_test_rect(mouse_pos.x, mouse_pos.y, r0.x, r0.y, r1.x, r1.y);

        if (!panning_canvas && !space_held && hovered_tile && ImGui::IsMouseClicked(ImGuiMouseButton_Left)) {
            selected_screen_id = s.id;
            if (!s.is_pc) {
                dragging_id = s.id;
                drag_start_screen_xy = ImVec2(static_cast<float>(s.x), static_cast<float>(s.y));
            }
        }

        ImU32 fill_col = s.is_pc
            ? col_u32(pal.surface_2)
            : (s.connected ? IM_COL32(34, 18, 56, 245) : col_u32(pal.surface_1, 0.92f));
        dl->AddRectFilled(r0, r1, fill_col, kRadiusMd);

        if (drop_highlight) {
            dl->AddRect(r0, r1, col_u32(pal.success_emerald), kRadiusMd, 0, 2.2f);
        } else if (is_active_target) {
            ImVec4 border = s.is_pc ? pal.border_active : pal.portal_glow;
            dl->AddRect(r0, r1, col_u32(border), kRadiusMd, 0, 2.2f);
        } else {
            dl->AddRect(
                r0, r1,
                is_selected ? col_u32(pal.accent_primary) : col_u32(pal.border_subtle),
                kRadiusMd, 0, is_selected ? 1.6f : 1.0f
            );
        }

        auto draw_edge_strip = [&](Edge e, ImVec2 a, ImVec2 b) {
            if (!has_edge(s.active_edges, e)) return;
            ImU32 ec = s.connected ? col_u32(pal.portal_glow, 0.95f) : col_u32(pal.border_active);
            if (glow.intensity > 0.01f && is_active_target && glow.edge == e) {
                ec = col_u32(pal.success_emerald, glow.intensity);
            }
            dl->AddLine(a, b, ec, 2.8f);
        };
        draw_edge_strip(Edge::Left,   ImVec2(r0.x + 1, r0.y + 8), ImVec2(r0.x + 1, r1.y - 8));
        draw_edge_strip(Edge::Right,  ImVec2(r1.x - 1, r0.y + 8), ImVec2(r1.x - 1, r1.y - 8));
        draw_edge_strip(Edge::Top,    ImVec2(r0.x + 8, r0.y + 1), ImVec2(r1.x - 8, r0.y + 1));
        draw_edge_strip(Edge::Bottom, ImVec2(r0.x + 8, r1.y - 1), ImVec2(r1.x - 8, r1.y - 1));

        if ((r1.x - r0.x) > 64.0f && (r1.y - r0.y) > 56.0f) {
            draw_icon(
                dl,
                s.is_pc ? IconKind::Displays : IconKind::Usb,
                ImVec2(r0.x + kSpace12, r0.y + kSpace12),
                14.0f,
                s.connected ? col_u32(pal.accent_primary) : col_u32(pal.text_secondary)
            );
            if (fonts.sans_bold_sm) ImGui::PushFont(fonts.sans_bold_sm);
            dl->AddText(ImVec2(r0.x + kSpace32, r0.y + kSpace12 - 1.0f), col_u32(pal.text_primary), s.name.c_str());
            if (fonts.sans_bold_sm) ImGui::PopFont();

            char dim_buf[64]{};
            std::snprintf(dim_buf, sizeof(dim_buf), "%dx%d", s.oriented_width_px(), s.oriented_height_px());
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            dl->AddText(ImVec2(r0.x + kSpace12, r0.y + kSpace32), col_u32(pal.text_secondary), dim_buf);
            if (fonts.mono) ImGui::PopFont();

            const char* badge = drop_highlight
                ? "DROP TO SEND"
                : (s.is_pc ? "HOST PC" : (s.connected ? "CONNECTED" : "OFFLINE"));
            ImU32 badge_col = drop_highlight
                ? col_u32(pal.success_emerald)
                : (s.is_pc ? col_u32(pal.accent_primary) : (s.connected ? col_u32(pal.success_emerald) : col_u32(pal.text_muted)));
            if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
            dl->AddText(ImVec2(r0.x + kSpace12, r1.y - kSpace24), badge_col, badge);
            if (fonts.mono_bold) ImGui::PopFont();
        }
    }

    if (!has_connected_android) {
        const char* hint = "No Android device connected — plug in via USB and connect from Workspace.";
        ImVec2 tsz = ImGui::CalcTextSize(hint);
        dl->AddText(
            ImVec2(canvas_p0.x + (canvas_size.x - tsz.x) * 0.5f, canvas_p1.y - kSpace32),
            col_u32(pal.text_muted),
            hint
        );
    }

    // Handle active tile drag + edge snap on release
    if (!dragging_id.empty()) {
        if (ImGui::IsMouseDragging(ImGuiMouseButton_Left)) {
            if (auto* node = workspace.find_screen(dragging_id)) {
                ImVec2 d = ImGui::GetMouseDragDelta(ImGuiMouseButton_Left);
                node->x = drag_start_screen_xy.x + d.x / viewport.zoom;
                node->y = drag_start_screen_xy.y + d.y / viewport.zoom;
            }
        }
        if (ImGui::IsMouseReleased(ImGuiMouseButton_Left) || !ImGui::IsMouseDown(ImGuiMouseButton_Left)) {
            workspace.snap_to_nearest_edge(dragging_id, std::max(120.0, 32.0 / static_cast<double>(viewport.zoom)));
            if (actions.on_save_layout) actions.on_save_layout();
            dragging_id.clear();
        }
    }

    // Live cursor marker on active screen
    if (const auto* active = workspace.find_screen(state_machine.active_screen_id())) {
        ImVec2 cur_pt = to_canvas(active->x + state_machine.cursor_x(), active->y + state_machine.cursor_y());
        dl->AddCircleFilled(cur_pt, 4.5f, col_u32(pal.portal_glow));
        dl->AddCircle(cur_pt, 6.5f, col_u32(pal.text_primary, 0.90f), 16, 1.35f);
    }

    dl->PopClipRect();

    // Persist updated pan/zoom back to AppConfig
    config.canvas_zoom = viewport.zoom;
    config.canvas_pan_x = viewport.pan_x;
    config.canvas_pan_y = viewport.pan_y;

    // Footer bar: selected screen edge toggles + actions
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    if (auto* sel = workspace.find_screen(selected_screen_id)) {
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
        ImGui::TextColored(pal.text_muted, "Selected:");
        ImGui::SameLine();
        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.text_primary, "%s", sel->name.c_str());
        if (fonts.sans_semibold) ImGui::PopFont();
        ImGui::SameLine();
        ImGui::TextColored(pal.text_muted, "  ·  Active Edges:");
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() - 4.0f);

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
            if (icon_button("##SnapScreenBtn", IconKind::Snap, "Snap to PC", ImVec2(116.0f, 28.0f), false, fonts.sans_semibold)) {
                if (actions.on_snap_screen) actions.on_snap_screen(sel->id);
            }
            ImGui::SameLine();
            if (icon_button("##RotateScreenBtn", IconKind::Rotate, "Rotate", ImVec2(92.0f, 28.0f), false, fonts.sans_semibold)) {
                if (actions.on_rotate_device) actions.on_rotate_device(sel->id);
            }
        }
    } else {
        ImGui::TextColored(pal.text_muted, "Click any screen to edit active edges. Drag background or middle-drag to pan · Wheel to zoom.");
    }

    ImGui::EndChild();
}

void render_displays_page(
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    const TransitionGlowState& glow,
    std::string& selected_screen_id,
    const std::vector<ManagedDevice>& devices,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions,
    float dt_sec,
    bool os_file_drag_active,
    std::vector<ScreenTileHitbox>* out_hitboxes
) {
    render_position_guide_bar(workspace, devices, config, fonts, actions);

    const ThemePalette& pal = current_palette();
    const ImVec2 avail = ImGui::GetContentRegionAvail();
    const float bounds_panel_h = 132.0f;
    const float canvas_h = std::max(240.0f, avail.y - bounds_panel_h - kSpace8);

    ImGui::BeginChild("DisplaysCanvasHost", ImVec2(0.0f, canvas_h), false, ImGuiWindowFlags_NoScrollbar);
    render_workspace_canvas(
        workspace, state_machine, glow, selected_screen_id, config,
        fonts, actions, dt_sec, os_file_drag_active, out_hitboxes
    );
    ImGui::EndChild();

    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
    ImGui::BeginChild("PerScreenBoundsCard", ImVec2(0.0f, 0.0f), true);
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Info,
        "Per-Screen Bounds & Mapping",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );

    const auto screens = workspace.screens();
    if (ImGui::BeginTable("ScreenBoundsTable", 6, ImGuiTableFlags_RowBg | ImGuiTableFlags_BordersInnerH | ImGuiTableFlags_SizingStretchProp)) {
        ImGui::TableSetupColumn("Screen");
        ImGui::TableSetupColumn("Status");
        ImGui::TableSetupColumn("Position");
        ImGui::TableSetupColumn("Resolution");
        ImGui::TableSetupColumn("Scale");
        ImGui::TableSetupColumn("Edges");
        ImGui::TableHeadersRow();

        for (const auto& s : screens) {
            ImGui::TableNextRow();
            ImGui::TableSetColumnIndex(0);
            if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
            ImGui::TextColored(
                s.id == selected_screen_id ? pal.accent_primary : pal.text_primary,
                "%s",
                s.name.c_str()
            );
            if (fonts.sans_semibold) ImGui::PopFont();
            ImGui::TableSetColumnIndex(1);
            if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
            ImGui::TextColored(
                s.connected ? pal.success_emerald : pal.text_muted,
                "%s",
                s.is_pc ? "HOST PC" : (s.connected ? "CONNECTED" : "OFFLINE")
            );
            if (fonts.mono_bold) ImGui::PopFont();
            ImGui::TableSetColumnIndex(2);
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            ImGui::Text("(%.0f, %.0f)", s.x, s.y);
            ImGui::TableSetColumnIndex(3);
            ImGui::Text("%dx%d", s.oriented_width_px(), s.oriented_height_px());
            ImGui::TableSetColumnIndex(4);
            ImGui::Text("%.2fx", s.dpi_scale);
            ImGui::TableSetColumnIndex(5);
            ImGui::Text("%s", format_edges(s.active_edges).c_str());
            if (fonts.mono) ImGui::PopFont();
        }
        ImGui::EndTable();
    }
    ImGui::EndChild();
}

} // namespace nethrlink::desktop::ui
