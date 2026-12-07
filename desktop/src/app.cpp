#include "app.hpp"

#include <SDL.h>
#include <SDL_opengl.h>
#include "imgui.h"
#include "imgui_impl_opengl3.h"
#include "imgui_impl_sdl2.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <sstream>

namespace fs = std::filesystem;

namespace nethrlink::desktop {

DesktopApp::DesktopApp(std::string assets_dir, bool start_minimized, bool verbose)
    : assets_dir_(std::move(assets_dir))
    , verbose_(verbose)
    , state_machine_(workspace_)
    , window_visible_(!start_minimized) {
    config_.start_minimized = start_minimized;
}

DesktopApp::~DesktopApp() = default;

void DesktopApp::log_verbose(const char* fmt, ...) const {
    if (!verbose_) return;
    std::fprintf(stderr, "[NethrLink] ");
    va_list args;
    va_start(args, fmt);
    std::vfprintf(stderr, fmt, args);
    va_end(args);
    std::fprintf(stderr, "\n");
    std::fflush(stderr);
}

std::string DesktopApp::config_file_path() const {
#ifdef _WIN32
    const char* appdata = std::getenv("APPDATA");
    fs::path dir = appdata ? (fs::path(appdata) / "NethrLink") : fs::current_path();
#else
    const char* home = std::getenv("HOME");
    fs::path dir = home ? (fs::path(home) / ".config" / "nethrlink") : fs::current_path();
#endif
    std::error_code ec;
    fs::create_directories(dir, ec);
    return (dir / "layout.cfg").string();
}

void DesktopApp::save_layout() {
    std::ofstream ofs(config_file_path(), std::ios::trunc);
    if (ofs) {
        ofs << workspace_.serialize_layout();
    }
}

void DesktopApp::load_layout(const std::string& only_screen_id) {
    std::ifstream ifs(config_file_path());
    if (!ifs) return;
    std::ostringstream oss;
    oss << ifs.rdbuf();
    WorkspaceEngine saved;
    if (!saved.deserialize_layout(oss.str())) return;

    for (const auto& sn : saved.screens()) {
        if (!only_screen_id.empty() && sn.id != only_screen_id) continue;
        if (auto* existing = workspace_.find_screen(sn.id)) {
            if (!existing->is_pc) {
                existing->x = sn.x;
                existing->y = sn.y;
                existing->orientation = sn.orientation;
            }
            existing->active_edges = sn.active_edges;
        }
    }
}

void DesktopApp::ensure_screen_attached(const std::string& device_id) {
    ScreenNode* target = workspace_.find_screen(device_id);
    if (!target || target->is_pc) return;

    const ScreenNode* primary_pc = nullptr;
    for (const auto& s : workspace_.screens()) {
        if (s.is_pc) {
            primary_pc = &s;
            break;
        }
    }
    if (!primary_pc) return;

    bool adjacent_to_pc = false;
    for (const auto& s : workspace_.screens()) {
        if (!s.is_pc) continue;
        const double gap_x = std::min({
            std::abs(target->x - s.right()),
            std::abs(target->right() - s.x)
        });
        const double gap_y = std::min({
            std::abs(target->y - s.bottom()),
            std::abs(target->bottom() - s.y)
        });
        const bool y_overlap = std::min(target->bottom(), s.bottom()) - std::max(target->y, s.y) > -8.0;
        const bool x_overlap = std::min(target->right(), s.right()) - std::max(target->x, s.x) > -8.0;
        if ((gap_x <= 8.0 && y_overlap) || (gap_y <= 8.0 && x_overlap)) {
            adjacent_to_pc = true;
            break;
        }
    }

    if (!adjacent_to_pc) {
        target->x = primary_pc->right();
        target->y = primary_pc->y;
        workspace_.snap_to_nearest_edge(device_id, 64.0);
        log_verbose("Re-attached %s to PC right edge (x=%.1f y=%.1f)", device_id.c_str(), target->x, target->y);
    }
}

void DesktopApp::enqueue_ui_task(std::function<void()> fn) {
    std::lock_guard<std::mutex> lk(task_mtx_);
    pending_tasks_.push_back(std::move(fn));
}

void DesktopApp::drain_ui_tasks() {
    std::vector<std::function<void()>> batch;
    {
        std::lock_guard<std::mutex> lk(task_mtx_);
        batch.swap(pending_tasks_);
    }
    for (auto& fn : batch) {
        if (fn) fn();
    }
}

void DesktopApp::regenerate_pairing() {
    std::array<uint8_t, 12> tok{};
    crypto::random_bytes(tok);
    pairing_.pin = crypto::generate_pin();
    pairing_.session_token_hex = crypto::to_hex(tok);
    pairing_.local_ip = NetTransportServer::detect_local_lan_ip();
    pairing_.tcp_port = 55123;
    pairing_.udp_port = 55124;
    pairing_.qr_uri = crypto::build_pairing_uri(
        pairing_.local_ip, pairing_.tcp_port, pairing_.pin, pairing_.session_token_hex
    );
    net_.update_pairing(pairing_);
}

void DesktopApp::update_tray_indicator() {
    if (!tray_) return;
    if (state_machine_.owner() == ControlOwner::RemoteAndroid) {
        tray_->set_state(TrayState::ActiveRemote, "NethrLink - Controlling Android");
        return;
    }
    bool any_connected = std::any_of(devices_.begin(), devices_.end(), [](const ManagedDevice& d) {
        return d.connected;
    });
    tray_->set_state(
        any_connected ? TrayState::Idle : TrayState::Disconnected,
        any_connected ? "NethrLink - Ready" : "NethrLink - No Devices"
    );
}

void DesktopApp::handle_input_actions(const std::vector<InputAction>& actions) {
    for (const auto& a : actions) {
        switch (a.type) {
            case InputAction::Type::SwitchTarget: {
                bool remote = !a.target_device_id.empty();
                input_hook_->set_remote_capture(remote);
                portal_glow_.intensity = 1.0f;
                portal_glow_.edge = (a.crossed_edge != Edge::None) ? a.crossed_edge : Edge::Right;
                portal_glow_.target_name = a.target_device_id;
                log_verbose(
                    "State transition -> %s (screen=%s local=(%.1f,%.1f) px=(%d,%d) edge=%u packets=%llu)",
                    remote ? ("RemoteAndroid[" + a.target_device_id + "]").c_str() : "LocalPc",
                    state_machine_.active_screen_id().c_str(),
                    a.logical_x, a.logical_y, a.px_x, a.px_y,
                    static_cast<unsigned>(a.crossed_edge),
                    static_cast<unsigned long long>(outbound_packets_)
                );
                if (!remote) {
                    if (const auto* pc = workspace_.find_screen(state_machine_.active_screen_id())) {
                        double safe_x = a.logical_x;
                        double safe_y = a.logical_y;
                        if (pc->logical_width() >= 24.0) {
                            safe_x = std::clamp(safe_x, 8.0, pc->logical_width() - 8.0);
                        }
                        if (pc->logical_height() >= 24.0) {
                            safe_y = std::clamp(safe_y, 8.0, pc->logical_height() - 8.0);
                        }
                        state_machine_.sync_local_cursor(pc->id, safe_x, safe_y);
                        input_hook_->warp_cursor_on_screen(pc->id, safe_x, safe_y);
                    }
                } else if (config_.clipboard_sync) {
                    std::string clip = input_hook_->get_clipboard_text();
                    if (!clip.empty() && clip != last_clipboard_text_) {
                        last_clipboard_text_ = clip;
                        net_.send_clipboard(a.target_device_id, clip);
                    }
                }
                update_tray_indicator();
                break;
            }
            case InputAction::Type::PanicReclaim: {
                input_hook_->set_remote_capture(false);
                log_verbose(
                    "Panic reclaim -> LocalPc (screen=%s packets=%llu)",
                    state_machine_.active_screen_id().c_str(),
                    static_cast<unsigned long long>(outbound_packets_)
                );
                if (const auto* pc = workspace_.find_screen(state_machine_.active_screen_id())) {
                    double safe_x = std::clamp(a.logical_x, 8.0, std::max(8.0, pc->logical_width() - 8.0));
                    double safe_y = std::clamp(a.logical_y, 8.0, std::max(8.0, pc->logical_height() - 8.0));
                    state_machine_.sync_local_cursor(pc->id, safe_x, safe_y);
                    input_hook_->warp_cursor_on_screen(pc->id, safe_x, safe_y);
                }
                update_tray_indicator();
                break;
            }
            case InputAction::Type::PointerMove:
            case InputAction::Type::PointerButton:
            case InputAction::Type::PointerScroll:
            case InputAction::Type::KeyEvent:
            case InputAction::Type::ReleaseAll:
                net_.send_input_action(a);
                ++outbound_packets_;
                if (verbose_ && (a.type != InputAction::Type::PointerMove || (outbound_packets_ % 50 == 1))) {
                    log_verbose(
                        "Outbound packet #%llu type=%d target=%s norm=(%u,%u)",
                        static_cast<unsigned long long>(outbound_packets_),
                        static_cast<int>(a.type),
                        a.target_device_id.c_str(),
                        a.norm_x, a.norm_y
                    );
                }
                break;
        }
    }
}

void DesktopApp::connect_adb_device(const std::string& device_id) {
    for (auto& d : devices_) {
        if (d.id == device_id && d.transport == TransportType::UsbAdb && !d.connected && !d.connecting) {
            d.connecting = true;
            d.status_message = "Forwarding ADB...";
            uint16_t prev_port = 0;
            if (auto it = adb_forwarded_ports_.find(device_id); it != adb_forwarded_ports_.end()) {
                prev_port = it->second;
            }
            uint16_t local_port = next_adb_forward_port_++;
            if (next_adb_forward_port_ > 55900) next_adb_forward_port_ = 55200;
            adb_forwarded_ports_[device_id] = local_port;
            std::string serial = d.address;
            std::string name = d.name;
            log_verbose("Connecting ADB device %s (%s) on local port %u", device_id.c_str(), name.c_str(), local_port);
            std::thread([this, serial, name, local_port, prev_port, device_id]() {
                if (prev_port > 0) {
                    adb_.remove_forward(serial, prev_port);
                }
                bool fwd = adb_.forward_device(serial, local_port, 55123);
                bool tcp_ok = fwd && net_.connect_adb_forwarded(serial, name, local_port);
                log_verbose("ADB connect thread %s: forward=%s tcp=%s", device_id.c_str(), fwd ? "ok" : "fail", tcp_ok ? "ok" : "fail");
                if (!tcp_ok) {
                    if (fwd) {
                        adb_.remove_forward(serial, local_port);
                    }
                    std::string err = !fwd
                        ? "ADB forward failed (check USB cable & debugging)"
                        : "TCP connect failed — open NethrLink on Android";
                    enqueue_ui_task([this, device_id, err]() {
                        for (auto& item : devices_) {
                            if (item.id == device_id) {
                                item.connecting = false;
                                item.connected = false;
                                item.status_message = err;
                            }
                        }
                    });
                }
            }).detach();
            break;
        }
    }
}

void DesktopApp::disconnect_device(const std::string& device_id) {
    net_.disconnect_device(device_id);
    if (auto it = adb_forwarded_ports_.find(device_id); it != adb_forwarded_ports_.end()) {
        std::string serial;
        for (const auto& d : devices_) {
            if (d.id == device_id && d.transport == TransportType::UsbAdb) {
                serial = d.address;
                break;
            }
        }
        uint16_t port = it->second;
        adb_forwarded_ports_.erase(it);
        if (!serial.empty()) {
            std::thread([this, serial, port]() { adb_.remove_forward(serial, port); }).detach();
        }
    }
    if (auto* sn = workspace_.find_screen(device_id)) {
        sn->connected = false;
    }
    for (auto& d : devices_) {
        if (d.id == device_id) {
            d.connected = false;
            d.connecting = false;
            d.status_message = "Disconnected";
        }
    }
    auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
    handle_input_actions(state_machine_.on_device_disconnected(device_id, pc_id));
    update_tray_indicator();
}

void DesktopApp::rotate_device(const std::string& device_id) {
    auto next_orient = [](Orientation o) {
        switch (o) {
            case Orientation::Deg0: return Orientation::Deg90;
            case Orientation::Deg90: return Orientation::Deg180;
            case Orientation::Deg180: return Orientation::Deg270;
            default: return Orientation::Deg0;
        }
    };
    if (auto* sn = workspace_.find_screen(device_id)) {
        sn->orientation = next_orient(sn->orientation);
        for (auto& d : devices_) {
            if (d.id == device_id) d.orientation = sn->orientation;
        }
        save_layout();
    }
}

int DesktopApp::run() {
    if (SDL_Init(SDL_INIT_VIDEO | SDL_INIT_TIMER) != 0) {
        return 1;
    }

    SDL_GL_SetAttribute(SDL_GL_CONTEXT_FLAGS, 0);
    SDL_GL_SetAttribute(SDL_GL_CONTEXT_PROFILE_MASK, SDL_GL_CONTEXT_PROFILE_CORE);
    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MAJOR_VERSION, 3);
    SDL_GL_SetAttribute(SDL_GL_CONTEXT_MINOR_VERSION, 0);
    SDL_GL_SetAttribute(SDL_GL_DOUBLEBUFFER, 1);

