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

} // namespace nethrlink::desktop
