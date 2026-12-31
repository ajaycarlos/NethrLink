#include "ui/icons.hpp"
#include "ui/theme.hpp"

#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <ctime>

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

void push_blacked_out_button_colors() {
    ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.055f, 0.055f, 0.070f, 1.0f));
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, ImVec4(0.055f, 0.055f, 0.070f, 1.0f));
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, ImVec4(0.055f, 0.055f, 0.070f, 1.0f));
    ImGui::PushStyleColor(ImGuiCol_Text, ImVec4(0.32f, 0.32f, 0.37f, 1.0f));
}

std::string format_timestamp_short(uint64_t epoch_ms) {
    if (epoch_ms == 0) return "--";
    std::time_t secs = static_cast<std::time_t>(epoch_ms / 1000ULL);
    std::tm tm_buf{};
#ifdef _WIN32
    localtime_s(&tm_buf, &secs);
#else
    localtime_r(&secs, &tm_buf);
#endif
    char buf[40]{};
    std::strftime(buf, sizeof(buf), "%Y-%m-%d %H:%M", &tm_buf);
    return std::string(buf);
}

const char* open_tooltip_for_file(const std::string& file_name) {
    const auto dot = file_name.find_last_of('.');
    if (dot == std::string::npos) return "Open file with default app";
    std::string ext = file_name.substr(dot);
    for (auto& ch : ext) ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    if (ext == ".png" || ext == ".jpg" || ext == ".jpeg" || ext == ".webp" || ext == ".gif" || ext == ".bmp" || ext == ".svg") {
        return "Open image in viewer";
    }
    if (ext == ".mp4" || ext == ".mkv" || ext == ".webm" || ext == ".mov" || ext == ".avi") {
        return "Open video in media player";
    }
    if (ext == ".mp3" || ext == ".wav" || ext == ".ogg" || ext == ".flac" || ext == ".m4a") {
        return "Open audio in player";
    }
    if (ext == ".pdf" || ext == ".txt" || ext == ".md" || ext == ".doc" || ext == ".docx" || ext == ".odt" || ext == ".csv" || ext == ".xlsx") {
        return "Open document with default app";
    }
    return "Open file with default app";
}

std::string format_bytes_short(uint64_t bytes) {
    char buf[48]{};
    if (bytes >= 1024ULL * 1024ULL * 1024ULL) {
        std::snprintf(buf, sizeof(buf), "%.2f GB", static_cast<double>(bytes) / (1024.0 * 1024.0 * 1024.0));
    } else if (bytes >= 1024ULL * 1024ULL) {
        std::snprintf(buf, sizeof(buf), "%.1f MB", static_cast<double>(bytes) / (1024.0 * 1024.0));
    } else if (bytes >= 1024ULL) {
        std::snprintf(buf, sizeof(buf), "%.1f KB", static_cast<double>(bytes) / 1024.0);
    } else {
        std::snprintf(buf, sizeof(buf), "%llu B", static_cast<unsigned long long>(bytes));
    }
    return std::string(buf);
}

ImU32 argb_to_imgui_u32(uint32_t argb) {
    const int a = static_cast<int>((argb >> 24) & 0xFF);
    const int r = static_cast<int>((argb >> 16) & 0xFF);
    const int g = static_cast<int>((argb >> 8) & 0xFF);
    const int b = static_cast<int>(argb & 0xFF);
    return IM_COL32(r, g, b, a);
}

ImVec4 argb_to_imvec4(uint32_t argb) {
    return ImVec4(
        static_cast<float>((argb >> 16) & 0xFF) / 255.0f,
        static_cast<float>((argb >> 8) & 0xFF) / 255.0f,
        static_cast<float>(argb & 0xFF) / 255.0f,
        static_cast<float>((argb >> 24) & 0xFF) / 255.0f
    );
}

void draw_cursor_preview(ImDrawList* dl, ImVec2 origin, float size, uint32_t fill_argb, uint32_t border_argb) {
    const float s = size / 24.0f;
    const ImVec2 pts[7] = {
        ImVec2(origin.x + 1.5f * s,  origin.y + 1.5f * s),
        ImVec2(origin.x + 1.5f * s,  origin.y + 18.0f * s),
        ImVec2(origin.x + 5.8f * s,  origin.y + 14.2f * s),
        ImVec2(origin.x + 9.2f * s,  origin.y + 20.5f * s),
        ImVec2(origin.x + 11.8f * s, origin.y + 19.2f * s),
        ImVec2(origin.x + 8.4f * s,  origin.y + 12.8f * s),
        ImVec2(origin.x + 14.0f * s, origin.y + 12.8f * s),
    };
    if ((border_argb >> 24) != 0) {
        dl->AddPolyline(pts, 7, argb_to_imgui_u32(border_argb), ImDrawFlags_Closed, std::max(1.8f, 2.6f * s));
    }
    dl->AddConcavePolyFilled(pts, 7, argb_to_imgui_u32(fill_argb));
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
    {DesktopPage::Transfers, IconKind::Transfers, "Transfers",        "Transfers & Logs", "Transfers"},
    {DesktopPage::Input,     IconKind::Input,     "Input & Gestures", "Input & Gestures", "Input"},
    {DesktopPage::Settings,  IconKind::Settings,  "Settings",         "Settings",         "Settings"},
    {DesktopPage::Privacy,   IconKind::Privacy,   "Privacy Policy",   "Privacy Policy",   "Privacy"},
    {DesktopPage::About,     IconKind::About,     "About",            "About",            "About"},
};

struct LiveBridgeStatus {
    const char* label;
    ImVec4 dot_col;
    ImVec4 text_col;
    ImVec4 bg_col;
    ImVec4 border_col;
};

LiveBridgeStatus resolve_live_bridge_status(
    bool adb_available,
    const std::vector<ManagedDevice>& devices,
    const ThemePalette& pal
) {
    bool any_connected = false;
    bool any_connecting = false;
    bool any_error = !adb_available;
    for (const auto& d : devices) {
        if (d.connected) any_connected = true;
        else if (d.connecting) any_connecting = true;
        else if (d.adb_status == AdbDeviceStatus::Unauthorized ||
                 d.adb_status == AdbDeviceStatus::NoPermissions ||
                 d.adb_status == AdbDeviceStatus::Offline) {
            any_error = true;
        } else if (!d.status_message.empty() &&
                   (d.status_message.find("fail") != std::string::npos ||
                    d.status_message.find("error") != std::string::npos ||
                    d.status_message.find("Error") != std::string::npos)) {
            any_error = true;
        }
    }
    if (any_connected) {
        return {
            "CONNECTED",
            pal.success_emerald,
            pal.success_emerald,
            ImVec4(0.03f, 0.22f, 0.16f, 0.90f),
            ImVec4(0.204f, 0.827f, 0.600f, 0.85f)
        };
    }
    if (any_connecting) {
        return {
            "CONNECTING",
            pal.warning_amber,
            pal.warning_amber,
            ImVec4(0.22f, 0.15f, 0.04f, 0.90f),
            pal.warning_amber
        };
    }
    if (any_error) {
        return {
            "ERROR",
            pal.error_crimson,
            pal.error_crimson,
            ImVec4(0.24f, 0.06f, 0.08f, 0.90f),
            pal.error_crimson
        };
    }
    return {
        "DISCONNECTED",
        pal.text_muted,
        pal.text_secondary,
        ImVec4(0.10f, 0.08f, 0.16f, 0.85f),
        pal.border_subtle
    };
}

std::vector<const ManagedDevice*> collect_connected_devices(const std::vector<ManagedDevice>& devices) {
    std::vector<const ManagedDevice*> out;
    for (const auto& d : devices) {
        if (d.connected) out.push_back(&d);
    }
    return out;
}

const ManagedDevice* resolve_target_device(
    const std::vector<ManagedDevice>& devices,
    const std::string& selected_screen_id
) {
    for (const auto& d : devices) {
        if (d.connected && d.id == selected_screen_id) return &d;
    }
    for (const auto& d : devices) {
        if (d.connected) return &d;
    }
    for (const auto& d : devices) {
        if (d.id == selected_screen_id) return &d;
    }
    return devices.empty() ? nullptr : &devices.front();
}

PlacementSide resolve_active_side(
    const WorkspaceEngine& workspace,
    const std::vector<ManagedDevice>& devices,
    const std::string& selected_screen_id,
    const AppConfig& config
) {
    if (const auto* target = resolve_target_device(devices, selected_screen_id)) {
        if (auto side = workspace.infer_alignment_side(target->id)) {
            return *side;
        }
    }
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
    (void)devices;
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace8));
    ImGui::BeginChild("TopHeaderBar", ImVec2(0.0f, 58.0f), true, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse);
    ImGui::PopStyleVar();

    const float header_h = 58.0f;
    const float mark_sz = 38.0f;
    ImGui::SetCursorPosY((header_h - mark_sz) * 0.5f);
    const ImVec2 header_p = ImGui::GetCursorScreenPos();
    draw_nethrlink_brand_mark(ImGui::GetWindowDrawList(), header_p, mark_sz, true);
    ImGui::Dummy(ImVec2(mark_sz, mark_sz));
    ImGui::SameLine(0.0f, kSpace12);

    const float win_w = ImGui::GetWindowWidth();
    const bool compact = win_w < 920.0f;

    ImGui::SetCursorPosY((header_h - (fonts.sans_title ? fonts.sans_title->FontSize : ImGui::GetFontSize())) * 0.5f);
    ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
    ImGui::TextColored(pal.text_primary, "NethrLink");
    ImGui::PopFont();

    const bool is_remote_owner = (state_machine.owner() == ControlOwner::RemoteAndroid);
    if (is_remote_owner) {
        ImGui::SameLine(0.0f, kSpace12);
        const auto* active = workspace.find_screen(state_machine.active_screen_id());
        const std::string label = active ? active->name : state_machine.active_screen_id();
        ImGui::SetCursorPosY((header_h - (fonts.sans_semibold ? fonts.sans_semibold->FontSize : ImGui::GetFontSize())) * 0.5f);
        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.accent_primary, "ACTIVE: %s", label.c_str());
        if (fonts.sans_semibold) ImGui::PopFont();
    } else if (!compact) {
        ImGui::SameLine(0.0f, kSpace12);
        ImGui::SetCursorPosY((header_h - (fonts.sans_small ? fonts.sans_small->FontSize : ImGui::GetFontSize())) * 0.5f);
        if (fonts.sans_small) ImGui::PushFont(fonts.sans_small);
        ImGui::TextColored(pal.text_muted, "v%s  ·  Wired USB Portal", kAppVersion);
        if (fonts.sans_small) ImGui::PopFont();
    }

    ImGui::SameLine(0.0f, kSpace12);
    ImGui::SetCursorPosY((header_h - 32.0f) * 0.5f);
    if (!is_remote_owner) {
        ImGui::BeginDisabled(true);
        push_blacked_out_button_colors();
        ImGui::PushStyleColor(ImGuiCol_Border, ImVec4(0.14f, 0.14f, 0.17f, 1.0f));
    } else {
        push_danger_button_colors();
        ImGui::PushStyleColor(ImGuiCol_Border, pal.danger_btn_hover);
    }
    if (icon_button("##HeaderPanicBtn", IconKind::ReturnPc, compact ? "Reclaim" : "Reclaim Control", ImVec2(0.0f, 32.0f), false, fonts.sans_bold_sm)) {
        if (is_remote_owner && actions.on_panic_reclaim) actions.on_panic_reclaim();
    }
    ImGui::PopStyleColor(1);
    pop_button_colors();
    if (!is_remote_owner) {
        ImGui::EndDisabled();
        if (ImGui::IsItemHovered(ImGuiHoveredFlags_AllowWhenDisabled | ImGuiHoveredFlags_DelayShort)) {
            ImGui::SetTooltip("Control is already on host PC");
        }
    }

    const float toolbar_w = compact ? 228.0f : 332.0f;
    const float avail_w = ImGui::GetContentRegionAvail().x;
    if (avail_w > toolbar_w) {
        ImGui::SameLine(ImGui::GetCursorPosX() + avail_w - toolbar_w);
    } else {
        ImGui::SameLine();
    }

    ImGui::SetCursorPosY(12.0f);

    if (icon_button("##HeaderUsbGuideBtn", IconKind::Usb, compact ? "USB" : "USB Guide", ImVec2(compact ? 72.0f : 114.0f, 34.0f), false, fonts.sans_semibold)) {
        config.show_usb_assistant = true;
    }

    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##HeaderQrBtn", IconKind::QrCode, compact ? "QR" : "Android App", ImVec2(compact ? 66.0f : 122.0f, 34.0f), false, fonts.sans_semibold)) {
        config.show_releases_qr_modal = true;
    }

    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##HeaderSetupBtn", IconKind::Help, "Setup", ImVec2(compact ? 74.0f : 80.0f, 34.0f), false, fonts.sans_semibold)) {
        config.show_onboarding_modal = true;
    }

    ImGui::EndChild();
}

