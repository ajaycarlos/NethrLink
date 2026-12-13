#pragma once

#include "app_state.hpp"
#include "net/adb_manager.hpp"
#include "net/wifi_transport.hpp"
#include "nethrlink/state_machine.hpp"
#include "nethrlink/workspace.hpp"
#include "platform/input_hook.hpp"
#include "platform/single_instance.hpp"
#include "platform/tray.hpp"
#include "ui/theme.hpp"

#include <atomic>
#include <chrono>
#include <functional>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace nethrlink::desktop {

class DesktopApp {
public:
    DesktopApp(std::string assets_dir, bool start_minimized, bool verbose = false);
    ~DesktopApp();

    int run();

private:
    void enqueue_ui_task(std::function<void()> fn);
    void drain_ui_tasks();

    void handle_input_actions(const std::vector<InputAction>& actions);
    void flush_coalesced_pointer(bool force = true);
    void connect_adb_device(const std::string& device_id);
    void disconnect_device(const std::string& device_id);
    void rotate_device(const std::string& device_id);
    void regenerate_pairing();
    void sync_pairing_endpoint();
    void refresh_firewall_status();
    void update_tray_indicator();
    void poll_clipboard_changes();
    void send_files_to_device(const std::string& device_id, const std::vector<std::string>& paths, uint16_t flags);
    void upsert_transfer_status(const FileTransferStatus& st);

    std::string config_file_path() const;
    std::string prefs_file_path() const;
    std::string startup_log_path() const;
    void save_layout();
    void load_layout(const std::string& only_screen_id = "");
    void save_prefs();
    void load_prefs();
    void ensure_screen_attached(const std::string& device_id);
    void log_verbose(const char* fmt, ...) const;
    void log_startup_error(const char* fmt, ...) const;

    std::string assets_dir_;
    bool verbose_ = false;
    uint64_t outbound_packets_ = 0;
    AppConfig config_;
    WorkspaceEngine workspace_;
    InputStateMachine state_machine_;
    PointerCoalescer pointer_coalescer_{4000ULL};
    PortalGlowState portal_glow_;
    PairingState pairing_;
    FirewallStatus firewall_status_;
    std::string firewall_feedback_;
    std::string releases_copy_feedback_;
    std::atomic<bool> firewall_fix_running_{false};
    std::chrono::steady_clock::time_point last_endpoint_refresh_{};

    std::vector<ManagedDevice> devices_;
    std::string selected_screen_id_;
    std::string last_clipboard_text_;
    std::string ignore_clipboard_echo_text_;
    std::chrono::steady_clock::time_point ignore_clipboard_echo_until_{};
    uint64_t last_clipboard_seq_ = 0;
    uint64_t observed_clipboard_seq_ = 0;
    std::chrono::steady_clock::time_point clipboard_debounce_until_{};
    bool clipboard_debounce_pending_ = false;
    bool clipboard_has_files_ = false;
    std::vector<std::string> copied_local_files_;
    std::vector<std::string> ignore_file_echo_paths_;
    std::chrono::steady_clock::time_point ignore_file_echo_until_{};
    std::vector<FileTransferStatus> transfers_;
    bool os_file_drag_active_ = false;
    std::vector<std::string> pending_drop_files_;
    std::vector<ui::ScreenTileHitbox> tile_hitboxes_;
    bool drop_target_modal_open_ = false;
    std::vector<std::string> modal_drop_files_;
    uint16_t next_adb_forward_port_ = 55200;
    std::map<std::string, uint16_t> adb_forwarded_ports_;

    SingleInstanceGuard single_instance_;
    std::unique_ptr<IInputHook> input_hook_;
    std::unique_ptr<ITrayIcon> tray_;
    AdbManager adb_;
    NetTransportServer net_;

    std::mutex task_mtx_;
    std::vector<std::function<void()>> pending_tasks_;

    std::atomic<bool> quit_requested_{false};
    bool window_visible_ = true;
};

} // namespace nethrlink::desktop