    Uint32 win_flags = SDL_WINDOW_OPENGL | SDL_WINDOW_RESIZABLE | SDL_WINDOW_ALLOW_HIGHDPI;
    if (!window_visible_) win_flags |= SDL_WINDOW_HIDDEN;

    SDL_Window* window = SDL_CreateWindow(
        "NethrLink — Cross-Device Portal",
        SDL_WINDOWPOS_CENTERED,
        SDL_WINDOWPOS_CENTERED,
        1220,
        760,
        win_flags
    );
    if (!window) {
        SDL_Quit();
        return 1;
    }

    SDL_GLContext gl_ctx = SDL_GL_CreateContext(window);
    SDL_GL_MakeCurrent(window, gl_ctx);
    SDL_GL_SetSwapInterval(1);

    IMGUI_CHECKVERSION();
    ImGui::CreateContext();
    ImGuiIO& io = ImGui::GetIO();
    io.IniFilename = nullptr;

    ui::UiFonts fonts;
    ui::apply_nether_portal_theme(assets_dir_, fonts);

    ImGui_ImplSDL2_InitForOpenGL(window, gl_ctx);
    ImGui_ImplOpenGL3_Init("#version 130");

    // Initialize OS input hooks & monitors
    input_hook_ = create_platform_input_hook();
    input_hook_->set_verbose(verbose_);
    HookCallbacks hook_cbs;
    hook_cbs.on_local_pointer_abs = [this](const std::string& sid, double lx, double ly) {
        if (verbose_) {
            static auto last_block_log = std::chrono::steady_clock::time_point{};
            if (const auto* sc = workspace_.find_screen(sid)) {
                if (lx < 0.0 || lx >= sc->logical_width() || ly < 0.0 || ly >= sc->logical_height()) {
                    auto tr = workspace_.evaluate_crossing(sid, lx, ly);
                    if (tr) {
                        log_verbose(
                            "Edge crossing eval on %s local=(%.1f,%.1f) bounds=(%.0fx%.0f) edges=0x%x -> TARGET=%s",
                            sid.c_str(), lx, ly, sc->logical_width(), sc->logical_height(),
                            static_cast<unsigned>(sc->active_edges), tr->target_id.c_str()
                        );
                    } else {
                        auto now = std::chrono::steady_clock::now();
                        if (now - last_block_log >= std::chrono::milliseconds(300)) {
                            last_block_log = now;
                            std::string reason = workspace_.explain_crossing_block(sid, lx, ly);
                            log_verbose(
                                "Edge crossing eval on %s local=(%.1f,%.1f) bounds=(%.0fx%.0f) edges=0x%x -> BLOCKED(%s)",
                                sid.c_str(), lx, ly, sc->logical_width(), sc->logical_height(),
                                static_cast<unsigned>(sc->active_edges), reason.c_str()
                            );
                        }
                    }
                }
            }
        }
        handle_input_actions(state_machine_.on_local_pointer_abs(sid, lx, ly));
    };
    hook_cbs.on_remote_pointer_delta = [this](double dx, double dy) {
        handle_input_actions(state_machine_.on_pointer_delta(dx, dy));
    };
    hook_cbs.on_mouse_button = [this](MouseButton b, bool down) {
        handle_input_actions(state_machine_.on_mouse_button(b, down));
    };
    hook_cbs.on_scroll = [this](double dx, double dy) {
        handle_input_actions(state_machine_.on_scroll(dx, dy));
    };
    hook_cbs.on_key_event = [this](KeyCode k, bool down, uint32_t uc) {
        handle_input_actions(state_machine_.on_key_event(k, down, uc));
    };
    hook_cbs.on_panic_hotkey = [this]() {
        auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
        handle_input_actions(state_machine_.trigger_panic_reclaim(pc_id));
    };
    input_hook_->initialize(hook_cbs);