void render_navigation_shell(
    AppConfig& config,
    const std::vector<ManagedDevice>& devices,
    bool adb_available,
    bool compact_layout,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    const int connected_count = static_cast<int>(std::count_if(devices.begin(), devices.end(), [](const ManagedDevice& d) {
        return d.connected;
    }));
    const LiveBridgeStatus live = resolve_live_bridge_status(adb_available, devices, pal);

    if (compact_layout) {
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace8, kSpace8));
        ImGui::BeginChild("CompactNavTabs", ImVec2(0.0f, 50.0f), true, ImGuiWindowFlags_HorizontalScrollbar);
        ImGui::PopStyleVar();
        for (const auto& item : kNavItems) {
            const bool selected = (config.active_page == item.page);
            if (selected) push_accent_button_colors();
            else push_ghost_button_colors(pal);
            char id_buf[64]{};
            std::snprintf(id_buf, sizeof(id_buf), "##CompactNav_%d", static_cast<int>(item.page));
            ImFont* btn_font = selected ? fonts.sans_bold_sm : fonts.sans_semibold;
            if (icon_button(id_buf, item.icon, item.short_label, ImVec2(0.0f, 34.0f), false, btn_font)) {
                config.active_page = item.page;
            }
            pop_button_colors();
            ImGui::SameLine(0.0f, kSpace4);
        }
        ImGui::EndChild();
        return;
    }

    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace12));
    ImGui::BeginChild(
        "NavigationRail",
        ImVec2(244.0f, 0.0f),
        true,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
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
    if (footer_space > 132.0f) {
        ImGui::Dummy(ImVec2(0.0f, footer_space - 126.0f));
    } else {
        ImGui::Dummy(ImVec2(0.0f, kSpace4));
    }

    ImGui::Separator();
    ImGui::Dummy(ImVec2(0.0f, kSpace8));
    render_status_pill(
        live.label,
        live.dot_col,
        fonts.sans_bold_sm ? fonts.sans_bold_sm : fonts.mono_bold,
        &live.text_col,
        &live.bg_col,
        &live.border_col
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    if (fonts.sans_small) ImGui::PushFont(fonts.sans_small);
    if (connected_count > 0) {
        ImGui::TextColored(
            pal.text_muted,
            "%d connected (%zu USB)%s",
            connected_count,
            devices.size(),
            config.dev_mode ? " · Dev" : ""
        );
    } else {
        ImGui::TextColored(
            pal.text_muted,
            "%zu device%s on USB%s",
            devices.size(),
            devices.size() == 1 ? "" : "s",
            config.dev_mode ? " · Dev" : ""
        );
    }
    if (fonts.sans_small) ImGui::PopFont();
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    if (icon_button("##RailRescanBtn", IconKind::Refresh, "Rescan USB", ImVec2(-1.0f, 30.0f), false, fonts.sans_semibold)) {
        if (actions.on_refresh_adb) actions.on_refresh_adb();
    }
    ImGui::EndChild();
}

void render_position_guide_bar(
    const WorkspaceEngine& workspace,
    const std::vector<ManagedDevice>& devices,
    std::string& selected_screen_id,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    const auto connected_devs = collect_connected_devices(devices);
    const ManagedDevice* target_dev = resolve_target_device(devices, selected_screen_id);
    const PlacementSide active_side = resolve_active_side(workspace, devices, selected_screen_id, config);

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_1);
    ImGui::PushStyleColor(ImGuiCol_Border, pal.border_subtle);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace8));
    ImGui::BeginChild(
        "PositionGuideBar",
        ImVec2(0.0f, 0.0f),
        ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
    ImGui::PopStyleVar();

    const float total_w = ImGui::GetContentRegionAvail().x;
    const float align_block_w = 416.0f; // 4 x 98px buttons + 3 x 8px gaps
    const float side_avail_w = total_w - align_block_w - kSpace16;
    const bool side_selector = (connected_devs.size() >= 2 && side_avail_w >= 210.0f);

    ImGui::BeginGroup();
    if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
    if (target_dev) {
        ImGui::TextColored(
            pal.text_primary,
            connected_devs.empty() ? "Where should %s sit?" : "Where is %s?",
            target_dev->name.c_str()
        );
    } else {
        ImGui::TextColored(pal.text_primary, "Where should your Android device sit?");
    }
    if (fonts.sans_bold) ImGui::PopFont();

    ImGui::Dummy(ImVec2(0.0f, kSpace4));

    constexpr PlacementSide kSides[4] = {
        PlacementSide::Left,
        PlacementSide::Right,
        PlacementSide::Top,
        PlacementSide::Bottom,
    };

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
                ImVec2(98.0f, 34.0f),
                false,
                selected ? fonts.sans_bold_sm : fonts.sans_semibold
            )) {
            if (target_dev) selected_screen_id = target_dev->id;
            if (actions.on_align_device) {
                actions.on_align_device(side);
            }
        }
        ImGui::PopStyleColor(5);
    }
    ImGui::EndGroup();

    if (connected_devs.size() >= 2) {
        float selector_w = total_w;
        if (side_selector) {
            ImGui::SameLine(0.0f, kSpace16);
            selector_w = side_avail_w;
        } else {
            ImGui::Dummy(ImVec2(0.0f, kSpace8));
        }

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleColor(ImGuiCol_Border, pal.border_subtle);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace8));
        ImGui::BeginChild(
            "PosMultiDeviceSelector",
            ImVec2(selector_w, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
        );
        ImGui::PopStyleVar();

        if (fonts.sans_small) ImGui::PushFont(fonts.sans_small);
        ImGui::TextColored(pal.text_secondary, "Target Device (%zu connected)", connected_devs.size());
        if (fonts.sans_small) ImGui::PopFont();

        ImGui::Dummy(ImVec2(0.0f, kSpace4));

        const float inner_w = std::max(120.0f, ImGui::GetContentRegionAvail().x);
        const float min_chip_w = 96.0f;
        const size_t n_devs = connected_devs.size();
        const float equal_chip_w = (n_devs >= 2 && n_devs <= 3 && inner_w >= n_devs * min_chip_w + (n_devs - 1) * kSpace8)
            ? std::floor((inner_w - static_cast<float>(n_devs - 1) * kSpace8) / static_cast<float>(n_devs))
            : 0.0f;

        float row_used = 0.0f;
        for (size_t idx = 0; idx < n_devs; ++idx) {
            const auto* cd = connected_devs[idx];
            const bool is_target = (target_dev && target_dev->id == cd->id);

            ImFont* chip_font = is_target
                ? (fonts.sans_bold_sm ? fonts.sans_bold_sm : fonts.sans_small)
                : fonts.sans_small;
            if (chip_font) ImGui::PushFont(chip_font);
            const ImVec2 txt_sz = ImGui::CalcTextSize(cd->name.c_str());
            const float chip_w = (equal_chip_w > 0.0f)
                ? equal_chip_w
                : std::clamp(txt_sz.x + 22.0f, min_chip_w, inner_w);
            if (idx > 0 && row_used + kSpace8 + chip_w <= inner_w + 0.5f) {
                ImGui::SameLine(0.0f, kSpace8);
                row_used += kSpace8 + chip_w;
            } else {
                row_used = chip_w;
            }

            if (is_target) {
                push_accent_button_colors();
                ImGui::PushStyleColor(ImGuiCol_Border, pal.accent_primary);
            } else {
                ImGui::PushStyleColor(ImGuiCol_Button, pal.surface_1);
                ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.surface_3);
                ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.accent_active);
                ImGui::PushStyleColor(ImGuiCol_Text, pal.text_secondary);
                ImGui::PushStyleColor(ImGuiCol_Border, pal.border_subtle);
            }

            std::string btn_label = cd->name;
            if (txt_sz.x > chip_w - 16.0f && btn_label.size() > 6) {
                while (btn_label.size() > 4 && ImGui::CalcTextSize((btn_label + "...").c_str()).x > chip_w - 14.0f) {
                    btn_label.pop_back();
                }
                btn_label += "...";
            }
            char chip_id[128]{};
            std::snprintf(chip_id, sizeof(chip_id), "%s##PosTarget_%zu", btn_label.c_str(), idx);
            if (ImGui::Button(chip_id, ImVec2(chip_w, 26.0f))) {
                selected_screen_id = cd->id;
            }
            ImGui::PopStyleColor(5);
            if (chip_font) ImGui::PopFont();
            if (btn_label != cd->name && ImGui::IsItemHovered(ImGuiHoveredFlags_DelayShort)) {
                ImGui::SetTooltip("%s", cd->name.c_str());
            }
        }

        ImGui::EndChild();
        ImGui::PopStyleColor(2);
    }

    ImGui::EndChild();
    ImGui::PopStyleColor(2);
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
}

