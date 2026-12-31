#pragma once

#include "nethrlink/types.hpp"
#include "nethrlink/workspace.hpp"

#include <cstdint>
#include <functional>
#include <optional>
#include <set>
#include <string>
#include <vector>

namespace nethrlink {

enum class ControlOwner : uint8_t {
    LocalPc = 0,
    RemoteAndroid = 1,
};

struct InputAction {
    enum class Type {
        SwitchTarget,   // Control switched to new device (or back to PC)
        PointerMove,
        PointerButton,
        PointerScroll,
        KeyEvent,
        ReleaseAll,     // Sent to outgoing target when leaving
        PanicReclaim,   // Ctrl+Alt+Shift+Esc triggered
    };

    Type type = Type::PointerMove;
    std::string target_device_id; // empty when LocalPc
    Edge crossed_edge = Edge::None;
    double logical_x = 0.0;
    double logical_y = 0.0;
    int px_x = 0;
    int px_y = 0;
    uint16_t norm_x = 0;
    uint16_t norm_y = 0;
    int16_t dx = 0;
    int16_t dy = 0;
    MouseButton button = MouseButton::Left;
    KeyCode key = KeyCode::Unknown;
    Modifiers modifiers = Modifiers::None;
    bool pressed = false;
    uint32_t unicode_cp = 0;
    bool reliable = false;
    bool discrete_wheel = false;
    uint8_t scroll_flags = 0;
};

class InputStateMachine {
public:
    explicit InputStateMachine(WorkspaceEngine& workspace);

    ControlOwner owner() const noexcept { return owner_; }
    const std::string& active_screen_id() const noexcept { return active_screen_id_; }
    double cursor_x() const noexcept { return cursor_x_; }
    double cursor_y() const noexcept { return cursor_y_; }
    Modifiers held_modifiers() const noexcept { return held_modifiers_; }

    // Set initial or current PC screen & cursor position when in LocalPc state.
    void sync_local_cursor(const std::string& pc_screen_id, double local_x, double local_y);

    // Process relative cursor motion while either on PC or on a remote Android device.
    // Returns ordered list of actions (e.g., ReleaseAll -> SwitchTarget -> PointerMove).
    std::vector<InputAction> on_pointer_delta(double dx, double dy);

    // Process absolute cursor position from local OS hook when in LocalPc mode.
    std::vector<InputAction> on_local_pointer_abs(const std::string& pc_screen_id, double local_x, double local_y);

    std::vector<InputAction> on_mouse_button(MouseButton button, bool pressed);
    std::vector<InputAction> on_scroll(double raw_dx, double raw_dy, double step_scale = 120.0, bool discrete_wheel = false);
    std::vector<InputAction> on_key_event(KeyCode key, bool pressed, uint32_t unicode_cp = 0);

    // Immediately force-reclaim control back to PC, releasing all held keys/buttons on remote.
    std::vector<InputAction> trigger_panic_reclaim(const std::string& fallback_pc_screen_id);

    // Handle device disconnection: if currently controlling `device_id`, gracefully return to PC.
    std::vector<InputAction> on_device_disconnected(const std::string& device_id, const std::string& fallback_pc_screen_id);

    // Handle live rotation / resolution / density change for `device_id`:
    // clears scroll remainders, cleanly releases held pointer drags without killing held keys,
    // re-clamps cursor into updated bounds, and emits a reliable PointerMove sync.
    std::vector<InputAction> on_device_orientation_changed(const std::string& device_id);

    bool is_panic_combo_active() const noexcept;

private:
    void update_modifier_state(KeyCode key, bool pressed);
    std::vector<InputAction> release_held_inputs_for(const std::string& outgoing_device_id);

    WorkspaceEngine& workspace_;
    ControlOwner owner_ = ControlOwner::LocalPc;
    std::string active_screen_id_;
    std::string last_pc_screen_id_;
    double cursor_x_ = 0.0;
    double cursor_y_ = 0.0;
    double last_pc_x_ = 0.0;
    double last_pc_y_ = 0.0;

    std::set<KeyCode> held_keys_;
    std::set<MouseButton> held_buttons_;
    Modifiers held_modifiers_ = Modifiers::None;
    double scroll_rem_x_ = 0.0;
    double scroll_rem_y_ = 0.0;
};

} // namespace nethrlink
