#pragma once

#include "app_state.hpp"
#include "net/adb_manager.hpp"
#include "net/usb_transport.hpp"
#include "nethrlink/state_machine.hpp"
#include "nethrlink/workspace.hpp"
#include "platform/input_hook.hpp"
#include "platform/single_instance.hpp"
#include "platform/tray.hpp"
#include "ui/theme.hpp"

#include <atomic>
#include <chrono>
#include <condition_variable>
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
    void connect_adb_device(const std::string& device_id);
    void disconnect_device(const std::string& device_id, const std::string& reason = "Disconnected");
    void rotate_device(const std::string& device_id);

    void update_tray_indicator();
    void poll_clipboard_changes();
    void send_files_to_device(const std::string& device_id, const std::vector<std::string>& paths, uint16_t flags);
    void upsert_transfer_status(const FileTransferStatus& st);
    void delete_received_transfer(const std::string& device_id, uint32_t transfer_id, const std::string& local_path);
    void record_transfer_history(const FileTransferStatus& st);
    void load_transfer_history();
    void save_transfer_history() const;
    void clear_transfer_history();

    std::string config_file_path() const;
    std::string prefs_file_path() const;
    std::string history_file_path() const;
    std::string startup_log_path() const;
    void save_layout();
    void load_layout(const std::string& only_screen_id = "");
    void save_prefs();
    void load_prefs();
    void ensure_screen_attached(const std::string& device_id);
    std::string serial_for_adb_device(const std::string& device_id) const;
    void launch_bg_worker(std::function<void()> fn);
    void wait_bg_workers();
    void append_diag_log(const std::string& line);
    void log_verbose(const char* fmt, ...) const;
    void log_startup_error(const char* fmt, ...) const;

    std::string assets_dir_;
    bool verbose_ = false;
    bool cli_verbose_ = false;
    uint64_t outbound_packets_ = 0;
    AppConfig config_;
    WorkspaceEngine workspace_;
    InputStateMachine state_machine_;
    TransitionGlowState portal_glow_;
    std::string releases_copy_feedback_;
    std::string log_copy_feedback_;
    std::string transfer_feedback_;
    bool transfer_feedback_is_error_ = false;
    ui::PortalDragOverlayState portal_drag_overlay_;
    bool portal_drag_hover_active_ = false;
    bool portal_drag_has_pos_ = false;
    float portal_drag_hover_x_ = 0.0f;
    float portal_drag_hover_y_ = 0.0f;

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
    std::vector<TransferHistoryEntry> transfer_history_;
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
    UsbTransportServer net_;

    std::mutex task_mtx_;
    std::vector<std::function<void()>> pending_tasks_;

    std::mutex bg_workers_mtx_;
    std::condition_variable bg_workers_cv_;
    size_t active_bg_workers_ = 0;

    mutable std::mutex log_mtx_;
    mutable std::vector<std::string> diagnostic_logs_;

    std::atomic<bool> quit_requested_{false};
    bool window_visible_ = true;
};

} // namespace nethrlink::desktop
