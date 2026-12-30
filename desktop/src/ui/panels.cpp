#include "ui/icons.hpp"
#include "ui/theme.hpp"

#include <algorithm>
#include <cmath>
#include <cstdio>

namespace nethrlink::desktop::ui {

namespace {

ImU32 to_col32(const ImVec4& c, float alpha_mul = 1.0f) {
    return ImGui::ColorConvertFloat4ToU32(ImVec4(c.x, c.y, c.z, std::clamp(c.w * alpha_mul, 0.0f, 1.0f)));
}

void push_accent_button_colors() {
    const auto& pal = current_palette();
    ImGui::PushStyleColor(ImGuiCol_Button, pal.accent_btn);
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.accent_hover);
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.accent_active);
    ImGui::PushStyleColor(ImGuiCol_Text, ImVec4(1.0f, 1.0f, 1.0f, 1.0f));
}

void push_portal_nav_active_colors() {
    const auto& pal = current_palette();
    ImGui::PushStyleColor(ImGuiCol_Button, pal.surface_3);
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, ImVec4(0.20f, 0.16f, 0.30f, 1.0f));
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.accent_active);
    ImGui::PushStyleColor(ImGuiCol_Text, pal.text_primary);
}

void push_success_button_colors() {
    const auto& pal = current_palette();
    ImGui::PushStyleColor(ImGuiCol_Button, pal.success_btn);
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.success_btn_hover);
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.success_btn_active);
    ImGui::PushStyleColor(ImGuiCol_Text, ImVec4(1.0f, 1.0f, 1.0f, 1.0f));
}

void push_danger_button_colors() {
    const auto& pal = current_palette();
    ImGui::PushStyleColor(ImGuiCol_Button, pal.danger_btn);
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.danger_btn_hover);
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.danger_btn_active);
    ImGui::PushStyleColor(ImGuiCol_Text, ImVec4(1.0f, 1.0f, 1.0f, 1.0f));
}

void push_ghost_button_colors(const ThemePalette& pal) {
    ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.0f, 0.0f, 0.0f, 0.0f));
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.surface_2);
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.surface_3);
    ImGui::PushStyleColor(ImGuiCol_Text, pal.text_secondary);
}

void pop_button_colors() {
    ImGui::PopStyleColor(4);
}

void draw_shadowed_text(ImDrawList* dl, ImFont* font, float size_px, ImVec2 pos, ImU32 text_col, const char* text) {
    if (!dl || !text) return;
    ImFont* f = font ? font : ImGui::GetFont();
    const float sz = size_px > 0.0f ? size_px : f->FontSize;
    dl->AddText(f, sz, ImVec2(pos.x + 1.5f, pos.y + 2.0f), IM_COL32(5, 2, 10, 225), text);
    dl->AddText(f, sz, pos, text_col, text);
}

struct NavItemDef {
    DesktopPage page;
    IconKind icon;
    const char* label;
    const char* dev_label;
    const char* short_label;
};

constexpr NavItemDef kNavItems[] = {
    {DesktopPage::Bridge,    IconKind::Bridge,    "Workspace",        "Workspace",        "Workspace"},
    {DesktopPage::Displays,  IconKind::Displays,  "Displays",         "Displays",         "Displays"},
    {DesktopPage::Input,     IconKind::Input,     "Input & Gestures", "Input & Gestures", "Input"},
    {DesktopPage::Transfers, IconKind::Transfers, "Transfers",        "Transfers & Logs", "Transfers"},
    {DesktopPage::Settings,  IconKind::Settings,  "Settings",         "Settings",         "Settings"},
    {DesktopPage::About,     IconKind::About,     "About & Help",     "About & Help",     "About"},
    {DesktopPage::Privacy,   IconKind::Privacy,   "Privacy Policy",   "Privacy Policy",   "Privacy"},
};

PlacementSide resolve_active_side(
    const WorkspaceEngine& workspace,
    const std::vector<ManagedDevice>& devices,
    const AppConfig& config
) {
    for (const auto& d : devices) {
        if (d.connected) {
            if (auto side = workspace.infer_alignment_side(d.id)) {
                return *side;
            }
        }
    }
    for (const auto& s : workspace.screens()) {
        if (!s.is_pc) {
            if (auto side = workspace.infer_alignment_side(s.id)) {
                return *side;
            }
        }
    }
    return config.preferred_placement;
}

IconKind align_icon_for(PlacementSide side) {
    switch (side) {
        case PlacementSide::Left:   return IconKind::AlignLeft;
        case PlacementSide::Top:    return IconKind::AlignTop;
        case PlacementSide::Bottom: return IconKind::AlignBottom;
        case PlacementSide::Right:
        default:                    return IconKind::AlignRight;
    }
}

} // namespace

void render_top_header_bar(
    const WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    const std::vector<ManagedDevice>& devices,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace8));
    ImGui::BeginChild("TopHeaderBar", ImVec2(0.0f, 54.0f), true, ImGuiWindowFlags_NoScrollbar);
    ImGui::PopStyleVar();

    const ImVec2 header_p = ImGui::GetCursorScreenPos();
    const float mark_sz = 34.0f;
    draw_nethrlink_brand_mark(ImGui::GetWindowDrawList(), header_p, mark_sz, true);
    ImGui::Dummy(ImVec2(mark_sz, mark_sz));
    ImGui::SameLine(0.0f, kSpace12);

    const float win_w = ImGui::GetWindowWidth();
    const bool compact = win_w < 920.0f;

    ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
    ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
    ImGui::TextColored(pal.text_primary, "NethrLink");
    ImGui::PopFont();

    const int linked_count = static_cast<int>(std::count_if(devices.begin(), devices.end(), [](const ManagedDevice& d) {
        return d.connected;
    }));
    const bool has_ready = std::any_of(devices.begin(), devices.end(), [](const ManagedDevice& d) {
        return d.adb_status == AdbDeviceStatus::Ready;
    });

    if (state_machine.owner() == ControlOwner::RemoteAndroid) {
        ImGui::SameLine(0.0f, kSpace12);
        const auto* active = workspace.find_screen(state_machine.active_screen_id());
        const std::string label = active ? active->name : state_machine.active_screen_id();
        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.accent_primary, "ACTIVE: %s", label.c_str());
        if (fonts.sans_semibold) ImGui::PopFont();
        ImGui::SameLine(0.0f, kSpace8);
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() - 3.0f);
        push_danger_button_colors();
        if (icon_button("##HeaderPanicBtn", IconKind::ReturnPc, compact ? "Reclaim PC" : "Return to PC (Ctrl+Alt+Shift+Esc)", ImVec2(0.0f, 30.0f), false, fonts.sans_bold_sm)) {
            if (actions.on_panic_reclaim) actions.on_panic_reclaim();
        }
        pop_button_colors();
    } else if (!compact) {
        ImGui::SameLine(0.0f, kSpace12);
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 3.0f);
        if (fonts.sans_small) ImGui::PushFont(fonts.sans_small);
        ImGui::TextColored(pal.text_muted, "v%s  ·  Wired USB Portal", kAppVersion);
        if (fonts.sans_small) ImGui::PopFont();
        ImGui::SameLine(0.0f, kSpace12);
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() - 4.0f);
        const char* badge_txt = linked_count > 0 ? "CONNECTED" : (has_ready ? "READY" : "STANDBY");
        const ImVec4 badge_dot = linked_count > 0 ? pal.success_emerald : (has_ready ? pal.accent_primary : pal.text_muted);
        const ImVec4 badge_txt_col = linked_count > 0 ? pal.success_emerald : (has_ready ? pal.accent_primary : pal.text_secondary);
        render_status_pill(badge_txt, badge_dot, fonts.sans_bold_sm ? fonts.sans_bold_sm : fonts.mono_bold, &badge_txt_col);
    }

    const float toolbar_w = compact ? 286.0f : 382.0f;
    const float avail_w = ImGui::GetContentRegionAvail().x;
    if (avail_w > toolbar_w) {
        ImGui::SameLine(ImGui::GetCursorPosX() + avail_w - toolbar_w);
    } else {
        ImGui::SameLine();
    }

    ImGui::SetCursorPosY(11.0f);

    push_accent_button_colors();
    if (icon_button("##HeaderUsbGuideBtn", IconKind::Usb, compact ? "USB" : "USB Guide", ImVec2(compact ? 68.0f : 106.0f, 32.0f), false, fonts.sans_bold_sm)) {
        config.show_usb_assistant = true;
    }
    pop_button_colors();

    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##HeaderQrBtn", IconKind::QrCode, compact ? "QR" : "Android App", ImVec2(compact ? 62.0f : 114.0f, 32.0f), false, fonts.sans_semibold)) {
        config.show_releases_qr_modal = true;
    }

    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##HeaderSetupBtn", IconKind::Help, "Setup", ImVec2(compact ? 70.0f : 74.0f, 32.0f), false, fonts.sans_semibold)) {
        config.show_onboarding_modal = true;
    }

    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##HeaderQuitBtn", IconKind::Quit, "Quit", ImVec2(64.0f, 32.0f), false, fonts.sans_semibold)) {
        if (actions.on_quit_app) actions.on_quit_app();
    }

    ImGui::EndChild();
}

