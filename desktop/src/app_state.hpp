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

inline const char* placement_side_to_string(PlacementSide side) noexcept {
    switch (side) {
        case PlacementSide::Left: return "left";
        case PlacementSide::Top: return "top";
        case PlacementSide::Bottom: return "bottom";
        case PlacementSide::Right:
        default: return "right";
    }
}

inline const char* placement_side_label(PlacementSide side) noexcept {
    switch (side) {
        case PlacementSide::Left: return "Left";
        case PlacementSide::Top: return "Top";
        case PlacementSide::Bottom: return "Bottom";
        case PlacementSide::Right:
        default: return "Right";
    }
}

inline PlacementSide parse_placement_side(const std::string& value) noexcept {
    if (value == "left" || value == "Left") return PlacementSide::Left;
    if (value == "top" || value == "Top") return PlacementSide::Top;
    if (value == "bottom" || value == "Bottom") return PlacementSide::Bottom;
    return PlacementSide::Right;
}

enum class DesktopPage : uint8_t {
    Bridge = 0,
    Displays = 1,
    Transfers = 2,
    Input = 3,
    Settings = 4,
    Privacy = 5,
    About = 6,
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
    bool dev_mode = false;
    bool verbose_diagnostics = false;
    bool suppress_drag_device_hint = false;
    bool show_drag_device_callout = false;
    bool device_position_chosen = false;
    PlacementSide preferred_placement = PlacementSide::Right;
    uint32_t cursor_fill_argb = 0xFFFFFFFFu;
    uint32_t cursor_border_argb = 0xFF000000u;
    uint64_t cursor_style_rev = 0;
    std::string cursor_style_origin;
    std::string cursor_style_scope = "global";
    float canvas_pan_x = 110.0f;
    float canvas_pan_y = 110.0f;
    float canvas_zoom = 0.20f;
    bool canvas_needs_frame = true;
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
    uint64_t timestamp_ms = 0;
};

struct TransferHistoryEntry {
    uint64_t timestamp_ms = 0;
    FileTransferDirection direction = FileTransferDirection::Outgoing;
    std::string device_name;
    std::string file_name;
    uint64_t total_bytes = 0;
    bool completed = false;
    std::string local_path;
};

struct DiagnosticsSnapshot {
    bool adb_available = false;
    std::vector<std::pair<std::string, uint16_t>> forwarded_ports;
    uint64_t outbound_packets = 0;
    std::vector<std::string> logs;
};

} // namespace nethrlink::desktop
