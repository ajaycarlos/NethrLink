#pragma once

#include "app_state.hpp"

#include <atomic>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace nethrlink::desktop {

class AdbManager {
public:
    AdbManager() = default;
    ~AdbManager();

    void start(std::function<void(std::vector<ManagedDevice>)> on_devices_changed);
    void stop();

    bool adb_available() const noexcept { return adb_available_.load(); }
    bool forward_device(const std::string& serial, uint16_t local_port, uint16_t remote_port = 55123);
    bool remove_forward(const std::string& serial, uint16_t local_port);
    void ensure_input_daemon(const std::string& serial);
    void trigger_scan_now();

    static std::string find_adb_binary();

private:
    void worker_loop();
    std::vector<ManagedDevice> query_devices();

    std::atomic<bool> running_{false};
    std::atomic<bool> adb_available_{false};
    std::atomic<bool> scan_requested_{false};
    std::thread worker_;
    std::function<void(std::vector<ManagedDevice>)> callback_;
    std::string adb_path_;
};

} // namespace nethrlink::desktop
