#include "ui/theme.hpp"

#include <algorithm>
#include <cstdio>

namespace nethrlink::desktop::ui {

namespace {

void push_accent_button_colors() {
    ImGui::PushStyleColor(ImGuiCol_Button, kColAccentViolet);
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, kColAccentVioletHover);
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, ImVec4(0.42f, 0.25f, 0.90f, 1.0f));
}

void pop_accent_button_colors() {
    ImGui::PopStyleColor(3);
}

void push_success_button_colors() {
    ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.11f, 0.56f, 0.42f, 1.0f));
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, ImVec4(0.15f, 0.70f, 0.52f, 1.0f));
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, ImVec4(0.09f, 0.48f, 0.36f, 1.0f));
}

void push_danger_button_colors() {
    ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.45f, 0.14f, 0.19f, 1.0f));
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, kColErrorCrimson);
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, ImVec4(0.75f, 0.22f, 0.28f, 1.0f));
}

} // namespace

void render_top_header_bar(
    const WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(14.0f, 10.0f));
    ImGui::BeginChild("TopHeaderBar", ImVec2(0.0f, 52.0f), true, ImGuiWindowFlags_NoScrollbar);

    ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
    ImGui::TextColored(kColTextPrimary, "NethrLink");
    ImGui::PopFont();

    ImGui::SameLine();
    ImGui::SetCursorPosY(ImGui::GetCursorPosY() + 4.0f);
    if (state_machine.owner() == ControlOwner::RemoteAndroid) {
        const auto* active = workspace.find_screen(state_machine.active_screen_id());
        const std::string label = active ? active->name : state_machine.active_screen_id();
        ImGui::TextColored(kColAccentMagenta, "  Controlling: %s", label.c_str());
        ImGui::SameLine();
        push_danger_button_colors();
        if (ImGui::SmallButton("Reclaim (Ctrl+Alt+Shift+Esc)")) {
            if (actions.on_panic_reclaim) actions.on_panic_reclaim();
        }
        ImGui::PopStyleColor(3);
    } else {
        ImGui::TextColored(kColSuccessEmerald, "  On This PC");
    }

    // Right-aligned toolbar actions
    const float toolbar_w = 416.0f;
    float avail_w = ImGui::GetContentRegionAvail().x;
    if (avail_w > toolbar_w) {
        ImGui::SameLine(ImGui::GetCursorPosX() + avail_w - toolbar_w);
    } else {
        ImGui::SameLine();
    }

    push_accent_button_colors();
    if (ImGui::Button("USB Guide", ImVec2(104.0f, 30.0f))) {
        config.show_usb_assistant = true;
    }
    pop_accent_button_colors();

    ImGui::SameLine();
    if (ImGui::Button("Get Android App", ImVec2(132.0f, 30.0f))) {
        config.show_releases_qr_modal = true;
    }

    ImGui::SameLine();
    if (ImGui::Button("Setup Guide", ImVec2(102.0f, 30.0f))) {
        config.show_onboarding_modal = true;
    }

    ImGui::SameLine();
    if (ImGui::Button("Quit", ImVec2(52.0f, 30.0f))) {
        if (actions.on_quit_app) actions.on_quit_app();
    }

    ImGui::EndChild();
    ImGui::PopStyleVar();
}