void render_navigation_shell(
    AppConfig& config,
    const std::vector<ManagedDevice>& devices,
    bool compact_layout,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    const int connected_count = static_cast<int>(std::count_if(devices.begin(), devices.end(), [](const ManagedDevice& d) {
        return d.connected;
    }));
    const bool has_ready = std::any_of(devices.begin(), devices.end(), [](const ManagedDevice& d) {
        return d.adb_status == AdbDeviceStatus::Ready;
    });

    if (compact_layout) {
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace8, kSpace8));
        ImGui::BeginChild("CompactNavTabs", ImVec2(0.0f, 48.0f), true, ImGuiWindowFlags_HorizontalScrollbar);
        ImGui::PopStyleVar();
        for (const auto& item : kNavItems) {
            const bool selected = (config.active_page == item.page);
            if (selected) push_accent_button_colors();
            else push_ghost_button_colors(pal);
            char id_buf[64]{};
            std::snprintf(id_buf, sizeof(id_buf), "##CompactNav_%d", static_cast<int>(item.page));
            ImFont* btn_font = selected ? fonts.sans_bold_sm : fonts.sans_semibold;
            if (icon_button(id_buf, item.icon, item.short_label, ImVec2(0.0f, 32.0f), false, btn_font)) {
                config.active_page = item.page;
            }
            pop_button_colors();
            ImGui::SameLine(0.0f, kSpace4);
        }
        ImGui::EndChild();
        return;
    }

    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace16));
    ImGui::BeginChild("NavigationRail", ImVec2(216.0f, 0.0f), true);
    ImGui::PopStyleVar();

    ImGui::PushFont(fonts.sans_bold_sm ? fonts.sans_bold_sm : ImGui::GetFont());
    ImGui::TextColored(pal.text_muted, "PORTAL NAVIGATION");
    ImGui::PopFont();
    ImGui::Dummy(ImVec2(0.0f, kSpace4));

    for (const auto& item : kNavItems) {
        const bool selected = (config.active_page == item.page);
        if (selected) {
            push_portal_nav_active_colors();
            ImGui::PushStyleColor(ImGuiCol_Border, pal.border_active);
            ImGui::PushStyleVar(ImGuiStyleVar_FrameBorderSize, 1.0f);
        } else {
            push_ghost_button_colors(pal);
        }
        const char* nav_label = config.dev_mode ? item.dev_label : item.label;
        char id_buf[64]{};
        std::snprintf(id_buf, sizeof(id_buf), "##RailNav_%d", static_cast<int>(item.page));
        ImFont* item_font = selected
            ? (fonts.sans_bold_sm ? fonts.sans_bold_sm : fonts.sans_bold)
            : fonts.sans_semibold;
        if (icon_button(id_buf, item.icon, nav_label, ImVec2(-1.0f, 38.0f), true, item_font)) {
            config.active_page = item.page;
        }
        if (selected) {
            ImGui::PopStyleVar();
            ImGui::PopStyleColor();
        }
        pop_button_colors();
    }

    const float footer_space = ImGui::GetContentRegionAvail().y;
    if (footer_space > 128.0f) {
        ImGui::Dummy(ImVec2(0.0f, footer_space - 120.0f));
    } else {
        ImGui::Dummy(ImVec2(0.0f, kSpace8));
    }

    ImGui::Separator();
    ImGui::Dummy(ImVec2(0.0f, kSpace8));
    const char* rail_badge = connected_count > 0 ? "CONNECTED" : (has_ready ? "READY" : "STANDBY");
    const ImVec4 rail_dot = connected_count > 0 ? pal.success_emerald : (has_ready ? pal.accent_primary : pal.text_muted);
    const ImVec4 rail_txt = connected_count > 0 ? pal.success_emerald : (has_ready ? pal.accent_primary : pal.text_secondary);
    render_status_pill(rail_badge, rail_dot, fonts.sans_bold_sm ? fonts.sans_bold_sm : fonts.mono_bold, &rail_txt);
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    ImGui::TextColored(
        pal.text_muted,
        "%d USB device%s%s",
        connected_count,
        connected_count == 1 ? "" : "s",
        config.dev_mode ? " · DevMode" : ""
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    if (icon_button("##RailRescanBtn", IconKind::Refresh, "Rescan USB", ImVec2(-1.0f, 30.0f), false, fonts.sans_semibold)) {
        if (actions.on_refresh_adb) actions.on_refresh_adb();
    }
    ImGui::EndChild();
}

void render_position_guide_bar(
    const WorkspaceEngine& workspace,
    const std::vector<ManagedDevice>& devices,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    const PlacementSide active_side = resolve_active_side(workspace, devices, config);

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_1);
    ImGui::PushStyleColor(ImGuiCol_Border, pal.border_subtle);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
    ImGui::BeginChild("PositionGuideBar", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::PopStyleVar();

    const float total_w = ImGui::GetContentRegionAvail().x;
    const bool show_diagram = total_w >= 620.0f;

    ImGui::BeginGroup();
    if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
    ImGui::TextColored(pal.text_primary, "Where is your connected device?");
    if (fonts.sans_bold) ImGui::PopFont();
    ImGui::Dummy(ImVec2(0.0f, kSpace4));

    constexpr PlacementSide kSides[4] = {
        PlacementSide::Left,
        PlacementSide::Right,
        PlacementSide::Top,
        PlacementSide::Bottom,
    };
    PlacementSide diagram_side = active_side;

    for (int i = 0; i < 4; ++i) {
        if (i > 0) ImGui::SameLine(0.0f, kSpace8);
        const PlacementSide side = kSides[i];
        const bool selected = (active_side == side);
        if (selected) {
            push_accent_button_colors();
            ImGui::PushStyleColor(ImGuiCol_Border, pal.accent_primary);
        } else {
            ImGui::PushStyleColor(ImGuiCol_Button, pal.surface_2);
            ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.surface_3);
            ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.accent_active);
            ImGui::PushStyleColor(ImGuiCol_Text, pal.text_secondary);
            ImGui::PushStyleColor(ImGuiCol_Border, pal.border_subtle);
        }
        char btn_id[48]{};
        std::snprintf(btn_id, sizeof(btn_id), "##PosGuide_%s", placement_side_to_string(side));
        if (icon_button(
                btn_id,
                align_icon_for(side),
                placement_side_label(side),
                ImVec2(88.0f, 32.0f),
                false,
                selected ? fonts.sans_bold_sm : fonts.sans_semibold
            )) {
            if (actions.on_align_device) {
                actions.on_align_device(side);
            }
        }
        if (ImGui::IsItemHovered()) {
            diagram_side = side;
        }
        ImGui::PopStyleColor(5);
    }
    ImGui::EndGroup();

    if (show_diagram) {
        ImGui::SameLine();
        const float rem = ImGui::GetContentRegionAvail().x;
        const float diag_block_w = 276.0f;
        if (rem > diag_block_w) {
            ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - diag_block_w);
        }
        ImGui::BeginGroup();
        const ImVec2 diag_p0 = ImGui::GetCursorScreenPos();
        const float box_w = 72.0f;
        const float box_h = 48.0f;
        ImDrawList* dl = ImGui::GetWindowDrawList();
        dl->AddRectFilled(diag_p0, ImVec2(diag_p0.x + box_w, diag_p0.y + box_h), to_col32(pal.surface_2), kRadiusSm);
        dl->AddRect(diag_p0, ImVec2(diag_p0.x + box_w, diag_p0.y + box_h), to_col32(pal.border_active), kRadiusSm, 0, 1.0f);
        draw_arrangement_mini_icon(
            dl,
            ImVec2(diag_p0.x + box_w * 0.5f, diag_p0.y + box_h * 0.5f),
            box_w - 12.0f,
            box_h - 10.0f,
            diagram_side,
            to_col32(pal.text_secondary),
            to_col32(pal.accent_primary),
            to_col32(pal.portal_glow)
        );
        ImGui::Dummy(ImVec2(box_w, box_h));
        ImGui::SameLine(0.0f, kSpace12);
        ImGui::BeginGroup();
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.text_secondary, "Auto-align: %s", placement_side_label(diagram_side));
        if (fonts.sans_semibold) ImGui::PopFont();
        if (fonts.sans_small) ImGui::PushFont(fonts.sans_small);
        ImGui::TextColored(pal.text_muted, "Click to automatically position\n& map cursor");
        if (fonts.sans_small) ImGui::PopFont();
        ImGui::EndGroup();
        ImGui::EndGroup();
    }

    ImGui::EndChild();
    ImGui::PopStyleColor(2);
    ImGui::Dummy(ImVec2(0.0f, kSpace8));
}

