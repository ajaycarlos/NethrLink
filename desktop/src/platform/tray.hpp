#pragma once

#include <functional>
#include <memory>
#include <string>

namespace nethrlink::desktop {

enum class TrayState {
    Disconnected,
    Idle,
    ActiveRemote,
};

struct TrayCallbacks {
    std::function<void()> on_show_window;
    std::function<void()> on_reclaim_control;
    std::function<void()> on_disconnect_all;
    std::function<void()> on_quit;
};

class ITrayIcon {
public:
    virtual ~ITrayIcon() = default;

    virtual bool initialize(const TrayCallbacks& callbacks, const std::string& assets_dir) = 0;
    virtual void set_state(TrayState state, const std::string& tooltip) = 0;
    virtual void poll_events() = 0;
    virtual void shutdown() = 0;
};

std::unique_ptr<ITrayIcon> create_platform_tray();

} // namespace nethrlink::desktop
