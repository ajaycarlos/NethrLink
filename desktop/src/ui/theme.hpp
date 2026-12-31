#pragma once

#include "app_state.hpp"
#include "nethrlink/workspace.hpp"
#include "imgui.h"

#include <array>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace nethrlink::desktop::ui {

inline constexpr const char* kGithubReleasesUrl = "https://github.com/ajaycarlos/NethrLink/releases";
inline constexpr const char* kGithubReleasesDisplay = "github.com/ajaycarlos/NethrLink/releases";
inline constexpr const char* kAppVersion = "11.9.0";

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
    std::function<void(const std::string& local_path)> on_reveal_file;
    std::function<void(const std::string& local_path)> on_open_file;
    std::function<void(const std::string& device_id, uint32_t transfer_id, const std::string& local_path)> on_delete_received_transfer;
    std::function<void()> on_clear_transfer_history;
    std::function<void(uint32_t fill_argb, uint32_t border_argb)> on_cursor_style_changed;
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
unsigned int brand_logo_texture_id();

struct PortalDragParticle {
    float x = 0.0f;
    float y = 0.0f;
    float vx = 0.0f;
    float vy = 0.0f;
    float size = 3.0f;
    float age = 0.0f;
    float max_age = 0.6f;
    uint8_t color_idx = 0; // 0 = white, 1 = lavender, 2 = purple
    bool alive = false;
};

struct PortalDragOverlayState {
    static constexpr size_t kMaxParticles = 40;
    std::array<PortalDragParticle, kMaxParticles> particles{};
    size_t next_slot = 0;
    float last_spawn_time = -1.0f;
    float last_spawn_x = -1000.0f;
    float last_spawn_y = -1000.0f;
    uint32_t rng_state = 0x9E3779B9u;

    void clear() noexcept;
    void notify_move(float x, float y, float time_sec) noexcept;
    void update(float dt) noexcept;
};

void draw_nether_portal_card_bg(
    ImDrawList* dl,
    ImVec2 p0,
    ImVec2 p1,
    float rounding,
    float time_sec,
    bool active_glow
);

struct TransfersDropTarget {
    std::string device_id;
    std::string device_name;
};

struct TransfersDropZoneRect {
    std::string device_id;
    std::string label;
    ImVec2 r0;
    ImVec2 r1;
    bool is_send_all = false;

    bool contains(float x, float y) const noexcept {
        return x >= r0.x && x <= r1.x && y >= r0.y && y <= r1.y;
    }
};

struct TransfersDropHit {
    bool matched = false;
    bool send_to_all = false;
    std::string device_id;
};

struct TransfersDropLayout {
    std::vector<TransfersDropZoneRect> device_zones;
    TransfersDropZoneRect send_all_zone{};
    bool has_send_all = false;

    TransfersDropHit hit_test(float x, float y) const noexcept;
};

TransfersDropLayout build_transfers_drop_layout(
    ImVec2 p0,
    ImVec2 p1,
    const std::vector<TransfersDropTarget>& targets
);

void render_transfers_portal_drag_overlay(
    ImDrawList* dl,
    ImVec2 p0,
    ImVec2 p1,
    float time_sec,
    const PortalDragOverlayState& state,
    ImFont* label_font = nullptr,
    const std::vector<TransfersDropTarget>& targets = {},
    bool has_cursor_pos = false,
    float cursor_x = 0.0f,
    float cursor_y = 0.0f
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
    bool adb_available,
    bool compact_layout,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_post_connect_drag_callout(
    AppConfig& config,
    const std::vector<ManagedDevice>& devices,
    std::string& selected_screen_id,
    const UiFonts& fonts,
    const UiActions& actions
);

void render_position_guide_bar(
    const WorkspaceEngine& workspace,
    const std::vector<ManagedDevice>& devices,
    std::string& selected_screen_id,
    AppConfig& config,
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
    float anim_time_sec,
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
    float anim_time_sec,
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
    const UiActions& actions,
    const std::string& transfer_feedback = "",
    bool transfer_feedback_is_error = false,
    const std::vector<TransferHistoryEntry>& transfer_history = {}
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
