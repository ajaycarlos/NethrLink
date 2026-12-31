#include <catch2/catch_test_macros.hpp>

#include "nethrlink/state_machine.hpp"

#include <cmath>
#include <limits>

using namespace nethrlink;

TEST_CASE("InputStateMachine switches mouse and keyboard atomically and releases held inputs", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "phone-1", .name = "Phone", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 1080, .height_px = 2160, .dpi_scale = 2.0
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1910.0, 500.0);
    REQUIRE(sm.owner() == ControlOwner::LocalPc);

    // Hold Shift while moving across boundary into Android
    sm.on_key_event(KeyCode::LeftShift, true);
    auto actions = sm.on_pointer_delta(20.0, 0.0);

    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
    REQUIRE(sm.active_screen_id() == "phone-1");
    REQUIRE(actions.size() >= 2);
    REQUIRE(actions.front().type == InputAction::Type::KeyEvent);
    REQUIRE(actions.front().pressed == false);
    REQUIRE(actions.front().key == KeyCode::LeftShift);

    bool saw_switch = false;
    bool saw_move = false;
    for (const auto& a : actions) {
        if (a.type == InputAction::Type::SwitchTarget && a.target_device_id == "phone-1") saw_switch = true;
        if (a.type == InputAction::Type::PointerMove && a.target_device_id == "phone-1") saw_move = true;
    }
    REQUIRE(saw_switch);
    REQUIRE(saw_move);

    // While on Android, keys and mouse buttons target phone-1 together
    auto key_actions = sm.on_key_event(KeyCode::A, true, 'a');
    REQUIRE(key_actions.size() == 1);
    REQUIRE(key_actions[0].target_device_id == "phone-1");

    auto btn_actions = sm.on_mouse_button(MouseButton::Left, true);
    REQUIRE(btn_actions.size() == 1);
    REQUIRE(btn_actions[0].target_device_id == "phone-1");

    // Moving back across left edge returns both mouse and keyboard to PC & emits ReleaseAll
    auto back_actions = sm.on_pointer_delta(-25.0, 0.0);
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(sm.active_screen_id() == "pc-0");
    bool saw_release_all = false;
    for (const auto& a : back_actions) {
        if (a.type == InputAction::Type::ReleaseAll && a.target_device_id == "phone-1") {
            saw_release_all = true;
        }
    }
    REQUIRE(saw_release_all);
}

TEST_CASE("InputStateMachine panic hotkey Ctrl+Alt+Shift+Esc reclaims PC input", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{.id = "pc-0", .name = "PC", .is_pc = true, .width_px = 1920, .height_px = 1080});
    ws.upsert_screen(ScreenNode{.id = "phone-1", .name = "Phone", .is_pc = false, .x = 1920.0, .width_px = 1080, .height_px = 2160, .dpi_scale = 2.0});

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 300.0);
    sm.on_pointer_delta(15.0, 0.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    sm.on_key_event(KeyCode::LeftCtrl, true);
    sm.on_key_event(KeyCode::LeftAlt, true);
    sm.on_key_event(KeyCode::LeftShift, true);
    auto panic = sm.on_key_event(KeyCode::Escape, true);

    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(sm.active_screen_id() == "pc-0");
    bool saw_panic = false;
    for (const auto& a : panic) {
        if (a.type == InputAction::Type::PanicReclaim) saw_panic = true;
    }
    REQUIRE(saw_panic);
}

TEST_CASE("InputStateMachine respects live Active Portal Edges toggles and local abs edge push", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "eDP-1", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080,
        .active_edges = Edge::Left | Edge::Top | Edge::Bottom // Right disabled initially
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "samsung SM-X115", .is_pc = false,
        .transport = TransportType::UsbAdb,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.5,
        .active_edges = Edge::All
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 300.0);

    // Push past Right edge while Right is disabled -> stays LocalPc
    auto blocked = sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(blocked.empty());

    // Toggle Right edge ON live -> push past Right edge transitions atomically to RemoteAndroid
    ws.find_screen("pc-0")->active_edges = ws.find_screen("pc-0")->active_edges | Edge::Right;
    auto enter = sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
    REQUIRE(sm.active_screen_id() == "adb:TEST-TABLET-1");

    bool saw_switch = false;
    for (const auto& a : enter) {
        if (a.type == InputAction::Type::SwitchTarget &&
            a.target_device_id == "adb:TEST-TABLET-1" &&
            a.crossed_edge == Edge::Right) {
            saw_switch = true;
        }
    }
    REQUIRE(saw_switch);

    // Move back left across boundary -> returns to LocalPc and emits ReleaseAll even with no held inputs
    auto leave = sm.on_pointer_delta(-20.0, 0.0);
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(sm.active_screen_id() == "pc-0");
    bool saw_release_on_leave = false;
    bool saw_return_switch = false;
    for (const auto& a : leave) {
        if (a.type == InputAction::Type::ReleaseAll && a.target_device_id == "adb:TEST-TABLET-1") {
            saw_release_on_leave = true;
        }
        if (a.type == InputAction::Type::SwitchTarget && a.target_device_id.empty()) {
            saw_return_switch = true;
        }
    }
    REQUIRE(saw_release_on_leave);
    REQUIRE(saw_return_switch);
}