void render_post_connect_drag_callout(
    AppConfig& config,
    const std::vector<ManagedDevice>& devices,
    std::string& selected_screen_id,
    const UiFonts& fonts,
    const UiActions& actions
) {
    if (!config.show_drag_device_callout || config.suppress_drag_device_hint) {
        return;
    }
    const auto connected_devs = collect_connected_devices(devices);
    if (connected_devs.empty()) {
        return;
    }
    const ManagedDevice* target_dev = resolve_target_device(devices, selected_screen_id);
    if (!target_dev) {
        target_dev = connected_devs.front();
    }

    const auto& pal = current_palette();
    ImGui::PushStyleColor(ImGuiCol_ChildBg, ImVec4(0.118f, 0.075f, 0.196f, 0.96f));
    ImGui::PushStyleColor(ImGuiCol_Border, pal.portal_glow);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
    ImGui::BeginChild(
        "PostConnectDragBanner",
        ImVec2(0.0f, 0.0f),
        ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
    ImGui::PopStyleVar();

    char title_buf[160]{};
    if (connected_devs.size() >= 2) {
        std::snprintf(
            title_buf, sizeof(title_buf),
            "%zu devices connected - align %s",
            connected_devs.size(),
            target_dev->name.c_str()
        );
    } else {
        std::snprintf(title_buf, sizeof(title_buf), "%s connected - place your display", target_dev->name.c_str());
    }
    render_icon_heading(
        IconKind::Displays,
        title_buf,
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    if (connected_devs.size() >= 2) {
        ImGui::TextWrapped(
            "Where is %s relative to your PC? Pick a device below or choose a side to map cursor crossing.",
            target_dev->name.c_str()
        );
    } else {
        ImGui::TextWrapped(
            "Where is %s relative to your PC? Pick a side to position it and map your cursor.",
            target_dev->name.c_str()
        );
    }
    ImGui::Dummy(ImVec2(0.0f, kSpace4));

    constexpr PlacementSide kSides[4] = {
        PlacementSide::Left, PlacementSide::Right, PlacementSide::Top, PlacementSide::Bottom
    };
    for (int i = 0; i < 4; ++i) {
        if (i > 0) ImGui::SameLine(0.0f, kSpace8);
        push_accent_button_colors();
        char id[48]{};
        std::snprintf(id, sizeof(id), "##CalloutAlign_%s", placement_side_to_string(kSides[i]));
        if (icon_button(id, align_icon_for(kSides[i]), placement_side_label(kSides[i]), ImVec2(94.0f, 32.0f), false, fonts.sans_bold_sm)) {
            if (target_dev) selected_screen_id = target_dev->id;
            if (actions.on_align_device) actions.on_align_device(kSides[i]);
        }
        pop_button_colors();
    }

    ImGui::SameLine(0.0f, kSpace12);
    if (icon_button("##CalloutGotItBtn", IconKind::CheckCircle, "Got it", ImVec2(0.0f, 32.0f), false, fonts.sans_semibold)) {
        config.show_drag_device_callout = false;
    }
    ImGui::SameLine(0.0f, kSpace8);
    push_ghost_button_colors(pal);
    if (icon_button("##CalloutNeverShowBtn", IconKind::Cancel, "Don't show again", ImVec2(0.0f, 32.0f), false, fonts.sans_small)) {
        config.show_drag_device_callout = false;
        config.suppress_drag_device_hint = true;
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    pop_button_colors();

    ImGui::EndChild();
    ImGui::PopStyleColor(2);
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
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
    render_position_guide_bar(workspace, devices, selected_screen_id, config, fonts, actions);

    // 2. "Workspace" Nether Portal Hero Container
    if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
    ImGui::TextColored(pal.text_primary, "Workspace");
    if (fonts.sans_bold) ImGui::PopFont();
    ImGui::Dummy(ImVec2(0.0f, kSpace4));

    const auto connected_devs = collect_connected_devices(devices);
    const ManagedDevice* primary_dev = resolve_target_device(devices, selected_screen_id);
    const bool any_connected = !connected_devs.empty();
    const PlacementSide active_side = resolve_active_side(workspace, devices, selected_screen_id, config);
    const LiveBridgeStatus live = resolve_live_bridge_status(adb_available, devices, pal);

    {
        const float hero_h = 132.0f;
        const ImVec2 hero_p0 = ImGui::GetCursorScreenPos();
        const float hero_w = std::max(320.0f, ImGui::GetContentRegionAvail().x);
        const ImVec2 hero_p1(hero_p0.x + hero_w, hero_p0.y + hero_h);
        ImDrawList* dl = ImGui::GetWindowDrawList();
        draw_nether_portal_card_bg(dl, hero_p0, hero_p1, kRadiusLg, anim_time_sec, any_connected);

        // Miniature glowing display arrangement inside the right half of the portal container
        if (hero_w >= 540.0f) {
            const float preview_w = 256.0f;
            const float preview_h = hero_h - 24.0f;
            const ImVec2 pv0(hero_p1.x - preview_w - 22.0f, hero_p0.y + 12.0f);
            const ImVec2 pv_center(pv0.x + preview_w * 0.5f, pv0.y + preview_h * 0.5f);

            const float host_w = 96.0f;
            const float host_h = 60.0f;
            const float gap = 7.0f;

            auto draw_portal_tile_box = [&](ImVec2 c, float w, float h, bool is_dev) {
                const ImVec2 a(c.x - w * 0.5f, c.y - h * 0.5f);
                const ImVec2 b(c.x + w * 0.5f, c.y + h * 0.5f);
                dl->AddRectFilled(a, b, IM_COL32(18, 9, 34, 155), 6.0f);
                dl->AddRect(
                    a, b,
                    is_dev ? to_col32(pal.accent_primary, 0.92f) : IM_COL32(168, 85, 247, 175),
                    6.0f, 0, is_dev ? 1.8f : 1.4f
                );
                const ImU32 brk = IM_COL32(233, 213, 255, 215);
                const float cl = 7.0f;
                dl->AddLine(ImVec2(a.x + 4, a.y + 4), ImVec2(a.x + 4 + cl, a.y + 4), brk, 1.4f);
                dl->AddLine(ImVec2(a.x + 4, a.y + 4), ImVec2(a.x + 4, a.y + 4 + cl), brk, 1.4f);
                dl->AddLine(ImVec2(b.x - 4, a.y + 4), ImVec2(b.x - 4 - cl, a.y + 4), brk, 1.4f);
                dl->AddLine(ImVec2(b.x - 4, a.y + 4), ImVec2(b.x - 4, a.y + 4 + cl), brk, 1.4f);
                dl->AddLine(ImVec2(a.x + 4, b.y - 4), ImVec2(a.x + 4 + cl, b.y - 4), brk, 1.4f);
                dl->AddLine(ImVec2(a.x + 4, b.y - 4), ImVec2(a.x + 4, b.y - 4 - cl), brk, 1.4f);
                dl->AddLine(ImVec2(b.x - 4, b.y - 4), ImVec2(b.x - 4 - cl, b.y - 4), brk, 1.4f);
                dl->AddLine(ImVec2(b.x - 4, b.y - 4), ImVec2(b.x - 4, b.y - 4 - cl), brk, 1.4f);
            };

            if (connected_devs.size() >= 2) {
                draw_portal_tile_box(pv_center, host_w, host_h, false);
                int side_counts[4] = {0, 0, 0, 0};
                for (const auto* cd : connected_devs) {
                    PlacementSide s = workspace.infer_alignment_side(cd->id).value_or(active_side);
                    int si = static_cast<int>(s);
                    int rank = side_counts[si]++;
                    float dw = (s == PlacementSide::Top || s == PlacementSide::Bottom) ? 56.0f : 48.0f;
                    float dh = (s == PlacementSide::Top || s == PlacementSide::Bottom) ? 34.0f : 44.0f;
                    ImVec2 dc = pv_center;
                    switch (s) {
                        case PlacementSide::Left:
                            dc.x = pv_center.x - host_w * 0.5f - gap - dw * 0.5f - rank * (dw + 4.0f);
                            break;
                        case PlacementSide::Right:
                            dc.x = pv_center.x + host_w * 0.5f + gap + dw * 0.5f + rank * (dw + 4.0f);
                            break;
                        case PlacementSide::Top:
                            dc.y = pv_center.y - host_h * 0.5f - gap - dh * 0.5f - rank * (dh + 4.0f);
                            break;
                        case PlacementSide::Bottom:
                            dc.y = pv_center.y + host_h * 0.5f + gap + dh * 0.5f + rank * (dh + 4.0f);
                            break;
                    }
                    draw_portal_tile_box(dc, dw, dh, true);
                }
            } else {
                const float dev_w = (active_side == PlacementSide::Top || active_side == PlacementSide::Bottom) ? 74.0f : 66.0f;
                const float dev_h = (active_side == PlacementSide::Top || active_side == PlacementSide::Bottom) ? 44.0f : 56.0f;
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
                draw_portal_tile_box(h_pos, host_w, host_h, false);
                draw_portal_tile_box(d_pos, dev_w, dev_h, true);
            }
        }

        // Shadowed bold white portal hero text + interactive bounds button inside portal container
        ImGui::BeginChild("WorkspacePortalOverlay", ImVec2(hero_w, hero_h), false, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse | ImGuiWindowFlags_NoBackground);
        ImGui::SetCursorPos(ImVec2(kSpace20, kSpace16));
        const ImVec2 txt_start = ImGui::GetCursorScreenPos();
        draw_shadowed_text(
            dl,
            fonts.sans_bold_sm ? fonts.sans_bold_sm : fonts.sans,
            14.0f,
            txt_start,
            IM_COL32(228, 228, 231, 245),
            "WORKSPACE:"
        );

        char hero_title[160]{};
        if (connected_devs.size() >= 2) {
            if (connected_devs.size() == 2) {
                std::snprintf(hero_title, sizeof(hero_title), "%s + %s", connected_devs[0]->name.c_str(), connected_devs[1]->name.c_str());
            } else {
                std::snprintf(hero_title, sizeof(hero_title), "%s + %zu more", connected_devs[0]->name.c_str(), connected_devs.size() - 1);
            }
        } else if (any_connected && primary_dev) {
            std::snprintf(hero_title, sizeof(hero_title), "%s", primary_dev->name.c_str());
        } else if (primary_dev) {
            std::snprintf(hero_title, sizeof(hero_title), "%s", primary_dev->name.c_str());
        } else {
            std::snprintf(hero_title, sizeof(hero_title), "No USB Device Linked");
        }
        draw_shadowed_text(
            dl,
            fonts.sans_hero ? fonts.sans_hero : fonts.sans_title,
            26.0f,
            ImVec2(txt_start.x, txt_start.y + 20.0f),
            IM_COL32(255, 255, 255, 255),
            hero_title
        );

        // Device / multi-device summary (header kept clean without redundant status badge)
        ImGui::SetCursorScreenPos(ImVec2(txt_start.x, txt_start.y + 52.0f));
        if (any_connected) {
            if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
            if (connected_devs.size() >= 2) {
                ImGui::TextColored(
                    pal.text_secondary,
                    "%zu USB devices linked  ·  %.1f ms",
                    connected_devs.size(),
                    primary_dev ? primary_dev->latency_ms : 0.0
                );
            } else {
                ImGui::TextColored(
                    pal.text_secondary,
                    "USB · %.1f ms · %s side",
                    primary_dev ? primary_dev->latency_ms : 0.0,
                    placement_side_label(active_side)
                );
            }
            if (fonts.mono_bold) ImGui::PopFont();
        } else {
            if (primary_dev && primary_dev->connecting) {
                ImGui::TextColored(pal.text_secondary, "Connecting to %s over USB...", primary_dev->name.c_str());
            } else if (primary_dev && primary_dev->adb_status == AdbDeviceStatus::Ready) {
                ImGui::TextColored(pal.text_secondary, "%s detected - click Connect below", primary_dev->name.c_str());
            } else {
                ImGui::TextColored(pal.text_secondary, "Plug in your Android device with a USB cable");
            }
        }

        ImGui::SetCursorScreenPos(ImVec2(txt_start.x, txt_start.y + 76.0f));
        ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.10f, 0.06f, 0.18f, 0.88f));
        ImGui::PushStyleColor(ImGuiCol_ButtonHovered, ImVec4(0.22f, 0.12f, 0.38f, 0.95f));
        ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.accent_active);
        ImGui::PushStyleColor(ImGuiCol_Text, pal.text_primary);
        ImGui::PushStyleColor(ImGuiCol_Border, pal.accent_primary);
        if (icon_button("##PortalBoundsBtn", IconKind::Displays, "Arrange Displays...", ImVec2(196.0f, 32.0f), false, fonts.sans_bold_sm)) {
            if (primary_dev) selected_screen_id = primary_dev->id;
            config.active_page = DesktopPage::Displays;
        }
        ImGui::PopStyleColor(5);

        if (primary_dev) {
            ImGui::SameLine(0.0f, kSpace8);
            if (primary_dev->connected) {
                push_danger_button_colors();
                if (icon_button("##PortalDiscBtn", IconKind::Disconnect, "Disconnect", ImVec2(132.0f, 32.0f), false, fonts.sans_bold_sm)) {
                    if (actions.on_disconnect_device) actions.on_disconnect_device(primary_dev->id);
                }
                pop_button_colors();
            } else {
                bool can_conn = !(primary_dev->transport == TransportType::UsbAdb && primary_dev->adb_status != AdbDeviceStatus::Ready) && !primary_dev->connecting;
                if (!can_conn) ImGui::BeginDisabled();
                push_success_button_colors();
                if (fonts.sans_bold_sm) ImGui::PushFont(fonts.sans_bold_sm);
                if (ImGui::Button(primary_dev->connecting ? "Connecting...##PortalConnBtn" : "Connect##PortalConnBtn", ImVec2(132.0f, 32.0f))) {
                    if (actions.on_connect_device) actions.on_connect_device(primary_dev->id);
                }
                if (fonts.sans_bold_sm) ImGui::PopFont();
                pop_button_colors();
                if (!can_conn) ImGui::EndDisabled();
            }
        }
        ImGui::EndChild();
    }

    ImGui::Dummy(ImVec2(0.0f, kSpace4));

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
                    ? "ADB binary not found - install Android Platform Tools."
                    : "Android USB bridge tool missing - open USB Guide for setup."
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
                ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace8));
                ImGui::BeginChild("DevCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
                ImGui::PopStyleVar();

                if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
                ImGui::TextColored(pal.text_primary, "%s", dev.name.c_str());
                if (fonts.sans_bold) ImGui::PopFont();
                ImGui::SameLine(0.0f, kSpace8);
                if (dev.connected) {
                    render_status_pill("CONNECTED", pal.success_emerald, fonts.sans_bold_sm, &pal.success_emerald);
                } else if (dev.connecting) {
                    render_status_pill("CONNECTING", pal.warning_amber, fonts.sans_bold_sm, &pal.warning_amber);
                } else if (dev.adb_status == AdbDeviceStatus::Unauthorized ||
                           dev.adb_status == AdbDeviceStatus::NoPermissions ||
                           dev.adb_status == AdbDeviceStatus::Offline) {
                    render_status_pill("ERROR", pal.error_crimson, fonts.sans_bold_sm, &pal.error_crimson);
                } else {
                    render_status_pill("DISCONNECTED", pal.text_muted, fonts.sans_bold_sm, &pal.text_secondary);
                }

                if (fonts.mono) ImGui::PushFont(fonts.mono);
                if (dev.connected) {
                    if (config.dev_mode && !dev.address.empty()) {
                        ImGui::TextColored(pal.text_muted, "USB · %s  |  %dx%d · %d dpi", dev.address.c_str(), dev.width_px, dev.height_px, dev.density_dpi);
                    } else {
                        ImGui::TextColored(pal.text_muted, "%dx%d  ·  %d dpi", dev.width_px, dev.height_px, dev.density_dpi);
                    }
                    ImGui::TextColored(pal.success_emerald, "Latency %.1f ms  ·  Battery %u%%", dev.latency_ms, dev.battery_pct);
                } else if (dev.transport == TransportType::UsbAdb && dev.adb_status == AdbDeviceStatus::Unauthorized) {
                    ImGui::TextColored(pal.warning_amber, "Tap 'Allow' on your Android USB debugging prompt");
                } else {
                    const char* status_txt = (!dev.status_message.empty() && dev.status_message != "USB Ready")
                        ? dev.status_message.c_str()
                        : "Detected over USB - click Connect";
                    ImGui::TextColored(pal.text_secondary, "%s", status_txt);
                }
                if (fonts.mono) ImGui::PopFont();

                ImGui::Dummy(ImVec2(0.0f, kSpace4));
                if (dev.connected) {
                    push_danger_button_colors();
                    if (icon_button("##DevDisconnectBtn", IconKind::Disconnect, "Disconnect", ImVec2(120.0f, 30.0f), false, fonts.sans_bold_sm)) {
                        if (actions.on_disconnect_device) actions.on_disconnect_device(dev.id);
                    }
                    pop_button_colors();
                    ImGui::SameLine(0.0f, kSpace8);
                    if (icon_button("##DevRotateBtn", IconKind::Rotate, "Rotate", ImVec2(92.0f, 30.0f), false, fonts.sans_semibold)) {
                        if (actions.on_rotate_device) actions.on_rotate_device(dev.id);
                    }
                    ImGui::SameLine(0.0f, kSpace8);
                    if (copied_files_count > 0) {
                        char paste_lbl[48]{};
                        std::snprintf(paste_lbl, sizeof(paste_lbl), "Paste (%zu)", copied_files_count);
                        push_accent_button_colors();
                        if (icon_button("##DevPasteBtn", IconKind::Clipboard, paste_lbl, ImVec2(-1.0f, 30.0f), false, fonts.sans_bold_sm)) {
                            if (actions.on_paste_copied_files) actions.on_paste_copied_files(dev.id);
                        }
                        pop_button_colors();
                    } else {
                        if (icon_button("##DevArrangeBtn", IconKind::Displays, "Arrange", ImVec2(-1.0f, 30.0f), false, fonts.sans_semibold)) {
                            selected_screen_id = dev.id;
                            config.active_page = DesktopPage::Displays;
                        }
                    }
                } else {
                    bool can_connect = !(dev.transport == TransportType::UsbAdb && dev.adb_status != AdbDeviceStatus::Ready) && !dev.connecting;
                    if (!can_connect) ImGui::BeginDisabled();
                    push_success_button_colors();
                    if (fonts.sans_bold_sm) ImGui::PushFont(fonts.sans_bold_sm);
                    if (ImGui::Button(dev.connecting ? "Connecting...##DevConnectBtn" : "Connect##DevConnectBtn", ImVec2(-1.0f, 30.0f))) {
                        if (actions.on_connect_device) actions.on_connect_device(dev.id);
                    }
                    if (fonts.sans_bold_sm) ImGui::PopFont();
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

    auto render_readiness_pane = [&](bool compact_height) {
        const float card_pad_y = compact_height ? 6.0f : kSpace8;
        const float card_gap = compact_height ? kSpace4 : kSpace8;
        const float row_gap = compact_height ? 2.0f : kSpace4;
        const float btn_h = compact_height ? 28.0f : 30.0f;
        const float swatch_sz = compact_height ? 20.0f : 22.0f;

        auto calc_icon_btn_w = [](const char* label, ImFont* font) -> float {
            if (font) ImGui::PushFont(font);
            const float w = 15.0f + 7.0f + ImGui::CalcTextSize(label).x + ImGui::GetStyle().FramePadding.x * 2.0f;
            if (font) ImGui::PopFont();
            return w;
        };

        render_icon_heading(
            IconKind::Bridge,
            "Connection Status & Controls",
            fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
            pal.accent_primary,
            pal.text_primary
        );
        ImGui::Dummy(ImVec2(0.0f, card_gap));

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, card_pad_y));
        ImGui::BeginChild(
            "BridgeSummaryCard",
            ImVec2(0.0f, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
        );
        ImGui::PopStyleVar();

        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.text_secondary, "USB Connection:");
        if (fonts.sans_semibold) ImGui::PopFont();
        ImGui::SameLine(0.0f, kSpace8);
        render_status_pill(
            live.label,
            live.dot_col,
            fonts.sans_bold_sm,
            &live.text_col,
            &live.bg_col,
            &live.border_col
        );

        ImGui::Dummy(ImVec2(0.0f, row_gap));
        if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
        ImGui::TextColored(pal.text_secondary, "Active Control:");
        if (fonts.sans_semibold) ImGui::PopFont();
        ImGui::SameLine(0.0f, kSpace8);
        const bool is_remote = state_machine.owner() == ControlOwner::RemoteAndroid;
        render_status_pill(
            is_remote ? "ANDROID" : "HOST PC",
            is_remote ? pal.portal_glow : pal.accent_primary,
            fonts.sans_bold_sm,
            is_remote ? &pal.accent_primary : &pal.text_primary
        );

        ImGui::Dummy(ImVec2(0.0f, row_gap));
        ImGui::TextColored(
            pal.text_secondary,
            "Connected Devices: %zu  ·  Screens: %zu",
            connected_devs.size(),
            workspace.screens().size()
        );
        ImGui::TextColored(pal.text_muted, "Return to PC anytime: Ctrl+Alt+Shift+Esc");
        ImGui::Dummy(ImVec2(0.0f, row_gap));

        // Snap to PC & Reclaim Control — reflow side-by-side or stacked based on card width
        const float summary_avail_w = ImGui::GetContentRegionAvail().x;
        const float snap_min_w = calc_icon_btn_w("Snap to PC", fonts.sans_semibold);
        const float reclaim_min_w = calc_icon_btn_w("Reclaim Control", fonts.sans_bold_sm);
        const bool stack_reclaim_row = (snap_min_w + kSpace8 + reclaim_min_w) > summary_avail_w;
        const float reclaim_half_w = stack_reclaim_row ? -1.0f : std::max(snap_min_w, (summary_avail_w - kSpace8) * 0.5f);

        if (!is_remote) {
            ImGui::BeginDisabled(true);
            push_blacked_out_button_colors();
            ImGui::PushStyleColor(ImGuiCol_Border, ImVec4(0.14f, 0.14f, 0.17f, 1.0f));
        } else {
            push_accent_button_colors();
            ImGui::PushStyleColor(ImGuiCol_Border, pal.accent_primary);
        }
        if (icon_button("##WsSnapToPcBtn", IconKind::Snap, "Snap to PC", ImVec2(reclaim_half_w, btn_h), false, fonts.sans_semibold)) {
            if (is_remote && actions.on_panic_reclaim) actions.on_panic_reclaim();
        }
        ImGui::PopStyleColor(1);
        pop_button_colors();
        if (!stack_reclaim_row) {
            ImGui::SameLine(0.0f, kSpace8);
        }
        if (!is_remote) {
            push_blacked_out_button_colors();
            ImGui::PushStyleColor(ImGuiCol_Border, ImVec4(0.14f, 0.14f, 0.17f, 1.0f));
        } else {
            push_danger_button_colors();
            ImGui::PushStyleColor(ImGuiCol_Border, pal.danger_btn_hover);
        }
        if (icon_button("##WsReclaimBtn", IconKind::ReturnPc, "Reclaim Control", ImVec2(-1.0f, btn_h), false, fonts.sans_bold_sm)) {
            if (is_remote && actions.on_panic_reclaim) actions.on_panic_reclaim();
        }
        ImGui::PopStyleColor(1);
        pop_button_colors();
        if (!is_remote) {
            ImGui::EndDisabled();
        }
        ImGui::Dummy(ImVec2(0.0f, row_gap));

        const char* transfers_lbl = config.dev_mode ? "Logs & Transfers" : "Transfers";
        const float disp_min_w = calc_icon_btn_w("Display Arrangement", fonts.sans_bold_sm);
        const float xfer_min_w = calc_icon_btn_w(transfers_lbl, fonts.sans_semibold);
        const bool stack_nav_row = (disp_min_w + kSpace8 + xfer_min_w) > summary_avail_w;
        const float nav_half_w = stack_nav_row ? -1.0f : std::max(disp_min_w, (summary_avail_w - kSpace8) * 0.5f);

        push_accent_button_colors();
        if (icon_button("##OpenDisplaysBtn", IconKind::Displays, "Display Arrangement", ImVec2(nav_half_w, btn_h), false, fonts.sans_bold_sm)) {
            config.active_page = DesktopPage::Displays;
        }
        pop_button_colors();
        if (!stack_nav_row) {
            ImGui::SameLine(0.0f, kSpace8);
        }
        if (icon_button(
                "##OpenTransfersBtn",
                IconKind::Transfers,
                transfers_lbl,
                ImVec2(-1.0f, btn_h),
                false,
                fonts.sans_semibold
            )) {
            config.active_page = DesktopPage::Transfers;
        }
        ImGui::EndChild();
        ImGui::PopStyleColor();

        ImGui::Dummy(ImVec2(0.0f, card_gap));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, card_pad_y));
        ImGui::BeginChild(
            "QuickSessionOptions",
            ImVec2(0.0f, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
        );
        ImGui::PopStyleVar();
        render_icon_heading(
            IconKind::Settings,
            "Quick Controls",
            fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
            pal.accent_primary,
            pal.text_primary
        );
        ImGui::Dummy(ImVec2(0.0f, row_gap));

        // Adapt toggle & action layout cleanly to narrow card widths or tight window heights
        const float qc_avail_w = ImGui::GetContentRegionAvail().x;
        const float cb_pad = ImGui::GetFrameHeight() + ImGui::GetStyle().ItemInnerSpacing.x;
        const float sync_cb_w = ImGui::CalcTextSize("Sync Clipboard Across USB").x + cb_pad;
        const float tray_cb_w = ImGui::CalcTextSize("Minimize to Tray").x + cb_pad;
        const bool stack_checks = (sync_cb_w + kSpace16 + tray_cb_w) > qc_avail_w;

        if (ImGui::Checkbox("Sync Clipboard Across USB", &config.clipboard_sync)) {
            if (actions.on_save_prefs) actions.on_save_prefs();
        }
        if (!stack_checks) {
            ImGui::SameLine(0.0f, kSpace16);
        }
        if (ImGui::Checkbox("Minimize to Tray", &config.minimize_to_tray)) {
            if (actions.on_save_prefs) actions.on_save_prefs();
        }
        ImGui::Dummy(ImVec2(0.0f, row_gap));

        const float push_w = calc_icon_btn_w("Push Clipboard", fonts.sans_semibold);
        const float input_w = calc_icon_btn_w("Input & Gestures", fonts.sans_semibold);
        if (config.clipboard_sync) {
            const bool stack_qc_btns = (push_w + kSpace8 + input_w) > qc_avail_w;
            const float first_btn_w = stack_qc_btns ? -1.0f : std::max(push_w, (qc_avail_w - kSpace8) * 0.5f);
            if (icon_button("##PushClipBtn", IconKind::Clipboard, "Push Clipboard", ImVec2(first_btn_w, btn_h), false, fonts.sans_semibold)) {
                if (actions.on_sync_clipboard_now) actions.on_sync_clipboard_now();
            }
            if (!stack_qc_btns) {
                ImGui::SameLine(0.0f, kSpace8);
            }
            if (icon_button("##QuickInputBtn", IconKind::Input, "Input & Gestures", ImVec2(-1.0f, btn_h), false, fonts.sans_semibold)) {
                config.active_page = DesktopPage::Input;
            }
        } else {
            const float single_btn_w = (qc_avail_w < input_w + kSpace16) ? -1.0f : 0.0f;
            if (icon_button("##QuickInputBtn", IconKind::Input, "Input & Gestures", ImVec2(single_btn_w, btn_h), false, fonts.sans_semibold)) {
                config.active_page = DesktopPage::Input;
            }
        }
        ImGui::EndChild();
        ImGui::PopStyleColor();

        // Inline Cursor Appearance card (Last-Writer-Wins synced with Android)
        ImGui::Dummy(ImVec2(0.0f, card_gap));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, card_pad_y));
        ImGui::BeginChild(
            "CursorColorCard",
            ImVec2(0.0f, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
        );
        ImGui::PopStyleVar();
        {
            const ImVec2 cp = ImGui::GetCursorScreenPos();
            draw_cursor_preview(ImGui::GetWindowDrawList(), cp, swatch_sz, config.cursor_fill_argb, config.cursor_border_argb);
            ImGui::Dummy(ImVec2(swatch_sz + 2.0f, swatch_sz));
            ImGui::SameLine(0.0f, kSpace8);
            if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
            ImGui::TextColored(pal.text_primary, "Cursor Color");
            if (fonts.sans_bold) ImGui::PopFont();
            if (ImGui::GetContentRegionAvail().x >= 130.0f) {
                ImGui::SameLine(0.0f, kSpace8);
                if (fonts.sans_small) ImGui::PushFont(fonts.sans_small);
                ImGui::TextColored(pal.text_muted, "LWW sync");
                if (fonts.sans_small) ImGui::PopFont();
            }
            ImGui::SameLine();
            float rem = ImGui::GetContentRegionAvail().x;
            if (rem > 58.0f) ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - 58.0f);
            if (ImGui::SmallButton("Reset##CursorResetBtn")) {
                if (actions.on_cursor_style_changed) {
                    actions.on_cursor_style_changed(0xFFFFFFFFu, 0xFF000000u);
                }
            }
        }
        ImGui::Dummy(ImVec2(0.0f, row_gap));

        struct SwatchDef { uint32_t argb; const char* name; };
        static constexpr SwatchDef kFillSwatches[] = {
            {0xFFFFFFFFu, "White (Default)"},
            {0xFF38BDF8u, "Cyan"},
            {0xFFC084FCu, "Lavender"},
            {0xFF34D399u, "Emerald"},
            {0xFFFBBF24u, "Amber"},
            {0xFFFB7185u, "Rose"},
            {0xFF18181Bu, "Obsidian"},
        };
        static constexpr SwatchDef kBorderSwatches[] = {
            {0xFF000000u, "Black (Default)"},
            {0xFFFFFFFFu, "White"},
            {0xFF4C1D95u, "Violet"},
            {0x00000000u, "None"},
        };

        auto render_swatch_row = [&](const char* label, const SwatchDef* swatches, size_t count, int id_base, bool is_fill) {
            const float label_w = ImGui::CalcTextSize(label).x;
            const float total_sw_w = static_cast<float>(count) * 24.0f + static_cast<float>(count > 0 ? count - 1 : 0) * 6.0f;
            const float avail_w = ImGui::GetContentRegionAvail().x;
            const float right_edge = ImGui::GetWindowPos().x + ImGui::GetWindowContentRegionMax().x;

            ImGui::TextColored(pal.text_secondary, "%s", label);
            if (label_w + kSpace8 + total_sw_w <= avail_w) {
                ImGui::SameLine(0.0f, kSpace8);
            }
            for (size_t i = 0; i < count; ++i) {
                if (i > 0) {
                    const float last_x2 = ImGui::GetItemRectMax().x;
                    if (last_x2 + 6.0f + 24.0f <= right_edge) {
                        ImGui::SameLine(0.0f, 6.0f);
                    }
                }
                ImGui::PushID(id_base + static_cast<int>(i));
                const uint32_t current = is_fill ? config.cursor_fill_argb : config.cursor_border_argb;
                const bool selected = (current == swatches[i].argb);
                ImGui::PushStyleColor(ImGuiCol_Border, selected ? pal.accent_primary : pal.border_subtle);
                ImGui::PushStyleVar(ImGuiStyleVar_FrameBorderSize, selected ? 2.5f : 1.0f);
                const ImGuiColorEditFlags flags = ImGuiColorEditFlags_NoTooltip |
                    (is_fill ? ImGuiColorEditFlags_NoAlpha : ImGuiColorEditFlags_AlphaPreview);
                if (ImGui::ColorButton(is_fill ? "##FillSw" : "##BorderSw", argb_to_imvec4(swatches[i].argb),
                                       flags, ImVec2(24.0f, swatch_sz))) {
                    if (actions.on_cursor_style_changed) {
                        if (is_fill) {
                            actions.on_cursor_style_changed(swatches[i].argb, config.cursor_border_argb);
                        } else {
                            actions.on_cursor_style_changed(config.cursor_fill_argb, swatches[i].argb);
                        }
                    }
                }
                if (ImGui::IsItemHovered(ImGuiHoveredFlags_DelayShort)) {
                    ImGui::SetTooltip("%s", swatches[i].name);
                }
                ImGui::PopStyleVar();
                ImGui::PopStyleColor();
                ImGui::PopID();
            }
        };

        render_swatch_row("Fill:", kFillSwatches, std::size(kFillSwatches), 0, true);
        ImGui::Dummy(ImVec2(0.0f, row_gap));
        render_swatch_row("Border:", kBorderSwatches, std::size(kBorderSwatches), 100, false);
        ImGui::EndChild();
        ImGui::PopStyleColor();
        ImGui::Dummy(ImVec2(0.0f, compact_height ? 2.0f : kSpace4));
    };

    const float bridge_avail_h = ImGui::GetContentRegionAvail().y;
    const bool compact_right = bridge_avail_h < 420.0f;

    if (two_col) {
        const float col_w = (ImGui::GetContentRegionAvail().x - kSpace12) * 0.5f;
        const ImGuiWindowFlags auto_no_scroll = ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse;
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, compact_right ? 6.0f : kSpace8));
        ImGui::BeginChild(
            "BridgeLeft",
            ImVec2(col_w, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            auto_no_scroll
        );
        ImGui::PopStyleVar();
        render_devices_pane();
        ImGui::EndChild();
        ImGui::SameLine(0.0f, kSpace12);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, compact_right ? 6.0f : kSpace8));
        ImGui::BeginChild(
            "BridgeRight",
            ImVec2(0.0f, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            auto_no_scroll
        );
        ImGui::PopStyleVar();
        render_readiness_pane(compact_right);
        ImGui::EndChild();
        ImGui::Dummy(ImVec2(0.0f, kSpace8));
    } else {
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, compact_right ? kSpace12 : kSpace16));
        ImGui::BeginChild(
            "BridgeSingle",
            ImVec2(0.0f, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
        );
        ImGui::PopStyleVar();
        render_devices_pane();
        ImGui::Dummy(ImVec2(0.0f, compact_right ? kSpace8 : kSpace12));
        ImGui::Separator();
        ImGui::Dummy(ImVec2(0.0f, compact_right ? kSpace8 : kSpace12));
        render_readiness_pane(compact_right);
        ImGui::EndChild();
        ImGui::Dummy(ImVec2(0.0f, kSpace8));
    }
}