void render_post_connect_drag_callout(
    AppConfig& config,
    const std::vector<ManagedDevice>& devices,
    const UiFonts& fonts,
    const UiActions& actions
) {
    if (!config.show_drag_device_callout || config.suppress_drag_device_hint) {
        return;
    }
    std::string connected_name;
    for (const auto& d : devices) {
        if (d.connected) {
            connected_name = d.name;
            break;
        }
    }
    if (connected_name.empty()) {
        return;
    }

    const auto& pal = current_palette();
    ImGui::PushStyleColor(ImGuiCol_ChildBg, ImVec4(0.118f, 0.075f, 0.196f, 0.96f));
    ImGui::PushStyleColor(ImGuiCol_Border, pal.portal_glow);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
    ImGui::BeginChild("PostConnectDragBanner", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::PopStyleVar();

    char title_buf[128]{};
    std::snprintf(title_buf, sizeof(title_buf), "%s connected — align your display", connected_name.c_str());
    render_icon_heading(
        IconKind::Displays,
        title_buf,
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::TextWrapped(
        "Where is your connected device? Select a side to automatically align display arrangement."
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));

    constexpr PlacementSide kSides[4] = {
        PlacementSide::Left, PlacementSide::Right, PlacementSide::Top, PlacementSide::Bottom
    };
    for (int i = 0; i < 4; ++i) {
        if (i > 0) ImGui::SameLine(0.0f, kSpace8);
        push_accent_button_colors();
        char id[48]{};
        std::snprintf(id, sizeof(id), "##CalloutAlign_%s", placement_side_to_string(kSides[i]));
        if (icon_button(id, align_icon_for(kSides[i]), placement_side_label(kSides[i]), ImVec2(88.0f, 30.0f), false, fonts.sans_bold_sm)) {
            if (actions.on_align_device) actions.on_align_device(kSides[i]);
        }
        pop_button_colors();
    }

    ImGui::SameLine(0.0f, kSpace12);
    if (icon_button("##CalloutGotItBtn", IconKind::CheckCircle, "Got it", ImVec2(0.0f, 30.0f), false, fonts.sans_semibold)) {
        config.show_drag_device_callout = false;
    }
    ImGui::SameLine(0.0f, kSpace8);
    push_ghost_button_colors(pal);
    if (icon_button("##CalloutNeverShowBtn", IconKind::Cancel, "Don't show again", ImVec2(0.0f, 30.0f), false, fonts.sans_small)) {
        config.show_drag_device_callout = false;
        config.suppress_drag_device_hint = true;
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    pop_button_colors();

    ImGui::EndChild();
    ImGui::PopStyleColor(2);
    ImGui::Dummy(ImVec2(0.0f, kSpace8));
}

void render_bridge_page(
    const std::vector<ManagedDevice>& devices,
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    std::string& selected_screen_id,
    AppConfig& config,
    bool adb_available,
    float anim_time_sec,
    const UiFonts& fonts,
    const UiActions& actions,
    size_t copied_files_count
) {
    const auto& pal = current_palette();

    // 1. Position Guide Bar at top of Desktop Workspace
    render_position_guide_bar(workspace, devices, config, fonts, actions);

    // 2. "Workspace" Nether Portal Hero Container
    if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
    ImGui::TextColored(pal.text_primary, "Workspace");
    if (fonts.sans_bold) ImGui::PopFont();
    ImGui::Dummy(ImVec2(0.0f, kSpace4));

    const ManagedDevice* primary_dev = nullptr;
    for (const auto& d : devices) {
        if (d.connected) {
            primary_dev = &d;
            break;
        }
    }
    if (!primary_dev && !devices.empty()) {
        primary_dev = &devices.front();
    }
    const bool any_connected = (primary_dev && primary_dev->connected);
    const PlacementSide active_side = resolve_active_side(workspace, devices, config);

    {
        const float hero_h = 152.0f;
        const ImVec2 hero_p0 = ImGui::GetCursorScreenPos();
        const float hero_w = std::max(320.0f, ImGui::GetContentRegionAvail().x);
        const ImVec2 hero_p1(hero_p0.x + hero_w, hero_p0.y + hero_h);
        ImDrawList* dl = ImGui::GetWindowDrawList();
        draw_nether_portal_card_bg(dl, hero_p0, hero_p1, kRadiusLg, anim_time_sec, any_connected);

        // Miniature glowing display arrangement inside the right half of the portal container
        if (hero_w >= 540.0f) {
            const float preview_w = 248.0f;
            const float preview_h = hero_h - 24.0f;
            const ImVec2 pv0(hero_p1.x - preview_w - 22.0f, hero_p0.y + 12.0f);
            const ImVec2 pv_center(pv0.x + preview_w * 0.5f, pv0.y + preview_h * 0.5f);

            const float host_w = 108.0f;
            const float host_h = 66.0f;
            const float dev_w = (active_side == PlacementSide::Top || active_side == PlacementSide::Bottom) ? 74.0f : 66.0f;
            const float dev_h = (active_side == PlacementSide::Top || active_side == PlacementSide::Bottom) ? 44.0f : 56.0f;
            const float gap = 8.0f;

            ImVec2 h_pos = pv_center;
            ImVec2 d_pos = pv_center;
            switch (active_side) {
                case PlacementSide::Left:
                    h_pos.x = pv_center.x + (dev_w + gap) * 0.42f;
                    d_pos.x = h_pos.x - host_w * 0.5f - gap - dev_w * 0.5f;
                    break;
                case PlacementSide::Right:
                    h_pos.x = pv_center.x - (dev_w + gap) * 0.42f;
                    d_pos.x = h_pos.x + host_w * 0.5f + gap + dev_w * 0.5f;
                    break;
                case PlacementSide::Top:
                    h_pos.y = pv_center.y + (dev_h + gap) * 0.42f;
                    d_pos.y = h_pos.y - host_h * 0.5f - gap - dev_h * 0.5f;
                    break;
                case PlacementSide::Bottom:
                    h_pos.y = pv_center.y - (dev_h + gap) * 0.42f;
                    d_pos.y = h_pos.y + host_h * 0.5f + gap + dev_h * 0.5f;
                    break;
            }

            auto draw_portal_tile_box = [&](ImVec2 c, float w, float h, bool is_dev) {
                const ImVec2 a(c.x - w * 0.5f, c.y - h * 0.5f);
                const ImVec2 b(c.x + w * 0.5f, c.y + h * 0.5f);
                dl->AddRectFilled(a, b, IM_COL32(18, 9, 34, 155), 6.0f);
                dl->AddRect(
                    a, b,
                    is_dev ? to_col32(pal.accent_primary, 0.92f) : IM_COL32(168, 85, 247, 175),
                    6.0f, 0, is_dev ? 1.8f : 1.4f
                );
                // Crisp corner brackets like the mockup
                const ImU32 brk = IM_COL32(233, 213, 255, 215);
                const float cl = 8.0f;
                dl->AddLine(ImVec2(a.x + 4, a.y + 4), ImVec2(a.x + 4 + cl, a.y + 4), brk, 1.5f);
                dl->AddLine(ImVec2(a.x + 4, a.y + 4), ImVec2(a.x + 4, a.y + 4 + cl), brk, 1.5f);
                dl->AddLine(ImVec2(b.x - 4, a.y + 4), ImVec2(b.x - 4 - cl, a.y + 4), brk, 1.5f);
                dl->AddLine(ImVec2(b.x - 4, a.y + 4), ImVec2(b.x - 4, a.y + 4 + cl), brk, 1.5f);
                dl->AddLine(ImVec2(a.x + 4, b.y - 4), ImVec2(a.x + 4 + cl, b.y - 4), brk, 1.5f);
                dl->AddLine(ImVec2(a.x + 4, b.y - 4), ImVec2(a.x + 4, b.y - 4 - cl), brk, 1.5f);
                dl->AddLine(ImVec2(b.x - 4, b.y - 4), ImVec2(b.x - 4 - cl, b.y - 4), brk, 1.5f);
                dl->AddLine(ImVec2(b.x - 4, b.y - 4), ImVec2(b.x - 4, b.y - 4 - cl), brk, 1.5f);
            };
            draw_portal_tile_box(h_pos, host_w, host_h, false);
            draw_portal_tile_box(d_pos, dev_w, dev_h, true);
        }

        // Shadowed bold white portal hero text + interactive bounds button inside portal container
        ImGui::BeginChild("WorkspacePortalOverlay", ImVec2(hero_w, hero_h), false, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoBackground);
        ImGui::SetCursorPos(ImVec2(kSpace20, kSpace16));
        const ImVec2 txt_start = ImGui::GetCursorScreenPos();
        draw_shadowed_text(
            dl,
            fonts.sans_bold_sm ? fonts.sans_bold_sm : fonts.sans,
            12.5f,
            txt_start,
            IM_COL32(228, 228, 231, 245),
            "WORKSPACE:"
        );

        char hero_title[128]{};
        if (any_connected && primary_dev) {
            std::snprintf(hero_title, sizeof(hero_title), "%s", primary_dev->name.c_str());
        } else if (primary_dev) {
            std::snprintf(hero_title, sizeof(hero_title), "%s", primary_dev->name.c_str());
        } else {
            std::snprintf(hero_title, sizeof(hero_title), "No USB Device Linked");
        }
        draw_shadowed_text(
            dl,
            fonts.sans_hero ? fonts.sans_hero : fonts.sans_title,
            24.0f,
            ImVec2(txt_start.x, txt_start.y + 20.0f),
            IM_COL32(255, 255, 255, 255),
            hero_title
        );

        // Status pill next to or just under hero title
        ImGui::SetCursorScreenPos(ImVec2(txt_start.x, txt_start.y + 52.0f));
        if (any_connected) {
            const char* pill_lbl = (state_machine.owner() == ControlOwner::RemoteAndroid) ? "ACTIVE" : "CONNECTED";
            const ImVec4 pill_bg(0.03f, 0.22f, 0.16f, 0.90f);
            const ImVec4 pill_bd(0.204f, 0.827f, 0.600f, 0.85f);
            render_status_pill(pill_lbl, pal.success_emerald, fonts.sans_bold_sm, &pal.text_primary, &pill_bg, &pill_bd);
            ImGui::SameLine(0.0f, kSpace12);
            ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
            if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
            ImGui::TextColored(
                pal.text_secondary,
                "USB · %.1f ms · %s side",
                primary_dev->latency_ms,
                placement_side_label(active_side)
            );
            if (fonts.mono_bold) ImGui::PopFont();
        } else if (primary_dev && primary_dev->adb_status == AdbDeviceStatus::Ready) {
            const ImVec4 pill_bg(0.18f, 0.08f, 0.34f, 0.90f);
            const ImVec4 pill_bd(0.753f, 0.518f, 0.988f, 0.85f);
            render_status_pill("READY", pal.accent_primary, fonts.sans_bold_sm, &pal.text_primary, &pill_bg, &pill_bd);
            ImGui::SameLine(0.0f, kSpace12);
            ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
            ImGui::TextColored(pal.text_secondary, "Click Connect below to open portal");
        } else {
            const ImVec4 pill_bg(0.10f, 0.08f, 0.16f, 0.85f);
            render_status_pill("STANDBY", pal.text_muted, fonts.sans_bold_sm, &pal.text_secondary, &pill_bg);
            ImGui::SameLine(0.0f, kSpace12);
            ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
            ImGui::TextColored(pal.text_secondary, "Plug in Android over USB with USB Debugging");
        }

        ImGui::SetCursorScreenPos(ImVec2(txt_start.x, txt_start.y + 88.0f));
        ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.10f, 0.06f, 0.18f, 0.88f));
        ImGui::PushStyleColor(ImGuiCol_ButtonHovered, ImVec4(0.22f, 0.12f, 0.38f, 0.95f));
        ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.accent_active);
        ImGui::PushStyleColor(ImGuiCol_Text, pal.text_primary);
        ImGui::PushStyleColor(ImGuiCol_Border, pal.accent_primary);
        if (icon_button("##PortalBoundsBtn", IconKind::Displays, "Bounds & Arrangement...", ImVec2(196.0f, 32.0f), false, fonts.sans_bold_sm)) {
            if (primary_dev) selected_screen_id = primary_dev->id;
            config.active_page = DesktopPage::Displays;
        }
        ImGui::PopStyleColor(5);

        if (primary_dev) {
            ImGui::SameLine(0.0f, kSpace8);
            if (any_connected) {
                push_danger_button_colors();
                if (icon_button("##PortalDiscBtn", IconKind::Disconnect, "Disconnect", ImVec2(124.0f, 32.0f), false, fonts.sans_bold_sm)) {
                    if (actions.on_disconnect_device) actions.on_disconnect_device(primary_dev->id);
                }
                pop_button_colors();
            } else {
                bool can_conn = !(primary_dev->transport == TransportType::UsbAdb && primary_dev->adb_status != AdbDeviceStatus::Ready) && !primary_dev->connecting;
                if (!can_conn) ImGui::BeginDisabled();
                push_success_button_colors();
                if (icon_button("##PortalConnBtn", IconKind::Connect, primary_dev->connecting ? "Connecting..." : "Connect", ImVec2(124.0f, 32.0f), false, fonts.sans_bold_sm)) {
                    if (actions.on_connect_device) actions.on_connect_device(primary_dev->id);
                }
                pop_button_colors();
                if (!can_conn) ImGui::EndDisabled();
            }
        }
        ImGui::EndChild();
    }

    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    // 3. Devices & Quick Actions Two-Column Cards
    const bool two_col = ImGui::GetContentRegionAvail().x >= 780.0f;

    auto render_devices_pane = [&]() {
        char dev_title[64]{};
        if (config.dev_mode) {
            std::snprintf(dev_title, sizeof(dev_title), "USB / ADB Devices (%zu)", devices.size());
        } else {
            std::snprintf(dev_title, sizeof(dev_title), "Connected & Detected Devices (%zu)", devices.size());
        }
        render_icon_heading(
            IconKind::Usb,
            dev_title,
            fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
            pal.accent_primary,
            pal.text_primary
        );
        ImGui::SameLine();
        {
            float rem = ImGui::GetContentRegionAvail().x;
            if (rem > 120.0f) ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - 120.0f);
        }
        if (icon_button("##BridgeRescanBtn", IconKind::Refresh, "Rescan USB", ImVec2(120.0f, 28.0f), false, fonts.sans_semibold)) {
            if (actions.on_refresh_adb) actions.on_refresh_adb();
        }

        if (!adb_available) {
            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            ImGui::TextColored(
                pal.warning_amber,
                config.dev_mode
                    ? "ADB binary not found — install Android Platform Tools."
                    : "Android USB bridge tool missing — open USB Guide for setup."
            );
        }
        ImGui::Dummy(ImVec2(0.0f, kSpace8));

        if (devices.empty()) {
            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
            ImGui::BeginChild("EmptyDevicesBox", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
            ImGui::PopStyleVar();
            render_icon_heading(
                IconKind::Info,
                "No USB devices detected",
                fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
                pal.text_secondary,
                pal.text_primary
            );
            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            ImGui::TextColored(
                pal.text_secondary,
                "1. Turn on USB Debugging in Android Developer options.\n"
                "2. Connect a data-capable USB cable and tap Allow.\n"
                "3. Keep NethrLink open on Android and click Connect."
            );
            ImGui::Dummy(ImVec2(0.0f, kSpace8));
            push_accent_button_colors();
            if (icon_button("##EmptyUsbGuideBtn", IconKind::Usb, "Open USB Guide", ImVec2(0.0f, 32.0f), false, fonts.sans_bold_sm)) {
                config.show_usb_assistant = true;
            }
            pop_button_colors();
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            for (const auto& dev : devices) {
                ImGui::PushID(dev.id.c_str());
                ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
                ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
                ImGui::BeginChild("DevCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
                ImGui::PopStyleVar();

                if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
                ImGui::TextColored(pal.text_primary, "%s", dev.name.c_str());
                if (fonts.sans_bold) ImGui::PopFont();
                ImGui::SameLine(0.0f, kSpace8);
                if (dev.connected) {
                    render_status_pill("CONNECTED", pal.success_emerald, fonts.sans_bold_sm, &pal.success_emerald);
                } else if (dev.adb_status == AdbDeviceStatus::Ready) {
                    render_status_pill("READY", pal.accent_primary, fonts.sans_bold_sm, &pal.accent_primary);
                }

                if (fonts.mono) ImGui::PushFont(fonts.mono);
                if (config.dev_mode && !dev.address.empty()) {
                    ImGui::TextColored(pal.text_muted, "USB · %s  |  %dx%d · %d dpi", dev.address.c_str(), dev.width_px, dev.height_px, dev.density_dpi);
                } else {
                    ImGui::TextColored(pal.text_muted, "%dx%d  ·  %d dpi", dev.width_px, dev.height_px, dev.density_dpi);
                }
                if (dev.connected) {
                    ImGui::TextColored(pal.success_emerald, "Latency %.1f ms  ·  Battery %u%%", dev.latency_ms, dev.battery_pct);
                } else if (dev.transport == TransportType::UsbAdb && dev.adb_status == AdbDeviceStatus::Unauthorized) {
                    ImGui::TextColored(pal.warning_amber, "Tap 'Allow' on your Android USB debugging prompt");
                } else {
                    ImGui::TextColored(pal.text_secondary, "%s", dev.status_message.empty() ? "Ready to connect" : dev.status_message.c_str());
                }
                if (fonts.mono) ImGui::PopFont();

                ImGui::Dummy(ImVec2(0.0f, kSpace8));
                if (dev.connected) {
                    push_danger_button_colors();
                    if (icon_button("##DevDisconnectBtn", IconKind::Disconnect, "Disconnect", ImVec2(120.0f, 32.0f), false, fonts.sans_bold_sm)) {
                        if (actions.on_disconnect_device) actions.on_disconnect_device(dev.id);
                    }
                    pop_button_colors();
                    ImGui::SameLine(0.0f, kSpace8);
                    if (icon_button("##DevRotateBtn", IconKind::Rotate, "Rotate", ImVec2(92.0f, 32.0f), false, fonts.sans_semibold)) {
                        if (actions.on_rotate_device) actions.on_rotate_device(dev.id);
                    }
                    ImGui::SameLine(0.0f, kSpace8);
                    if (copied_files_count > 0) {
                        char paste_lbl[48]{};
                        std::snprintf(paste_lbl, sizeof(paste_lbl), "Paste (%zu)", copied_files_count);
                        push_accent_button_colors();
                        if (icon_button("##DevPasteBtn", IconKind::Clipboard, paste_lbl, ImVec2(-1.0f, 32.0f), false, fonts.sans_bold_sm)) {
                            if (actions.on_paste_copied_files) actions.on_paste_copied_files(dev.id);
                        }
                        pop_button_colors();
                    } else {
                        if (icon_button("##DevArrangeBtn", IconKind::Displays, "Arrange", ImVec2(-1.0f, 32.0f), false, fonts.sans_semibold)) {
                            selected_screen_id = dev.id;
                            config.active_page = DesktopPage::Displays;
                        }
                    }
                } else {
                    bool can_connect = !(dev.transport == TransportType::UsbAdb && dev.adb_status != AdbDeviceStatus::Ready) && !dev.connecting;
                    if (!can_connect) ImGui::BeginDisabled();
                    push_success_button_colors();
                    if (icon_button("##DevConnectBtn", IconKind::Connect, dev.connecting ? "Connecting..." : "Connect", ImVec2(-1.0f, 34.0f), false, fonts.sans_bold_sm)) {
                        if (actions.on_connect_device) actions.on_connect_device(dev.id);
                    }
                    pop_button_colors();
                    if (!can_connect) ImGui::EndDisabled();
                }

                ImGui::EndChild();
                ImGui::PopStyleColor();
                ImGui::PopID();
                ImGui::Dummy(ImVec2(0.0f, kSpace4));
            }
        }
    };

    auto render_readiness_pane = [&]() {
        render_icon_heading(
            IconKind::Bridge,
            "Bridge Readiness & Controls",
            fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
            pal.accent_primary,
            pal.text_primary
        );
        ImGui::Dummy(ImVec2(0.0f, kSpace8));

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("BridgeSummaryCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
        ImGui::PopStyleVar();

        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.text_secondary, config.dev_mode ? "ADB Transport:" : "USB Bridge:");
        if (fonts.sans_semibold) ImGui::PopFont();
        ImGui::SameLine(0.0f, kSpace8);
        render_status_pill(
            adb_available ? "READY" : "MISSING",
            adb_available ? pal.success_emerald : pal.warning_amber,
            fonts.sans_bold_sm,
            adb_available ? &pal.success_emerald : &pal.warning_amber
        );

        ImGui::Dummy(ImVec2(0.0f, kSpace4));
        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.text_secondary, "Active Control:");
        if (fonts.sans_semibold) ImGui::PopFont();
        ImGui::SameLine(0.0f, kSpace8);
        const bool is_remote = state_machine.owner() == ControlOwner::RemoteAndroid;
        render_status_pill(
            is_remote ? "ACTIVE (ANDROID)" : "HOST PC",
            is_remote ? pal.portal_glow : pal.accent_primary,
            fonts.sans_bold_sm,
            is_remote ? &pal.accent_primary : &pal.text_primary
        );

        ImGui::Dummy(ImVec2(0.0f, kSpace4));
        ImGui::TextColored(pal.text_secondary, "Configured Displays: %zu", workspace.screens().size());
        ImGui::TextColored(pal.text_muted, "Emergency Return to PC: Ctrl+Alt+Shift+Esc");
        ImGui::Dummy(ImVec2(0.0f, kSpace8));

        push_accent_button_colors();
        if (icon_button("##OpenDisplaysBtn", IconKind::Displays, "Display Arrangement", ImVec2(196.0f, 32.0f), false, fonts.sans_bold_sm)) {
            config.active_page = DesktopPage::Displays;
        }
        pop_button_colors();
        ImGui::SameLine(0.0f, kSpace8);
        if (icon_button(
                "##OpenTransfersBtn",
                IconKind::Transfers,
                config.dev_mode ? "Logs & Diagnostics" : "File Transfers",
                ImVec2(174.0f, 32.0f),
                false,
                fonts.sans_semibold
            )) {
            config.active_page = DesktopPage::Transfers;
        }
        ImGui::EndChild();
        ImGui::PopStyleColor();

        ImGui::Dummy(ImVec2(0.0f, kSpace8));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("QuickSessionOptions", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
        ImGui::PopStyleVar();
        render_icon_heading(
            IconKind::Settings,
            "Quick Controls",
            fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
            pal.accent_primary,
            pal.text_primary
        );
        ImGui::Dummy(ImVec2(0.0f, kSpace4));
        if (ImGui::Checkbox("Sync Clipboard Across USB", &config.clipboard_sync)) {
            if (actions.on_save_prefs) actions.on_save_prefs();
        }
        ImGui::SameLine(0.0f, kSpace16);
        if (ImGui::Checkbox("Minimize to Tray", &config.minimize_to_tray)) {
            if (actions.on_save_prefs) actions.on_save_prefs();
        }
        ImGui::Dummy(ImVec2(0.0f, kSpace4));
        if (config.clipboard_sync) {
            if (icon_button("##PushClipBtn", IconKind::Clipboard, "Push Clipboard Now", ImVec2(0.0f, 30.0f), false, fonts.sans_semibold)) {
                if (actions.on_sync_clipboard_now) actions.on_sync_clipboard_now();
            }
            ImGui::SameLine(0.0f, kSpace8);
        }
        if (icon_button("##QuickInputBtn", IconKind::Input, "Input & Gestures", ImVec2(0.0f, 30.0f), false, fonts.sans_semibold)) {
            config.active_page = DesktopPage::Input;
        }
        ImGui::EndChild();
        ImGui::PopStyleColor();
    };

    if (two_col) {
        const float col_w = (ImGui::GetContentRegionAvail().x - kSpace12) * 0.5f;
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("BridgeLeft", ImVec2(col_w, 0.0f), true);
        ImGui::PopStyleVar();
        render_devices_pane();
        ImGui::EndChild();
        ImGui::SameLine(0.0f, kSpace12);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("BridgeRight", ImVec2(0.0f, 0.0f), true);
        ImGui::PopStyleVar();
        render_readiness_pane();
        ImGui::EndChild();
    } else {
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("BridgeSingle", ImVec2(0.0f, 0.0f), true);
        ImGui::PopStyleVar();
        render_devices_pane();
        ImGui::Dummy(ImVec2(0.0f, kSpace12));
        ImGui::Separator();
        ImGui::Dummy(ImVec2(0.0f, kSpace12));
        render_readiness_pane();
        ImGui::EndChild();
    }
}

