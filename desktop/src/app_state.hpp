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
    std::string address;     // IP:port for Wi-Fi, serial for ADB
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

struct PairingState {
    std::string pin;
    std::string session_token_hex;
    std::string local_ip;
    uint16_t tcp_port = 55123;
    uint16_t udp_port = 55124;
    std::string qr_uri;
};

struct AppConfig {
    bool clipboard_sync = true;
    bool minimize_to_tray = true;
    bool start_minimized = false;
    bool show_usb_assistant = false;
    bool show_pairing_modal = false;
};

struct PortalGlowState {
    float intensity = 0.0f; // 0..1 animated fade
    Edge edge = Edge::None;
    std::string target_name;
};

} // namespace nethrlink::desktop
