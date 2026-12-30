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
inline constexpr const char* kAppVersion = "10.5.0";

// Unified 4px / 8px Fluent 2 + Obsidian & Nether Portal spacing & radius tokens
inline constexpr float kSpace4  = 4.0f;
inline constexpr float kSpace8  = 8.0f;
inline constexpr float kSpace12 = 12.0f;
inline constexpr float kSpace16 = 16.0f;
inline constexpr float kSpace20 = 20.0f;
inline constexpr float kSpace24 = 24.0f;
inline constexpr float kSpace32 = 32.0f;

inline constexpr float kRadiusSm = 6.0f;
inline constexpr float kRadiusMd = 8.0f;
inline constexpr float kRadiusLg = 12.0f;

struct ThemePalette {
    bool is_dark = true;
    ImVec4 canvas_bg;
    ImVec4 surface_1;
    ImVec4 surface_2;
    ImVec4 surface_3;
    ImVec4 border_subtle;
    ImVec4 border_active;
    ImVec4 accent_primary;
    ImVec4 accent_btn;
    ImVec4 accent_hover;
    ImVec4 accent_active;
    ImVec4 portal_deep;
    ImVec4 portal_glow;
    ImVec4 success_emerald;
    ImVec4 success_btn;
    ImVec4 success_btn_hover;
    ImVec4 success_btn_active;
    ImVec4 warning_amber;
    ImVec4 error_crimson;
    ImVec4 danger_btn;
    ImVec4 danger_btn_hover;
    ImVec4 danger_btn_active;
    ImVec4 text_primary;
    ImVec4 text_secondary;
    ImVec4 text_muted;
    ImVec4 grid_dot;
    ImVec4 modal_dim;
};

struct UiFonts {
    ImFont* sans_small = nullptr;
    ImFont* sans = nullptr;
    ImFont* sans_semibold = nullptr;
    ImFont* sans_bold = nullptr;
    ImFont* sans_bold_sm = nullptr;
    ImFont* sans_title = nullptr;
    ImFont* sans_hero = nullptr;
    ImFont* mono = nullptr;
    ImFont* mono_bold = nullptr;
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
    std::function<void(PlacementSide side)> on_align_device;
    std::function<void()> on_refresh_adb;
    std::function<void()> on_panic_reclaim;
    std::function<void()> on_save_layout;
    std::function<void()> on_save_prefs;
    std::function<void()> on_reset_prefs;
    std::function<void(const std::string& screen_id, Edge edge, bool enabled)> on_edge_toggled;
    std::function<void(const std::string& screen_id)> on_snap_screen;
    std::function<void(const std::string& device_id)> on_paste_copied_files;
    std::function<void(const std::string& device_id, uint32_t transfer_id)> on_cancel_transfer;
    std::function<void()> on_sync_clipboard_now;
    std::function<void()> on_copy_releases_url;
    std::function<void()> on_copy_diagnostics_logs;
    std::function<void()> on_clear_diagnostics_logs;
    std::function<void()> on_complete_onboarding;
    std::function<void()> on_quit_app;
};

const ThemePalette& current_palette();
ThemePalette make_obsidian_portal_palette();
void apply_obsidian_theme(const std::string& assets_dir, UiFonts& out_fonts);

void init_portal_texture();
void shutdown_portal_texture();
unsigned int portal_texture_id();

void draw_nether_portal_card_bg(
    ImDrawList* dl,
    ImVec2 p0,
    ImVec2 p1,
    float rounding,
    float time_sec,
    bool active_glow
);

void render_top_header_bar(
    const WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    const std::vector<ManagedDevice>& devices,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_navigation_shell(
    AppConfig& config,
    const std::vector<ManagedDevice>& devices,
    bool compact_layout,
    const UiFonts& fonts,
    const UiActions& actions
);

/**
 * Interactive "Where is your connected device?" Position Guide bar with [Left] [Right] [Top] [Bottom]
 * visual alignment toggles and live miniature laptop/tablet arrangement diagram.
 */
void render_position_guide_bar(
    const WorkspaceEngine& workspace,
    const std::vector<ManagedDevice>& devices,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
);

/**
 * Non-blocking post-connect callout prompting the user on first unaligned connection
 * to select Left/Right/Top/Bottom for instant automatic display alignment.
 */
void render_post_connect_drag_callout(
    AppConfig& config,
    const std::vector<ManagedDevice>& devices,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_bridge_page(
    const std::vector<ManagedDevice>& devices,
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    std::string& selected_screen_id,
    AppConfig& config,
    bool adb_available,
    float anim_time_sec,
    const UiFonts& fonts,
    const UiActions& actions,
    size_t copied_files_count = 0
);

void render_workspace_canvas(
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    const TransitionGlowState& glow,
    std::string& selected_screen_id,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions,
    float dt_sec,
    bool os_file_drag_active = false,
    std::vector<ScreenTileHitbox>* out_hitboxes = nullptr
);

void render_displays_page(
    WorkspaceEngine& workspace,
    const InputStateMachine& state_machine,
    const TransitionGlowState& glow,
    std::string& selected_screen_id,
    const std::vector<ManagedDevice>& devices,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions,
    float dt_sec,
    bool os_file_drag_active = false,
    std::vector<ScreenTileHitbox>* out_hitboxes = nullptr
);

void render_input_gestures_page(
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_transfers_diagnostics_page(
    const std::vector<ManagedDevice>& devices,
    const std::vector<FileTransferStatus>& transfers,
    const DiagnosticsSnapshot& diag,
    const std::string& log_copy_feedback,
    size_t copied_files_count,
    bool dev_mode,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_settings_page(
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_about_page(
    bool adb_available,
    AppConfig& config,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_privacy_page(
    const std::string& copy_feedback,
    const UiFonts& fonts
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