void render_device_manager_panel(
    const std::vector<ManagedDevice>& devices,
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    std::string& selected_screen_id,
    AppConfig& config,
    bool adb_available,
    const UiFonts& fonts,
    const UiActions& actions,
    const std::vector<FileTransferStatus>& transfers,
    size_t copied_files_count
) {
    (void)workspace;
    (void)state_machine;

    ImGui::BeginChild("DeviceManagerPanel", ImVec2(348.0f, 0.0f), true);

    // Devices Header
    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(kColTextPrimary, "Devices (%zu)", devices.size());
    ImGui::PopFont();
    ImGui::SameLine();
    {
        float rem = ImGui::GetContentRegionAvail().x;
        if (rem > 96.0f) {
            ImGui::SetCursorPosX(ImGui::GetCursorPosX() + rem - 96.0f);
        }
    }
    if (ImGui::SmallButton("Rescan USB")) {
        if (actions.on_refresh_adb) actions.on_refresh_adb();
    }

    if (!adb_available) {
        ImGui::TextColored(
            kColWarningAmber,
            "ADB tool not found — install Android Platform Tools."
        );
    }

    ImGui::Dummy(ImVec2(0.0f, 4.0f));

    if (devices.empty()) {
        ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
        ImGui::BeginChild("EmptyDevicesBox", ImVec2(0, 148), true);
        ImGui::TextColored(kColTextPrimary, "No USB devices connected");
        ImGui::Dummy(ImVec2(0.0f, 2.0f));
        ImGui::TextColored(
            kColTextSecondary,
            "1. Enable USB Debugging on your Android device.\n"
            "2. Connect via USB cable and click Connect below."
        );
        ImGui::EndChild();
        ImGui::PopStyleColor();
    } else {
        for (const auto& dev : devices) {
            ImGui::PushID(dev.id.c_str());
            ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
            ImGui::BeginChild("DevCard", ImVec2(0, 128), true);

            // Title & Transport badge
            ImGui::TextColored(kColTextPrimary, "%s", dev.name.c_str());
            ImGui::SameLine();
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            ImGui::TextColored(kColSuccessEmerald, "[USB]");

            // Friendly Status / Latency / Battery
            if (dev.connected) {
                ImGui::TextColored(kColSuccessEmerald, "Connected  |  %.1f ms  |  %u%%", dev.latency_ms, dev.battery_pct);
            } else if (dev.transport == TransportType::UsbAdb && dev.adb_status == AdbDeviceStatus::Unauthorized) {
                ImGui::TextColored(kColWarningAmber, "Tap 'Allow' on your Android screen");
            } else {
                ImGui::TextColored(kColTextSecondary, "%s", dev.status_message.empty() ? "Ready to link" : dev.status_message.c_str());
            }

            ImGui::TextColored(kColTextMuted, "%dx%d @ %ddpi", dev.width_px, dev.height_px, dev.density_dpi);
            if (fonts.mono) ImGui::PopFont();

            ImGui::Dummy(ImVec2(0.0f, 2.0f));
            if (dev.connected) {
                push_danger_button_colors();
                if (ImGui::Button("Disconnect", ImVec2(98, 0))) {
                    if (actions.on_disconnect_device) actions.on_disconnect_device(dev.id);
                }
                ImGui::PopStyleColor(3);
                ImGui::SameLine();
                if (ImGui::Button("Rotate", ImVec2(72, 0))) {
                    if (actions.on_rotate_device) actions.on_rotate_device(dev.id);
                }
                ImGui::SameLine();
                if (copied_files_count > 0) {
                    char paste_lbl[48]{};
                    std::snprintf(paste_lbl, sizeof(paste_lbl), "Paste (%zu)", copied_files_count);
                    push_accent_button_colors();
                    if (ImGui::Button(paste_lbl, ImVec2(-1, 0))) {
                        if (actions.on_paste_copied_files) actions.on_paste_copied_files(dev.id);
                    }
                    pop_accent_button_colors();
                } else {
                    if (ImGui::Button("Select", ImVec2(-1, 0))) {
                        selected_screen_id = dev.id;
                    }
                }
            } else {
                bool can_connect = !(dev.transport == TransportType::UsbAdb && dev.adb_status != AdbDeviceStatus::Ready) && !dev.connecting;
                if (!can_connect) ImGui::BeginDisabled();
                push_success_button_colors();
                if (ImGui::Button(dev.connecting ? "Connecting..." : "Connect", ImVec2(-1, 0))) {
                    if (actions.on_connect_device) actions.on_connect_device(dev.id);
                }
                ImGui::PopStyleColor(3);
                if (!can_connect) ImGui::EndDisabled();
            }

            ImGui::EndChild();
            ImGui::PopStyleColor();
            ImGui::PopID();
        }
    }

    ImGui::Dummy(ImVec2(0.0f, 6.0f));
    ImGui::Separator();
    ImGui::Dummy(ImVec2(0.0f, 4.0f));

    // Preferences Section
    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(kColTextPrimary, "Preferences");
    ImGui::PopFont();
    ImGui::Checkbox("Sync Clipboard", &config.clipboard_sync);
    ImGui::SameLine();
    ImGui::Checkbox("Minimize to Tray", &config.minimize_to_tray);
    if (config.clipboard_sync) {
        if (ImGui::SmallButton("Push Clipboard Now")) {
            if (actions.on_sync_clipboard_now) actions.on_sync_clipboard_now();
        }
    }
    ImGui::TextColored(kColTextMuted, "Reclaim shortcut: Ctrl+Alt+Shift+Esc");

    ImGui::Dummy(ImVec2(0.0f, 6.0f));
    ImGui::Separator();
    ImGui::Dummy(ImVec2(0.0f, 4.0f));

    // File Transfers Section
    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(kColTextPrimary, "File Sharing");
    ImGui::PopFont();

    if (!transfers.empty()) {
        for (const auto& t : transfers) {
            ImGui::PushID(static_cast<int>(t.transfer_id) + (t.direction == FileTransferDirection::Incoming ? 100000 : 0));
            ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
            ImGui::BeginChild("TxItem", ImVec2(0, 58), true);
            const char* dir_tag = (t.direction == FileTransferDirection::Outgoing) ? "To" : "From";
            ImGui::TextColored(kColTextPrimary, "%s %s: %s", dir_tag, t.device_name.c_str(), t.file_name.c_str());
            float frac = (t.total_bytes > 0)
                ? static_cast<float>(t.bytes_transferred) / static_cast<float>(t.total_bytes)
                : (t.completed ? 1.0f : 0.0f);
            if (t.completed) {
                ImGui::TextColored(kColSuccessEmerald, "%s", t.message.c_str());
            } else if (t.failed) {
                ImGui::TextColored(kColErrorCrimson, "%s", t.message.c_str());
            } else {
                ImGui::ProgressBar(frac, ImVec2(-68.0f, 14.0f));
                ImGui::SameLine();
                if (ImGui::SmallButton("Cancel")) {
                    if (actions.on_cancel_transfer) actions.on_cancel_transfer(t.device_id, t.transfer_id);
                }
            }
            ImGui::EndChild();
            ImGui::PopStyleColor();
            ImGui::PopID();
        }
    } else {
        ImGui::TextWrapped("Drag & drop files onto any connected Android tile, or copy files on your PC and press Ctrl+V on Android.");
    }

    ImGui::EndChild();
}

