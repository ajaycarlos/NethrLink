#include "ui/theme.hpp"

#include <algorithm>
#include <cstdio>

namespace nethrlink::desktop::ui {

namespace {

void push_accent_button_colors() {
    const auto& pal = current_palette();
    ImGui::PushStyleColor(ImGuiCol_Button, pal.accent_primary);
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.accent_hover);
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.accent_active);
    ImGui::PushStyleColor(ImGuiCol_Text, ImVec4(1.0f, 1.0f, 1.0f, 1.0f));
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
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.error_crimson);
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.danger_btn_active);
    ImGui::PushStyleColor(ImGuiCol_Text, ImVec4(1.0f, 1.0f, 1.0f, 1.0f));
}

void pop_button_colors() {
    ImGui::PopStyleColor(4);
}

struct NavItemDef {
    DesktopPage page;
    const char* label;
    const char* short_label;
};

constexpr NavItemDef kNavItems[] = {
    {DesktopPage::Bridge,    "Bridge / Home",         "Bridge"},
    {DesktopPage::Displays,  "Displays",              "Displays"},
    {DesktopPage::Input,     "Input & Gestures",      "Input"},
    {DesktopPage::Transfers, "Transfers & Logs",      "Transfers"},
    {DesktopPage::Settings,  "Settings",              "Settings"},
    {DesktopPage::About,     "About & Help",          "About"},
    {DesktopPage::Privacy,   "Privacy Policy",        "Privacy"},
};

} // namespace

void render_top_header_bar(
    const WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(14.0f, 10.0f));
    ImGui::BeginChild("TopHeaderBar", ImVec2(0.0f, 50.0f), true, ImGuiWindowFlags_NoScrollbar);

    ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
    ImGui::TextColored(pal.text_primary, "NethrLink");
    ImGui::PopFont();

    const float win_w = ImGui::GetWindowWidth();
    const bool compact = win_w < 960.0f;
    if (!compact) {
        ImGui::SameLine();
        ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
    }
    if (state_machine.owner() == ControlOwner::RemoteAndroid) {
        if (compact) ImGui::SameLine();
        const auto* active = workspace.find_screen(state_machine.active_screen_id());
        const std::string label = active ? active->name : state_machine.active_screen_id();
        ImGui::TextColored(pal.accent_primary, "  Active: %s", label.c_str());
        ImGui::SameLine();
        push_danger_button_colors();
        if (ImGui::SmallButton("Return to PC (Ctrl+Alt+Shift+Esc)")) {
            if (actions.on_panic_reclaim) actions.on_panic_reclaim();
        }
        pop_button_colors();
    } else if (!compact) {
        ImGui::TextColored(pal.text_secondary, "  v%s  ·  Wired USB Bridge", kAppVersion);
    }

    const float avail_w = ImGui::GetContentRegionAvail().x;
    const float toolbar_w = compact ? 378.0f : 528.0f;
    if (avail_w > toolbar_w) {
        ImGui::SameLine(ImGui::GetCursorPosX() + avail_w - toolbar_w);
    } else {
        ImGui::SameLine();
    }

    if (!compact) {
        char theme_btn[32]{};
        std::snprintf(theme_btn, sizeof(theme_btn), "Theme: %s", theme_mode_label(config.theme_mode));
        if (ImGui::Button(theme_btn, ImVec2(114.0f, 30.0f))) {
            ThemeMode next = ThemeMode::Dark;
            if (config.theme_mode == ThemeMode::Dark) next = ThemeMode::Light;
            else if (config.theme_mode == ThemeMode::Light) next = ThemeMode::System;
            if (actions.on_theme_changed) actions.on_theme_changed(next);
        }
        ImGui::SameLine();
    } else {
        char theme_btn[24]{};
        std::snprintf(theme_btn, sizeof(theme_btn), "%s", theme_mode_label(config.theme_mode));
        if (ImGui::Button(theme_btn, ImVec2(66.0f, 30.0f))) {
            ThemeMode next = ThemeMode::Dark;
            if (config.theme_mode == ThemeMode::Dark) next = ThemeMode::Light;
            else if (config.theme_mode == ThemeMode::Light) next = ThemeMode::System;
            if (actions.on_theme_changed) actions.on_theme_changed(next);
        }
        ImGui::SameLine();
    }

    push_accent_button_colors();
    if (ImGui::Button("USB Guide", ImVec2(compact ? 82.0f : 96.0f, 30.0f))) {
        config.show_usb_assistant = true;
    }
    pop_button_colors();

    ImGui::SameLine();
    if (ImGui::Button(compact ? "Android QR" : "Get Android App", ImVec2(compact ? 86.0f : 124.0f, 30.0f))) {
        config.show_releases_qr_modal = true;
    }

    ImGui::SameLine();
    if (ImGui::Button(compact ? "Setup" : "Setup Guide", ImVec2(compact ? 58.0f : 92.0f, 30.0f))) {
        config.show_onboarding_modal = true;
    }

    ImGui::SameLine();
    if (ImGui::Button("Quit", ImVec2(50.0f, 30.0f))) {
        if (actions.on_quit_app) actions.on_quit_app();
    }

    ImGui::EndChild();
    ImGui::PopStyleVar();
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

    if (compact_layout) {
        ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(8.0f, 6.0f));
        ImGui::BeginChild("CompactNavTabs", ImVec2(0.0f, 44.0f), true, ImGuiWindowFlags_HorizontalScrollbar);
        for (const auto& item : kNavItems) {
            const bool selected = (config.active_page == item.page);
            if (selected) push_accent_button_colors();
            if (ImGui::Button(item.short_label, ImVec2(0.0f, 28.0f))) {
                config.active_page = item.page;
            }
            if (selected) pop_button_colors();
            ImGui::SameLine();
        }
        ImGui::EndChild();
        ImGui::PopStyleVar();
        return;
    }

    ImGui::BeginChild("NavigationRail", ImVec2(196.0f, 0.0f), true);
    ImGui::PushFont(fonts.sans_small ? fonts.sans_small : ImGui::GetFont());
    ImGui::TextColored(pal.text_muted, "NAVIGATION");
    ImGui::PopFont();
    ImGui::Dummy(ImVec2(0.0f, 4.0f));

    for (const auto& item : kNavItems) {
        const bool selected = (config.active_page == item.page);
        if (selected) {
            push_accent_button_colors();
        } else {
            ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.0f, 0.0f, 0.0f, 0.0f));
            ImGui::PushStyleColor(ImGuiCol_ButtonHovered, pal.surface_2);
            ImGui::PushStyleColor(ImGuiCol_ButtonActive, pal.surface_3);
            ImGui::PushStyleColor(ImGuiCol_Text, pal.text_primary);
        }
        ImGui::PushStyleVar(ImGuiStyleVar_ButtonTextAlign, ImVec2(0.0f, 0.5f));
        if (ImGui::Button(item.label, ImVec2(-1.0f, 34.0f))) {
            config.active_page = item.page;
        }
        ImGui::PopStyleVar();
        pop_button_colors();
    }

    const float footer_space = ImGui::GetContentRegionAvail().y;
    if (footer_space > 120.0f) {
        ImGui::Dummy(ImVec2(0.0f, footer_space - 112.0f));
    } else {
        ImGui::Dummy(ImVec2(0.0f, 10.0f));
    }

    ImGui::Separator();
    ImGui::Dummy(ImVec2(0.0f, 4.0f));
    ImGui::TextColored(connected_count > 0 ? pal.success_emerald : pal.text_secondary, "%d USB device(s) linked", connected_count);
    ImGui::TextColored(pal.text_muted, "Theme: %s", theme_mode_label(config.theme_mode));
    if (ImGui::SmallButton("Rescan USB")) {
        if (actions.on_refresh_adb) actions.on_refresh_adb();
    }
    ImGui::EndChild();
}