    for (const auto& m : input_hook_->enumerate_monitors()) {
        workspace_.upsert_screen(m);
    }
    load_layout();
    if (!workspace_.screens().empty()) {
        selected_screen_id_ = workspace_.screens().front().id;
        state_machine_.sync_local_cursor(selected_screen_id_, 200.0, 200.0);
    }

    // Initialize System Tray
    tray_ = create_platform_tray();
    TrayCallbacks tray_cbs;
    tray_cbs.on_show_window = [this, window]() {
        enqueue_ui_task([this, window]() {
            window_visible_ = true;
            SDL_ShowWindow(window);
            SDL_RaiseWindow(window);
        });
    };
    tray_cbs.on_reclaim_control = [this]() {
        enqueue_ui_task([this]() {
            auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
            handle_input_actions(state_machine_.trigger_panic_reclaim(pc_id));
        });
    };
    tray_cbs.on_disconnect_all = [this]() {
        enqueue_ui_task([this]() {
            net_.disconnect_all();
            for (auto& d : devices_) {
                d.connected = false;
                if (auto* sn = workspace_.find_screen(d.id)) sn->connected = false;
            }
            auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
            handle_input_actions(state_machine_.trigger_panic_reclaim(pc_id));
        });
    };
    tray_cbs.on_quit = [this]() { quit_requested_.store(true); };
    tray_->initialize(tray_cbs, assets_dir_);