TEST_CASE("InputStateMachine tracks remote pointer movement and emits ReleaseAll on panic reclaim", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.33125
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 400.0);
    auto enter = sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    auto m1 = sm.on_pointer_delta(120.0, 80.0);
    REQUIRE(m1.size() == 1);
    REQUIRE(m1[0].type == InputAction::Type::PointerMove);
    uint16_t x1 = m1[0].norm_x;
    uint16_t y1 = m1[0].norm_y;
    REQUIRE(x1 > 0);

    auto m2 = sm.on_pointer_delta(120.0, 80.0);
    REQUIRE(m2.size() == 1);
    REQUIRE(m2[0].type == InputAction::Type::PointerMove);
    REQUIRE(m2[0].norm_x > x1);
    REQUIRE(m2[0].norm_y > y1);

    auto panic = sm.trigger_panic_reclaim("pc-0");
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    bool saw_release = false;
    bool saw_panic = false;
    for (const auto& a : panic) {
        if (a.type == InputAction::Type::ReleaseAll && a.target_device_id == "adb:TEST-TABLET-1") {
            saw_release = true;
        }
        if (a.type == InputAction::Type::PanicReclaim) {
            saw_panic = true;
        }
    }
    REQUIRE(saw_release);
    REQUIRE(saw_panic);
}

TEST_CASE("InputStateMachine tracks Ctrl, Alt, Super modifier chords accurately on press and release", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.5
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 300.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    // Ctrl+C chord
    auto ctrl_down = sm.on_key_event(KeyCode::LeftCtrl, true);
    REQUIRE(ctrl_down.size() == 1);
    REQUIRE(has_modifier(ctrl_down[0].modifiers, Modifiers::Ctrl));

    auto c_down = sm.on_key_event(KeyCode::C, true, 0);
    REQUIRE(c_down.size() == 1);
    REQUIRE(c_down[0].key == KeyCode::C);
    REQUIRE(c_down[0].pressed == true);
    REQUIRE(has_modifier(c_down[0].modifiers, Modifiers::Ctrl));

    auto c_up = sm.on_key_event(KeyCode::C, false, 0);
    REQUIRE(has_modifier(c_up[0].modifiers, Modifiers::Ctrl));
    auto ctrl_up = sm.on_key_event(KeyCode::LeftCtrl, false);
    REQUIRE(ctrl_up[0].modifiers == Modifiers::None);

    // Alt+Tab chord (consecutive Tab while Alt stays held)
    sm.on_key_event(KeyCode::LeftAlt, true);
    auto tab1 = sm.on_key_event(KeyCode::Tab, true);
    REQUIRE(has_modifier(tab1[0].modifiers, Modifiers::Alt));
    sm.on_key_event(KeyCode::Tab, false);
    auto tab2 = sm.on_key_event(KeyCode::Tab, true);
    REQUIRE(has_modifier(tab2[0].modifiers, Modifiers::Alt));
    sm.on_key_event(KeyCode::Tab, false);
    auto alt_up = sm.on_key_event(KeyCode::LeftAlt, false);
    REQUIRE(alt_up[0].modifiers == Modifiers::None);

    // Super+D chord
    sm.on_key_event(KeyCode::LeftSuper, true);
    auto d_down = sm.on_key_event(KeyCode::D, true);
    REQUIRE(has_modifier(d_down[0].modifiers, Modifiers::Super));
    sm.on_key_event(KeyCode::D, false);
    auto super_up = sm.on_key_event(KeyCode::LeftSuper, false);
    REQUIRE(super_up[0].modifiers == Modifiers::None);
}

TEST_CASE("InputStateMachine preserves canonical horizontal and vertical scroll sign convention", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.5
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 300.0);

    // Scroll ignored while LocalPc owns input
    REQUIRE(sm.on_scroll(-1.0, 1.0).empty());

    // Enter RemoteAndroid
    sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    // Horizontal left (-1.0) -> dx = -120; horizontal right (+1.0) -> dx = +120
    auto left = sm.on_scroll(-1.0, 0.0);
    REQUIRE(left.size() == 1);
    REQUIRE(left[0].type == InputAction::Type::PointerScroll);
    REQUIRE(left[0].dx == -120);
    REQUIRE(left[0].dy == 0);

    auto right = sm.on_scroll(1.0, 0.0);
    REQUIRE(right.size() == 1);
    REQUIRE(right[0].dx == 120);
    REQUIRE(right[0].dy == 0);

    // Vertical up (+1.0) -> dy = +120; vertical down (-1.0) -> dy = -120
    auto up = sm.on_scroll(0.0, 1.0);
    REQUIRE(up.size() == 1);
    REQUIRE(up[0].dx == 0);
    REQUIRE(up[0].dy == 120);

    auto down = sm.on_scroll(0.0, -1.0);
    REQUIRE(down.size() == 1);
    REQUIRE(down[0].dx == 0);
    REQUIRE(down[0].dy == -120);
}