void render_input_gestures_page(
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("InputGesturesPage", ImVec2(0.0f, 0.0f), true);
    ImGui::PopStyleVar();

    render_icon_heading(
        IconKind::Input,
        "Input, Scroll & Gesture Reference",
        fonts.sans_title ? fonts.sans_title : fonts.sans_bold,
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::TextColored(pal.text_secondary, "Mouse, trackpad, navigation-bar gestures, and keyboard shortcuts over wired USB.");
    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
    ImGui::BeginChild("InputQuickPrefs", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::PopStyleVar();
    if (ImGui::Checkbox("Automatic Clipboard Sync", &config.clipboard_sync)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    ImGui::SameLine(0.0f, kSpace12);
    if (config.clipboard_sync && icon_button("##InputPushClipBtn", IconKind::Clipboard, "Push Clipboard Now", ImVec2(0.0f, 28.0f), false, fonts.sans_semibold)) {
        if (actions.on_sync_clipboard_now) actions.on_sync_clipboard_now();
    }
    ImGui::TextColored(pal.text_muted, "Global Emergency Reclaim Hotkey: Ctrl+Alt+Shift+Esc (returns control to PC immediately)");
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    struct GestureRow {
        const char* category;
        const char* input;
        const char* behavior;
    };
    constexpr GestureRow kRows[] = {
        {"Pointer",   "Left Click / Double / Hold",   "Android Tap, double-tap, long-press, or live drag"},
        {"Pointer",   "Right Click / Side Back",      "Android Back"},
        {"Pointer",   "Middle Click",                 "Android Recents"},
        {"Pointer",   "Side Forward",                 "Android Home"},
        {"Scroll",    "Mouse Wheel / Trackpad",       "Damped smooth vertical & horizontal scroll (Shift+Wheel for horizontal)"},
        {"Gestures",  "2-Finger Swipe Up on Nav Bar", "Android Home (avoids accidental long-press)"},
        {"Gestures",  "Vertical Swipe on Home/Shade", "Notification Shade, Quick Settings (2nd swipe), or All-Apps Drawer"},
        {"Gestures",  "Ctrl + Scroll",                "Two-finger pinch-to-zoom"},
        {"Gestures",  "Alt + Scroll",                 "Two-finger parallel pan"},
        {"Keyboard",  "Ctrl+C / V / X / A / Z",       "Copy, paste (including copied local files), cut, select all, undo"},
        {"Keyboard",  "Shift+Enter / Enter",          "Insert newline vs. submit/send"},
        {"Safety",    "Ctrl+Alt+Shift+Esc",           "Emergency reclaim back to host PC"},
    };

    if (ImGui::BeginTable("GestureMatrixTable", 3, ImGuiTableFlags_RowBg | ImGuiTableFlags_BordersInnerH | ImGuiTableFlags_SizingStretchProp)) {
        ImGui::TableSetupColumn("Category", ImGuiTableColumnFlags_WidthFixed, 96.0f);
        ImGui::TableSetupColumn("Desktop Input / Chord", ImGuiTableColumnFlags_WidthFixed, 240.0f);
        ImGui::TableSetupColumn("Android Action");
        ImGui::TableHeadersRow();

        for (const auto& r : kRows) {
            ImGui::TableNextRow();
            ImGui::TableSetColumnIndex(0);
            if (fonts.sans_bold_sm) ImGui::PushFont(fonts.sans_bold_sm);
            ImGui::TextColored(pal.accent_primary, "%s", r.category);
            if (fonts.sans_bold_sm) ImGui::PopFont();
            ImGui::TableSetColumnIndex(1);
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            ImGui::TextColored(pal.text_primary, "%s", r.input);
            if (fonts.mono) ImGui::PopFont();
            ImGui::TableSetColumnIndex(2);
            ImGui::TextColored(pal.text_secondary, "%s", r.behavior);
        }
        ImGui::EndTable();
    }

    ImGui::EndChild();
}

void render_transfers_diagnostics_page(
    const std::vector<ManagedDevice>& devices,
    const std::vector<FileTransferStatus>& transfers,
    const DiagnosticsSnapshot& diag,
    const std::string& log_copy_feedback,
    size_t copied_files_count,
    bool dev_mode,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    const bool two_col = dev_mode && (ImGui::GetContentRegionAvail().x >= 760.0f);

    auto render_transfers_section = [&]() {
        render_icon_heading(
            IconKind::Transfers,
            "File Transfers",
            fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
            pal.accent_primary,
            pal.text_primary
        );
        ImGui::PushStyleColor(ImGuiCol_Text, pal.text_secondary);
        ImGui::TextWrapped("Drop files onto a connected device tile in Displays, or press Ctrl+V while controlling Android.");
        ImGui::PopStyleColor();
        if (copied_files_count > 0) {
            ImGui::TextColored(pal.accent_primary, "%zu copied local file(s) staged for Ctrl+V paste.", copied_files_count);
        }
        ImGui::Dummy(ImVec2(0.0f, kSpace8));

        if (transfers.empty()) {
            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
            ImGui::BeginChild("EmptyTransfersBox", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
            ImGui::PopStyleVar();
            if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
            ImGui::TextColored(pal.text_primary, "No file transfers yet");
            if (fonts.sans_semibold) ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            ImGui::TextColored(pal.text_muted, "Files sent from your PC or received via Android Share -> NethrLink appear here with live progress.");
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            for (const auto& t : transfers) {
                ImGui::PushID(static_cast<int>(t.transfer_id) + (t.direction == FileTransferDirection::Incoming ? 100000 : 0));
                ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
                ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace12));
                ImGui::BeginChild("TxItem", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
                ImGui::PopStyleVar();
                const char* dir_tag = (t.direction == FileTransferDirection::Outgoing) ? "To" : "From";
                if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
                ImGui::TextColored(pal.text_primary, "%s %s: %s", dir_tag, t.device_name.c_str(), t.file_name.c_str());
                if (fonts.sans_semibold) ImGui::PopFont();
                float frac = (t.total_bytes > 0)
                    ? static_cast<float>(t.bytes_transferred) / static_cast<float>(t.total_bytes)
                    : (t.completed ? 1.0f : 0.0f);
                if (t.completed) {
                    ImGui::TextColored(pal.success_emerald, "%s", t.message.c_str());
                } else if (t.failed) {
                    ImGui::TextColored(pal.error_crimson, "%s", t.message.c_str());
                } else {
                    ImGui::ProgressBar(frac, ImVec2(-96.0f, 16.0f));
                    ImGui::SameLine(0.0f, kSpace8);
                    if (icon_button("##TxCancelBtn", IconKind::Cancel, "Cancel", ImVec2(88.0f, 24.0f), false, fonts.sans_small)) {
                        if (actions.on_cancel_transfer) actions.on_cancel_transfer(t.device_id, t.transfer_id);
                    }
                }
                ImGui::EndChild();
                ImGui::PopStyleColor();
                ImGui::PopID();
                ImGui::Dummy(ImVec2(0.0f, kSpace4));
            }
        }
    };

    auto render_diagnostics_section = [&]() {
        render_icon_heading(
            IconKind::DevCode,
            "ADB & Daemon Diagnostics",
            fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
            pal.accent_primary,
            pal.text_primary
        );
        ImGui::SameLine();
        {
            float rem = ImGui::GetContentRegionAvail().x;
            if (rem > 120.0f) ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - 120.0f);
        }
        if (icon_button("##DiagRescanBtn", IconKind::Refresh, "Rescan ADB", ImVec2(120.0f, 28.0f), false, fonts.sans_semibold)) {
            if (actions.on_refresh_adb) actions.on_refresh_adb();
        }
        ImGui::Dummy(ImVec2(0.0f, kSpace8));

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
        ImGui::BeginChild("DiagMetricsCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
        ImGui::PopStyleVar();
        if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
        ImGui::TextColored(diag.adb_available ? pal.success_emerald : pal.warning_amber, "ADB BINARY: %s", diag.adb_available ? "READY" : "NOT FOUND");
        if (fonts.mono_bold) ImGui::PopFont();
        if (fonts.mono) ImGui::PushFont(fonts.mono);
        ImGui::TextColored(pal.text_secondary, "Outbound Frames: %llu  |  USB Devices: %zu", static_cast<unsigned long long>(diag.outbound_packets), devices.size());
        if (diag.forwarded_ports.empty()) {
            ImGui::TextColored(pal.text_muted, "ADB Forwards: none active (connect a device to bind 127.0.0.1:<port> -> tcp:55123)");
        } else {
            for (const auto& [did, port] : diag.forwarded_ports) {
                ImGui::TextColored(pal.success_emerald, "Forward %s: 127.0.0.1:%u -> tcp:55123 (daemon :55129)", did.c_str(), port);
            }
        }
        if (fonts.mono) ImGui::PopFont();
        ImGui::EndChild();
        ImGui::PopStyleColor();

        ImGui::Dummy(ImVec2(0.0f, kSpace8));
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.text_primary, "Session Log (%zu lines)", diag.logs.size());
        if (fonts.sans_semibold) ImGui::PopFont();
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() - 4.0f);
        ImGui::SameLine(0.0f, kSpace12);
        if (icon_button("##CopyLogsBtn", IconKind::Copy, "Copy", ImVec2(80.0f, 28.0f), false, fonts.sans_semibold)) {
            if (actions.on_copy_diagnostics_logs) actions.on_copy_diagnostics_logs();
        }
        ImGui::SameLine(0.0f, kSpace8);
        if (icon_button("##ClearLogsBtn", IconKind::Trash, "Clear", ImVec2(80.0f, 28.0f), false, fonts.sans_semibold)) {
            if (actions.on_clear_diagnostics_logs) actions.on_clear_diagnostics_logs();
        }
        if (!log_copy_feedback.empty()) {
            ImGui::SameLine(0.0f, kSpace8);
            ImGui::TextColored(pal.success_emerald, "%s", log_copy_feedback.c_str());
        }

        ImGui::Dummy(ImVec2(0.0f, kSpace4));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.canvas_bg);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace12));
        ImGui::BeginChild("DiagLogBox", ImVec2(0.0f, 0.0f), true);
        ImGui::PopStyleVar();
        if (fonts.mono) ImGui::PushFont(fonts.mono);
        if (diag.logs.empty()) {
            ImGui::TextColored(pal.text_muted, "No diagnostic log entries yet. Enable Verbose Diagnostics in Settings for detailed trace events.");
        } else {
            for (const auto& line : diag.logs) {
                ImGui::TextUnformatted(line.c_str());
            }
        }
        if (fonts.mono) ImGui::PopFont();
        ImGui::EndChild();
        ImGui::PopStyleColor();
    };

    if (!dev_mode) {
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("TransfersOnlyPage", ImVec2(0.0f, 0.0f), true);
        ImGui::PopStyleVar();
        render_transfers_section();
        ImGui::EndChild();
        return;
    }

    if (two_col) {
        const float left_w = std::max(300.0f, ImGui::GetContentRegionAvail().x * 0.44f);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("TransfersPane", ImVec2(left_w, 0.0f), true);
        ImGui::PopStyleVar();
        render_transfers_section();
        ImGui::EndChild();
        ImGui::SameLine(0.0f, kSpace12);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("DiagnosticsPane", ImVec2(0.0f, 0.0f), true);
        ImGui::PopStyleVar();
        render_diagnostics_section();
        ImGui::EndChild();
    } else {
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("TransfersDiagSingle", ImVec2(0.0f, 0.0f), true);
        ImGui::PopStyleVar();
        render_transfers_section();
        ImGui::Dummy(ImVec2(0.0f, kSpace12));
        ImGui::Separator();
        ImGui::Dummy(ImVec2(0.0f, kSpace12));
        render_diagnostics_section();
        ImGui::EndChild();
    }
}