    // Initialize Pairing & Networking
    regenerate_pairing();
    NetCallbacks net_cbs;
    net_cbs.on_device_connected = [this](const ManagedDevice& dev) {
        enqueue_ui_task([this, dev]() {
            bool found = false;
            for (auto& d : devices_) {
                if (d.id == dev.id) {
                    d.connected = true;
                    d.connecting = false;
                    d.transport = dev.transport;
                    d.status_message = dev.status_message;
                    if (!dev.name.empty()) d.name = dev.name;
                    found = true;
                    break;
                }
            }
            if (!found) devices_.push_back(dev);

            // Place new Android screen on the right edge of the primary PC monitor if not yet positioned
            if (!workspace_.find_screen(dev.id)) {
                double right_x = 1920.0;
                double top_y = 0.0;
                if (!workspace_.screens().empty()) {
                    right_x = workspace_.screens().front().right();
                    top_y = workspace_.screens().front().y;
                }
                ScreenNode sn;
                sn.id = dev.id;
                sn.name = dev.name;
                sn.is_pc = false;
                sn.transport = dev.transport;
                sn.x = right_x;
                sn.y = top_y;
                sn.width_px = dev.width_px;
                sn.height_px = dev.height_px;
                sn.dpi_scale = static_cast<double>(dev.density_dpi) / 160.0;
                sn.connected = true;
                workspace_.upsert_screen(sn);
                load_layout(dev.id);
                ensure_screen_attached(dev.id);
                save_layout();
            } else if (auto* sn = workspace_.find_screen(dev.id)) {
                sn->connected = true;
                sn->transport = dev.transport;
                if (!dev.name.empty()) sn->name = dev.name;
                ensure_screen_attached(dev.id);
            }
            if (const auto* sn = workspace_.find_screen(dev.id)) {
                log_verbose(
                    "Device connected in workspace: %s (%s) pos=(%.1f,%.1f) size=%.1fx%.1f edges=0x%x",
                    sn->id.c_str(), sn->name.c_str(), sn->x, sn->y,
                    sn->logical_width(), sn->logical_height(),
                    static_cast<unsigned>(sn->active_edges)
                );
            }
            update_tray_indicator();
        });
    };
    net_cbs.on_metrics_updated = [this](const std::string& id, const proto::DisplayMetricsPayload& m) {
        enqueue_ui_task([this, id, m]() {
            for (auto& d : devices_) {
                if (d.id == id) {
                    d.width_px = m.width_px;
                    d.height_px = m.height_px;
                    d.density_dpi = m.density_dpi;
                    d.orientation = static_cast<Orientation>(m.orientation);
                    d.battery_pct = m.battery_pct;
                }
            }
            if (auto* sn = workspace_.find_screen(id)) {
                sn->width_px = m.width_px;
                sn->height_px = m.height_px;
                sn->dpi_scale = std::max(1.0, static_cast<double>(m.density_dpi) / 160.0);
                sn->orientation = static_cast<Orientation>(m.orientation);
                workspace_.snap_to_nearest_edge(id, 64.0);
                log_verbose(
                    "Metrics updated for %s: %dx%d @ %ddpi -> logical=%.1fx%.1f pos=(%.1f,%.1f)",
                    id.c_str(), sn->width_px, sn->height_px, m.density_dpi,
                    sn->logical_width(), sn->logical_height(), sn->x, sn->y
                );
            }
        });
    };
    net_cbs.on_latency_updated = [this](const std::string& id, double rtt_ms) {
        enqueue_ui_task([this, id, rtt_ms]() {
            for (auto& d : devices_) {
                if (d.id == id) d.latency_ms = rtt_ms;
            }
            if (auto* sn = workspace_.find_screen(id)) {
                sn->latency_ms = rtt_ms;
            }
        });
    };
    net_cbs.on_device_disconnected = [this](const std::string& id) {
        enqueue_ui_task([this, id]() { disconnect_device(id); });
    };
    net_cbs.on_connect_failed = [this](const std::string& id, const std::string& reason) {
        enqueue_ui_task([this, id, reason]() {
            log_verbose("Connect failed for %s: %s", id.c_str(), reason.c_str());
            for (auto& d : devices_) {
                if (d.id == id) {
                    d.connecting = false;
                    d.connected = false;
                    d.status_message = reason;
                }
            }
            if (auto* sn = workspace_.find_screen(id)) {
                sn->connected = false;
            }
            update_tray_indicator();
        });
    };
    net_cbs.on_remote_clipboard = [this](const std::string&, const std::string& text) {
        enqueue_ui_task([this, text]() {
            if (config_.clipboard_sync && !text.empty()) {
                last_clipboard_text_ = text;
                input_hook_->set_clipboard_text(text);
            }
        });
    };
    net_.start(pairing_, net_cbs);
    if (net_.bound_tcp_port() != pairing_.tcp_port || net_.bound_udp_port() != pairing_.udp_port) {
        pairing_.tcp_port = net_.bound_tcp_port();
        pairing_.udp_port = net_.bound_udp_port();
        pairing_.qr_uri = crypto::build_pairing_uri(
            pairing_.local_ip, pairing_.tcp_port, pairing_.pin, pairing_.session_token_hex
        );
        net_.update_pairing(pairing_);
    }
    log_verbose("NetTransportServer started (tcp=%u udp=%u)", net_.bound_tcp_port(), net_.bound_udp_port());