TEST_CASE("InputStateMachine accumulates sub-unit fractional scroll deltas without loss", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.5
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 300.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    // 0.004 * 120 = 0.48 units -> buffered until it crosses 1.0
    REQUIRE(sm.on_scroll(0.0, 0.004).empty());
    REQUIRE(sm.on_scroll(0.0, 0.004).empty()); // 0.96
    auto third = sm.on_scroll(0.0, 0.004);     // 1.44 -> emits 1, keeps 0.44
    REQUIRE(third.size() == 1);
    REQUIRE(third[0].dy == 1);

    // Subtle touchpad tick (1/8th notch = 15 units)
    auto fine = sm.on_scroll(0.0, 0.125); // 15.0 + 0.44 = 15.44 -> emits 15
    REQUIRE(fine.size() == 1);
    REQUIRE(fine[0].dy == 15);

    // Direction reversal clears positive remainder immediately
    auto rev = sm.on_scroll(0.0, -0.125);
    REQUIRE(rev.size() == 1);
    REQUIRE(rev[0].dy == -15);
}

TEST_CASE("InputStateMachine distinguishes discrete wheel notches from smooth touchpad scroll", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.5
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 300.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    auto smooth = sm.on_scroll(0.0, -0.25, 120.0, false);
    REQUIRE(smooth.size() == 1);
    REQUIRE(smooth[0].dy == -30);
    REQUIRE_FALSE(smooth[0].discrete_wheel);

    auto wheel = sm.on_scroll(0.0, -1.0, 120.0, true);
    REQUIRE(wheel.size() == 1);
    REQUIRE(wheel[0].dy == -120);
    REQUIRE(wheel[0].discrete_wheel);
}

TEST_CASE("InputStateMachine forwards text keys, Shift+Enter, Space, and Backspace to Android", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.5
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 300.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    // Spacebar with unicode codepoint
    auto space_down = sm.on_key_event(KeyCode::Space, true, ' ');
    REQUIRE(space_down.size() == 1);
    REQUIRE(space_down[0].type == InputAction::Type::KeyEvent);
    REQUIRE(space_down[0].key == KeyCode::Space);
    REQUIRE(space_down[0].unicode_cp == ' ');
    sm.on_key_event(KeyCode::Space, false, 0);

    // Shift+Enter chord for newline insertion in multi-line chat composers
    sm.on_key_event(KeyCode::LeftShift, true);
    auto shift_enter = sm.on_key_event(KeyCode::Enter, true, '\n');
    REQUIRE(shift_enter.size() == 1);
    REQUIRE(shift_enter[0].key == KeyCode::Enter);
    REQUIRE(has_modifier(shift_enter[0].modifiers, Modifiers::Shift));
    sm.on_key_event(KeyCode::Enter, false, 0);
    sm.on_key_event(KeyCode::LeftShift, false);

    // Backspace
    auto bs = sm.on_key_event(KeyCode::Backspace, true, 0);
    REQUIRE(bs.size() == 1);
    REQUIRE(bs[0].key == KeyCode::Backspace);
    REQUIRE(bs[0].modifiers == Modifiers::None);
}

TEST_CASE("InputStateMachine tracks direct fractional cursor coordinates across edge entry", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.33125
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.5, 400.0);

    // Cross into Android directly from crossing overshoot without artificial inset
    auto enter = sm.on_pointer_delta(2.5, 0.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
    REQUIRE(sm.cursor_x() >= 1.0);

    // Direct double-precision tracking accumulates small movements accurately
    double start_x = sm.cursor_x();
    for (int i = 0; i < 5; ++i) {
        auto mv = sm.on_pointer_delta(0.4, 0.0);
        REQUIRE(mv.size() == 1);
    }
    REQUIRE(sm.cursor_x() >= start_x + 1.99);

    // Zero delta produces no redundant PointerMove
    REQUIRE(sm.on_pointer_delta(0.0, 0.0).empty());

    // Intentional leftward flick leaves back to PC
    sm.on_pointer_delta(-10.0, 0.0);
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
}

