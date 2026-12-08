#pragma once

#include "app_state.hpp"
#include "nethrlink/workspace.hpp"
#include "imgui.h"

#include <functional>
#include <string>
#include <vector>

namespace nethrlink::desktop::ui {

// Nether Portal color palette
inline constexpr ImVec4 kColObsidianBg      = ImVec4(0.039f, 0.039f, 0.047f, 1.0f); // #0A0A0C
inline constexpr ImVec4 kColObsidianSurface = ImVec4(0.071f, 0.071f, 0.094f, 1.0f); // #121218
inline constexpr ImVec4 kColObsidianBorder  = ImVec4(0.118f, 0.118f, 0.165f, 1.0f); // #1E1E2A
inline constexpr ImVec4 kColPortalViolet    = ImVec4(0.545f, 0.184f, 0.788f, 1.0f); // #8B2FC9
inline constexpr ImVec4 kColPortalMagenta   = ImVec4(0.784f, 0.314f, 1.000f, 1.0f); // #C850FF
inline constexpr ImVec4 kColActiveEmerald   = ImVec4(0.180f, 0.902f, 0.651f, 1.0f); // #2EE6A6
inline constexpr ImVec4 kColWarningCrimson  = ImVec4(1.000f, 0.302f, 0.427f, 1.0f); // #FF4D6D
inline constexpr ImVec4 kColTextPrimary     = ImVec4(0.953f, 0.953f, 0.976f, 1.0f);
inline constexpr ImVec4 kColTextMuted       = ImVec4(0.620f, 0.624f, 0.710f, 1.0f);

struct UiFonts {
    ImFont* sans = nullptr;
    ImFont* sans_bold = nullptr;
    ImFont* mono = nullptr;
};

struct ScreenTileHitbox {
    std::string screen_id;
    bool is_pc = false;
    bool connected = false;
    ImVec2 r0;
    ImVec2 r1;
};

struct UiActions {
    std::function<void(const std::string& device_id)> on_connect_device;
    std::function<void(const std::string& device_id)> on_disconnect_device;
    std::function<void(const std::string& device_id)> on_rotate_device;
    std::function<void()> on_refresh_adb;
    std::function<void()> on_regenerate_pin;
    std::function<void()> on_panic_reclaim;
    std::function<void()> on_save_layout;
    std::function<void(const std::string& screen_id, Edge edge, bool enabled)> on_edge_toggled;
    std::function<void(const std::string& screen_id)> on_snap_screen;
    std::function<void(const std::string& device_id)> on_paste_copied_files;
    std::function<void(const std::string& device_id, uint32_t transfer_id)> on_cancel_transfer;
    std::function<void()> on_sync_clipboard_now;
    std::function<void()> on_copy_firewall_cmd;
    std::function<void()> on_fix_firewall;
    std::function<void()> on_quit_app;
};

void apply_nether_portal_theme(const std::string& assets_dir, UiFonts& out_fonts);

void render_workspace_canvas(
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    const PortalGlowState& glow,
    std::string& selected_screen_id,
    const UiFonts& fonts,
    const UiActions& actions,
    float dt_sec,
    bool os_file_drag_active = false,
    std::vector<ScreenTileHitbox>* out_hitboxes = nullptr
);

void render_device_manager_panel(
    const std::vector<ManagedDevice>& devices,
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    std::string& selected_screen_id,
    AppConfig& config,
    bool adb_available,
    const UiFonts& fonts,
    const UiActions& actions,
    const std::vector<FileTransferStatus>& transfers = {},
    size_t copied_files_count = 0
);

void render_pairing_modal(
    bool& open,
    const PairingState& pairing,
    const FirewallStatus& firewall,
    const std::string& firewall_feedback,
    bool firewall_fix_running,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_usb_assistant_modal(
    bool& open,
    bool adb_available,
    const std::vector<ManagedDevice>& devices,
    const UiFonts& fonts,
    const UiActions& actions
);

void draw_qr_code(ImDrawList* dl, ImVec2 top_left, float size_px, const std::string& data);

} // namespace nethrlink::desktop::ui
