#pragma once

#include "app_state.hpp"
#include "net/adb_manager.hpp"
#include "net/wifi_transport.hpp"
#include "nethrlink/state_machine.hpp"
#include "nethrlink/workspace.hpp"
#include "platform/input_hook.hpp"
#include "platform/tray.hpp"
#include "ui/theme.hpp"

#include <atomic>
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
    void disconnect_device(const std::string& device_id);
    void rotate_device(const std::string& device_id);
    void regenerate_pairing();
    void update_tray_indicator();

    std::string config_file_path() const;
    void save_layout();
    void load_layout(const std::string& only_screen_id = "");
    void ensure_screen_attached(const std::string& device_id);
    void log_verbose(const char* fmt, ...) const;

    std::string assets_dir_;
    bool verbose_ = false;
    uint64_t outbound_packets_ = 0;
    AppConfig config_;
    WorkspaceEngine workspace_;
    InputStateMachine state_machine_;
    PortalGlowState portal_glow_;
    PairingState pairing_;

    std::vector<ManagedDevice> devices_;
    std::string selected_screen_id_;
    std::string last_clipboard_text_;
    uint16_t next_adb_forward_port_ = 55200;
    std::map<std::string, uint16_t> adb_forwarded_ports_;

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