TEST_CASE("InputStateMachine clears horizontal and vertical scroll remainders independently on reversal", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.33125
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 300.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    // Accumulate horizontal + vertical sub-unit remainders
    REQUIRE(sm.on_scroll(0.004, 0.004).empty());
    REQUIRE(sm.on_scroll(0.004, 0.004).empty());
    // Reverse X only while continuing Y: X remainder clears, Y remainder completes 1 unit
    auto mix = sm.on_scroll(-0.002, 0.004);
    REQUIRE(mix.size() == 1);
    REQUIRE(mix[0].dx == 0);
    REQUIRE(mix[0].dy == 1);
}

TEST_CASE("InputStateMachine supports 1-3px micro-tracking, live drag, right/middle click, 2D scroll, and 10x rapid re-entry", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:TEST-TABLET-1", .name = "SM-X115", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 1.33125
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1919.0, 400.0);

    // 10x rapid PC <-> SM-X115 crossing cycles never leave cursor stuck or corrupt owner state
    for (int cycle = 0; cycle < 10; ++cycle) {
        auto enter = sm.on_local_pointer_abs("pc-0", 1926.0, 400.0 + cycle);
        REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
        REQUIRE(sm.active_screen_id() == "adb:TEST-TABLET-1");
        REQUIRE(enter.size() == 2);
        REQUIRE(enter[1].reliable);

        auto leave = sm.on_pointer_delta(-10.0, 0.0);
        REQUIRE(sm.owner() == ControlOwner::LocalPc);
        REQUIRE(sm.active_screen_id() == "pc-0");
        REQUIRE(leave.front().type == InputAction::Type::ReleaseAll);
        sm.sync_local_cursor("pc-0", 1919.0, 400.0);
    }

    // Re-enter and perform 1-3px micro-tracking steps
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
    double prev_x = sm.cursor_x();
    for (int i = 0; i < 4; ++i) {
        auto mv = sm.on_pointer_delta(1.5, 1.0);
        REQUIRE(mv.size() == 1);
        REQUIRE(mv[0].type == InputAction::Type::PointerMove);
    }
    REQUIRE(sm.cursor_x() == prev_x + 6.0);

    // Click-and-drag sequence emits continuous moves while held and releases cleanly
    auto down = sm.on_mouse_button(MouseButton::Left, true);
    REQUIRE(down.size() == 1);
    REQUIRE(down[0].pressed == true);
    REQUIRE(down[0].button == MouseButton::Left);
    auto drag_mv = sm.on_pointer_delta(40.0, 0.0);
    REQUIRE(drag_mv.size() == 1);
    REQUIRE(drag_mv[0].type == InputAction::Type::PointerMove);
    auto up = sm.on_mouse_button(MouseButton::Left, false);
    REQUIRE(up.size() == 1);
    REQUIRE(up[0].pressed == false);

    // Right and middle clicks preserve target coordinates without interfering with left state
    auto rclick = sm.on_mouse_button(MouseButton::Right, true);
    REQUIRE(rclick.size() == 1);
    REQUIRE(rclick[0].button == MouseButton::Right);
    sm.on_mouse_button(MouseButton::Right, false);
    auto mclick = sm.on_mouse_button(MouseButton::Middle, true);
    REQUIRE(mclick.size() == 1);
    REQUIRE(mclick[0].button == MouseButton::Middle);
    sm.on_mouse_button(MouseButton::Middle, false);

    // Combined 2D diagonal scroll & clamping safety
    auto diag = sm.on_scroll(-0.25, -0.5, 120.0, false);
    REQUIRE(diag.size() == 1);
    REQUIRE(diag[0].dx == -30);
    REQUIRE(diag[0].dy == -60);
    auto sat = sm.on_scroll(500.0, 0.0, 120.0, false);
    REQUIRE(sat.size() == 1);
    REQUIRE(sat[0].dx == 32767);
    // Subsequent small negative scroll does not get polluted by prior overflow remainder
    auto after_sat = sm.on_scroll(-0.1, 0.0, 120.0, false);
    REQUIRE(after_sat.size() == 1);
    REQUIRE(after_sat[0].dx == -12);
    REQUIRE(after_sat[0].scroll_flags == 0);
}

TEST_CASE("InputStateMachine maps Ctrl+Scroll to pinch zoom and Alt+Scroll to two-finger pan") {
    WorkspaceEngine ws;
    ScreenNode pc;
    pc.id = "pc-0";
    pc.width_px = 1920;
    pc.height_px = 1080;
    pc.active_edges = Edge::Right;
    ScreenNode tab;
    tab.id = "tab-1";
    tab.is_pc = false;
    tab.connected = true;
    tab.width_px = 800;
    tab.height_px = 1340;
    tab.x = 1920;
    tab.active_edges = Edge::Left;
    ws.set_screens({pc, tab});

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1910.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    sm.on_key_event(KeyCode::LeftCtrl, true);
    auto pinch = sm.on_scroll(0.0, 1.0, 120.0, true);
    REQUIRE(pinch.size() == 1);
    REQUIRE((pinch[0].scroll_flags & 0x02) != 0);
    REQUIRE((pinch[0].scroll_flags & 0x01) != 0);
    sm.on_key_event(KeyCode::LeftCtrl, false);

    sm.on_key_event(KeyCode::LeftAlt, true);
    auto two = sm.on_scroll(-0.5, 0.0, 120.0, false);
    REQUIRE(two.size() == 1);
    REQUIRE((two[0].scroll_flags & 0x04) != 0);
    REQUIRE((two[0].scroll_flags & 0x02) == 0);
    sm.on_key_event(KeyCode::LeftAlt, false);
}

