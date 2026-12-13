#include "nethrlink/state_machine.hpp"

#include <algorithm>
#include <cmath>

namespace nethrlink {

namespace {

bool is_modifier_key(KeyCode k) noexcept {
    switch (k) {
        case KeyCode::LeftCtrl:
        case KeyCode::RightCtrl:
        case KeyCode::LeftShift:
        case KeyCode::RightShift:
        case KeyCode::LeftAlt:
        case KeyCode::RightAlt:
        case KeyCode::LeftSuper:
        case KeyCode::RightSuper:
            return true;
        default:
            return false;
    }
}

} // namespace

InputStateMachine::InputStateMachine(WorkspaceEngine& workspace)
    : workspace_(workspace) {}

void InputStateMachine::sync_local_cursor(const std::string& pc_screen_id, double local_x, double local_y) {
    if (owner_ == ControlOwner::LocalPc) {
        active_screen_id_ = pc_screen_id;
        last_pc_screen_id_ = pc_screen_id;
        cursor_x_ = local_x;
        cursor_y_ = local_y;
        last_pc_x_ = local_x;
        last_pc_y_ = local_y;
        pointer_rem_x_ = 0.0;
        pointer_rem_y_ = 0.0;
    }
}

std::vector<InputAction> InputStateMachine::release_held_inputs_for(const std::string& outgoing_device_id) {
    std::vector<InputAction> actions;
    if (outgoing_device_id.empty() && held_keys_.empty() && held_buttons_.empty()) {
        return actions;
    }

    if (!outgoing_device_id.empty()) {
        InputAction rel;
        rel.type = InputAction::Type::ReleaseAll;
        rel.target_device_id = outgoing_device_id;
        actions.push_back(std::move(rel));
    }

    for (auto btn : held_buttons_) {
        InputAction a;
        a.type = InputAction::Type::PointerButton;
        a.target_device_id = outgoing_device_id;
        a.button = btn;
        a.pressed = false;
        actions.push_back(std::move(a));
    }
    for (auto k : held_keys_) {
        InputAction a;
        a.type = InputAction::Type::KeyEvent;
        a.target_device_id = outgoing_device_id;
        a.key = k;
        a.pressed = false;
        a.modifiers = Modifiers::None;
        actions.push_back(std::move(a));
    }

    held_buttons_.clear();
    held_keys_.clear();
    held_modifiers_ = Modifiers::None;
    pointer_rem_x_ = 0.0;
    pointer_rem_y_ = 0.0;
    scroll_rem_x_ = 0.0;
    scroll_rem_y_ = 0.0;
    return actions;
}

std::vector<InputAction> InputStateMachine::on_pointer_delta(double dx, double dy) {
    std::vector<InputAction> actions;
    const ScreenNode* cur = workspace_.find_screen(active_screen_id_);
    if (!cur) return actions;

    double nx = cursor_x_ + dx;
    double ny = cursor_y_ + dy;

    if (auto tr = workspace_.evaluate_crossing(active_screen_id_, nx, ny)) {
        const ScreenNode* target = workspace_.find_screen(tr->target_id);
        if (target) {
            std::string outgoing_remote = (owner_ == ControlOwner::RemoteAndroid) ? active_screen_id_ : "";
            auto rel_actions = release_held_inputs_for(outgoing_remote);
            actions.insert(actions.end(), rel_actions.begin(), rel_actions.end());

            if (cur->is_pc) {
                last_pc_screen_id_ = cur->id;
                last_pc_x_ = std::clamp(cursor_x_, 0.0, std::max(0.0, cur->logical_width() - 1.0));
                last_pc_y_ = std::clamp(cursor_y_, 0.0, std::max(0.0, cur->logical_height() - 1.0));
            }

            owner_ = target->is_pc ? ControlOwner::LocalPc : ControlOwner::RemoteAndroid;
            active_screen_id_ = target->id;
            cursor_x_ = tr->target_logical_x;
            cursor_y_ = tr->target_logical_y;

            InputAction sw;
            sw.type = InputAction::Type::SwitchTarget;
            sw.target_device_id = target->is_pc ? "" : target->id;
            sw.crossed_edge = tr->crossed_edge;
            sw.logical_x = cursor_x_;
            sw.logical_y = cursor_y_;
            sw.px_x = tr->target_px_x;
            sw.px_y = tr->target_px_y;
            sw.norm_x = tr->norm_x;
            sw.norm_y = tr->norm_y;
            actions.push_back(sw);

            if (!target->is_pc) {
                InputAction mv;
                mv.type = InputAction::Type::PointerMove;
                mv.target_device_id = target->id;
                mv.logical_x = cursor_x_;
                mv.logical_y = cursor_y_;
                mv.px_x = tr->target_px_x;
                mv.px_y = tr->target_px_y;
                mv.norm_x = tr->norm_x;
                mv.norm_y = tr->norm_y;
                mv.dx = static_cast<int16_t>(std::clamp(std::llround(dx), -32767LL, 32767LL));
                mv.dy = static_cast<int16_t>(std::clamp(std::llround(dy), -32767LL, 32767LL));
                mv.reliable = true;
                actions.push_back(mv);
            }
            return actions;
        }
    }

    // Clamp within current screen
    cursor_x_ = std::clamp(nx, 0.0, std::max(0.0, cur->logical_width() - 0.001));
    cursor_y_ = std::clamp(ny, 0.0, std::max(0.0, cur->logical_height() - 0.001));

    if (owner_ == ControlOwner::RemoteAndroid) {
        InputAction mv;
        mv.type = InputAction::Type::PointerMove;
        mv.target_device_id = cur->id;
        mv.logical_x = cursor_x_;
        mv.logical_y = cursor_y_;
        WorkspaceEngine::logical_to_device_coords(
            *cur, cursor_x_, cursor_y_, mv.px_x, mv.px_y, mv.norm_x, mv.norm_y
        );
        const double total_dx = (std::isfinite(dx) ? dx : 0.0) + pointer_rem_x_;
        const double total_dy = (std::isfinite(dy) ? dy : 0.0) + pointer_rem_y_;
        const long long round_dx = std::llround(total_dx);
        const long long round_dy = std::llround(total_dy);
        pointer_rem_x_ = total_dx - static_cast<double>(round_dx);
        pointer_rem_y_ = total_dy - static_cast<double>(round_dy);
        mv.dx = static_cast<int16_t>(std::clamp(round_dx, -32767LL, 32767LL));
        mv.dy = static_cast<int16_t>(std::clamp(round_dy, -32767LL, 32767LL));
        actions.push_back(mv);
    }

    return actions;
}

std::vector<InputAction> InputStateMachine::on_local_pointer_abs(
    const std::string& pc_screen_id,
    double local_x,
    double local_y
) {
    if (owner_ != ControlOwner::LocalPc) {
        return {};
    }
    if (active_screen_id_.empty()) {
        sync_local_cursor(pc_screen_id, local_x, local_y);
        return {};
    }
    if (pc_screen_id != active_screen_id_) {
        sync_local_cursor(pc_screen_id, local_x, local_y);
        return {};
    }
    double dx = local_x - cursor_x_;
    double dy = local_y - cursor_y_;
    return on_pointer_delta(dx, dy);
}

std::vector<InputAction> InputStateMachine::on_mouse_button(MouseButton button, bool pressed) {
    if (pressed) {
        held_buttons_.insert(button);
    } else {
        held_buttons_.erase(button);
    }

    if (owner_ != ControlOwner::RemoteAndroid) {
        return {};
    }

    InputAction a;
    a.type = InputAction::Type::PointerButton;
    a.target_device_id = active_screen_id_;
    a.button = button;
    a.pressed = pressed;
    if (const ScreenNode* cur = workspace_.find_screen(active_screen_id_)) {
        WorkspaceEngine::logical_to_device_coords(
            *cur, cursor_x_, cursor_y_, a.px_x, a.px_y, a.norm_x, a.norm_y
        );
    }
    return {a};
}

std::vector<InputAction> InputStateMachine::on_scroll(double raw_dx, double raw_dy, double step_scale, bool discrete_wheel) {
    if (owner_ != ControlOwner::RemoteAndroid) {
        scroll_rem_x_ = 0.0;
        scroll_rem_y_ = 0.0;
        return {};
    }
    if (!std::isfinite(raw_dx)) raw_dx = 0.0;
    if (!std::isfinite(raw_dy)) raw_dy = 0.0;
    if (!std::isfinite(step_scale) || step_scale <= 0.0) return {};

    // Clear residual fractional remainder immediately when scroll direction reverses
    if ((raw_dx > 0.0 && scroll_rem_x_ < 0.0) || (raw_dx < 0.0 && scroll_rem_x_ > 0.0)) {
        scroll_rem_x_ = 0.0;
    }
    if ((raw_dy > 0.0 && scroll_rem_y_ < 0.0) || (raw_dy < 0.0 && scroll_rem_y_ > 0.0)) {
        scroll_rem_y_ = 0.0;
    }

    const double scaled_x = raw_dx * step_scale + scroll_rem_x_;
    const double scaled_y = raw_dy * step_scale + scroll_rem_y_;
    const long long trunc_x = static_cast<long long>(std::trunc(scaled_x));
    const long long trunc_y = static_cast<long long>(std::trunc(scaled_y));

    scroll_rem_x_ = scaled_x - static_cast<double>(trunc_x);
    scroll_rem_y_ = scaled_y - static_cast<double>(trunc_y);

    if (trunc_x == 0 && trunc_y == 0) {
        return {};
    }

    // Canonical scroll sign: +raw_dx = scroll viewport right, -raw_dx = scroll viewport left;
    // +raw_dy = scroll viewport up (wheel away), -raw_dy = scroll viewport down (wheel toward user).
    InputAction a;
    a.type = InputAction::Type::PointerScroll;
    a.target_device_id = active_screen_id_;
    a.dx = static_cast<int16_t>(std::clamp(trunc_x, -32767LL, 32767LL));
    a.dy = static_cast<int16_t>(std::clamp(trunc_y, -32767LL, 32767LL));
    a.discrete_wheel = discrete_wheel;
    if (const ScreenNode* cur = workspace_.find_screen(active_screen_id_)) {
        WorkspaceEngine::logical_to_device_coords(
            *cur, cursor_x_, cursor_y_, a.px_x, a.px_y, a.norm_x, a.norm_y
        );
    }
    return {a};
}

void InputStateMachine::update_modifier_state(KeyCode key, bool pressed) {
    if (!is_modifier_key(key)) return;
    auto recompute = [&]() {
        uint8_t m = 0;
        if (held_keys_.count(KeyCode::LeftShift) || held_keys_.count(KeyCode::RightShift)) {
            m |= static_cast<uint8_t>(Modifiers::Shift);
        }
        if (held_keys_.count(KeyCode::LeftCtrl) || held_keys_.count(KeyCode::RightCtrl)) {
            m |= static_cast<uint8_t>(Modifiers::Ctrl);
        }
        if (held_keys_.count(KeyCode::LeftAlt) || held_keys_.count(KeyCode::RightAlt)) {
            m |= static_cast<uint8_t>(Modifiers::Alt);
        }
        if (held_keys_.count(KeyCode::LeftSuper) || held_keys_.count(KeyCode::RightSuper)) {
            m |= static_cast<uint8_t>(Modifiers::Super);
        }
        held_modifiers_ = static_cast<Modifiers>(m);
    };
    (void)pressed;
    recompute();
}

bool InputStateMachine::is_panic_combo_active() const noexcept {
    bool has_ctrl = has_modifier(held_modifiers_, Modifiers::Ctrl);
    bool has_alt = has_modifier(held_modifiers_, Modifiers::Alt);
    bool has_shift = has_modifier(held_modifiers_, Modifiers::Shift);
    bool has_esc = held_keys_.count(KeyCode::Escape) > 0;
    return has_ctrl && has_alt && has_shift && has_esc;
}

std::vector<InputAction> InputStateMachine::on_key_event(KeyCode key, bool pressed, uint32_t unicode_cp) {
    if (pressed) {
        held_keys_.insert(key);
    } else {
        held_keys_.erase(key);
    }
    update_modifier_state(key, pressed);

    // Emergency panic hotkey: Ctrl+Alt+Shift+Esc immediately reclaims control to PC.
    if (pressed && is_panic_combo_active() && owner_ == ControlOwner::RemoteAndroid) {
        return trigger_panic_reclaim(last_pc_screen_id_);
    }

    if (owner_ != ControlOwner::RemoteAndroid) {
        return {};
    }

    InputAction a;
    a.type = InputAction::Type::KeyEvent;
    a.target_device_id = active_screen_id_;
    a.key = key;
    a.pressed = pressed;
    a.modifiers = held_modifiers_;
    a.unicode_cp = unicode_cp;
    return {a};
}

std::vector<InputAction> InputStateMachine::trigger_panic_reclaim(const std::string& fallback_pc_screen_id) {
    std::vector<InputAction> actions;
    if (owner_ == ControlOwner::RemoteAndroid) {
        auto rel = release_held_inputs_for(active_screen_id_);
        actions.insert(actions.end(), rel.begin(), rel.end());
    }
    owner_ = ControlOwner::LocalPc;
    active_screen_id_ = !last_pc_screen_id_.empty() ? last_pc_screen_id_ : fallback_pc_screen_id;
    if (const ScreenNode* pc = workspace_.find_screen(active_screen_id_)) {
        cursor_x_ = std::clamp(last_pc_x_, 0.0, std::max(0.0, pc->logical_width() - 1.0));
        cursor_y_ = std::clamp(last_pc_y_, 0.0, std::max(0.0, pc->logical_height() - 1.0));
    }

    InputAction panic_action;
    panic_action.type = InputAction::Type::PanicReclaim;
    panic_action.target_device_id = "";
    panic_action.logical_x = cursor_x_;
    panic_action.logical_y = cursor_y_;
    actions.push_back(panic_action);
    return actions;
}

std::vector<InputAction> InputStateMachine::on_device_disconnected(
    const std::string& device_id,
    const std::string& fallback_pc_screen_id
) {
    if (owner_ == ControlOwner::RemoteAndroid && active_screen_id_ == device_id) {
        return trigger_panic_reclaim(fallback_pc_screen_id);
    }
    return {};
}

PointerCoalescer::PointerCoalescer(uint64_t interval_us) noexcept
    : interval_us_(interval_us) {}

void PointerCoalescer::set_interval_us(uint64_t interval_us) noexcept {
    interval_us_ = interval_us;
}

void PointerCoalescer::push_delta(double dx, double dy, uint64_t now_us) noexcept {
    const double sdx = std::isfinite(dx) ? dx : 0.0;
    const double sdy = std::isfinite(dy) ? dy : 0.0;
    if (sdx == 0.0 && sdy == 0.0) return;
    accum_dx_ += sdx;
    accum_dy_ += sdy;
    if (!pending_) {
        pending_ = true;
        first_pending_us_ = now_us;
    }
}

bool PointerCoalescer::should_flush(uint64_t now_us) const noexcept {
    if (!pending_) return false;
    if (interval_us_ == 0 || last_flush_us_ == 0) return true;
    return (now_us >= last_flush_us_) && ((now_us - last_flush_us_) >= interval_us_);
}

bool PointerCoalescer::flush(double& out_dx, double& out_dy, uint64_t now_us) noexcept {
    if (!pending_) {
        out_dx = 0.0;
        out_dy = 0.0;
        return false;
    }
    out_dx = accum_dx_;
    out_dy = accum_dy_;
    accum_dx_ = 0.0;
    accum_dy_ = 0.0;
    pending_ = false;
    first_pending_us_ = 0;
    last_flush_us_ = now_us;
    return out_dx != 0.0 || out_dy != 0.0;
}

bool PointerCoalescer::flush_if_due(double& out_dx, double& out_dy, uint64_t now_us) noexcept {
    if (!should_flush(now_us)) {
        out_dx = 0.0;
        out_dy = 0.0;
        return false;
    }
    return flush(out_dx, out_dy, now_us);
}

void PointerCoalescer::reset() noexcept {
    accum_dx_ = 0.0;
    accum_dy_ = 0.0;
    first_pending_us_ = 0;
    last_flush_us_ = 0;
    pending_ = false;
}

} // namespace nethrlink
