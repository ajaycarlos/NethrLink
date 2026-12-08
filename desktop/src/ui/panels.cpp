#include "ui/theme.hpp"

#include <cstdio>

namespace nethrlink::desktop::ui {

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
    ImGui::BeginChild("DeviceManagerPanel", ImVec2(360.0f, 0.0f), true);

    // Header + Ownership Status Pill + Quit button
    ImGui::PushFont(fonts.sans_bold ? fonts.sans_bold : ImGui::GetFont());
    ImGui::TextColored(kColTextPrimary, "NethrLink");
    ImGui::PopFont();
    ImGui::SameLine();
    if (fonts.mono) ImGui::PushFont(fonts.mono);
    if (state_machine.owner() == ControlOwner::RemoteAndroid) {
        const auto* active = workspace.find_screen(state_machine.active_screen_id());
        const std::string label = active ? active->name : state_machine.active_screen_id();
        ImGui::TextColored(kColPortalMagenta, " [REMOTE: %s]", label.c_str());
    } else {
        ImGui::TextColored(kColActiveEmerald, " [PC LOCAL]");
    }
    if (fonts.mono) ImGui::PopFont();
    ImGui::SameLine(ImGui::GetContentRegionAvail().x - 42.0f);
    if (ImGui::SmallButton("Quit")) {
        if (actions.on_quit_app) actions.on_quit_app();
    }

    ImGui::TextColored(kColTextMuted, "Emergency Reclaim: Ctrl+Alt+Shift+Esc");
    if (state_machine.owner() == ControlOwner::RemoteAndroid) {
        if (ImGui::Button("Reclaim Control Now", ImVec2(-1, 0))) {
            if (actions.on_panic_reclaim) actions.on_panic_reclaim();
        }
    }

    ImGui::Separator();

    // Quick Action Buttons
    if (ImGui::Button("Pair Wi-Fi (QR / PIN)", ImVec2(162, 0))) {
        config.show_pairing_modal = true;
    }
    ImGui::SameLine();
    if (ImGui::Button("USB Setup Guide", ImVec2(-1, 0))) {
        config.show_usb_assistant = true;
    }

    ImGui::Checkbox("Sync Clipboard", &config.clipboard_sync);
    ImGui::SameLine();
    ImGui::Checkbox("Minimize to Tray", &config.minimize_to_tray);
    if (config.clipboard_sync) {
        if (ImGui::SmallButton("Sync Clipboard Now")) {
            if (actions.on_sync_clipboard_now) actions.on_sync_clipboard_now();
        }
    }

    ImGui::Separator();
    ImGui::TextColored(kColTextPrimary, "Devices (%zu)", devices.size());
    ImGui::SameLine();
    if (ImGui::SmallButton("Rescan USB")) {
        if (actions.on_refresh_adb) actions.on_refresh_adb();
    }

    if (!adb_available) {
        ImGui::TextColored(kColWarningCrimson, "ADB not detected in PATH (Wi-Fi still active).");
    }

    ImGui::Spacing();

    if (devices.empty()) {
        ImGui::BeginChild("EmptyDevicesBox", ImVec2(0, 140), true);
        ImGui::TextWrapped("No Android devices connected yet.\n\n1. Plug in via USB (with USB Debugging enabled), OR\n2. Click 'Pair Wi-Fi' and scan the QR code in the NethrLink Android app.");
        ImGui::EndChild();
    } else {
        for (const auto& dev : devices) {
            ImGui::PushID(dev.id.c_str());
            ImGui::BeginChild("DevCard", ImVec2(0, 118), true);

            // Title & Transport badge
            ImGui::TextColored(kColTextPrimary, "%s", dev.name.c_str());
            ImGui::SameLine();
            if (fonts.mono) ImGui::PushFont(fonts.mono);
            if (dev.transport == TransportType::UsbAdb) {
                ImGui::TextColored(kColActiveEmerald, "[USB]");
            } else {
                ImGui::TextColored(kColPortalMagenta, "[WI-FI]");
            }

            // Status / Latency / Battery
            if (dev.connected) {
                ImGui::TextColored(kColActiveEmerald, "Connected  |  %.1f ms  |  %u%%", dev.latency_ms, dev.battery_pct);
            } else if (dev.transport == TransportType::UsbAdb && dev.adb_status == AdbDeviceStatus::Unauthorized) {
                ImGui::TextColored(kColWarningCrimson, "Unauthorized - Check phone screen");
            } else {
                ImGui::TextColored(kColTextMuted, "%s", dev.status_message.empty() ? "Ready" : dev.status_message.c_str());
            }

            ImGui::TextColored(kColTextMuted, "%dx%d @ %ddpi", dev.width_px, dev.height_px, dev.density_dpi);
            if (fonts.mono) ImGui::PopFont();

            if (dev.connected) {
                if (ImGui::Button("Disconnect", ImVec2(96, 0))) {
                    if (actions.on_disconnect_device) actions.on_disconnect_device(dev.id);
                }
                ImGui::SameLine();
                if (ImGui::Button("Rotate", ImVec2(72, 0))) {
                    if (actions.on_rotate_device) actions.on_rotate_device(dev.id);
                }
                ImGui::SameLine();
                if (copied_files_count > 0) {
                    char paste_lbl[48]{};
                    std::snprintf(paste_lbl, sizeof(paste_lbl), "Paste (%zu)", copied_files_count);
                    if (ImGui::Button(paste_lbl, ImVec2(-1, 0))) {
                        if (actions.on_paste_copied_files) actions.on_paste_copied_files(dev.id);
                    }
                } else {
                    if (ImGui::Button("Select", ImVec2(-1, 0))) {
                        selected_screen_id = dev.id;
                    }
                }
            } else {
                bool can_connect = !(dev.transport == TransportType::UsbAdb && dev.adb_status != AdbDeviceStatus::Ready) && !dev.connecting;
                if (!can_connect) ImGui::BeginDisabled();
                if (ImGui::Button(dev.connecting ? "Connecting..." : "Connect Portal", ImVec2(-1, 0))) {
                    if (actions.on_connect_device) actions.on_connect_device(dev.id);
                }
                if (!can_connect) ImGui::EndDisabled();
            }

            ImGui::EndChild();
            ImGui::PopID();
        }
    }