TEST_CASE("InputStateMachine releases held modifiers and mouse buttons on RemoteAndroid exit", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab-1", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 300.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 300.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    sm.on_key_event(KeyCode::LeftCtrl, true);
    sm.on_mouse_button(MouseButton::Left, true);
    sm.on_mouse_button(MouseButton::Back, true);
    REQUIRE(has_modifier(sm.held_modifiers(), Modifiers::Ctrl));

    auto exit_actions = sm.on_pointer_delta(-50.0, 0.0);
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(sm.held_modifiers() == Modifiers::None);
    bool saw_release_all = false;
    for (const auto& a : exit_actions) {
        if (a.type == InputAction::Type::ReleaseAll && a.target_device_id == "tab-1") {
            saw_release_all = true;
        }
    }
    REQUIRE(saw_release_all);
}

TEST_CASE("InputStateMachine supports double-click and live drag without coordinate drift", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab-1", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 500.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 500.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    // Rapid double-click at identical target spot
    for (int click = 0; click < 2; ++click) {
        auto d = sm.on_mouse_button(MouseButton::Left, true);
        auto u = sm.on_mouse_button(MouseButton::Left, false);
        REQUIRE(d.size() == 1);
        REQUIRE(u.size() == 1);
        REQUIRE(d[0].norm_x == u[0].norm_x);
        REQUIRE(d[0].norm_y == u[0].norm_y);
    }

    // Hold Left and drag across 25 delta steps
    auto drag_start = sm.on_mouse_button(MouseButton::Left, true);
    REQUIRE(drag_start[0].pressed == true);
    for (int i = 0; i < 25; ++i) {
        auto step = sm.on_pointer_delta(2.0, 1.5);
        REQUIRE(step.size() == 1);
        REQUIRE(step[0].type == InputAction::Type::PointerMove);
    }
    auto drag_end = sm.on_mouse_button(MouseButton::Left, false);
    REQUIRE(drag_end[0].pressed == false);
    REQUIRE(drag_end[0].px_x > drag_start[0].px_x + 40);
}

TEST_CASE("InputStateMachine reclaims PC control immediately on remote disconnect", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "adb:tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 350.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 350.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);

    sm.on_mouse_button(MouseButton::Left, true);
    auto disc_actions = sm.on_device_disconnected("adb:tab", "pc-0");
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(sm.active_screen_id() == "pc-0");
    REQUIRE_FALSE(disc_actions.empty());
}

TEST_CASE("InputStateMachine forwards Alt+Tab and Super shortcuts with accurate modifier bitmasks", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 200.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 200.0);

    sm.on_key_event(KeyCode::LeftAlt, true);
    auto tab_ev = sm.on_key_event(KeyCode::Tab, true);
    REQUIRE(tab_ev.size() == 1);
    REQUIRE(tab_ev[0].key == KeyCode::Tab);
    REQUIRE(has_modifier(tab_ev[0].modifiers, Modifiers::Alt));
    sm.on_key_event(KeyCode::Tab, false);
    sm.on_key_event(KeyCode::LeftAlt, false);
}

TEST_CASE("InputStateMachine suppresses remote actions while ControlOwner is LocalPc", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({ScreenNode{.id = "pc-0", .is_pc = true, .width_px = 1920, .height_px = 1080, .connected = true}});
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 500.0, 500.0);

    REQUIRE(sm.on_mouse_button(MouseButton::Left, true).empty());
    REQUIRE(sm.on_scroll(0.0, -1.0, 120.0, true).empty());
    REQUIRE(sm.on_key_event(KeyCode::A, true, 'a').empty());
}

TEST_CASE("InputStateMachine ignores non-finite pointer and scroll deltas", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 200.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 200.0);
    REQUIRE(sm.on_pointer_delta(std::numeric_limits<double>::quiet_NaN(), 0.0).empty());
    REQUIRE(sm.on_scroll(std::numeric_limits<double>::infinity(), 0.0, 120.0, true).empty());
}

TEST_CASE("InputStateMachine forwards Right, Middle, Back, and Forward button transitions cleanly", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 200.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 200.0);
    for (MouseButton b : {MouseButton::Right, MouseButton::Middle, MouseButton::Back, MouseButton::Forward}) {
        auto d = sm.on_mouse_button(b, true);
        auto u = sm.on_mouse_button(b, false);
        REQUIRE(d.size() == 1);
        REQUIRE(u.size() == 1);
        REQUIRE(d[0].button == b);
        REQUIRE(d[0].pressed == true);
        REQUIRE(u[0].pressed == false);
    }
}

