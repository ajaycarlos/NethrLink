#pragma once

#include "nethrlink/state_machine.hpp"
#include "nethrlink/types.hpp"
#include "nethrlink/workspace.hpp"

#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>

namespace nethrlink::desktop {

enum class ThemeMode : uint8_t {
    Dark = 0,
    Light = 1,
    System = 2,
};

inline const char* theme_mode_to_string(ThemeMode mode) noexcept {
    switch (mode) {
        case ThemeMode::Light: return "light";
        case ThemeMode::System: return "system";
        case ThemeMode::Dark:
        default: return "dark";
    }
}

inline const char* theme_mode_label(ThemeMode mode) noexcept {
    switch (mode) {
        case ThemeMode::Light: return "Light";
        case ThemeMode::System: return "System";
        case ThemeMode::Dark:
        default: return "Dark";
    }
}

inline ThemeMode parse_theme_mode(const std::string& value) noexcept {
    if (value == "light" || value == "Light") return ThemeMode::Light;
    if (value == "system" || value == "System") return ThemeMode::System;
    return ThemeMode::Dark;
}

enum class DesktopPage : uint8_t {
    Bridge = 0,
    Displays = 1,
    Input = 2,
    Transfers = 3,
    Settings = 4,
    About = 5,
    Privacy = 6,
};

enum class AdbDeviceStatus {
    Ready,
    Unauthorized,
    Offline,
    NoPermissions,
};

struct ManagedDevice {
    std::string id;
    std::string name;
    TransportType transport = TransportType::UsbAdb;
    AdbDeviceStatus adb_status = AdbDeviceStatus::Ready;
    std::string address;     // ADB device serial
    int width_px = 1080;
    int height_px = 2400;
    int density_dpi = 420;
    Orientation orientation = Orientation::Deg0;
    uint8_t battery_pct = 100;
    bool connected = false;
    bool connecting = false;
    double latency_ms = 0.0;
    std::string status_message;
};

struct AppConfig {
    bool clipboard_sync = true;
    bool minimize_to_tray = true;
    bool start_minimized = false;
    bool show_usb_assistant = false;
    bool onboarding_completed = false;
    bool show_onboarding_modal = false;
    bool show_releases_qr_modal = false;
    ThemeMode theme_mode = ThemeMode::Dark;
    bool dev_mode = false;
    bool verbose_diagnostics = false;
    bool suppress_drag_device_hint = false;
    bool show_drag_device_callout = false;
    DesktopPage active_page = DesktopPage::Bridge;
};

struct TransitionGlowState {
    float intensity = 0.0f; // 0..1 animated fade
    Edge edge = Edge::None;
    std::string target_name;
};

enum class FileTransferDirection : uint8_t {
    Outgoing = 0,
    Incoming = 1,
};

struct FileTransferStatus {
    uint32_t transfer_id = 0;
    std::string device_id;
    std::string device_name;
    std::string file_name;
    std::string local_path;
    FileTransferDirection direction = FileTransferDirection::Outgoing;
    uint64_t bytes_transferred = 0;
    uint64_t total_bytes = 0;
    bool completed = false;
    bool failed = false;
    std::string message;
};

struct DiagnosticsSnapshot {
    bool adb_available = false;
    std::vector<std::pair<std::string, uint16_t>> forwarded_ports;
    uint64_t outbound_packets = 0;
    std::vector<std::string> logs;
};

} // namespace nethrlink::desktop
