#pragma once

#include "app_state.hpp"
#include "nethrlink/workspace.hpp"
#include "imgui.h"

#include <functional>
#include <string>
#include <vector>

namespace nethrlink::desktop::ui {

inline constexpr const char* kGithubReleasesUrl = "https://github.com/ajaycarlos/NethrLink/releases";
inline constexpr const char* kGithubReleasesDisplay = "github.com/ajaycarlos/NethrLink/releases";

// Shared NethrLink design system tokens (synced with Android Material 3 theme)
inline constexpr ImVec4 kColCanvasBg          = ImVec4(0.051f, 0.055f, 0.075f, 1.0f); // #0D0E13
inline constexpr ImVec4 kColSurface1          = ImVec4(0.082f, 0.090f, 0.125f, 1.0f); // #151720
inline constexpr ImVec4 kColSurface2          = ImVec4(0.110f, 0.122f, 0.169f, 1.0f); // #1C1F2B
inline constexpr ImVec4 kColSurface3          = ImVec4(0.145f, 0.161f, 0.220f, 1.0f); // #252938
inline constexpr ImVec4 kColBorderSubtle      = ImVec4(0.165f, 0.184f, 0.259f, 1.0f); // #2A2F42

inline constexpr ImVec4 kColAccentViolet      = ImVec4(0.486f, 0.302f, 1.000f, 1.0f); // #7C4DFF
inline constexpr ImVec4 kColAccentVioletHover = ImVec4(0.580f, 0.420f, 1.000f, 1.0f); // #946BFF
inline constexpr ImVec4 kColAccentMagenta     = ImVec4(0.753f, 0.420f, 1.000f, 1.0f); // #C06BFF
inline constexpr ImVec4 kColSuccessEmerald    = ImVec4(0.180f, 0.902f, 0.651f, 1.0f); // #2EE6A6
inline constexpr ImVec4 kColWarningAmber      = ImVec4(0.961f, 0.718f, 0.259f, 1.0f); // #F5B742
inline constexpr ImVec4 kColErrorCrimson      = ImVec4(0.957f, 0.357f, 0.412f, 1.0f); // #F45B69

inline constexpr ImVec4 kColTextPrimary       = ImVec4(0.945f, 0.953f, 0.976f, 1.0f); // #F1F3F9
inline constexpr ImVec4 kColTextSecondary     = ImVec4(0.627f, 0.651f, 0.729f, 1.0f); // #A0A6BA
inline constexpr ImVec4 kColTextMuted         = ImVec4(0.431f, 0.455f, 0.545f, 1.0f); // #6E748B

struct UiFonts {
    ImFont* sans_small = nullptr;
    ImFont* sans = nullptr;
    ImFont* sans_bold = nullptr;
    ImFont* sans_title = nullptr;
    ImFont* mono = nullptr;
    ImFont* mono_large = nullptr;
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
    std::function<void()> on_copy_releases_url;
    std::function<void()> on_complete_onboarding;
    std::function<void()> on_quit_app;
};

void apply_nether_portal_theme(const std::string& assets_dir, UiFonts& out_fonts);

void render_top_header_bar(
    const WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
);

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

void render_releases_qr_modal(
    bool& open,
    const std::string& copy_feedback,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_onboarding_modal(
    bool& open,
    bool adb_available,
    const FirewallStatus& firewall,
    const std::string& copy_feedback,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
);

void draw_qr_code(ImDrawList* dl, ImVec2 top_left, float size_px, const std::string& data);

} // namespace nethrlink::desktop::ui