    // Start ADB polling
    adb_.start([this](std::vector<ManagedDevice> usb_list) {
        enqueue_ui_task([this, usb_list = std::move(usb_list)]() {
            // Merge USB list with active Wi-Fi devices
            std::vector<ManagedDevice> merged;
            for (const auto& existing : devices_) {
                if (existing.transport == TransportType::Wifi && existing.connected) {
                    merged.push_back(existing);
                }
            }
            for (auto usb : usb_list) {
                for (const auto& existing : devices_) {
                    if (existing.id == usb.id) {
                        usb.connected = existing.connected;
                        usb.connecting = existing.connecting;
                        usb.width_px = existing.width_px;
                        usb.height_px = existing.height_px;
                        usb.density_dpi = existing.density_dpi;
                        usb.orientation = existing.orientation;
                        usb.battery_pct = existing.battery_pct;
                        usb.latency_ms = existing.latency_ms;
                        if (existing.connected || existing.connecting) {
                            usb.status_message = existing.status_message;
                        }
                        break;
                    }
                }
                merged.push_back(std::move(usb));
            }
            devices_ = std::move(merged);
            update_tray_indicator();
        });
    });

    ui::UiActions ui_actions;
    ui_actions.on_connect_device = [this](const std::string& id) { connect_adb_device(id); };
    ui_actions.on_disconnect_device = [this](const std::string& id) { disconnect_device(id); };
    ui_actions.on_rotate_device = [this](const std::string& id) { rotate_device(id); };
    ui_actions.on_refresh_adb = [this]() { adb_.trigger_scan_now(); };
    ui_actions.on_regenerate_pin = [this]() { regenerate_pairing(); };
    ui_actions.on_panic_reclaim = [this]() {
        auto pc_id = workspace_.screens().empty() ? std::string("pc-0") : workspace_.screens().front().id;
        handle_input_actions(state_machine_.trigger_panic_reclaim(pc_id));
    };
    ui_actions.on_save_layout = [this]() { save_layout(); };
    ui_actions.on_edge_toggled = [this](const std::string& sid, Edge edge, bool enabled) {
        if (const auto* sn = workspace_.find_screen(sid)) {
            log_verbose(
                "Edge toggled on %s: edge=0x%x enabled=%s -> active_edges=0x%x",
                sid.c_str(), static_cast<unsigned>(edge), enabled ? "true" : "false",
                static_cast<unsigned>(sn->active_edges)
            );
        }
    };
    ui_actions.on_snap_screen = [this](const std::string& sid) {
        if (workspace_.snap_to_nearest_edge(sid, 2000.0)) {
            save_layout();
            if (const auto* sn = workspace_.find_screen(sid)) {
                log_verbose("Snapped %s to (%.1f,%.1f)", sid.c_str(), sn->x, sn->y);
            }
        }
    };