TEST_CASE("InputStateMachine tracks Ctrl+Scroll even when RightCtrl is held", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 200.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 200.0);

    sm.on_key_event(KeyCode::RightCtrl, true);
    auto pinch = sm.on_scroll(0.0, -1.0, 120.0, true);
    REQUIRE(pinch.size() == 1);
    REQUIRE((pinch[0].scroll_flags & 0x02) != 0);
    sm.on_key_event(KeyCode::RightCtrl, false);
}

TEST_CASE("InputStateMachine clamps remote cursor coordinates when entering via local pointer abs", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1918.0, 500.0);
    sm.on_local_pointer_abs("pc-0", 2500.0, 500.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
    REQUIRE(sm.cursor_x() >= 0.0);
    REQUIRE(sm.cursor_x() <= 800.0);
}

TEST_CASE("InputStateMachine is_panic_combo_active clears cleanly after Escape release", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({ScreenNode{.id = "pc-0", .is_pc = true, .width_px = 1920, .height_px = 1080, .connected = true}});
    InputStateMachine sm(ws);
    sm.on_key_event(KeyCode::LeftCtrl, true);
    sm.on_key_event(KeyCode::LeftAlt, true);
    sm.on_key_event(KeyCode::LeftShift, true);
    sm.on_key_event(KeyCode::Escape, true);
    REQUIRE(sm.is_panic_combo_active());
    sm.on_key_event(KeyCode::Escape, false);
    REQUIRE_FALSE(sm.is_panic_combo_active());
}

TEST_CASE("InputStateMachine blocks LocalPc edge crossing while mouse button is held and deduplicates duplicate press", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "adb:tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);

    // Holding Left button while dragging on LocalPc must not accidentally cross into RemoteAndroid
    REQUIRE(sm.on_mouse_button(MouseButton::Left, true).empty());
    auto blocked = sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);
    REQUIRE(blocked.empty());
    REQUIRE(sm.owner() == ControlOwner::LocalPc);

    // Release Left button -> subsequent push across edge transitions cleanly
    REQUIRE(sm.on_mouse_button(MouseButton::Left, false).empty());
    auto entered = sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
    REQUIRE(entered.size() == 2);

    // Duplicate Left press while already held on RemoteAndroid is deduplicated
    auto first_down = sm.on_mouse_button(MouseButton::Left, true);
    REQUIRE(first_down.size() == 1);
    auto dup_down = sm.on_mouse_button(MouseButton::Left, true);
    REQUIRE(dup_down.empty());
    auto up = sm.on_mouse_button(MouseButton::Left, false);
    REQUIRE(up.size() == 1);
}

TEST_CASE("InputStateMachine preserves positive and negative horizontal scroll signs", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);

    auto right = sm.on_scroll(1.0, 0.0, 120.0, false);
    REQUIRE(right.size() == 1);
    REQUIRE(right[0].dx == 120);
    REQUIRE(right[0].dy == 0);
    REQUIRE(right[0].scroll_flags == 0);

    auto left = sm.on_scroll(-1.0, 0.0, 120.0, false);
    REQUIRE(left.size() == 1);
    REQUIRE(left[0].dx == -120);
    REQUIRE(left[0].dy == 0);
}

TEST_CASE("InputStateMachine clears fractional horizontal remainder on direction reversal", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);

    REQUIRE(sm.on_scroll(0.004, 0.0, 120.0, false).empty());
    auto rev = sm.on_scroll(-0.01, 0.0, 120.0, false);
    REQUIRE(rev.size() == 1);
    REQUIRE(rev[0].dx == -1);
}

TEST_CASE("InputStateMachine accumulates sub-unit horizontal touchpad ticks until whole integer", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);

    REQUIRE(sm.on_scroll(0.004, 0.0, 120.0, false).empty());
    auto second = sm.on_scroll(0.005, 0.0, 120.0, false);
    REQUIRE(second.size() == 1);
    REQUIRE(second[0].dx == 1);
}

TEST_CASE("InputStateMachine clamps extreme horizontal scroll bursts to int16 limits", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);

    auto huge = sm.on_scroll(500.0, -500.0, 120.0, false);
    REQUIRE(huge.size() == 1);
    REQUIRE(huge[0].dx == 32767);
    REQUIRE(huge[0].dy == -32767);
}

TEST_CASE("InputStateMachine sets two-finger flag on Alt+horizontal scroll", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);

    sm.on_key_event(KeyCode::LeftAlt, true);
    auto pan = sm.on_scroll(-1.0, 0.0, 120.0, false);
    REQUIRE(pan.size() == 1);
    REQUIRE((pan[0].scroll_flags & 0x04) != 0);
    REQUIRE(pan[0].dx == -120);
    sm.on_key_event(KeyCode::LeftAlt, false);
}