void render_usb_assistant_modal(
    bool& open,
    bool adb_available,
    const std::vector<ManagedDevice>& devices,
    const UiFonts& fonts,
    const UiActions& actions
) {
    if (open) {
        ImGui::OpenPopup("USB Connection Guide");
    }

    ImVec2 center = ImGui::GetMainViewport()->GetCenter();
    ImGui::SetNextWindowPos(center, ImGuiCond_Appearing, ImVec2(0.5f, 0.5f));
    ImGui::SetNextWindowSize(ImVec2(520, 410), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("USB Connection Guide", &open, ImGuiWindowFlags_NoResize)) {
        if (fonts.mono) ImGui::PushFont(fonts.mono);
        ImGui::TextColored(
            adb_available ? kColSuccessEmerald : kColWarningAmber,
            "USB Bridge Status: %s",
            adb_available ? "READY" : "ADB NOT DETECTED"
        );
        if (fonts.mono) ImGui::PopFont();

        ImGui::Dummy(ImVec2(0.0f, 4.0f));
        ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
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
                ImGui::TextColored(kColWarningAmber, "- %s: Tap 'Allow' on your Android screen", d.name.c_str());
            } else if (d.adb_status == AdbDeviceStatus::Ready) {
                ImGui::TextColored(kColSuccessEmerald, "- %s: Authorized and ready to connect!", d.name.c_str());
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
        pop_accent_button_colors();
        ImGui::EndPopup();
    }
}

void render_releases_qr_modal(
    bool& open,
    const std::string& copy_feedback,
    const UiFonts& fonts,
    const UiActions& actions
) {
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

        ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
        ImGui::BeginChild("ReleasesUrlBox", ImVec2(0, 42), true);
        if (fonts.mono) ImGui::PushFont(fonts.mono);
        ImGui::TextColored(kColSuccessEmerald, "%s", kGithubReleasesDisplay);
        if (fonts.mono) ImGui::PopFont();
        ImGui::EndChild();
        ImGui::PopStyleColor();

        if (!copy_feedback.empty()) {
            ImGui::TextColored(kColSuccessEmerald, "%s", copy_feedback.c_str());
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
        pop_accent_button_colors();
        ImGui::EndPopup();
    }
}