void render_settings_page(
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("SettingsPage", ImVec2(0.0f, 0.0f), true);
    ImGui::PopStyleVar();

    render_icon_heading(
        IconKind::Settings,
        "Settings",
        fonts.sans_title ? fonts.sans_title : fonts.sans_bold,
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::TextColored(pal.text_secondary, "Tray lifecycle, clipboard behavior, unified Obsidian & Nether Portal theme, and developer options.");
    ImGui::Dummy(ImVec2(0.0f, kSpace12));

    // Startup, Tray & Clipboard Preferences
    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("SettingsBehaviorCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Clipboard,
        "Startup, Tray & Clipboard",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    if (ImGui::Checkbox("Minimize to System Tray on Window Close", &config.minimize_to_tray)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (ImGui::Checkbox("Start Minimized on Next Launch (--minimized)", &config.start_minimized)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (ImGui::Checkbox("Sync Clipboard Text with Connected Android Devices", &config.clipboard_sync)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    // Developer Mode Gate (default OFF)
    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("SettingsDevModeCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::DevCode,
        "Developer Mode",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        config.dev_mode ? pal.accent_primary : pal.text_secondary,
        pal.text_primary
    );
    ImGui::TextColored(
        pal.text_muted,
        "Hidden by default. Turn on to inspect ADB port forwarding, daemon diagnostics, and session logs."
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    if (ImGui::Checkbox("Enable Developer Mode", &config.dev_mode)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (config.dev_mode) {
        if (ImGui::Checkbox("Verbose Diagnostics Logging (Local Memory Ring + stderr)", &config.verbose_diagnostics)) {
            if (actions.on_save_prefs) actions.on_save_prefs();
        }
        ImGui::Dummy(ImVec2(0.0f, kSpace4));
        push_accent_button_colors();
        if (icon_button("##DevOpenDiagBtn", IconKind::DevCode, "Open Diagnostics & Logs", ImVec2(0.0f, 32.0f), false, fonts.sans_bold_sm)) {
            config.active_page = DesktopPage::Transfers;
        }
        pop_button_colors();
    }
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    // Local Data & Maintenance
    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("SettingsResetCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Shield,
        "Local Configuration & Maintenance",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::TextColored(pal.text_secondary, "Unified Obsidian & Nether Portal dark theme is always active. All preferences and layouts stay local.");
    ImGui::Dummy(ImVec2(0.0f, kSpace8));
    if (icon_button("##SettingsSetupBtn", IconKind::Help, "Open Setup Guide", ImVec2(160.0f, 32.0f), false, fonts.sans_semibold)) {
        config.show_onboarding_modal = true;
    }
    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##SettingsPrivacyBtn", IconKind::Privacy, "Privacy Policy", ImVec2(148.0f, 32.0f), false, fonts.sans_semibold)) {
        config.active_page = DesktopPage::Privacy;
    }
    ImGui::SameLine(0.0f, kSpace8);
    push_danger_button_colors();
    if (icon_button("##SettingsResetBtn", IconKind::Trash, "Reset Local Preferences", ImVec2(196.0f, 32.0f), false, fonts.sans_bold_sm)) {
        if (actions.on_reset_prefs) actions.on_reset_prefs();
    }
    pop_button_colors();
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::EndChild();
}

void render_about_page(
    bool adb_available,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("AboutHelpPage", ImVec2(0.0f, 0.0f), true);
    ImGui::PopStyleVar();

    const ImVec2 logo_pos = ImGui::GetCursorScreenPos();
    draw_nethrlink_brand_mark(ImGui::GetWindowDrawList(), logo_pos, 44.0f, true);
    ImGui::Dummy(ImVec2(44.0f, 44.0f));
    ImGui::SameLine(0.0f, kSpace12);
    ImGui::BeginGroup();
    ImGui::PushFont(fonts.sans_title ? fonts.sans_title : fonts.sans_bold);
    ImGui::TextColored(pal.text_primary, "About NethrLink  v%s", kAppVersion);
    ImGui::PopFont();
    ImGui::TextColored(pal.text_secondary, "Wired-only USB cursor, keyboard, clipboard, and file-transfer portal.");
    ImGui::EndGroup();
    ImGui::Dummy(ImVec2(0.0f, kSpace12));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("AboutUsbGuideCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Usb,
        "Wired-Only USB Setup Guide",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::TextColored(adb_available ? pal.success_emerald : pal.warning_amber, "Host USB Tool Status: %s", adb_available ? "READY" : "NOT FOUND IN PATH");
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    ImGui::TextWrapped(
        "- PC Setup: Install Android Platform-Tools (`adb`). On Linux, install `99-nethrlink-android.rules` (included in .deb / tarball) for non-root USB access.\n"
        "- Android 10 (API 29): Enable Developer Options -> USB Debugging, accept the trust prompt, grant Display over other apps + Accessibility.\n"
        "- Android 13-16 (One UI / SM-X115): If Accessibility shows 'Controlled by restricted setting', tap OK -> Open App Info -> More (top-right) -> Allow restricted settings -> re-enable NethrLink Input Service."
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace8));
    if (icon_button("##AboutQrBtn", IconKind::QrCode, "Android Companion QR", ImVec2(196.0f, 32.0f), false, fonts.sans_semibold)) {
        config.show_releases_qr_modal = true;
    }
    ImGui::SameLine(0.0f, kSpace8);
    push_accent_button_colors();
    if (icon_button("##AboutPrivacyBtn", IconKind::Privacy, "Read Privacy Policy", ImVec2(172.0f, 32.0f), false, fonts.sans_bold_sm)) {
        config.active_page = DesktopPage::Privacy;
    }
    pop_button_colors();
    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##AboutCopyUrlBtn", IconKind::Copy, "Copy Releases URL", ImVec2(168.0f, 32.0f), false, fonts.sans_semibold)) {
        if (actions.on_copy_releases_url) actions.on_copy_releases_url();
    }
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("AboutLicensesCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Info,
        "Open-Source Components & Maintainer",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.text_secondary,
        pal.text_primary
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    ImGui::TextWrapped(
        "- Dear ImGui (MIT)  ·  SDL2 (zlib)  ·  Nayuki QR-Code-generator (MIT)  ·  Catch2 (BSL-1.0)\n"
        "- Android Companion: Jetpack Compose & Material 3 (Apache-2.0)  ·  ZXing Core (Apache-2.0)\n"
        "- Typography: Plus Jakarta Sans & JetBrains Mono (OFL-1.1)\n"
        "- Maintainer: Ajay Carlos (ajaypulikkal940@gmail.com)  ·  https://github.com/ajaycarlos/NethrLink"
    );
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::EndChild();
}

void render_privacy_page(
    const std::string& copy_feedback,
    const UiFonts& fonts
) {
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("PrivacyPolicyPage", ImVec2(0.0f, 0.0f), true);
    ImGui::PopStyleVar();

    render_icon_heading(
        IconKind::Privacy,
        "NethrLink Privacy Policy",
        fonts.sans_title ? fonts.sans_title : fonts.sans_bold,
        pal.success_emerald,
        pal.text_primary
    );
    if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
    ImGui::TextColored(pal.success_emerald, "Wired-Only USB / ADB  ·  Zero Cloud Relay  ·  Zero Ads or Analytics");
    if (fonts.sans_semibold) ImGui::PopFont();
    if (!copy_feedback.empty()) {
        ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
    }
    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    auto policy_section = [&](const char* id, IconKind icon, const char* title, const char* body) {
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild(id, ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
        ImGui::PopStyleVar();
        render_icon_heading(icon, title, fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(), pal.accent_primary, pal.text_primary);
        ImGui::Dummy(ImVec2(0.0f, kSpace4));
        ImGui::TextWrapped("%s", body);
        ImGui::EndChild();
        ImGui::PopStyleColor();
        ImGui::Dummy(ImVec2(0.0f, kSpace8));
    };

    policy_section(
        "PrivSec1", IconKind::Usb,
        "1. Local-Only Wired Operation",
        "NethrLink connects exclusively over a physical USB cable using local ADB loopback port forwarding (127.0.0.1:55123 and optional input daemon 127.0.0.1:55129). It never uses cloud relays, accounts, advertisements, Wi-Fi discovery, or third-party analytics SDKs."
    );
    policy_section(
        "PrivSec2", IconKind::Shield,
        "2. Purpose of Permissions & Input Hooks",
        "- Android Accessibility Service (NethrLink Input Service): Translates pointer taps, drags, scrolls, and keyboard input from your USB-connected PC into local Android actions. Screen contents and keystrokes are never stored or transmitted off-device.\n"
        "- Display Over Other Apps (SYSTEM_ALERT_WINDOW): Draws only the local virtual cursor arrow.\n"
        "- Desktop Input Hooks (WH_MOUSE_LL / WH_KEYBOARD_LL / X11): Captures input solely while routing to a connected device; Ctrl+Alt+Shift+Esc reclaims PC control immediately."
    );
    policy_section(
        "PrivSec3", IconKind::Folder,
        "3. File Transfers, Local Retention & Deletion",
        "- Clipboard Sync & File Transfers happen strictly over local USB ADB (saved to Downloads/NethrLink on Android).\n"
        "- Desktop stores config.cfg, layout.cfg, and startup.log locally in ~/.config/nethrlink/ (Linux) or %APPDATA%\\NethrLink\\ (Windows).\n"
        "- You can reset local preferences anytime in Settings -> Reset Local Preferences or delete the config directory."
    );
    policy_section(
        "PrivSec4", IconKind::Info,
        "4. Maintainer Contact",
        "Maintainer: Ajay Carlos (ajaypulikkal940@gmail.com)  |  Repository: https://github.com/ajaycarlos/NethrLink (full policy in PRIVACY.md)."
    );

    ImGui::EndChild();
}

void render_usb_assistant_modal(
    bool& open,
    bool adb_available,
    const std::vector<ManagedDevice>& devices,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    if (open) {
        ImGui::OpenPopup("USB Connection Guide");
    }

    ImVec2 center = ImGui::GetMainViewport()->GetCenter();
    ImGui::SetNextWindowPos(center, ImGuiCond_Appearing, ImVec2(0.5f, 0.5f));
    ImGui::SetNextWindowSize(ImVec2(520, 416), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("USB Connection Guide", &open, ImGuiWindowFlags_NoResize)) {
        render_icon_heading(
            IconKind::Usb,
            adb_available ? "USB BRIDGE STATUS: READY" : "USB BRIDGE STATUS: TOOL MISSING",
            fonts.mono_bold ? fonts.mono_bold : fonts.mono,
            adb_available ? pal.success_emerald : pal.warning_amber,
            adb_available ? pal.success_emerald : pal.warning_amber
        );

        ImGui::Dummy(ImVec2(0.0f, kSpace8));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild("UsbStepsCard", ImVec2(0, 224), true);
        ImGui::PopStyleVar();
        ImGui::TextWrapped(
            "1. On your Android device, open Settings -> About phone/tablet -> tap 'Build number' 7 times to enable Developer options.\n\n"
            "2. Open Settings -> System -> Developer options and turn ON 'USB debugging'.\n\n"
            "3. Plug in your USB cable (choose 'File Transfer / MTP' if asked) and tap 'Allow' on the USB debugging prompt."
        );
        ImGui::EndChild();
        ImGui::PopStyleColor();

        ImGui::Dummy(ImVec2(0.0f, kSpace8));
        for (const auto& d : devices) {
            if (d.transport != TransportType::UsbAdb) continue;
            if (d.adb_status == AdbDeviceStatus::Unauthorized) {
                ImGui::TextColored(pal.warning_amber, "- %s: Tap 'Allow' on your Android screen", d.name.c_str());
            } else if (d.adb_status == AdbDeviceStatus::Ready) {
                ImGui::TextColored(pal.success_emerald, "- %s: READY TO CONNECT", d.name.c_str());
            }
        }

        ImGui::Dummy(ImVec2(0.0f, kSpace8));
        if (icon_button("##ModalRescanUsbBtn", IconKind::Refresh, "Rescan USB", ImVec2(152, 34), false, fonts.sans_semibold)) {
            if (actions.on_refresh_adb) actions.on_refresh_adb();
        }
        ImGui::SameLine(0.0f, kSpace8);
        push_accent_button_colors();
        if (icon_button("##ModalUsbDoneBtn", IconKind::CheckCircle, "Done", ImVec2(-1, 34), false, fonts.sans_bold_sm)) {
            open = false;
            ImGui::CloseCurrentPopup();
        }
        pop_button_colors();
        ImGui::EndPopup();
    }
}

void render_releases_qr_modal(
    bool& open,
    const std::string& copy_feedback,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    if (open) {
        ImGui::OpenPopup("Install NethrLink on Android");
    }

    ImVec2 center = ImGui::GetMainViewport()->GetCenter();
    ImGui::SetNextWindowPos(center, ImGuiCond_Appearing, ImVec2(0.5f, 0.5f));
    ImGui::SetNextWindowSize(ImVec2(464, 480), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("Install NethrLink on Android", &open, ImGuiWindowFlags_NoResize)) {
        ImGui::TextWrapped(
            "Scan this QR code with your Android phone or tablet camera to open NethrLink Releases and download the Android app."
        );
        ImGui::Dummy(ImVec2(0.0f, kSpace8));

        float qr_size = 216.0f;
        float avail_w = ImGui::GetContentRegionAvail().x;
        ImVec2 cursor = ImGui::GetCursorScreenPos();
        ImVec2 qr_pos(cursor.x + (avail_w - qr_size) * 0.5f, cursor.y);
        draw_qr_code(ImGui::GetWindowDrawList(), qr_pos, qr_size, kGithubReleasesUrl);
        ImGui::Dummy(ImVec2(avail_w, qr_size + kSpace12));

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::BeginChild("ReleasesUrlBox", ImVec2(0, 40), true);
        if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
        ImGui::TextColored(pal.success_emerald, "%s", kGithubReleasesDisplay);
        if (fonts.mono_bold) ImGui::PopFont();
        ImGui::EndChild();
        ImGui::PopStyleColor();

        if (!copy_feedback.empty()) {
            ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
        } else {
            ImGui::Dummy(ImVec2(0.0f, kSpace16));
        }

        if (icon_button("##QrCopyLinkBtn", IconKind::Copy, "Copy Releases Link", ImVec2(190, 34), false, fonts.sans_semibold)) {
            if (actions.on_copy_releases_url) actions.on_copy_releases_url();
        }
        ImGui::SameLine(0.0f, kSpace8);
        push_accent_button_colors();
        if (icon_button("##QrDoneBtn", IconKind::CheckCircle, "Done", ImVec2(-1, 34), false, fonts.sans_bold_sm)) {
            open = false;
            ImGui::CloseCurrentPopup();
        }
        pop_button_colors();
        ImGui::EndPopup();
    }
}

void render_onboarding_modal(
    bool& open,
    bool adb_available,
    const std::string& copy_feedback,
    [[maybe_unused]] AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    static int step = 0;
    if (open) {
        ImGui::OpenPopup("Welcome to NethrLink");
    }

    ImVec2 center = ImGui::GetMainViewport()->GetCenter();
    ImGui::SetNextWindowPos(center, ImGuiCond_Appearing, ImVec2(0.5f, 0.5f));
    ImGui::SetNextWindowSize(ImVec2(580, 568), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("Welcome to NethrLink", &open, ImGuiWindowFlags_NoResize)) {
        if (ImGui::IsWindowAppearing()) {
            step = 0;
        }

        if (fonts.sans_bold_sm) ImGui::PushFont(fonts.sans_bold_sm);
        ImGui::TextColored(pal.text_muted, "Step %d of 4", step + 1);
        if (fonts.sans_bold_sm) ImGui::PopFont();
        ImGui::SameLine();
        {
            float rem = ImGui::GetContentRegionAvail().x;
            if (rem > 64.0f) {
                ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - 64.0f);
            }
        }
        if (ImGui::SmallButton("Skip")) {
            open = false;
            if (actions.on_complete_onboarding) actions.on_complete_onboarding();
            ImGui::CloseCurrentPopup();
        }

        ImDrawList* dl = ImGui::GetWindowDrawList();
        ImVec2 bar_p0 = ImGui::GetCursorScreenPos();
        float seg_gap = kSpace8;
        float bar_w = ImGui::GetContentRegionAvail().x;
        float seg_w = (bar_w - seg_gap * 3.0f) / 4.0f;
        for (int i = 0; i < 4; ++i) {
            ImVec2 s0(bar_p0.x + i * (seg_w + seg_gap), bar_p0.y);
            ImVec2 s1(s0.x + seg_w, s0.y + kSpace4);
            ImU32 col = (i <= step)
                ? ImGui::ColorConvertFloat4ToU32(pal.portal_glow)
                : ImGui::ColorConvertFloat4ToU32(pal.surface_3);
            dl->AddRectFilled(s0, s1, col, 2.0f);
        }
        ImGui::Dummy(ImVec2(bar_w, kSpace16));

        ImGui::BeginChild("OnboardingBody", ImVec2(0, 396), false);

        if (step == 0) {
            const ImVec2 mark_pos = ImGui::GetCursorScreenPos();
            draw_nethrlink_brand_mark(ImGui::GetWindowDrawList(), mark_pos, 42.0f, true);
            ImGui::Dummy(ImVec2(42.0f, 42.0f));
            ImGui::SameLine(0.0f, kSpace12);
            ImGui::BeginGroup();
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(pal.text_primary, "Shared Input Over Wired USB");
            ImGui::PopFont();
            ImGui::TextColored(pal.text_secondary, "Control your Android phone or tablet from your PC mouse & keyboard.");
            ImGui::EndGroup();
            ImGui::Dummy(ImVec2(0.0f, kSpace12));

            auto info_card = [&](const char* id, IconKind icon, const ImVec4& accent, const char* title, const char* desc) {
                ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
                ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
                ImGui::BeginChild(id, ImVec2(0, 84), true);
                ImGui::PopStyleVar();
                render_icon_heading(icon, title, fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(), accent, pal.text_primary);
                ImGui::TextWrapped("%s", desc);
                ImGui::EndChild();
                ImGui::PopStyleColor();
                ImGui::Dummy(ImVec2(0.0f, kSpace4));
            };

            info_card(
                "ObCard1", IconKind::Displays, pal.accent_primary,
                "One-Click Display Alignment",
                "Choose Left, Right, Top, or Bottom in the Position Guide so cursor crossing aligns automatically."
            );
            info_card(
                "ObCard2", IconKind::Usb, pal.success_emerald,
                "Direct Wired USB Connection",
                "Plug in a USB cable with USB Debugging enabled for low-latency, reliable input without Wi-Fi drops."
            );
            info_card(
                "ObCard3", IconKind::Transfers, pal.accent_primary,
                "Shared Clipboard & File Drop",
                "Sync text across devices automatically, or drop files directly onto a connected device tile."
            );
        } else if (step == 1) {
            render_icon_heading(IconKind::QrCode, "Install the Android Companion App", fonts.sans_title ? fonts.sans_title : ImGui::GetFont(), pal.accent_primary, pal.text_primary);
            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            ImGui::TextWrapped("Scan this QR code with your Android phone or tablet to open NethrLink Releases and install the app.");
            ImGui::Dummy(ImVec2(0.0f, kSpace8));

            float qr_size = 184.0f;
            float avail_w = ImGui::GetContentRegionAvail().x;
            ImVec2 cursor = ImGui::GetCursorScreenPos();
            ImVec2 qr_pos(cursor.x + (avail_w - qr_size) * 0.5f, cursor.y);
            draw_qr_code(ImGui::GetWindowDrawList(), qr_pos, qr_size, kGithubReleasesUrl);
            ImGui::Dummy(ImVec2(avail_w, qr_size + kSpace12));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::BeginChild("ObRelUrl", ImVec2(0, 40), true);
            if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
            ImGui::TextColored(pal.success_emerald, "%s", kGithubReleasesDisplay);
            if (fonts.mono_bold) ImGui::PopFont();
            ImGui::EndChild();
            ImGui::PopStyleColor();

            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            if (icon_button("##ObCopyUrlBtn", IconKind::Copy, "Copy Releases Link", ImVec2(184, 32), false, fonts.sans_semibold)) {
                if (actions.on_copy_releases_url) actions.on_copy_releases_url();
            }
            if (!copy_feedback.empty()) {
                ImGui::SameLine(0.0f, kSpace8);
                ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
            }
        } else if (step == 2) {
            render_icon_heading(IconKind::Usb, "Connect Over USB", fonts.sans_title ? fonts.sans_title : ImGui::GetFont(), pal.success_emerald, pal.text_primary);
            ImGui::Dummy(ImVec2(0.0f, kSpace8));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
            ImGui::BeginChild("ObUsbCard", ImVec2(0, 168), true);
            ImGui::PopStyleVar();
            if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
            ImGui::TextColored(pal.success_emerald, "Wired USB Connection");
            if (fonts.sans_bold) ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            ImGui::TextWrapped(
                "Enable USB Debugging in Android Developer Options, plug in your USB cable, accept the trust prompt, and click Connect on Workspace."
            );
            ImGui::Dummy(ImVec2(0.0f, kSpace8));
            ImGui::TextColored(
                adb_available ? pal.success_emerald : pal.warning_amber,
                "Host Bridge Tool: %s",
                adb_available ? "READY" : "Not detected in PATH — install Android Platform Tools"
            );
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            render_icon_heading(IconKind::DragMove, "Arrange Your Workspace & Controls", fonts.sans_title ? fonts.sans_title : ImGui::GetFont(), pal.accent_primary, pal.text_primary);
            ImGui::Dummy(ImVec2(0.0f, kSpace8));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
            ImGui::BeginChild("ObCanvasCard", ImVec2(0, 260), true);
            ImGui::PopStyleVar();
            ImGui::TextWrapped(
                "1. After your device connects, click [Left], [Right], [Top], or [Bottom] in the Position Guide bar to align it automatically.\n\n"
                "2. Open Displays anytime to fine-tune screen offsets or toggle active crossing edges.\n\n"
                "3. Move your cursor across an enabled edge to control Android. Move back across the edge—or press Ctrl+Alt+Shift+Esc anytime—to return immediately to your PC."
            );
            ImGui::EndChild();
            ImGui::PopStyleColor();
        }

        ImGui::EndChild();

        ImGui::Separator();
        ImGui::Dummy(ImVec2(0.0f, kSpace8));
        if (step > 0) {
            if (icon_button("##ObBackBtn", IconKind::ReturnPc, "Back", ImVec2(120, 36), false, fonts.sans_semibold)) {
                --step;
            }
            ImGui::SameLine(0.0f, kSpace8);
        }
        push_accent_button_colors();
        if (step < 3) {
            if (icon_button("##ObNextBtn", IconKind::ChevronRight, "Continue", ImVec2(-1, 36), false, fonts.sans_bold_sm)) {
                ++step;
            }
        } else {
            if (icon_button("##ObFinishBtn", IconKind::CheckCircle, "Start Using NethrLink", ImVec2(-1, 36), false, fonts.sans_bold_sm)) {
                open = false;
                if (actions.on_complete_onboarding) actions.on_complete_onboarding();
                ImGui::CloseCurrentPopup();
            }
        }
        pop_button_colors();

        ImGui::EndPopup();
    }
}

} // namespace nethrlink::desktop::ui