    if (!transfers.empty()) {
        ImGui::Separator();
        ImGui::TextColored(kColTextPrimary, "File Transfers (Drag & Drop or Ctrl+V)");
        for (const auto& t : transfers) {
            ImGui::PushID(static_cast<int>(t.transfer_id) + (t.direction == FileTransferDirection::Incoming ? 100000 : 0));
            ImGui::BeginChild("TxItem", ImVec2(0, 56), true);
            const char* dir_tag = (t.direction == FileTransferDirection::Outgoing) ? "->" : "<-";
            ImGui::TextColored(kColTextPrimary, "%s %s (%s)", dir_tag, t.file_name.c_str(), t.device_name.c_str());
            float frac = (t.total_bytes > 0)
                ? static_cast<float>(t.bytes_transferred) / static_cast<float>(t.total_bytes)
                : (t.completed ? 1.0f : 0.0f);
            if (t.completed) {
                ImGui::TextColored(kColActiveEmerald, "%s", t.message.c_str());
            } else if (t.failed) {
                ImGui::TextColored(kColWarningCrimson, "%s", t.message.c_str());
            } else {
                ImGui::ProgressBar(frac, ImVec2(-64.0f, 14.0f));
                ImGui::SameLine();
                if (ImGui::SmallButton("Cancel")) {
                    if (actions.on_cancel_transfer) actions.on_cancel_transfer(t.device_id, t.transfer_id);
                }
            }
            ImGui::EndChild();
            ImGui::PopID();
        }
    } else {
        ImGui::Spacing();
        ImGui::TextColored(kColTextMuted, "Tip: Drag files onto a device tile or copy files and press Ctrl+V on Android.");
    }

    (void)workspace;
    ImGui::EndChild();
}