TEST_CASE("InputStateMachine ignores scroll events while LocalPc owns control", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 500.0, 500.0);
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(sm.on_scroll(-2.0, 1.0, 120.0, false).empty());
}

TEST_CASE("InputStateMachine filters non-finite scroll deltas safely", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);

    REQUIRE(sm.on_scroll(std::numeric_limits<double>::quiet_NaN(), std::numeric_limits<double>::infinity(), 120.0, false).empty());
}

TEST_CASE("InputStateMachine sets discrete wheel flag when discrete_wheel is true", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);

    auto wheel = sm.on_scroll(1.0, 0.0, 120.0, true);
    REQUIRE(wheel.size() == 1);
    REQUIRE((wheel[0].scroll_flags & 0x01) != 0);
}

TEST_CASE("InputStateMachine maps current cursor position into horizontal scroll normalized coords", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 670.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 670.0);

    auto act = sm.on_scroll(-1.0, 0.0, 120.0, false);
    REQUIRE(act.size() == 1);
    REQUIRE(act[0].target_device_id == "tab");
    REQUIRE(act[0].norm_y > 20000);
}

TEST_CASE("InputStateMachine rejects scroll with non-positive step_scale", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);

    REQUIRE(sm.on_scroll(1.0, 0.0, 0.0, false).empty());
    REQUIRE(sm.on_scroll(1.0, 0.0, -10.0, false).empty());
}

TEST_CASE("InputStateMachine clears residual scroll state when returning to LocalPc", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);
    sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);
    REQUIRE(sm.on_scroll(0.004, 0.0, 120.0, false).empty());

    // Push past left edge back to pc-0
    sm.on_pointer_delta(-50.0, 0.0);
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(sm.on_scroll(0.004, 0.0, 120.0, false).empty());
}

TEST_CASE("InputStateMachine handles extreme deltas, NaN/Inf, and RELEASE_ALL idempotency", "[state]") {
    WorkspaceEngine ws;
    ws.set_screens({
        ScreenNode{.id = "pc-0", .is_pc = true, .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080, .active_edges = Edge::Right, .connected = true},
        ScreenNode{.id = "tab", .is_pc = false, .x = 1920.0, .y = 0.0, .width_px = 800, .height_px = 1340, .active_edges = Edge::Left, .connected = true}
    });
    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 400.0);

    // Non-finite cursor coordinates must not poison cursor state
    sm.sync_local_cursor("pc-0", std::numeric_limits<double>::quiet_NaN(), std::numeric_limits<double>::infinity());
    REQUIRE(std::isfinite(sm.cursor_x()));
    REQUIRE(std::isfinite(sm.cursor_y()));
    REQUIRE(sm.on_local_pointer_abs("pc-0", std::numeric_limits<double>::quiet_NaN(), 400.0).empty());

    // Enter Android screen cleanly
    auto enter = sm.on_local_pointer_abs("pc-0", 1925.0, 400.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
    REQUIRE_FALSE(enter.empty());

    // Extreme finite deltas must clamp preserving sign without llround overflow UB
    auto huge_pos = sm.on_pointer_delta(1e25, -1e25);
    REQUIRE(huge_pos.size() == 1);
    REQUIRE(huge_pos[0].dx == 32767);
    REQUIRE(huge_pos[0].dy == -32767);
    REQUIRE(std::isfinite(sm.cursor_x()));
    REQUIRE(std::isfinite(sm.cursor_y()));

    // Extreme scroll deltas must clamp without float-cast-overflow UB
    auto scroll_huge = sm.on_scroll(1e307, -1e307, 120.0, false);
    REQUIRE(scroll_huge.size() == 1);
    REQUIRE(scroll_huge[0].dx == 32767);
    REQUIRE(scroll_huge[0].dy == -32767);

    REQUIRE(sm.on_scroll(std::numeric_limits<double>::quiet_NaN(), std::numeric_limits<double>::infinity(), 120.0, false).empty());

    // Simultaneous scroll + key + modifier chord + mouse button, followed by idempotent RELEASE_ALL / disconnect
    REQUIRE(sm.on_key_event(KeyCode::LeftCtrl, true).size() == 1);
    REQUIRE(sm.on_key_event(KeyCode::A, true, 'a').size() == 1);
    REQUIRE(sm.on_mouse_button(MouseButton::Left, true).size() == 1);
    auto chord_scroll = sm.on_scroll(0.0, -1.0, 120.0, true);
    REQUIRE(chord_scroll.size() == 1);
    REQUIRE(has_modifier(chord_scroll[0].modifiers, Modifiers::Ctrl));

    auto rel1 = sm.on_device_disconnected("tab", "pc-0");
    REQUIRE(rel1.size() >= 2);
    REQUIRE(std::any_of(rel1.begin(), rel1.end(), [](const InputAction& a) { return a.type == InputAction::Type::ReleaseAll; }));
    REQUIRE(sm.owner() == ControlOwner::LocalPc);
    REQUIRE(sm.on_device_disconnected("tab", "pc-0").empty());

    auto rel2 = sm.trigger_panic_reclaim("pc-0");
    REQUIRE(rel2.size() == 1);
    REQUIRE(rel2[0].type == InputAction::Type::PanicReclaim);
}