void render_bridge_page(
    const std::vector<ManagedDevice>& devices,
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    std::string& selected_screen_id,
    AppConfig& config,
    bool adb_available,
    const UiFonts& fonts,
    const UiActions& actions,
    size_t copied_files_count
) {
    const auto& pal = current_palette();
    const bool two_col = ImGui::GetContentRegionAvail().x >= 820.0f;

    auto render_devices_pane = [&]() {
        ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
        ImGui::TextColored(pal.text_primary, "USB / ADB Devices (%zu)", devices.size());
        ImGui::PopFont();
        ImGui::SameLine();
        {
            float rem = ImGui::GetContentRegionAvail().x;
            if (rem > 96.0f) ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - 96.0f);
        }
        if (ImGui::SmallButton("Rescan USB")) {
            if (actions.on_refresh_adb) actions.on_refresh_adb();
        }

        if (!adb_available) {
            ImGui::TextColored(pal.warning_amber, "ADB binary not found — install Android Platform Tools.");
        }
        ImGui::Dummy(ImVec2(0.0f, 4.0f));

        if (devices.empty()) {
            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::BeginChild("EmptyDevicesBox", ImVec2(0.0f, 152.0f), true);
            ImGui::TextColored(pal.text_primary, "No USB devices detected");
            ImGui::Dummy(ImVec2(0.0f, 4.0f));
            ImGui::TextWrapped(
                "1. Enable USB Debugging in Android Developer options.\n"
                "2. Connect a data-capable USB cable and accept the RSA prompt.\n"
                "3. Keep NethrLink open on Android and click Connect once detected."
            );
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            for (const auto& dev : devices) {
                ImGui::PushID(dev.id.c_str());
                ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
                ImGui::BeginChild("DevCard", ImVec2(0.0f, 132.0f), true);

                ImGui::TextColored(pal.text_primary, "%s", dev.name.c_str());
                ImGui::SameLine();
                if (fonts.mono) ImGui::PushFont(fonts.mono);
                ImGui::TextColored(pal.text_muted, "USB");

                if (dev.connected) {
                    ImGui::TextColored(pal.success_emerald, "Connected  ·  %.1f ms  ·  %u%%", dev.latency_ms, dev.battery_pct);
                } else if (dev.transport == TransportType::UsbAdb && dev.adb_status == AdbDeviceStatus::Unauthorized) {
                    ImGui::TextColored(pal.warning_amber, "Authorize USB debugging on Android device");
                } else {
                    ImGui::TextColored(pal.text_secondary, "%s", dev.status_message.empty() ? "Ready to connect" : dev.status_message.c_str());
                }

                ImGui::TextColored(pal.text_muted, "%dx%d  ·  %d dpi", dev.width_px, dev.height_px, dev.density_dpi);
                if (fonts.mono) ImGui::PopFont();

                ImGui::Dummy(ImVec2(0.0f, 2.0f));
                if (dev.connected) {
                    push_danger_button_colors();
                    if (ImGui::Button("Disconnect", ImVec2(102.0f, 0.0f))) {
                        if (actions.on_disconnect_device) actions.on_disconnect_device(dev.id);
                    }
                    pop_button_colors();
                    ImGui::SameLine();
                    if (ImGui::Button("Rotate", ImVec2(72.0f, 0.0f))) {
                        if (actions.on_rotate_device) actions.on_rotate_device(dev.id);
                    }
                    ImGui::SameLine();
                    if (copied_files_count > 0) {
                        char paste_lbl[48]{};
                        std::snprintf(paste_lbl, sizeof(paste_lbl), "Paste (%zu)", copied_files_count);
                        push_accent_button_colors();
                        if (ImGui::Button(paste_lbl, ImVec2(-1.0f, 0.0f))) {
                            if (actions.on_paste_copied_files) actions.on_paste_copied_files(dev.id);
                        }
                        pop_button_colors();
                    } else {
                        if (ImGui::Button("Inspect", ImVec2(-1.0f, 0.0f))) {
                            selected_screen_id = dev.id;
                            config.active_page = DesktopPage::Displays;
                        }
                    }
                } else {
                    bool can_connect = !(dev.transport == TransportType::UsbAdb && dev.adb_status != AdbDeviceStatus::Ready) && !dev.connecting;
                    if (!can_connect) ImGui::BeginDisabled();
                    push_success_button_colors();
                    if (ImGui::Button(dev.connecting ? "Connecting..." : "Connect", ImVec2(-1.0f, 0.0f))) {
                        if (actions.on_connect_device) actions.on_connect_device(dev.id);
                    }
                    pop_button_colors();
                    if (!can_connect) ImGui::EndDisabled();
                }

                ImGui::EndChild();
                ImGui::PopStyleColor();
                ImGui::PopID();
            }
        }
    };

    auto render_readiness_pane = [&]() {
        ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
        ImGui::TextColored(pal.text_primary, "Bridge Readiness & Control");
        ImGui::PopFont();
        ImGui::Dummy(ImVec2(0.0f, 4.0f));

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::BeginChild("BridgeSummaryCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
        ImGui::TextColored(
            adb_available ? pal.success_emerald : pal.warning_amber,
            "ADB Transport: %s",
            adb_available ? "Available (127.0.0.1 loopback forwarding)" : "Not detected in PATH"
        );
        ImGui::TextColored(
            state_machine.owner() == ControlOwner::RemoteAndroid ? pal.accent_primary : pal.text_secondary,
            "Active Input Owner: %s",
            state_machine.owner() == ControlOwner::RemoteAndroid ? "Remote Android" : "Host PC"
        );
        ImGui::TextColored(pal.text_secondary, "Configured Screens: %zu", workspace.screens().size());
        ImGui::TextColored(pal.text_muted, "Emergency Reclaim: Ctrl+Alt+Shift+Esc");
        ImGui::Dummy(ImVec2(0.0f, 6.0f));
        push_accent_button_colors();
        if (ImGui::Button("Open Display Arrangement", ImVec2(210.0f, 30.0f))) {
            config.active_page = DesktopPage::Displays;
        }
        pop_button_colors();
        ImGui::SameLine();
        if (ImGui::Button("Diagnostics & Logs", ImVec2(160.0f, 30.0f))) {
            config.active_page = DesktopPage::Transfers;
        }
        ImGui::EndChild();
        ImGui::PopStyleColor();

        ImGui::Dummy(ImVec2(0.0f, 6.0f));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::BeginChild("QuickSessionOptions", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
        ImGui::TextColored(pal.text_primary, "Quick Session Controls");
        ImGui::Dummy(ImVec2(0.0f, 2.0f));
        if (ImGui::Checkbox("Sync Clipboard Across USB", &config.clipboard_sync)) {
            if (actions.on_save_prefs) actions.on_save_prefs();
        }
        ImGui::SameLine();
        if (ImGui::Checkbox("Minimize to Tray", &config.minimize_to_tray)) {
            if (actions.on_save_prefs) actions.on_save_prefs();
        }
        if (config.clipboard_sync) {
            if (ImGui::SmallButton("Push Clipboard Now")) {
                if (actions.on_sync_clipboard_now) actions.on_sync_clipboard_now();
            }
            ImGui::SameLine();
        }
        if (ImGui::SmallButton("Privacy Policy")) {
            config.active_page = DesktopPage::Privacy;
        }
        ImGui::EndChild();
        ImGui::PopStyleColor();
    };

    if (two_col) {
        const float col_w = (ImGui::GetContentRegionAvail().x - 12.0f) * 0.5f;
        ImGui::BeginChild("BridgeLeft", ImVec2(col_w, 0.0f), true);
        render_devices_pane();
        ImGui::EndChild();
        ImGui::SameLine();
        ImGui::BeginChild("BridgeRight", ImVec2(0.0f, 0.0f), true);
        render_readiness_pane();
        ImGui::EndChild();
    } else {
        ImGui::BeginChild("BridgeSingle", ImVec2(0.0f, 0.0f), true);
        render_devices_pane();
        ImGui::Dummy(ImVec2(0.0f, 8.0f));
        ImGui::Separator();
        ImGui::Dummy(ImVec2(0.0f, 8.0f));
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
    ImGui::BeginChild("InputGesturesPage", ImVec2(0.0f, 0.0f), true);

    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(pal.text_primary, "Input, Scroll & Gesture Reference");
    ImGui::PopFont();
    ImGui::TextColored(pal.text_secondary, "Mouse, trackpad, navigation-bar gestures, and keyboard chords forwarded over wired USB.");
    ImGui::Dummy(ImVec2(0.0f, 6.0f));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::BeginChild("InputQuickPrefs", ImVec2(0.0f, 76.0f), true);
    if (ImGui::Checkbox("Automatic Clipboard Sync", &config.clipboard_sync)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    ImGui::SameLine();
    if (config.clipboard_sync && ImGui::SmallButton("Push Clipboard Now")) {
        if (actions.on_sync_clipboard_now) actions.on_sync_clipboard_now();
    }
    ImGui::TextColored(pal.text_muted, "Global Emergency Reclaim Hotkey: Ctrl+Alt+Shift+Esc (returns control to PC immediately)");
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, 8.0f));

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
        {"Scroll",    "Mouse Wheel / Trackpad",       "Smooth vertical & horizontal scroll (Shift+Wheel for horizontal)"},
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
            ImGui::TextColored(pal.accent_primary, "%s", r.category);
            ImGui::TableSetColumnIndex(1);
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            ImGui::TextColored(pal.text_primary, "%s", r.input);
            if (fonts.mono) ImGui::PopFont();
            ImGui::TableSetColumnIndex(2);
            ImGui::TextWrapped("%s", r.behavior);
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
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    const bool two_col = ImGui::GetContentRegionAvail().x >= 720.0f;

    auto render_transfers_section = [&]() {
        ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
        ImGui::TextColored(pal.text_primary, "File Transfer Queue");
        ImGui::PopFont();
        ImGui::TextColored(pal.text_secondary, "Drop files onto a connected tile in Displays, or press Ctrl+V on Android.");
        if (copied_files_count > 0) {
            ImGui::TextColored(pal.accent_primary, "%zu copied local file(s) staged for Ctrl+V paste.", copied_files_count);
        }
        ImGui::Dummy(ImVec2(0.0f, 6.0f));

        if (transfers.empty()) {
            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::BeginChild("EmptyTransfersBox", ImVec2(0.0f, 110.0f), true);
            ImGui::TextColored(pal.text_muted, "No file transfers in this session.");
            ImGui::TextWrapped("Incoming files from Android Share -> NethrLink and outgoing file drops appear here with live progress.");
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            for (const auto& t : transfers) {
                ImGui::PushID(static_cast<int>(t.transfer_id) + (t.direction == FileTransferDirection::Incoming ? 100000 : 0));
                ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
                ImGui::BeginChild("TxItem", ImVec2(0.0f, 64.0f), true);
                const char* dir_tag = (t.direction == FileTransferDirection::Outgoing) ? "To" : "From";
                ImGui::TextColored(pal.text_primary, "%s %s: %s", dir_tag, t.device_name.c_str(), t.file_name.c_str());
                float frac = (t.total_bytes > 0)
                    ? static_cast<float>(t.bytes_transferred) / static_cast<float>(t.total_bytes)
                    : (t.completed ? 1.0f : 0.0f);
                if (t.completed) {
                    ImGui::TextColored(pal.success_emerald, "%s", t.message.c_str());
                } else if (t.failed) {
                    ImGui::TextColored(pal.error_crimson, "%s", t.message.c_str());
                } else {
                    ImGui::ProgressBar(frac, ImVec2(-74.0f, 14.0f));
                    ImGui::SameLine();
                    if (ImGui::SmallButton("Cancel")) {
                        if (actions.on_cancel_transfer) actions.on_cancel_transfer(t.device_id, t.transfer_id);
                    }
                }
                ImGui::EndChild();
                ImGui::PopStyleColor();
                ImGui::PopID();
            }
        }
    };

    auto render_diagnostics_section = [&]() {
        ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
        ImGui::TextColored(pal.text_primary, "ADB & Daemon Diagnostics");
        ImGui::PopFont();
        ImGui::SameLine();
        if (ImGui::SmallButton("Rescan ADB")) {
            if (actions.on_refresh_adb) actions.on_refresh_adb();
        }
        ImGui::Dummy(ImVec2(0.0f, 4.0f));

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::BeginChild("DiagMetricsCard", ImVec2(0.0f, 118.0f), true);
        if (fonts.mono) ImGui::PushFont(fonts.mono);
        ImGui::TextColored(diag.adb_available ? pal.success_emerald : pal.warning_amber, "ADB Binary: %s", diag.adb_available ? "READY" : "NOT FOUND");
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

        ImGui::Dummy(ImVec2(0.0f, 6.0f));
        ImGui::TextColored(pal.text_primary, "Session Log (%zu lines)", diag.logs.size());
        ImGui::SameLine();
        if (ImGui::SmallButton("Copy Logs")) {
            if (actions.on_copy_diagnostics_logs) actions.on_copy_diagnostics_logs();
        }
        ImGui::SameLine();
        if (ImGui::SmallButton("Clear")) {
            if (actions.on_clear_diagnostics_logs) actions.on_clear_diagnostics_logs();
        }
        if (!log_copy_feedback.empty()) {
            ImGui::SameLine();
            ImGui::TextColored(pal.success_emerald, "%s", log_copy_feedback.c_str());
        }

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.canvas_bg);
        ImGui::BeginChild("DiagLogBox", ImVec2(0.0f, 0.0f), true);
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

    if (two_col) {
        const float left_w = std::max(300.0f, ImGui::GetContentRegionAvail().x * 0.44f);
        ImGui::BeginChild("TransfersPane", ImVec2(left_w, 0.0f), true);
        render_transfers_section();
        ImGui::EndChild();
        ImGui::SameLine();
        ImGui::BeginChild("DiagnosticsPane", ImVec2(0.0f, 0.0f), true);
        render_diagnostics_section();
        ImGui::EndChild();
    } else {
        ImGui::BeginChild("TransfersDiagSingle", ImVec2(0.0f, 0.0f), true);
        render_transfers_section();
        ImGui::Dummy(ImVec2(0.0f, 8.0f));
        ImGui::Separator();
        ImGui::Dummy(ImVec2(0.0f, 8.0f));
        render_diagnostics_section();
        ImGui::EndChild();
    }
}

void render_settings_page(
    AppConfig& config,
    bool system_is_dark,
    const UiFonts& fonts,
    const UiActions& actions
) {
    const auto& pal = current_palette();
    ImGui::BeginChild("SettingsPage", ImVec2(0.0f, 0.0f), true);

    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(pal.text_primary, "Settings");
    ImGui::PopFont();
    ImGui::TextColored(pal.text_secondary, "Appearance, tray lifecycle, clipboard behavior, and local diagnostics.");
    ImGui::Dummy(ImVec2(0.0f, 8.0f));

    // Appearance / Theme Mode
    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::BeginChild("SettingsThemeCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::TextColored(pal.text_primary, "Appearance Theme");
    ImGui::TextColored(pal.text_secondary, "Obsidian Desk Dark is the default. System follows your OS theme (%s).", system_is_dark ? "Dark" : "Light");
    ImGui::Dummy(ImVec2(0.0f, 4.0f));

    auto theme_button = [&](ThemeMode mode, const char* label) {
        const bool selected = (config.theme_mode == mode);
        if (selected) push_accent_button_colors();
        if (ImGui::Button(label, ImVec2(110.0f, 32.0f))) {
            if (actions.on_theme_changed) actions.on_theme_changed(mode);
        }
        if (selected) pop_button_colors();
    };
    theme_button(ThemeMode::Dark, "Dark");
    ImGui::SameLine();
    theme_button(ThemeMode::Light, "Light");
    ImGui::SameLine();
    theme_button(ThemeMode::System, "System");
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, 8.0f));

    // Startup, Tray & Transport Preferences
    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::BeginChild("SettingsBehaviorCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::TextColored(pal.text_primary, "Startup, Tray & Input Policy");
    ImGui::Dummy(ImVec2(0.0f, 4.0f));
    if (ImGui::Checkbox("Minimize to System Tray on Window Close", &config.minimize_to_tray)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (ImGui::Checkbox("Start Minimized on Next Launch (--minimized)", &config.start_minimized)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (ImGui::Checkbox("Sync Clipboard Text with Connected Android Devices", &config.clipboard_sync)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    if (ImGui::Checkbox("Verbose Diagnostics Logging (Local Memory Ring + stderr)", &config.verbose_diagnostics)) {
        if (actions.on_save_prefs) actions.on_save_prefs();
    }
    ImGui::TextColored(pal.text_muted, "Android pointer overlay fallback policy (Accessibility vs. Overlay) is configured in NethrLink Android Settings.");
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, 8.0f));

    // Local Data & Actions
    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::BeginChild("SettingsResetCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::TextColored(pal.text_primary, "Local Configuration & Maintenance");
    ImGui::TextColored(pal.text_secondary, "All preferences and screen layouts are stored locally on your machine.");
    ImGui::Dummy(ImVec2(0.0f, 4.0f));
    if (ImGui::Button("Open Setup Guide", ImVec2(150.0f, 30.0f))) {
        config.show_onboarding_modal = true;
    }
    ImGui::SameLine();
    if (ImGui::Button("View Privacy Policy", ImVec2(160.0f, 30.0f))) {
        config.active_page = DesktopPage::Privacy;
    }
    ImGui::SameLine();
    push_danger_button_colors();
    if (ImGui::Button("Reset Local Preferences", ImVec2(180.0f, 30.0f))) {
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
    ImGui::BeginChild("AboutHelpPage", ImVec2(0.0f, 0.0f), true);

    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(pal.text_primary, "About NethrLink  v%s", kAppVersion);
    ImGui::PopFont();
    ImGui::TextColored(pal.text_secondary, "Wired-only USB (ADB) cursor, keyboard, clipboard, and file-transfer bridge (Android versionCode 20).");
    ImGui::Dummy(ImVec2(0.0f, 8.0f));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::BeginChild("AboutUsbGuideCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::TextColored(pal.text_primary, "Wired-Only USB / ADB Setup Guide");
    ImGui::TextColored(adb_available ? pal.success_emerald : pal.warning_amber, "Host ADB Status: %s", adb_available ? "Detected and ready" : "Not found in PATH");
    ImGui::Dummy(ImVec2(0.0f, 4.0f));
    ImGui::TextWrapped(
        "- PC Setup: Install Android Platform-Tools (`adb`). On Linux, install `99-nethrlink-android.rules` (included in .deb / tarball) for non-root USB access.\n"
        "- Android 10 (API 29): Enable Developer Options -> USB Debugging, accept the RSA prompt, grant Display over other apps + Accessibility.\n"
        "- Android 13-16 (One UI / SM-X115): If Accessibility shows 'Controlled by restricted setting', tap OK -> Open App Info -> More (top-right) -> Allow restricted settings -> re-enable NethrLink Input Service."
    );
    ImGui::Dummy(ImVec2(0.0f, 6.0f));
    if (ImGui::Button("Get Android Companion QR", ImVec2(198.0f, 30.0f))) {
        config.show_releases_qr_modal = true;
    }
    ImGui::SameLine();
    push_accent_button_colors();
    if (ImGui::Button("Read Privacy Policy", ImVec2(162.0f, 30.0f))) {
        config.active_page = DesktopPage::Privacy;
    }
    pop_button_colors();
    ImGui::SameLine();
    if (ImGui::Button("Copy Releases URL", ImVec2(154.0f, 30.0f))) {
        if (actions.on_copy_releases_url) actions.on_copy_releases_url();
    }
    ImGui::EndChild();
    ImGui::PopStyleColor();

    ImGui::Dummy(ImVec2(0.0f, 8.0f));

    ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
    ImGui::BeginChild("AboutLicensesCard", ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
    ImGui::TextColored(pal.text_primary, "Open-Source Components & Maintainer");
    ImGui::Dummy(ImVec2(0.0f, 4.0f));
    ImGui::TextWrapped(
        "- Dear ImGui (MIT)  ·  SDL2 (zlib)  ·  Nayuki QR-Code-generator (MIT)  ·  Catch2 (BSL-1.0)\n"
        "- Android Companion: Jetpack Compose & Material 3 (Apache-2.0)  ·  ZXing Core (Apache-2.0)\n"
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
    ImGui::BeginChild("PrivacyPolicyPage", ImVec2(0.0f, 0.0f), true);

    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(pal.text_primary, "NethrLink Privacy Policy");
    ImGui::PopFont();
    ImGui::TextColored(pal.success_emerald, "Wired-Only USB / ADB  ·  Zero Cloud Relay  ·  Zero Ads or Analytics");
    if (!copy_feedback.empty()) {
        ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
    }
    ImGui::Dummy(ImVec2(0.0f, 6.0f));

    auto policy_section = [&](const char* id, const char* title, const char* body) {
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::BeginChild(id, ImVec2(0.0f, 0.0f), ImGuiChildFlags_Borders | ImGuiChildFlags_AutoResizeY);
        ImGui::TextColored(pal.text_primary, "%s", title);
        ImGui::Dummy(ImVec2(0.0f, 2.0f));
        ImGui::TextWrapped("%s", body);
        ImGui::EndChild();
        ImGui::PopStyleColor();
        ImGui::Dummy(ImVec2(0.0f, 6.0f));
    };

    policy_section(
        "PrivSec1",
        "1. Local-Only Wired Operation",
        "NethrLink connects exclusively over a physical USB cable using ADB loopback port forwarding (127.0.0.1:55123 and optional input daemon 127.0.0.1:55129). It never uses cloud relays, accounts, advertisements, Wi-Fi discovery, or third-party analytics SDKs."
    );
    policy_section(
        "PrivSec2",
        "2. Purpose of Permissions & Input Hooks",
        "- Android Accessibility Service (NethrLink Input Service): Translates pointer taps, drags, scrolls, and keyboard input from your USB-connected PC into local Android actions. Screen contents and keystrokes are never stored or transmitted off-device.\n"
        "- Display Over Other Apps (SYSTEM_ALERT_WINDOW): Draws only the local virtual cursor arrow.\n"
        "- Desktop Input Hooks (WH_MOUSE_LL / WH_KEYBOARD_LL / X11): Captures input solely while routing to a connected device; Ctrl+Alt+Shift+Esc reclaims PC control immediately."
    );
    policy_section(
        "PrivSec3",
        "3. File Transfers, Local Retention & Deletion",
        "- Clipboard Sync & File Transfers happen strictly over local USB ADB (saved to Downloads/NethrLink on Android).\n"
        "- Desktop stores config.cfg, layout.cfg, and startup.log locally in ~/.config/nethrlink/ (Linux) or %APPDATA%\\NethrLink\\ (Windows).\n"
        "- You can reset local preferences anytime in Settings -> Reset Local Preferences or delete the config directory."
    );
    policy_section(
        "PrivSec4",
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
    ImGui::SetNextWindowSize(ImVec2(520, 410), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("USB Connection Guide", &open, ImGuiWindowFlags_NoResize)) {
        if (fonts.mono) ImGui::PushFont(fonts.mono);
        ImGui::TextColored(
            adb_available ? pal.success_emerald : pal.warning_amber,
            "USB Bridge Status: %s",
            adb_available ? "READY" : "ADB NOT DETECTED"
        );
        if (fonts.mono) ImGui::PopFont();

        ImGui::Dummy(ImVec2(0.0f, 4.0f));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::BeginChild("UsbStepsCard", ImVec2(0, 210), true);
        ImGui::TextWrapped(
            "1. On your Android device, open Settings -> About phone/tablet -> tap 'Build number' 7 times to enable Developer options.\n\n"
            "2. Open Settings -> System -> Developer options and turn ON 'USB debugging'.\n\n"
            "3. Plug in your USB cable (choose 'File Transfer / MTP' if asked) and tap 'Allow' on the USB debugging prompt."
        );
        ImGui::EndChild();
        ImGui::PopStyleColor();

        ImGui::Dummy(ImVec2(0.0f, 4.0f));
        for (const auto& d : devices) {
            if (d.transport != TransportType::UsbAdb) continue;
            if (d.adb_status == AdbDeviceStatus::Unauthorized) {
                ImGui::TextColored(pal.warning_amber, "- %s: Tap 'Allow' on your Android screen", d.name.c_str());
            } else if (d.adb_status == AdbDeviceStatus::Ready) {
                ImGui::TextColored(pal.success_emerald, "- %s: Authorized and ready to connect!", d.name.c_str());
            }
        }

        ImGui::Dummy(ImVec2(0.0f, 8.0f));
        if (ImGui::Button("Rescan USB", ImVec2(150, 34))) {
            if (actions.on_refresh_adb) actions.on_refresh_adb();
        }
        ImGui::SameLine();
        push_accent_button_colors();
        if (ImGui::Button("Done", ImVec2(-1, 34))) {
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
    ImGui::SetNextWindowSize(ImVec2(460, 470), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("Install NethrLink on Android", &open, ImGuiWindowFlags_NoResize)) {
        ImGui::TextWrapped(
            "Scan this QR code with your Android phone or tablet camera to open NethrLink Releases and download the Android app."
        );
        ImGui::Dummy(ImVec2(0.0f, 8.0f));

        float qr_size = 216.0f;
        float avail_w = ImGui::GetContentRegionAvail().x;
        ImVec2 cursor = ImGui::GetCursorScreenPos();
        ImVec2 qr_pos(cursor.x + (avail_w - qr_size) * 0.5f, cursor.y);
        draw_qr_code(ImGui::GetWindowDrawList(), qr_pos, qr_size, kGithubReleasesUrl);
        ImGui::Dummy(ImVec2(avail_w, qr_size + 12.0f));

        ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
        ImGui::BeginChild("ReleasesUrlBox", ImVec2(0, 42), true);
        if (fonts.mono) ImGui::PushFont(fonts.mono);
        ImGui::TextColored(pal.success_emerald, "%s", kGithubReleasesDisplay);
        if (fonts.mono) ImGui::PopFont();
        ImGui::EndChild();
        ImGui::PopStyleColor();

        if (!copy_feedback.empty()) {
            ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
        } else {
            ImGui::Dummy(ImVec2(0.0f, 18.0f));
        }

        if (ImGui::Button("Copy Releases Link", ImVec2(180, 34))) {
            if (actions.on_copy_releases_url) actions.on_copy_releases_url();
        }
        ImGui::SameLine();
        push_accent_button_colors();
        if (ImGui::Button("Done", ImVec2(-1, 34))) {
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
    ImGui::SetNextWindowSize(ImVec2(580, 560), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("Welcome to NethrLink", &open, ImGuiWindowFlags_NoResize)) {
        if (ImGui::IsWindowAppearing()) {
            step = 0;
        }

        ImGui::TextColored(pal.text_muted, "Step %d of 4", step + 1);
        ImGui::SameLine();
        {
            float rem = ImGui::GetContentRegionAvail().x;
            if (rem > 58.0f) {
                ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - 58.0f);
            }
        }
        if (ImGui::SmallButton("Skip")) {
            open = false;
            if (actions.on_complete_onboarding) actions.on_complete_onboarding();
            ImGui::CloseCurrentPopup();
        }

        ImDrawList* dl = ImGui::GetWindowDrawList();
        ImVec2 bar_p0 = ImGui::GetCursorScreenPos();
        float seg_gap = 8.0f;
        float bar_w = ImGui::GetContentRegionAvail().x;
        float seg_w = (bar_w - seg_gap * 3.0f) / 4.0f;
        for (int i = 0; i < 4; ++i) {
            ImVec2 s0(bar_p0.x + i * (seg_w + seg_gap), bar_p0.y);
            ImVec2 s1(s0.x + seg_w, s0.y + 4.0f);
            ImU32 col = (i <= step)
                ? ImGui::ColorConvertFloat4ToU32(pal.accent_primary)
                : ImGui::ColorConvertFloat4ToU32(pal.surface_3);
            dl->AddRectFilled(s0, s1, col, 2.0f);
        }
        ImGui::Dummy(ImVec2(bar_w, 16.0f));

        ImGui::BeginChild("OnboardingBody", ImVec2(0, 392), false);

        if (step == 0) {
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(pal.text_primary, "Shared Input Over Wired USB");
            ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, 4.0f));
            ImGui::TextWrapped("Control your Android tablet or phone directly from your desktop mouse and keyboard.");
            ImGui::Dummy(ImVec2(0.0f, 10.0f));

            auto info_card = [&](const char* id, const ImVec4& accent, const char* title, const char* desc) {
                ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
                ImGui::BeginChild(id, ImVec2(0, 78), true);
                ImGui::TextColored(accent, "%s", title);
                ImGui::TextWrapped("%s", desc);
                ImGui::EndChild();
                ImGui::PopStyleColor();
            };

            info_card(
                "ObCard1", pal.text_primary,
                "Seamless Edge Handoff",
                "Move your pointer past any enabled monitor edge to control Android with clicks, drag, scroll, and pinch zoom."
            );
            info_card(
                "ObCard2", pal.accent_primary,
                "Direct Wired USB (ADB)",
                "Plug in a USB cable with USB Debugging enabled for low-latency, reliable input without Wi-Fi drops."
            );
            info_card(
                "ObCard3", pal.text_primary,
                "Shared Clipboard & File Drop",
                "Sync text across devices automatically, or drop files directly onto a connected device tile."
            );
        } else if (step == 1) {
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(pal.text_primary, "Install the Android Companion App");
            ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, 4.0f));
            ImGui::TextWrapped("Scan this QR code with your Android phone or tablet to open NethrLink Releases and install the app.");
            ImGui::Dummy(ImVec2(0.0f, 8.0f));

            float qr_size = 184.0f;
            float avail_w = ImGui::GetContentRegionAvail().x;
            ImVec2 cursor = ImGui::GetCursorScreenPos();
            ImVec2 qr_pos(cursor.x + (avail_w - qr_size) * 0.5f, cursor.y);
            draw_qr_code(ImGui::GetWindowDrawList(), qr_pos, qr_size, kGithubReleasesUrl);
            ImGui::Dummy(ImVec2(avail_w, qr_size + 10.0f));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::BeginChild("ObRelUrl", ImVec2(0, 42), true);
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            ImGui::TextColored(pal.success_emerald, "%s", kGithubReleasesDisplay);
            if (fonts.mono) ImGui::PopFont();
            ImGui::EndChild();
            ImGui::PopStyleColor();

            if (ImGui::Button("Copy Releases Link", ImVec2(170, 32))) {
                if (actions.on_copy_releases_url) actions.on_copy_releases_url();
            }
            if (!copy_feedback.empty()) {
                ImGui::SameLine();
                ImGui::TextColored(pal.success_emerald, "%s", copy_feedback.c_str());
            }
        } else if (step == 2) {
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(pal.text_primary, "Connect Over USB (ADB)");
            ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, 6.0f));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::BeginChild("ObUsbCard", ImVec2(0, 148), true);
            ImGui::TextColored(pal.success_emerald, "Wired USB Connection");
            ImGui::TextWrapped(
                "Enable USB Debugging in Android Developer Options, plug in your USB cable, accept the RSA fingerprint prompt, and click Connect."
            );
            ImGui::TextColored(
                adb_available ? pal.success_emerald : pal.warning_amber,
                "ADB Status: %s",
                adb_available ? "Detected and ready" : "Not detected in PATH — install Android Platform Tools"
            );
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(pal.text_primary, "Arrange Your Workspace & Controls");
            ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, 6.0f));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, pal.surface_2);
            ImGui::BeginChild("ObCanvasCard", ImVec2(0, 260), true);
            ImGui::TextWrapped(
                "1. Drag Android device tiles onto the Left, Right, Top, or Bottom edge of your PC monitor in Displays.\n\n"
                "2. Select any tile to choose which monitor edges allow cursor handoff.\n\n"
                "3. Move your cursor across an enabled edge to control Android. Move back across the edge—or press Ctrl+Alt+Shift+Esc anytime—to return immediately to your PC."
            );
            ImGui::EndChild();
            ImGui::PopStyleColor();
        }

        ImGui::EndChild();

        ImGui::Separator();
        ImGui::Dummy(ImVec2(0.0f, 4.0f));
        if (step > 0) {
            if (ImGui::Button("Back", ImVec2(120, 36))) {
                --step;
            }
            ImGui::SameLine();
        }
        push_accent_button_colors();
        if (step < 3) {
            if (ImGui::Button("Continue", ImVec2(-1, 36))) {
                ++step;
            }
        } else {
            if (ImGui::Button("Start Using NethrLink", ImVec2(-1, 36))) {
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
