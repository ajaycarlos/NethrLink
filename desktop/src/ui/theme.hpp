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

// Shared Obsidian Desk design tokens (synced with Android Material 3 theme)
inline constexpr ImVec4 kColCanvasBg          = ImVec4(0.035f, 0.035f, 0.043f, 1.0f); // #09090B
inline constexpr ImVec4 kColSurface1          = ImVec4(0.067f, 0.067f, 0.078f, 1.0f); // #111114
inline constexpr ImVec4 kColSurface2          = ImVec4(0.094f, 0.094f, 0.110f, 1.0f); // #18181C
inline constexpr ImVec4 kColSurface3          = ImVec4(0.133f, 0.133f, 0.157f, 1.0f); // #222228
inline constexpr ImVec4 kColBorderSubtle      = ImVec4(0.153f, 0.153f, 0.176f, 1.0f); // #27272D
inline constexpr ImVec4 kColBorderActive      = ImVec4(0.247f, 0.247f, 0.282f, 1.0f); // #3F3F48

inline constexpr ImVec4 kColAccentPrimary     = ImVec4(0.231f, 0.510f, 0.965f, 1.0f); // #3B82F6
inline constexpr ImVec4 kColAccentHover       = ImVec4(0.322f, 0.576f, 0.973f, 1.0f); // #5293F8
inline constexpr ImVec4 kColSuccessEmerald    = ImVec4(0.204f, 0.827f, 0.600f, 1.0f); // #34D399
inline constexpr ImVec4 kColWarningAmber      = ImVec4(0.918f, 0.702f, 0.031f, 1.0f); // #EAB308
inline constexpr ImVec4 kColErrorCrimson      = ImVec4(0.937f, 0.267f, 0.267f, 1.0f); // #EF4444

inline constexpr ImVec4 kColTextPrimary       = ImVec4(0.929f, 0.929f, 0.937f, 1.0f); // #EDEDEF
inline constexpr ImVec4 kColTextSecondary     = ImVec4(0.604f, 0.604f, 0.643f, 1.0f); // #9A9AA4
inline constexpr ImVec4 kColTextMuted         = ImVec4(0.388f, 0.388f, 0.431f, 1.0f); // #63636E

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
    std::function<void()> on_panic_reclaim;
    std::function<void()> on_save_layout;
    std::function<void(const std::string& screen_id, Edge edge, bool enabled)> on_edge_toggled;
    std::function<void(const std::string& screen_id)> on_snap_screen;
    std::function<void(const std::string& device_id)> on_paste_copied_files;
    std::function<void(const std::string& device_id, uint32_t transfer_id)> on_cancel_transfer;
    std::function<void()> on_sync_clipboard_now;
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
    const std::string& copy_feedback,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
);

void draw_qr_code(ImDrawList* dl, ImVec2 top_left, float size_px, const std::string& data);

} // namespace nethrlink::desktop::ui
