#pragma once

#include "nethrlink/state_machine.hpp"
#include "nethrlink/types.hpp"

#include <functional>
#include <memory>
#include <string>
#include <vector>

namespace nethrlink::desktop {

struct HookCallbacks {
    std::function<void(const std::string& screen_id, double local_x, double local_y)> on_local_pointer_abs;
    std::function<void(double dx, double dy)> on_remote_pointer_delta;
    std::function<void(MouseButton button, bool pressed)> on_mouse_button;
    std::function<void(double dx, double dy, bool discrete_wheel)> on_scroll;
    std::function<void(KeyCode key, bool pressed, uint32_t unicode_cp)> on_key_event;
    std::function<void()> on_panic_hotkey;
};

class IInputHook {
public:
    virtual ~IInputHook() = default;

    virtual bool initialize(const HookCallbacks& callbacks) = 0;
    virtual void shutdown() = 0;

    virtual std::vector<ScreenNode> enumerate_monitors() = 0;
    virtual void poll_events() = 0;

    // When true, OS mouse/keyboard events are captured for remote delivery and hidden from local OS.
    virtual void set_remote_capture(bool capture) = 0;
    virtual void warp_cursor_global(double gx, double gy) = 0;
    virtual void warp_cursor_on_screen(const std::string& screen_id, double local_x, double local_y) {
        (void)screen_id;
        warp_cursor_global(local_x, local_y);
    }
    virtual void set_verbose(bool verbose) { (void)verbose; }

    virtual std::string get_clipboard_text() = 0;
    virtual void set_clipboard_text(const std::string& text) = 0;

    // Monotonic counter incremented when OS clipboard contents change.
    virtual uint64_t clipboard_sequence() const { return 0; }
    virtual std::vector<std::string> get_clipboard_files() { return {}; }
    virtual bool set_clipboard_files(const std::vector<std::string>& paths) {
        (void)paths;
        return false;
    }

    virtual std::string backend_name() const = 0;
};

std::unique_ptr<IInputHook> create_platform_input_hook();

} // namespace nethrlink::desktop