TEST_CASE("InputStateMachine on_device_orientation_changed handles 180 to 90/270 transitions and cancels active drags", "[state]") {
    WorkspaceEngine ws;
    ws.upsert_screen(ScreenNode{
        .id = "pc-0", .name = "PC", .is_pc = true,
        .x = 0.0, .y = 0.0, .width_px = 1920, .height_px = 1080,
        .active_edges = Edge::All, .connected = true
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:m2006", .name = "M2006C3LII", .is_pc = false,
        .x = 1920.0, .y = 0.0, .width_px = 720, .height_px = 1600, .dpi_scale = 2.0,
        .orientation = Orientation::Deg180, .active_edges = Edge::All, .connected = true
    });
    ws.upsert_screen(ScreenNode{
        .id = "adb:sm-x115", .name = "SM-X115", .is_pc = false,
        .x = -1007.0, .y = 0.0, .width_px = 800, .height_px = 1340, .dpi_scale = 213.0 / 160.0,
        .orientation = Orientation::Deg90, .active_edges = Edge::All, .connected = true
    });

    InputStateMachine sm(ws);
    sm.sync_local_cursor("pc-0", 1915.0, 500.0);
    // Enter Xiaomi in 180° portrait (logical 360x800)
    auto enter = sm.on_pointer_delta(20.0, 0.0);
    REQUIRE(sm.owner() == ControlOwner::RemoteAndroid);
    REQUIRE(sm.active_screen_id() == "adb:m2006");
    REQUIRE(!enter.empty());

    // Move near bottom of portrait screen (y=780) and start dragging + holding Shift
    sm.on_pointer_delta(100.0, 280.0);
    REQUIRE(sm.cursor_y() > 700.0);
    REQUIRE(sm.on_mouse_button(MouseButton::Left, true).size() == 1);
    REQUIRE(sm.on_key_event(KeyCode::LeftShift, true).size() == 1);

    // Rotation on a DIFFERENT device (SM-X115) must be a no-op for active control on Xiaomi
    REQUIRE(sm.on_device_orientation_changed("adb:sm-x115").empty());

    // Rotate Xiaomi from 180° portrait (360x800 logical) -> 90° landscape (800x360 logical)
    ws.find_screen("adb:m2006")->orientation = Orientation::Deg90;
    auto rot_actions = sm.on_device_orientation_changed("adb:m2006");
    REQUIRE(rot_actions.size() == 2);
    REQUIRE(rot_actions[0].type == InputAction::Type::PointerButton);
    REQUIRE(rot_actions[0].button == MouseButton::Left);
    REQUIRE(rot_actions[0].pressed == false);
    REQUIRE(rot_actions[1].type == InputAction::Type::PointerMove);
    REQUIRE(rot_actions[1].reliable == true);
    REQUIRE(sm.cursor_y() < 360.0);
    REQUIRE(rot_actions[1].px_y == 719);
    // Held keyboard modifier survives rotation cleanly
    REQUIRE(has_modifier(sm.held_modifiers(), Modifiers::Shift));

    // Positive deltas after 180 -> 90 rotation move strictly +X and +Y
    double prev_x = sm.cursor_x();
    auto mv = sm.on_pointer_delta(40.0, -50.0);
    REQUIRE(mv.size() == 1);
    REQUIRE(sm.cursor_x() > prev_x);
    REQUIRE(mv[0].dx == 40);
    REQUIRE(mv[0].dy == -50);
    REQUIRE(mv[0].px_x > rot_actions[1].px_x);
    REQUIRE(mv[0].px_y < rot_actions[1].px_y);

    // Flip to 270° reverse landscape — axes stay non-inverted
    ws.find_screen("adb:m2006")->orientation = Orientation::Deg270;
    auto rot270 = sm.on_device_orientation_changed("adb:m2006");
    REQUIRE(rot270.size() == 1);
    REQUIRE(rot270[0].type == InputAction::Type::PointerMove);
    auto mv270 = sm.on_pointer_delta(30.0, 20.0);
    REQUIRE(mv270.size() == 1);
    REQUIRE(mv270[0].dx == 30);
    REQUIRE(mv270[0].dy == 20);
    REQUIRE(mv270[0].px_x > rot270[0].px_x);
    REQUIRE(mv270[0].px_y > rot270[0].px_y);
}