    Uint64 last_ticks = SDL_GetTicks64();
    Uint64 last_render_ticks = 0;
    int current_swap_interval = 1;
    while (!quit_requested_.load()) {
        Uint64 frame_start = SDL_GetTicks64();
        SDL_Event event;
        while (SDL_PollEvent(&event)) {
            ImGui_ImplSDL2_ProcessEvent(&event);
            if (event.type == SDL_QUIT) {
                if (config_.minimize_to_tray) {
                    window_visible_ = false;
                    SDL_HideWindow(window);
                } else {
                    quit_requested_.store(true);
                }
            } else if (event.type == SDL_WINDOWEVENT &&
                       event.window.event == SDL_WINDOWEVENT_CLOSE) {
                if (config_.minimize_to_tray) {
                    window_visible_ = false;
                    SDL_HideWindow(window);
                } else {
                    quit_requested_.store(true);
                }
            }
        }

        input_hook_->poll_events();
        tray_->poll_events();
        drain_ui_tasks();

        Uint64 now = SDL_GetTicks64();
        float dt = static_cast<float>(now - last_ticks) / 1000.0f;
        last_ticks = now;
        if (portal_glow_.intensity > 0.0f) {
            portal_glow_.intensity = std::max(0.0f, portal_glow_.intensity - dt * 1.4f);
        }

        const bool remote_active = (state_machine_.owner() == ControlOwner::RemoteAndroid);
        if (window_visible_) {
            const int desired_swap = remote_active ? 0 : 1;
            if (current_swap_interval != desired_swap) {
                SDL_GL_SetSwapInterval(desired_swap);
                current_swap_interval = desired_swap;
            }
            const bool should_render = !remote_active || (now - last_render_ticks >= 16);
            if (should_render) {
                last_render_ticks = now;
                ImGui_ImplOpenGL3_NewFrame();
                ImGui_ImplSDL2_NewFrame();
                ImGui::NewFrame();

                const ImGuiViewport* vp = ImGui::GetMainViewport();
                ImGui::SetNextWindowPos(vp->WorkPos);
                ImGui::SetNextWindowSize(vp->WorkSize);
                ImGui::Begin(
                    "NethrLinkRoot",
                    nullptr,
                    ImGuiWindowFlags_NoTitleBar | ImGuiWindowFlags_NoResize |
                    ImGuiWindowFlags_NoMove | ImGuiWindowFlags_NoCollapse |
                    ImGuiWindowFlags_NoBringToFrontOnFocus
                );

                ui::render_device_manager_panel(
                    devices_, workspace_, state_machine_, selected_screen_id_,
                    config_, adb_.adb_available(), fonts, ui_actions
                );
                ImGui::SameLine();
                ui::render_workspace_canvas(
                    workspace_, state_machine_, portal_glow_, selected_screen_id_,
                    fonts, ui_actions, dt
                );

                ui::render_pairing_modal(config_.show_pairing_modal, pairing_, fonts, ui_actions);
                ui::render_usb_assistant_modal(config_.show_usb_assistant, adb_.adb_available(), devices_, fonts, ui_actions);

                ImGui::End();

                ImGui::Render();
                glViewport(0, 0, static_cast<int>(io.DisplaySize.x), static_cast<int>(io.DisplaySize.y));
                glClearColor(0.039f, 0.039f, 0.047f, 1.0f);
                glClear(GL_COLOR_BUFFER_BIT);
                ImGui_ImplOpenGL3_RenderDrawData(ImGui::GetDrawData());
                SDL_GL_SwapWindow(window);
            }
            if (remote_active) {
                Uint64 elapsed = SDL_GetTicks64() - frame_start;
                if (elapsed < 4) {
                    SDL_Delay(static_cast<Uint32>(4 - elapsed));
                }
            }
        } else {
            SDL_Delay(remote_active ? 4 : 8);
        }
    }

    save_layout();
    adb_.stop();
    net_.stop();
    tray_->shutdown();
    input_hook_->shutdown();

    ImGui_ImplOpenGL3_Shutdown();
    ImGui_ImplSDL2_Shutdown();
    ImGui::DestroyContext();
    SDL_GL_DeleteContext(gl_ctx);
    SDL_DestroyWindow(window);
    SDL_Quit();
    return 0;
}

} // namespace nethrlink::desktop