void render_pairing_modal(
    bool& open,
    const PairingState& pairing,
    const FirewallStatus& firewall,
    const std::string& firewall_feedback,
    bool firewall_fix_running,
    const UiFonts& fonts,
    const UiActions& actions
) {
    if (open) {
        ImGui::OpenPopup("Pair Android over Wi-Fi");
    }

    ImVec2 center = ImGui::GetMainViewport()->GetCenter();
    ImGui::SetNextWindowPos(center, ImGuiCond_Appearing, ImVec2(0.5f, 0.5f));
    const float modal_h = (firewall.active && !firewall.rule_known_allowed) ? 620.0f : 520.0f;
    ImGui::SetNextWindowSize(ImVec2(450, modal_h), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("Pair Android over Wi-Fi", &open, ImGuiWindowFlags_NoResize)) {
        ImGui::TextWrapped("Open NethrLink on your Android device and scan this QR code or enter the 6-digit PIN:");
        ImGui::Spacing();

        float qr_size = 200.0f;
        float avail_w = ImGui::GetContentRegionAvail().x;
        ImVec2 cursor = ImGui::GetCursorScreenPos();
        ImVec2 qr_pos(cursor.x + (avail_w - qr_size) * 0.5f, cursor.y);
        draw_qr_code(ImGui::GetWindowDrawList(), qr_pos, qr_size, pairing.qr_uri);
        ImGui::Dummy(ImVec2(avail_w, qr_size + 10.0f));

        if (fonts.mono) ImGui::PushFont(fonts.mono);
        ImGui::TextColored(kColTextMuted, "LAN Endpoint:");
        ImGui::SameLine();
        ImGui::TextColored(kColTextPrimary, "%s:%u (UDP %u)", pairing.local_ip.c_str(), pairing.tcp_port, pairing.udp_port);

        ImGui::TextColored(kColTextMuted, "Pairing PIN: ");
        ImGui::SameLine();
        ImGui::TextColored(kColActiveEmerald, "%s", pairing.pin.c_str());
        if (fonts.mono) ImGui::PopFont();

        if (pairing.local_ip.empty() || pairing.local_ip == "127.0.0.1") {
            ImGui::Spacing();
            ImGui::TextColored(
                kColWarningCrimson,
                "No LAN IPv4 detected. Connect PC & Android to the same Wi-Fi/hotspot."
            );
        }

        if (firewall.active && !firewall.rule_known_allowed) {
            ImGui::Spacing();
            ImGui::BeginChild("FirewallNotice", ImVec2(0, 118), true);
            ImGui::TextColored(kColWarningCrimson, "Firewall Diagnostic (%s):", firewall.backend.c_str());
            ImGui::TextWrapped("%s", firewall.summary.c_str());
            if (!firewall.fix_command.empty()) {
                if (fonts.mono) ImGui::PushFont(fonts.mono);
                ImGui::TextColored(kColTextMuted, "%s", firewall.fix_command.c_str());
                if (fonts.mono) ImGui::PopFont();
            }
            if (!firewall_feedback.empty()) {
                ImGui::TextColored(kColActiveEmerald, "%s", firewall_feedback.c_str());
            }
            if (firewall.can_elevate_fix) {
                if (firewall_fix_running) ImGui::BeginDisabled();
                if (ImGui::SmallButton(firewall_fix_running ? "Applying UFW Rule..." : "Allow Ports in UFW...")) {
                    if (actions.on_fix_firewall) actions.on_fix_firewall();
                }
                if (firewall_fix_running) ImGui::EndDisabled();
                ImGui::SameLine();
            }
            if (!firewall.fix_command.empty()) {
                if (ImGui::SmallButton("Copy Command")) {
                    if (actions.on_copy_firewall_cmd) actions.on_copy_firewall_cmd();
                }
            }
            ImGui::EndChild();
        }

        ImGui::Spacing();
        if (ImGui::Button("Regenerate PIN", ImVec2(160, 0))) {
            if (actions.on_regenerate_pin) actions.on_regenerate_pin();
        }
        ImGui::SameLine();
        if (ImGui::Button("Close", ImVec2(-1, 0))) {
            open = false;
            ImGui::CloseCurrentPopup();
        }
        ImGui::EndPopup();
    }
}

void render_usb_assistant_modal(
    bool& open,
    bool adb_available,
    const std::vector<ManagedDevice>& devices,
    const UiFonts& fonts,
    const UiActions& actions
) {
    if (open) {
        ImGui::OpenPopup("USB Debugging Setup Assistant");
    }

    ImVec2 center = ImGui::GetMainViewport()->GetCenter();
    ImGui::SetNextWindowPos(center, ImGuiCond_Appearing, ImVec2(0.5f, 0.5f));
    ImGui::SetNextWindowSize(ImVec2(500, 380), ImGuiCond_Appearing);

    if (ImGui::BeginPopupModal("USB Debugging Setup Assistant", &open, ImGuiWindowFlags_NoResize)) {
        if (fonts.mono) ImGui::PushFont(fonts.mono);
        ImGui::TextColored(
            adb_available ? kColActiveEmerald : kColWarningCrimson,
            "ADB Binary: %s",
            adb_available ? "READY" : "NOT FOUND"
        );
        if (fonts.mono) ImGui::PopFont();

        ImGui::Separator();
        ImGui::TextWrapped(
            "1. On Android, open Settings -> About phone -> tap 'Build number' 7 times to unlock Developer options.\n\n"
            "2. Open Settings -> System -> Developer options -> turn ON 'USB debugging'.\n\n"
            "3. Connect your USB cable (choose 'File Transfer / MTP' if prompted) and tap 'Allow' on the 'Allow USB debugging?' dialog."
        );
        ImGui::Spacing();

        for (const auto& d : devices) {
            if (d.transport != TransportType::UsbAdb) continue;
            if (d.adb_status == AdbDeviceStatus::Unauthorized) {
                ImGui::TextColored(kColWarningCrimson, "- %s: Waiting for RSA confirmation on phone screen", d.name.c_str());
            } else if (d.adb_status == AdbDeviceStatus::Ready) {
                ImGui::TextColored(kColActiveEmerald, "- %s: Authorized and ready!", d.name.c_str());
            }
        }

        ImGui::Spacing();
        if (ImGui::Button("Rescan USB Now", ImVec2(160, 0))) {
            if (actions.on_refresh_adb) actions.on_refresh_adb();
        }
        ImGui::SameLine();
        if (ImGui::Button("Close", ImVec2(-1, 0))) {
            open = false;
            ImGui::CloseCurrentPopup();
        }
        ImGui::EndPopup();
    }
}

} // namespace nethrlink::desktop::ui