void render_input_gestures_page(
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("InputGesturesPage", ImVec2(0.0f, 0.0f), true, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse);
    ImGui::PopStyleVar();

    render_icon_heading(
        IconKind::Input,
        "Input & Gestures",
        fonts.sans_title ? fonts.sans_title : fonts.sans_bold,
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::TextColored(pal.text_secondary, "Mouse, scroll, touch gestures, and keyboard shortcuts over wired USB.");
    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
    ImGui::BeginChild(
        "InputQuickPrefs",
        ImVec2(0.0f, 0.0f),
        ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
    ImGui::PopStyleVar();
    if (ImGui::Checkbox("Sync clipboard automatically", &config.clipboard_sync)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    ImGui::SameLine(0.0f, kSpace12);
    if (config.clipboard_sync && icon_button("##InputPushClipBtn", IconKind::Clipboard, "Push Clipboard Now", ImVec2(0.0f, 30.0f), false, fonts.sans_semibold)) {
        if (actions.on_sync_clipboard_now) actions.on_sync_clipboard_now();
    }
    ImGui::TextColored(pal.text_muted, "Return to PC shortcut: Ctrl+Alt+Shift+Esc");
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    struct GestureRow {
        const char* category;
        const char* input;
        const char* behavior;
    };
    constexpr GestureRow kRows[] = {
        {"Pointer",   "Left Click / Double / Hold",   "Tap, double-tap, long-press, or drag"},
        {"Pointer",   "Right Click / Side Back",      "Android Back"},
        {"Pointer",   "Middle Click",                 "Android Recents"},
        {"Pointer",   "Side Forward",                 "Android Home"},
        {"Scroll",    "Wheel / Shift+Wheel",          "Smooth vertical & horizontal scroll"},
        {"Gestures",  "2-Finger Swipe Up on Nav Bar", "Android Home"},
        {"Gestures",  "Vertical Swipe on Home",       "Notifications, Quick Settings, or App Drawer"},
        {"Gestures",  "Ctrl + Scroll",                "Pinch to zoom"},
        {"Gestures",  "Alt + Scroll",                 "Two-finger pan"},
        {"Keyboard",  "Ctrl+C / V / X / A / Z",       "Copy, paste text or files, cut, select all, undo"},
        {"Keyboard",  "Shift+Enter / Enter",          "New line vs. submit"},
        {"Safety",    "Ctrl+Alt+Shift+Esc",           "Return control to PC immediately"},
    };

    if (ImGui::BeginTable("GestureMatrixTable", 3, ImGuiTableFlags_RowBg | ImGuiTableFlags_BordersInnerH | ImGuiTableFlags_SizingStretchProp)) {
        ImGui::TableSetupColumn("Category", ImGuiTableColumnFlags_WidthFixed, 104.0f);
        ImGui::TableSetupColumn("Input", ImGuiTableColumnFlags_WidthFixed, 260.0f);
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
    const UiActions& actions,
    const std::string& transfer_feedback,
    bool transfer_feedback_is_error,
    const std::vector<TransferHistoryEntry>& transfer_history
) {
    const auto& pal = current_palette();
    const bool two_col = dev_mode && (ImGui::GetContentRegionAvail().x >= 760.0f);
    static bool history_modal_open = false;
    static int history_filter = 0; // 0 = All, 1 = Sent, 2 = Received

    auto render_transfers_section = [&]() {
        static int tx_filter = 0; // 0 = All, 1 = Sent, 2 = Received
        size_t sent_count = 0;
        size_t recv_count = 0;
        uint64_t sent_bytes = 0;
        uint64_t recv_bytes = 0;
        for (const auto& t : transfers) {
            if (t.direction == FileTransferDirection::Outgoing) {
                ++sent_count;
                sent_bytes += t.bytes_transferred;
            } else {
                ++recv_count;
                recv_bytes += t.bytes_transferred;
            }
        }

        render_icon_heading(
            IconKind::Transfers,
            "File Transfers",
            fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
            pal.accent_primary,
            pal.text_primary
        );
        ImGui::SameLine();
        {
            const float rem = ImGui::GetContentRegionAvail().x;
            constexpr float kHistBtnSz = 28.0f;
            if (rem > kHistBtnSz) {
                ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - kHistBtnSz);
            }
            ImGui::SetCursorPosY(ImGui::GetCursorPosY() - 2.0f);
            ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.0f, 0.0f, 0.0f, 0.0f));
            ImGui::PushStyleColor(ImGuiCol_ButtonHovered, ImVec4(1.0f, 1.0f, 1.0f, 0.10f));
            ImGui::PushStyleColor(ImGuiCol_ButtonActive, ImVec4(1.0f, 1.0f, 1.0f, 0.16f));
            ImGui::PushStyleColor(ImGuiCol_Border, ImVec4(0.0f, 0.0f, 0.0f, 0.0f));
            ImGui::PushStyleVar(ImGuiStyleVar_FramePadding, ImVec2(0.0f, 0.0f));
            ImGui::PushStyleVar(ImGuiStyleVar_FrameBorderSize, 0.0f);
            if (ImGui::Button("##TxHistoryBtn", ImVec2(kHistBtnSz, kHistBtnSz))) {
                history_modal_open = true;
            }
            const ImVec2 h0 = ImGui::GetItemRectMin();
            const ImVec2 h1 = ImGui::GetItemRectMax();
            const bool hist_hov = ImGui::IsItemHovered();
            draw_icon(
                ImGui::GetWindowDrawList(),
                IconKind::History,
                ImVec2(h0.x + (h1.x - h0.x - 16.0f) * 0.5f, h0.y + (h1.y - h0.y - 16.0f) * 0.5f),
                16.0f,
                hist_hov ? IM_COL32(255, 255, 255, 245) : IM_COL32(215, 215, 224, 195)
            );
            if (ImGui::IsItemHovered(ImGuiHoveredFlags_DelayShort)) {
                ImGui::SetMouseCursor(ImGuiMouseCursor_Hand);
                ImGui::SetTooltip("Transfer history (%zu)", transfer_history.size());
            }
            ImGui::PopStyleVar(2);
            ImGui::PopStyleColor(4);
        }
        ImGui::PushStyleColor(ImGuiCol_Text, pal.text_secondary);
        ImGui::TextWrapped("Drop files onto the Transfers window (or device tiles in Displays), or press Ctrl+V while controlling Android.");
        ImGui::PopStyleColor();
        if (copied_files_count > 0) {
            ImGui::TextColored(pal.accent_primary, "%zu copied local file(s) staged for Ctrl+V paste.", copied_files_count);
        }
        if (!transfer_feedback.empty()) {
            ImGui::TextColored(
                transfer_feedback_is_error ? pal.error_crimson : pal.text_secondary,
                "%s",
                transfer_feedback.c_str()
            );
        }
        if (sent_count > 0 || recv_count > 0) {
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            ImGui::TextColored(
                pal.text_muted,
                "Sent: %zu (%s)  ·  Received: %zu (%s)",
                sent_count, format_bytes_short(sent_bytes).c_str(),
                recv_count, format_bytes_short(recv_bytes).c_str()
            );
            if (fonts.mono) ImGui::PopFont();
        }
        ImGui::Dummy(ImVec2(0.0f, kSpace4));

        // Segmented filter tabs: All / Sent / Received
        auto filter_tab = [&](int idx, const char* fmt, size_t cnt) {
            char lbl[48]{};
            std::snprintf(lbl, sizeof(lbl), fmt, cnt);
            const bool active = (tx_filter == idx);
            if (active) push_accent_button_colors();
            else push_ghost_button_colors(pal);
            if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
            if (ImGui::Button(lbl, ImVec2(0.0f, 28.0f))) {
                tx_filter = idx;
            }
            if (fonts.sans_semibold) ImGui::PopFont();
            pop_button_colors();
        };
        filter_tab(0, "All (%zu)", transfers.size());
        ImGui::SameLine(0.0f, kSpace4);
        filter_tab(1, "Sent (%zu)", sent_count);
        ImGui::SameLine(0.0f, kSpace4);
        filter_tab(2, "Received (%zu)", recv_count);
        ImGui::Dummy(ImVec2(0.0f, kSpace8));

        std::vector<const FileTransferStatus*> filtered;
        filtered.reserve(transfers.size());
        for (const auto& t : transfers) {
            if (tx_filter == 1 && t.direction != FileTransferDirection::Outgoing) continue;
            if (tx_filter == 2 && t.direction != FileTransferDirection::Incoming) continue;
            filtered.push_back(&t);
        }

        if (filtered.empty()) {
            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
            ImGui::BeginChild("EmptyTransfersBox", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
            ImGui::PopStyleVar();
            if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
            ImGui::TextColored(
                pal.text_primary,
                tx_filter == 1 ? "No sent files yet" : (tx_filter == 2 ? "No received files yet" : "No file transfers yet")
            );
            if (fonts.sans_semibold) ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            ImGui::TextColored(pal.text_muted, "Files sent from your PC or received via Android Share -> NethrLink appear here with live progress.");
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            struct PendingDelete {
                std::string device_id;
                uint32_t transfer_id = 0;
                std::string local_path;
            };
            PendingDelete pending_delete;
            bool has_pending_delete = false;

            for (const FileTransferStatus* tp : filtered) {
                const FileTransferStatus& t = *tp;
                const bool is_incoming_done = (t.direction == FileTransferDirection::Incoming && t.completed);
                const bool can_reveal = is_incoming_done && !t.local_path.empty();
                bool action_hovered = false;
                bool action_clicked = false;
                ImGui::PushID(t.device_id.c_str());
                ImGui::PushID(static_cast<int>(t.transfer_id) + (t.direction == FileTransferDirection::Incoming ? 100000 : 0));
                ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
                ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace12));
                ImGui::BeginChild("TxItem", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
                ImGui::PopStyleVar();
                const char* dir_tag = (t.direction == FileTransferDirection::Outgoing) ? "SENT ->" : "RECV <-";
                const float avail_w = ImGui::GetContentRegionAvail().x;
                const float act_btn_sz = 24.0f;
                const float act_gap = 4.0f;
                const float row_start_x = ImGui::GetCursorPosX();
                if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
                ImGui::TextColored(pal.text_primary, "%s %s: %s", dir_tag, t.device_name.c_str(), t.file_name.c_str());
                if (fonts.sans_semibold) ImGui::PopFont();
                if (t.total_bytes > 0) {
                    ImGui::SameLine();
                    if (fonts.mono) ImGui::PushFont(fonts.mono);
                    ImGui::TextColored(
                        pal.text_muted,
                        "(%s / %s)",
                        format_bytes_short(t.bytes_transferred).c_str(),
                        format_bytes_short(t.total_bytes).c_str()
                    );
                    if (fonts.mono) ImGui::PopFont();
                }
                if (is_incoming_done) {
                    const float total_act_w = can_reveal ? (act_btn_sz * 2.0f + act_gap) : act_btn_sz;
                    ImGui::SameLine();
                    const float target_x = row_start_x + avail_w - total_act_w;
                    if (target_x > ImGui::GetCursorPosX()) {
                        ImGui::SetCursorPosX(target_x);
                    }
                    ImGui::SetCursorPosY(ImGui::GetCursorPosY() - 2.0f);
                    // Pure monochrome row actions (Open + Delete; no red fill or colored background)
                    ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.0f, 0.0f, 0.0f, 0.0f));
                    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, ImVec4(1.0f, 1.0f, 1.0f, 0.10f));
                    ImGui::PushStyleColor(ImGuiCol_ButtonActive, ImVec4(1.0f, 1.0f, 1.0f, 0.16f));
                    ImGui::PushStyleColor(ImGuiCol_Border, ImVec4(0.0f, 0.0f, 0.0f, 0.0f));
                    ImGui::PushStyleVar(ImGuiStyleVar_FramePadding, ImVec2(0.0f, 0.0f));
                    ImGui::PushStyleVar(ImGuiStyleVar_FrameBorderSize, 0.0f);

                    if (can_reveal) {
                        const bool open_clicked = ImGui::Button("##TxOpenBtn", ImVec2(act_btn_sz, act_btn_sz));
                        const ImVec2 or0 = ImGui::GetItemRectMin();
                        const ImVec2 or1 = ImGui::GetItemRectMax();
                        const bool open_hovered = ImGui::IsItemHovered();
                        if (open_hovered) action_hovered = true;
                        if (open_clicked) action_clicked = true;
                        const ImU32 o_col = open_hovered
                            ? IM_COL32(255, 255, 255, 240)
                            : IM_COL32(215, 215, 220, 185);
                        constexpr float kOpenIconSz = 14.0f;
                        draw_icon(
                            ImGui::GetWindowDrawList(),
                            IconKind::OpenExternal,
                            ImVec2(or0.x + (or1.x - or0.x - kOpenIconSz) * 0.5f, or0.y + (or1.y - or0.y - kOpenIconSz) * 0.5f),
                            kOpenIconSz,
                            o_col
                        );
                        if (ImGui::IsItemHovered(ImGuiHoveredFlags_DelayShort)) {
                            ImGui::SetMouseCursor(ImGuiMouseCursor_Hand);
                            ImGui::SetTooltip("%s", open_tooltip_for_file(t.file_name));
                        }
                        if (open_clicked && actions.on_open_file) {
                            actions.on_open_file(t.local_path);
                        }
                        ImGui::SameLine(0.0f, act_gap);
                    }

                    const bool delete_clicked = ImGui::Button("##TxDeleteBtn", ImVec2(act_btn_sz, act_btn_sz));
                    const ImVec2 br0 = ImGui::GetItemRectMin();
                    const ImVec2 br1 = ImGui::GetItemRectMax();
                    const bool delete_hovered = ImGui::IsItemHovered();
                    if (delete_hovered) action_hovered = true;
                    if (delete_clicked) action_clicked = true;
                    const ImU32 icon_col = delete_hovered
                        ? IM_COL32(255, 255, 255, 240)
                        : IM_COL32(215, 215, 220, 185);
                    constexpr float kDelIconSz = 14.0f;
                    draw_icon(
                        ImGui::GetWindowDrawList(),
                        IconKind::Trash,
                        ImVec2(br0.x + (br1.x - br0.x - kDelIconSz) * 0.5f, br0.y + (br1.y - br0.y - kDelIconSz) * 0.5f),
                        kDelIconSz,
                        icon_col
                    );
                    if (ImGui::IsItemHovered(ImGuiHoveredFlags_DelayShort)) {
                        ImGui::SetMouseCursor(ImGuiMouseCursor_Hand);
                        ImGui::SetTooltip("Delete received file and remove entry");
                    }
                    ImGui::PopStyleVar(2);
                    ImGui::PopStyleColor(4);
                    if (delete_clicked && !has_pending_delete) {
                        pending_delete = PendingDelete{t.device_id, t.transfer_id, t.local_path};
                        has_pending_delete = true;
                    }
                }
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
                if (can_reveal && !action_hovered && !action_clicked && ImGui::IsItemHovered(ImGuiHoveredFlags_DelayShort)) {
                    ImGui::SetMouseCursor(ImGuiMouseCursor_Hand);
                    ImGui::SetTooltip("Double-click to reveal %s in file manager", t.file_name.c_str());
                }
                if (can_reveal && !action_hovered && !action_clicked && ImGui::IsItemHovered() && ImGui::IsMouseDoubleClicked(ImGuiMouseButton_Left)) {
                    if (actions.on_reveal_file) actions.on_reveal_file(t.local_path);
                }
                ImGui::PopStyleColor();
                ImGui::PopID();
                ImGui::PopID();
                ImGui::Dummy(ImVec2(0.0f, kSpace4));
            }
            if (has_pending_delete && actions.on_delete_received_transfer) {
                actions.on_delete_received_transfer(pending_delete.device_id, pending_delete.transfer_id, pending_delete.local_path);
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
        ImGui::TextColored(diag.adb_available ? pal.success_emerald : pal.warning_amber, "ADB TOOL: %s", diag.adb_available ? "INSTALLED" : "NOT FOUND");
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

    auto render_history_modal = [&]() {
        if (history_modal_open) {
            ImGui::OpenPopup("Transfer History");
        }
        const ImVec2 center = ImGui::GetMainViewport()->GetCenter();
        ImGui::SetNextWindowPos(center, ImGuiCond_Appearing, ImVec2(0.5f, 0.5f));
        ImGui::SetNextWindowSize(ImVec2(640.0f, 440.0f), ImGuiCond_Appearing);
        if (ImGui::BeginPopupModal("Transfer History", &history_modal_open, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse)) {
            size_t h_sent = 0, h_recv = 0;
            for (const auto& h : transfer_history) {
                if (h.direction == FileTransferDirection::Outgoing) ++h_sent;
                else ++h_recv;
            }
            auto h_tab = [&](int idx, const char* fmt, size_t cnt) {
                char lbl[48]{};
                std::snprintf(lbl, sizeof(lbl), fmt, cnt);
                const bool active = (history_filter == idx);
                if (active) push_accent_button_colors();
                else push_ghost_button_colors(pal);
                if (ImGui::Button(lbl, ImVec2(0.0f, 26.0f))) history_filter = idx;
                pop_button_colors();
            };
            h_tab(0, "All (%zu)##HistAll", transfer_history.size());
            ImGui::SameLine(0.0f, kSpace4);
            h_tab(1, "Sent (%zu)##HistSent", h_sent);
            ImGui::SameLine(0.0f, kSpace4);
            h_tab(2, "Received (%zu)##HistRecv", h_recv);
            if (!transfer_history.empty()) {
                ImGui::SameLine();
                const float rem = ImGui::GetContentRegionAvail().x;
                if (rem > 72.0f) ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - 72.0f);
                push_ghost_button_colors(pal);
                if (ImGui::Button("Clear##HistClear", ImVec2(72.0f, 26.0f))) {
                    if (actions.on_clear_transfer_history) actions.on_clear_transfer_history();
                }
                pop_button_colors();
            }
            ImGui::Dummy(ImVec2(0.0f, kSpace8));

            ImGui::BeginChild("TxHistoryScroll", ImVec2(0.0f, -42.0f), true);
            bool any_shown = false;
            if (ImGui::BeginTable("TxHistoryTable", 4, ImGuiTableFlags_RowBg | ImGuiTableFlags_BordersInnerH | ImGuiTableFlags_SizingStretchProp)) {
                ImGui::TableSetupColumn("Date", ImGuiTableColumnFlags_WidthFixed, 126.0f);
                ImGui::TableSetupColumn("Direction", ImGuiTableColumnFlags_WidthFixed, 76.0f);
                ImGui::TableSetupColumn("Device", ImGuiTableColumnFlags_WidthFixed, 146.0f);
                ImGui::TableSetupColumn("File");
                ImGui::TableHeadersRow();
                for (size_t i = 0; i < transfer_history.size(); ++i) {
                    const auto& h = transfer_history[i];
                    if (history_filter == 1 && h.direction != FileTransferDirection::Outgoing) continue;
                    if (history_filter == 2 && h.direction != FileTransferDirection::Incoming) continue;
                    any_shown = true;
                    ImGui::TableNextRow();
                    ImGui::TableSetColumnIndex(0);
                    if (fonts.mono) ImGui::PushFont(fonts.mono);
                    ImGui::TextColored(pal.text_muted, "%s", format_timestamp_short(h.timestamp_ms).c_str());
                    if (fonts.mono) ImGui::PopFont();

                    ImGui::TableSetColumnIndex(1);
                    const char* dlabel = (h.direction == FileTransferDirection::Outgoing) ? "SENT" : "RECV";
                    ImGui::TextColored(
                        h.completed
                            ? (h.direction == FileTransferDirection::Outgoing ? pal.accent_primary : pal.success_emerald)
                            : pal.error_crimson,
                        "%s",
                        h.completed ? dlabel : "FAIL"
                    );

                    ImGui::TableSetColumnIndex(2);
                    ImGui::TextColored(pal.text_secondary, "%s", h.device_name.empty() ? "Device" : h.device_name.c_str());

                    ImGui::TableSetColumnIndex(3);
                    ImGui::TextColored(pal.text_primary, "%s", h.file_name.c_str());
                    if (h.total_bytes > 0) {
                        ImGui::SameLine();
                        if (fonts.mono) ImGui::PushFont(fonts.mono);
                        ImGui::TextColored(pal.text_muted, "(%s)", format_bytes_short(h.total_bytes).c_str());
                        if (fonts.mono) ImGui::PopFont();
                    }
                }
                ImGui::EndTable();
            }
            if (!any_shown) {
                ImGui::Dummy(ImVec2(0.0f, kSpace8));
                ImGui::TextColored(pal.text_muted, "No transfer history recorded yet.");
            }
            ImGui::EndChild();

            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            const float close_w = 100.0f;
            const float rem = ImGui::GetContentRegionAvail().x;
            if (rem > close_w) ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - close_w);
            push_accent_button_colors();
            if (ImGui::Button("Close##HistClose", ImVec2(close_w, 30.0f))) {
                history_modal_open = false;
                ImGui::CloseCurrentPopup();
            }
            pop_button_colors();
            ImGui::EndPopup();
        }
    };

    if (!dev_mode) {
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        const ImGuiWindowFlags tx_flags = (transfers.size() <= 3)
            ? (ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse)
            : ImGuiWindowFlags_None;
        ImGui::BeginChild("TransfersOnlyPage", ImVec2(0.0f, 0.0f), true, tx_flags);
        ImGui::PopStyleVar();
        render_transfers_section();
        ImGui::EndChild();
        render_history_modal();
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
        ImGui::BeginChild("DiagnosticsPane", ImVec2(0.0f, 0.0f), true, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse);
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
    render_history_modal();
}