void render_onboarding_modal(
    bool& open,
    bool adb_available,
    const std::string& copy_feedback,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
) {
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

        // Top step bar + progress pills
        ImGui::TextColored(kColTextMuted, "Step %d of 4", step + 1);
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
            ImVec2 s1(s0.x + seg_w, s0.y + 5.0f);
            ImU32 col = (i <= step)
                ? ImGui::ColorConvertFloat4ToU32(kColAccentViolet)
                : ImGui::ColorConvertFloat4ToU32(kColSurface3);
            dl->AddRectFilled(s0, s1, col, 3.0f);
        }
        ImGui::Dummy(ImVec2(bar_w, 16.0f));

        // Step Body
        ImGui::BeginChild("OnboardingBody", ImVec2(0, 392), false);

        if (step == 0) {
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(kColTextPrimary, "One Mouse & Keyboard Across Your Devices");
            ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, 4.0f));
            ImGui::TextWrapped("NethrLink links your PC and Android tablet or phone into a single seamless workspace.");
            ImGui::Dummy(ImVec2(0.0f, 10.0f));

            auto info_card = [&](const char* id, const ImVec4& accent, const char* title, const char* desc) {
                ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
                ImGui::BeginChild(id, ImVec2(0, 78), true);
                ImGui::TextColored(accent, "%s", title);
                ImGui::TextWrapped("%s", desc);
                ImGui::EndChild();
                ImGui::PopStyleColor();
            };

            info_card(
                "ObCard1", kColSuccessEmerald,
                "Seamless Edge Handoff",
                "Move your mouse past any glowing monitor edge to control Android with full mouse, smooth scroll, and keyboard input."
            );
            info_card(
                "ObCard2", kColAccentMagenta,
                "Direct Wired USB (ADB)",
                "Plug in a USB cable with USB Debugging enabled for zero-jitter, instant cursor and keyboard control."
            );
            info_card(
                "ObCard3", kColAccentVioletHover,
                "Shared Clipboard & File Drop",
                "Copy text across devices automatically, or drag and drop files right onto a device tile."
            );
        } else if (step == 1) {
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(kColTextPrimary, "Install the Android Companion App");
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

            ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
            ImGui::BeginChild("ObRelUrl", ImVec2(0, 42), true);
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            ImGui::TextColored(kColSuccessEmerald, "%s", kGithubReleasesDisplay);
            if (fonts.mono) ImGui::PopFont();
            ImGui::EndChild();
            ImGui::PopStyleColor();

            if (ImGui::Button("Copy Releases Link", ImVec2(170, 32))) {
                if (actions.on_copy_releases_url) actions.on_copy_releases_url();
            }
            if (!copy_feedback.empty()) {
                ImGui::SameLine();
                ImGui::TextColored(kColSuccessEmerald, "%s", copy_feedback.c_str());
            }
        } else if (step == 2) {
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(kColTextPrimary, "Connect Over USB (ADB)");
            ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, 6.0f));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
            ImGui::BeginChild("ObUsbCard", ImVec2(0, 148), true);
            ImGui::TextColored(kColSuccessEmerald, "Wired USB Connection");
            ImGui::TextWrapped(
                "Enable USB Debugging in Android Developer Options, plug in your USB cable, accept the RSA fingerprint prompt, and click Connect."
            );
            ImGui::TextColored(
                adb_available ? kColSuccessEmerald : kColWarningAmber,
                "ADB Status: %s",
                adb_available ? "Detected and ready" : "Not detected in PATH — install Android Platform Tools"
            );
            ImGui::EndChild();
            ImGui::PopStyleColor();
        } else {
            ImGui::PushFont(fonts.sans_title ? fonts.sans_title : ImGui::GetFont());
            ImGui::TextColored(kColTextPrimary, "Arrange Your Workspace & Controls");
            ImGui::PopFont();
            ImGui::Dummy(ImVec2(0.0f, 6.0f));

            ImGui::PushStyleColor(ImGuiCol_ChildBg, kColSurface2);
            ImGui::BeginChild("ObCanvasCard", ImVec2(0, 260), true);
            ImGui::TextWrapped(
                "1. Drag Android device tiles onto the Left, Right, Top, or Bottom edge of your PC monitor in the Portal Workspace.\n\n"
                "2. Select any tile to toggle which glowing edges allow cursor handoff.\n\n"
                "3. Move your cursor off a glowing edge to control Android! Move back across the edge—or press Ctrl+Alt+Shift+Esc anytime—to return immediately to your PC."
            );
            ImGui::EndChild();
            ImGui::PopStyleColor();
        }

        ImGui::EndChild();

        // Bottom navigation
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
        pop_accent_button_colors();

        ImGui::EndPopup();
    }
}

} // namespace nethrlink::desktop::ui