void render_settings_page(
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("SettingsPage", ImVec2(0.0f, 0.0f), true, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse);
    ImGui::PopStyleVar();

    render_icon_heading(
        IconKind::Settings,
        "Settings",
        fonts.sans_title ? fonts.sans_title : fonts.sans_bold,
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::TextColored(pal.text_secondary, "Choose how NethrLink runs in the background, shares your clipboard, and stores preferences.");
    ImGui::Dummy(ImVec2(0.0f, kSpace12));

    // Startup, Tray & Clipboard Preferences
    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild(
        "SettingsBehaviorCard",
        ImVec2(0.0f, 0.0f),
        ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Clipboard,
        "Window, Tray & Clipboard",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    if (ImGui::Checkbox("Keep running in the tray when closed", &config.minimize_to_tray)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (ImGui::Checkbox("Start hidden in the tray", &config.start_minimized)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (ImGui::Checkbox("Share copied text between PC and Android", &config.clipboard_sync)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    // Developer Mode Gate (default OFF)
    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild(
        "SettingsDevModeCard",
        ImVec2(0.0f, 0.0f),
        ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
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
        "Turn this on to view technical USB details and session logs."
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    if (ImGui::Checkbox("Enable Developer Mode", &config.dev_mode)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (config.dev_mode) {
        if (ImGui::Checkbox("Include detailed troubleshooting logs", &config.verbose_diagnostics)) {
            if (actions.on_save_prefs) actions.on_save_prefs();
        }
        ImGui::Dummy(ImVec2(0.0f, kSpace4));
        push_accent_button_colors();
        if (icon_button("##DevOpenDiagBtn", IconKind::DevCode, "Open Logs", ImVec2(0.0f, 32.0f), false, fonts.sans_bold_sm)) {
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
    ImGui::BeginChild(
        "SettingsResetCard",
        ImVec2(0.0f, 0.0f),
        ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Shield,
        "Setup & Reset",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::TextColored(pal.text_secondary, "All preferences and screen layouts are saved only on this computer.");
    ImGui::Dummy(ImVec2(0.0f, kSpace8));
    if (icon_button("##SettingsSetupBtn", IconKind::Help, "Open Setup Guide", ImVec2(174.0f, 34.0f), false, fonts.sans_semibold)) {
        config.show_onboarding_modal = true;
    }
    ImGui::SameLine(0.0f, kSpace8);
    push_danger_button_colors();
    if (icon_button("##SettingsResetBtn", IconKind::Trash, "Reset Settings", ImVec2(168.0f, 34.0f), false, fonts.sans_bold_sm)) {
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
    (void)adb_available;
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild("AboutHelpPage", ImVec2(0.0f, 0.0f), true, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse);
    ImGui::PopStyleVar();

    const ImVec2 logo_pos = ImGui::GetCursorScreenPos();
    draw_nethrlink_brand_mark(ImGui::GetWindowDrawList(), logo_pos, 46.0f, true);
    ImGui::Dummy(ImVec2(46.0f, 46.0f));
    ImGui::SameLine(0.0f, kSpace12);
    ImGui::BeginGroup();
    ImGui::PushFont(fonts.sans_title ? fonts.sans_title : fonts.sans_bold);
    ImGui::TextColored(pal.text_primary, "About NethrLink %s", kAppVersion);
    ImGui::PopFont();
    ImGui::TextColored(pal.text_secondary, "Use your PC mouse, keyboard, clipboard, and files on Android over a wired USB cable.");
    ImGui::EndGroup();
    ImGui::Dummy(ImVec2(0.0f, kSpace12));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild(
        "AboutUsbGuideCard",
        ImVec2(0.0f, 0.0f),
        ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Usb,
        "Quick USB Setup",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.accent_primary,
        pal.text_primary
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    ImGui::TextWrapped(
        "1. Turn on USB debugging in your Android Developer options and tap Allow when plugged in.\n"
        "2. In the NethrLink Android app, grant Display over other apps and turn on NethrLink Input Service.\n"
        "3. On Android 13 or newer, if the Input Service is locked, open App Info -> top-right menu -> Allow restricted settings."
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace8));
    if (icon_button("##AboutQrBtn", IconKind::QrCode, "Android App QR", ImVec2(176.0f, 34.0f), false, fonts.sans_semibold)) {
        config.show_releases_qr_modal = true;
    }
    ImGui::SameLine(0.0f, kSpace8);
    if (icon_button("##AboutCopyUrlBtn", IconKind::Copy, "Copy Releases Link", ImVec2(182.0f, 34.0f), false, fonts.sans_semibold)) {
        if (actions.on_copy_releases_url) actions.on_copy_releases_url();
    }
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
    ImGui::BeginChild(
        "AboutLicensesCard",
        ImVec2(0.0f, 0.0f),
        ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
        ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
    );
    ImGui::PopStyleVar();
    render_icon_heading(
        IconKind::Info,
        "Maintainer & Open Source",
        fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(),
        pal.text_secondary,
        pal.text_primary
    );
    ImGui::Dummy(ImVec2(0.0f, kSpace4));
    ImGui::TextWrapped(
        "Maintainer: ajaycarlos\n"
        "Source: https://github.com/ajaycarlos/NethrLink\n"
        "Open-source libraries: SDL2, Dear ImGui, Nayuki QR Code generator, Jetpack Compose, ZXing, Plus Jakarta Sans & JetBrains Mono."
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
    ImGui::BeginChild("PrivacyPolicyPage", ImVec2(0.0f, 0.0f), true, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse);
    ImGui::PopStyleVar();

    render_icon_heading(
        IconKind::Privacy,
        "Privacy Policy",
        fonts.sans_title ? fonts.sans_title : fonts.sans_bold,
        pal.success_emerald,
        pal.text_primary
    );
    if (fonts.sans_semibold) ImGui::PushFont(fonts.sans_semibold);
    ImGui::TextColored(pal.success_emerald, "Wired USB only  ·  No cloud servers  ·  No ads or tracking");
    if (fonts.sans_semibold) ImGui::PopFont();
    if (!copy_feedback.empty()) {
        ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
    }
    ImGui::Dummy(ImVec2(0.0f, kSpace8));

    auto policy_section = [&](const char* id, IconKind icon, const char* title, const char* body) {
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
        ImGui::BeginChild(
            id,
            ImVec2(0.0f, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
        );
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
        "1. Direct USB Connection Only",
        "NethrLink talks only over your wired USB cable. It never connects to cloud servers, requires accounts, shows ads, or tracks your activity."
    );
    policy_section(
        "PrivSec2", IconKind::Shield,
        "2. Input & Screen Permissions",
        "Mouse and keyboard input are sent to Android only while your cursor is on that device. Press Ctrl+Alt+Shift+Esc anytime to return control to your PC. Screen contents and passwords are never saved or uploaded."
    );
    policy_section(
        "PrivSec3", IconKind::Folder,
        "3. Files & Saved Settings",
        "Shared text and files stay strictly between your computer and Android Downloads folder. App settings and screen positions are saved only on your computer and can be reset anytime in Settings."
    );
    policy_section(
        "PrivSec4", IconKind::Info,
        "4. Contact",
        "Maintainer: ajaycarlos  ·  https://github.com/ajaycarlos/NethrLink"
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
        ImGui::OpenPopup("USB Guide");
    }

    ImVec2 center = ImGui::GetMainViewport()->GetCenter();
    ImGui::SetNextWindowPos(center, ImGuiCond_Appearing, ImVec2(0.5f, 0.5f));
    ImGui::SetNextWindowSize(ImVec2(540, 0), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("USB Guide", &open, ImGuiWindowFlags_AlwaysAutoResize | ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse)) {
        const LiveBridgeStatus live = resolve_live_bridge_status(adb_available, devices, pal);
        char heading_buf[64]{};
        std::snprintf(heading_buf, sizeof(heading_buf), "USB Status: %s", live.label);
        render_icon_heading(
            IconKind::Usb,
            heading_buf,
            fonts.mono_bold ? fonts.mono_bold : fonts.mono,
            live.dot_col,
            live.text_col
        );
        if (!adb_available) {
            ImGui::TextColored(pal.error_crimson, "Android USB tool not found on this computer.");
        }

        ImGui::Dummy(ImVec2(0.0f, kSpace8));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
        ImGui::BeginChild(
            "UsbStepsCard",
            ImVec2(508.0f, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
        );
        ImGui::PopStyleVar();
        ImGui::TextWrapped(
            "1. On Android, open Settings -> About phone or tablet and tap Build number 7 times.\n\n"
            "2. Open Developer options and turn on USB debugging.\n\n"
            "3. Plug in your USB cable, choose File Transfer if asked, and tap Allow on the prompt."
        );
        ImGui::EndChild();
        ImGui::PopStyleColor();

        if (!devices.empty()) {
            ImGui::Dummy(ImVec2(0.0f, kSpace8));
            for (const auto& d : devices) {
                if (d.transport != TransportType::UsbAdb) continue;
                if (d.connected) {
                    ImGui::TextColored(pal.success_emerald, "- %s: CONNECTED", d.name.c_str());
                } else if (d.connecting) {
                    ImGui::TextColored(pal.warning_amber, "- %s: CONNECTING", d.name.c_str());
                } else if (d.adb_status == AdbDeviceStatus::Unauthorized) {
                    ImGui::TextColored(pal.warning_amber, "- %s: Tap Allow on your Android screen", d.name.c_str());
                } else if (d.adb_status == AdbDeviceStatus::NoPermissions || d.adb_status == AdbDeviceStatus::Offline) {
                    ImGui::TextColored(pal.error_crimson, "- %s: ERROR (%s)", d.name.c_str(), d.status_message.c_str());
                } else {
                    ImGui::TextColored(pal.text_secondary, "- %s: DISCONNECTED (click Connect on Workspace)", d.name.c_str());
                }
            }
        }

        ImGui::Dummy(ImVec2(0.0f, kSpace12));
        if (icon_button("##ModalRescanUsbBtn", IconKind::Refresh, "Rescan USB", ImVec2(158, 34), false, fonts.sans_semibold)) {
            if (actions.on_refresh_adb) actions.on_refresh_adb();
        }
        ImGui::SameLine(0.0f, kSpace8);
        push_accent_button_colors();
        if (icon_button("##ModalUsbDoneBtn", IconKind::CheckCircle, "Done", ImVec2(342, 34), false, fonts.sans_bold_sm)) {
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
    ImGui::SetNextWindowSize(ImVec2(480, 0), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("Install NethrLink on Android", &open, ImGuiWindowFlags_AlwaysAutoResize | ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse)) {
        ImGui::PushTextWrapPos(ImGui::GetCursorPosX() + 448.0f);
        ImGui::TextWrapped(
            "Scan this QR code with your phone or tablet camera to download the Android app."
        );
        ImGui::PopTextWrapPos();
        ImGui::Dummy(ImVec2(0.0f, kSpace8));

        float qr_size = 216.0f;
        float avail_w = 448.0f;
        ImVec2 cursor = ImGui::GetCursorScreenPos();
        ImVec2 qr_pos(cursor.x + (avail_w - qr_size) * 0.5f, cursor.y);
        draw_qr_code(ImGui::GetWindowDrawList(), qr_pos, qr_size, kGithubReleasesUrl);
        ImGui::Dummy(ImVec2(avail_w, qr_size + kSpace12));

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace8));
        ImGui::BeginChild(
            "ReleasesUrlBox",
            ImVec2(avail_w, 0.0f),
            ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
            ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
        );
        ImGui::PopStyleVar();
        if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
        ImGui::TextColored(pal.success_emerald, "%s", kGithubReleasesDisplay);
        if (fonts.mono_bold) ImGui::PopFont();
        ImGui::EndChild();
        ImGui::PopStyleColor();

        if (!copy_feedback.empty()) {
            ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
        } else {
            ImGui::Dummy(ImVec2(0.0f, kSpace8));
        }

        if (icon_button("##QrCopyLinkBtn", IconKind::Copy, "Copy Link", ImVec2(170, 34), false, fonts.sans_semibold)) {
            if (actions.on_copy_releases_url) actions.on_copy_releases_url();
        }
        ImGui::SameLine(0.0f, kSpace8);
        push_accent_button_colors();
        if (icon_button("##QrDoneBtn", IconKind::CheckCircle, "Done", ImVec2(270, 34), false, fonts.sans_bold_sm)) {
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
    ImGui::SetNextWindowSize(ImVec2(600, 584), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("Welcome to NethrLink", &open, ImGuiWindowFlags_NoResize | ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse)) {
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

        ImGui::BeginChild("OnboardingBody", ImVec2(0, 404), false, ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse);

        if (step == 0) {
            const ImVec2 mark_pos = ImGui::GetCursorScreenPos();
            draw_nethrlink_brand_mark(ImGui::GetWindowDrawList(), mark_pos, 44.0f, true);
            ImGui::Dummy(ImVec2(44.0f, 44.0f));
            ImGui::SameLine(0.0f, kSpace12);
            ImGui::BeginGroup();
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(pal.text_primary, "Control Android from Your PC");
            ImGui::PopFont();
            ImGui::TextColored(pal.text_secondary, "Use one mouse, keyboard, and clipboard over a wired USB cable.");
            ImGui::EndGroup();
            ImGui::Dummy(ImVec2(0.0f, kSpace12));

            auto info_card = [&](const char* id, IconKind icon, const ImVec4& accent, const char* title, const char* desc) {
                ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
                ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace12));
                ImGui::BeginChild(
                    id,
                    ImVec2(0, 0),
                    ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
                    ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
                );
                ImGui::PopStyleVar();
                render_icon_heading(icon, title, fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont(), accent, pal.text_primary);
                ImGui::TextWrapped("%s", desc);
                ImGui::EndChild();
                ImGui::PopStyleColor();
                ImGui::Dummy(ImVec2(0.0f, kSpace4));
            };

            info_card(
                "ObCard1", IconKind::Displays, pal.accent_primary,
                "Quick Screen Alignment",
                "Pick Left, Right, Top, or Bottom to match where your Android sits beside your monitor."
            );
            info_card(
                "ObCard2", IconKind::Usb, pal.success_emerald,
                "Fast Wired USB",
                "Connect over USB with USB debugging on for low-latency pointer and keyboard control."
            );
            info_card(
                "ObCard3", IconKind::Transfers, pal.accent_primary,
                "Shared Clipboard & Files",
                "Sync copied text automatically or drop files directly onto a connected device."
            );
        } else if (step == 1) {
            render_icon_heading(IconKind::QrCode, "Get the Android App", fonts.sans_title ? fonts.sans_title : ImGui::GetFont(), pal.accent_primary, pal.text_primary);
            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            ImGui::TextWrapped("Scan this QR code with your Android camera to download the companion app.");
            ImGui::Dummy(ImVec2(0.0f, kSpace8));

            float qr_size = 184.0f;
            float avail_w = ImGui::GetContentRegionAvail().x;
            ImVec2 cursor = ImGui::GetCursorScreenPos();
            ImVec2 qr_pos(cursor.x + (avail_w - qr_size) * 0.5f, cursor.y);
            draw_qr_code(ImGui::GetWindowDrawList(), qr_pos, qr_size, kGithubReleasesUrl);
            ImGui::Dummy(ImVec2(avail_w, qr_size + kSpace12));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace12, kSpace8));
            ImGui::BeginChild(
                "ObRelUrl",
                ImVec2(0, 0),
                ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
                ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
            );
            ImGui::PopStyleVar();
            if (fonts.mono_bold) ImGui::PushFont(fonts.mono_bold);
            ImGui::TextColored(pal.success_emerald, "%s", kGithubReleasesDisplay);
            if (fonts.mono_bold) ImGui::PopFont();
            ImGui::EndChild();
            ImGui::PopStyleColor();

            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            if (icon_button("##ObCopyUrlBtn", IconKind::Copy, "Copy Link", ImVec2(148, 34), false, fonts.sans_semibold)) {
                if (actions.on_copy_releases_url) actions.on_copy_releases_url();
            }
            if (!copy_feedback.empty()) {
                ImGui::SameLine(0.0f, kSpace8);
                ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
            }
        } else if (step == 2) {
            render_icon_heading(IconKind::Usb, "Plug In Over USB", fonts.sans_title ? fonts.sans_title : ImGui::GetFont(), pal.success_emerald, pal.text_primary);
            ImGui::Dummy(ImVec2(0.0f, kSpace8));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
            ImGui::BeginChild(
                "ObUsbCard",
                ImVec2(0, 0),
                ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
                ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
            );
            ImGui::PopStyleVar();
            if (fonts.sans_bold) ImGui::PushFont(fonts.sans_bold);
            ImGui::TextColored(pal.success_emerald, "Wired USB Connection");
            if (fonts.sans_bold) ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, kSpace4));
            ImGui::TextWrapped(
                "Turn on USB debugging in Android Developer options, plug in your USB cable, tap Allow, and click Connect on Workspace."
            );
            ImGui::Dummy(ImVec2(0.0f, kSpace8));
            ImGui::TextColored(
                adb_available ? pal.success_emerald : pal.error_crimson,
                "USB Debug Tool: %s",
                adb_available ? "INSTALLED" : "MISSING - install Android Platform Tools"
            );
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            render_icon_heading(IconKind::DragMove, "Arrange & Move Between Screens", fonts.sans_title ? fonts.sans_title : ImGui::GetFont(), pal.accent_primary, pal.text_primary);
            ImGui::Dummy(ImVec2(0.0f, kSpace8));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(kSpace16, kSpace16));
            ImGui::BeginChild(
                "ObCanvasCard",
                ImVec2(0, 0),
                ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY,
                ImGuiWindowFlags_NoScrollbar | ImGuiWindowFlags_NoScrollWithMouse
            );
            ImGui::PopStyleVar();
            ImGui::TextWrapped(
                "1. After your device connects, choose Left, Right, Top, or Bottom to align it.\n\n"
                "2. Open Displays anytime to fine-tune positions or crossing edges.\n\n"
                "3. Move your cursor off an enabled edge to control Android, or press Ctrl+Alt+Shift+Esc anytime to return to your PC."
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
