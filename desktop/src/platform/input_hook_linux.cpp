#include "platform/input_hook.hpp"

#include <SDL.h>

// Prevent X11's `typedef unsigned char KeyCode;` and `None` macro from colliding with nethrlink types.
#define KeyCode X11_KeyCode
#include <X11/Xlib.h>
#include <X11/Xatom.h>
#include <X11/Xutil.h>
#include <X11/XKBlib.h>
#include <X11/keysym.h>
#include <X11/XF86keysym.h>
#include <X11/extensions/XInput2.h>
#include <X11/extensions/Xfixes.h>
#include <X11/extensions/Xrandr.h>
#undef KeyCode
#undef None

#ifdef NETHRLINK_HAS_GIO
#include <gio/gio.h>
#endif

#include <algorithm>
#include <cctype>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dirent.h>
#include <fcntl.h>
#include <filesystem>
#include <fstream>
#include <limits>
#include <linux/input.h>
#include <thread>
#include <unistd.h>
#include <unordered_map>
#include <vector>

namespace nethrlink::desktop {

namespace {

struct ScopedXErrorGuard {
    static inline int last_error_code = 0;
    static inline unsigned char last_request_code = 0;
    static inline unsigned char last_minor_code = 0;
    static inline bool triggered = false;

    static int handler(Display*, XErrorEvent* ev) {
        triggered = true;
        if (ev) {
            last_error_code = ev->error_code;
            last_request_code = ev->request_code;
            last_minor_code = ev->minor_code;
        }
        return 0;
    }

    explicit ScopedXErrorGuard(Display* dpy) : dpy_(dpy) {
        if (dpy_) XSync(dpy_, False);
        triggered = false;
        last_error_code = 0;
        last_request_code = 0;
        last_minor_code = 0;
        prev_ = XSetErrorHandler(&ScopedXErrorGuard::handler);
    }

    ~ScopedXErrorGuard() {
        if (dpy_) XSync(dpy_, False);
        XSetErrorHandler(prev_);
    }

    bool had_error() const { return triggered; }

private:
    Display* dpy_ = nullptr;
    int (*prev_)(Display*, XErrorEvent*) = nullptr;
};

nethrlink::KeyCode xkeysym_to_keycode(KeySym ks) {
    if (ks >= XK_a && ks <= XK_z) {
        return static_cast<nethrlink::KeyCode>(static_cast<uint16_t>(nethrlink::KeyCode::A) + (ks - XK_a));
    }
    if (ks >= XK_A && ks <= XK_Z) {
        return static_cast<nethrlink::KeyCode>(static_cast<uint16_t>(nethrlink::KeyCode::A) + (ks - XK_A));
    }
    if (ks >= XK_1 && ks <= XK_9) {
        return static_cast<nethrlink::KeyCode>(static_cast<uint16_t>(nethrlink::KeyCode::Num1) + (ks - XK_1));
    }
    if (ks == XK_0) return nethrlink::KeyCode::Num0;
    if (ks >= XK_F1 && ks <= XK_F12) {
        return static_cast<nethrlink::KeyCode>(static_cast<uint16_t>(nethrlink::KeyCode::F1) + (ks - XK_F1));
    }

    switch (ks) {
        case XK_Return:
        case XK_KP_Enter:   return nethrlink::KeyCode::Enter;
        case XK_Escape:     return nethrlink::KeyCode::Escape;
        case XK_BackSpace:  return nethrlink::KeyCode::Backspace;
        case XK_Tab:
        case XK_KP_Tab:
        case XK_ISO_Left_Tab: return nethrlink::KeyCode::Tab;
        case XK_space:
        case XK_KP_Space:   return nethrlink::KeyCode::Space;
        case XK_minus:      return nethrlink::KeyCode::Minus;
        case XK_equal:      return nethrlink::KeyCode::Equal;
        case XK_bracketleft:  return nethrlink::KeyCode::LeftBracket;
        case XK_bracketright: return nethrlink::KeyCode::RightBracket;
        case XK_backslash:  return nethrlink::KeyCode::Backslash;
        case XK_semicolon:  return nethrlink::KeyCode::Semicolon;
        case XK_apostrophe: return nethrlink::KeyCode::Apostrophe;
        case XK_grave:      return nethrlink::KeyCode::Grave;
        case XK_comma:      return nethrlink::KeyCode::Comma;
        case XK_period:     return nethrlink::KeyCode::Period;
        case XK_slash:      return nethrlink::KeyCode::Slash;
        case XK_Caps_Lock:  return nethrlink::KeyCode::CapsLock;
        case XK_Home:
        case XK_KP_Home:    return nethrlink::KeyCode::Home;
        case XK_End:
        case XK_KP_End:     return nethrlink::KeyCode::End;
        case XK_Page_Up:
        case XK_KP_Page_Up: return nethrlink::KeyCode::PageUp;
        case XK_Page_Down:
        case XK_KP_Page_Down: return nethrlink::KeyCode::PageDown;
        case XK_Insert:
        case XK_KP_Insert:  return nethrlink::KeyCode::Insert;
        case XK_Delete:
        case XK_KP_Delete:  return nethrlink::KeyCode::Delete;
        case XK_Right:
        case XK_KP_Right:   return nethrlink::KeyCode::Right;
        case XK_Left:
        case XK_KP_Left:    return nethrlink::KeyCode::Left;
        case XK_Down:
        case XK_KP_Down:    return nethrlink::KeyCode::Down;
        case XK_Up:
        case XK_KP_Up:      return nethrlink::KeyCode::Up;
        case XK_Control_L:  return nethrlink::KeyCode::LeftCtrl;
        case XK_Control_R:  return nethrlink::KeyCode::RightCtrl;
        case XK_Shift_L:    return nethrlink::KeyCode::LeftShift;
        case XK_Shift_R:    return nethrlink::KeyCode::RightShift;
        case XK_Alt_L:      return nethrlink::KeyCode::LeftAlt;
        case XK_Alt_R:      return nethrlink::KeyCode::RightAlt;
        case XK_Super_L:
        case XK_Hyper_L:    return nethrlink::KeyCode::LeftSuper;
        case XK_Super_R:
        case XK_Hyper_R:    return nethrlink::KeyCode::RightSuper;
        case XK_KP_0:       return nethrlink::KeyCode::Num0;
        case XK_KP_1:       return nethrlink::KeyCode::Num1;
        case XK_KP_2:       return nethrlink::KeyCode::Num2;
        case XK_KP_3:       return nethrlink::KeyCode::Num3;
        case XK_KP_4:       return nethrlink::KeyCode::Num4;
        case XK_KP_5:       return nethrlink::KeyCode::Num5;
        case XK_KP_6:       return nethrlink::KeyCode::Num6;
        case XK_KP_7:       return nethrlink::KeyCode::Num7;
        case XK_KP_8:       return nethrlink::KeyCode::Num8;
        case XK_KP_9:       return nethrlink::KeyCode::Num9;
        case XF86XK_Back:   return nethrlink::KeyCode::BrowserBack;
        case XF86XK_HomePage: return nethrlink::KeyCode::AppHome;
        case XF86XK_AudioRaiseVolume: return nethrlink::KeyCode::VolumeUp;
        case XF86XK_AudioLowerVolume: return nethrlink::KeyCode::VolumeDown;
        case XF86XK_AudioMute:        return nethrlink::KeyCode::Mute;
        case XF86XK_AudioPlay:        return nethrlink::KeyCode::MediaPlayPause;
        default:                      return nethrlink::KeyCode::Unknown;
    }
}

uint32_t keysym_to_unicode(KeySym ks) {
    if (ks >= 0x20 && ks <= 0x7E) {
        return static_cast<uint32_t>(ks);
    }
    if (ks >= 0xA0 && ks <= 0xFF) {
        return static_cast<uint32_t>(ks);
    }
    if ((ks & 0xFF000000u) == 0x01000000u) {
        uint32_t cp = static_cast<uint32_t>(ks & 0x00FFFFFFu);
        if (cp >= 0x20 && cp != 0x7F && !(cp >= 0x80 && cp <= 0x9F)) {
            return cp;
        }
    }
    return 0;
}

bool is_non_text_keycode(nethrlink::KeyCode kc) noexcept {
    using K = nethrlink::KeyCode;
    switch (kc) {
        case K::Enter:
        case K::Escape:
        case K::Backspace:
        case K::Tab:
        case K::CapsLock:
        case K::PrintScreen:
        case K::ScrollLock:
        case K::Pause:
        case K::Insert:
        case K::Home:
        case K::PageUp:
        case K::Delete:
        case K::End:
        case K::PageDown:
        case K::Right:
        case K::Left:
        case K::Down:
        case K::Up:
        case K::LeftCtrl:
        case K::LeftShift:
        case K::LeftAlt:
        case K::LeftSuper:
        case K::RightCtrl:
        case K::RightShift:
        case K::RightAlt:
        case K::RightSuper:
        case K::VolumeUp:
        case K::VolumeDown:
        case K::Mute:
        case K::MediaPlayPause:
        case K::BrowserBack:
        case K::AppHome:
        case K::AppSwitch:
            return true;
        default:
            return (kc >= K::F1 && kc <= K::F12);
    }
}

std::string url_decode(const std::string& in) {
    std::string out;
    out.reserve(in.size());
    for (size_t i = 0; i < in.size(); ++i) {
        if (in[i] == '%' && i + 2 < in.size()) {
            auto hex = [](char c) -> int {
                if (c >= '0' && c <= '9') return c - '0';
                if (c >= 'a' && c <= 'f') return c - 'a' + 10;
                if (c >= 'A' && c <= 'F') return c - 'A' + 10;
                return -1;
            };
            int hi = hex(in[i + 1]);
            int lo = hex(in[i + 2]);
            if (hi >= 0 && lo >= 0) {
                out.push_back(static_cast<char>((hi << 4) | lo));
                i += 2;
                continue;
            }
        }
        out.push_back(in[i]);
    }
    return out;
}

std::string url_encode_path(const std::string& path) {
    std::string out = "file://";
    static const char kHex[] = "0123456789ABCDEF";
    for (unsigned char c : path) {
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') ||
            (c >= '0' && c <= '9') || c == '/' || c == '-' || c == '_' || c == '.' || c == '~') {
            out.push_back(static_cast<char>(c));
        } else {
            out.push_back('%');
            out.push_back(kHex[(c >> 4) & 0x0F]);
            out.push_back(kHex[c & 0x0F]);
        }
    }
    return out;
}

std::vector<std::string> parse_uri_list_payload(const std::string& raw, bool gnome_format) {
    std::vector<std::string> paths;
    size_t pos = 0;
    bool first_line = true;
    while (pos < raw.size()) {
        size_t end = raw.find('\n', pos);
        if (end == std::string::npos) end = raw.size();
        std::string line = raw.substr(pos, end - pos);
        pos = end + 1;
        while (!line.empty() && (line.back() == '\r' || line.back() == ' ')) {
            line.pop_back();
        }
        if (line.empty() || line[0] == '#') continue;
        if (gnome_format && first_line) {
            first_line = false;
            if (line == "copy" || line == "cut") continue;
        }
        first_line = false;
        if (line.rfind("file://", 0) == 0) {
            std::string p = url_decode(line.substr(7));
            std::error_code ec;
            if (!p.empty() && std::filesystem::is_regular_file(p, ec)) {
                paths.push_back(std::move(p));
            }
        }
    }
    return paths;
}

class LinuxInputHook final : public IInputHook {
public:
    bool initialize(const HookCallbacks& callbacks) override {
        callbacks_ = callbacks;
        const char* wayland = std::getenv("WAYLAND_DISPLAY");
        is_wayland_ = (wayland != nullptr && wayland[0] != '\0');

        dpy_ = XOpenDisplay(nullptr);
        if (!dpy_) {
            if (verbose_) {
                std::fprintf(stderr, "[NethrLink][Hook] XOpenDisplay failed, falling back to evdev\n");
            }
            return open_evdev_fallback();
        }
        root_ = DefaultRootWindow(dpy_);

        XkbSetDetectableAutoRepeat(dpy_, True, nullptr);

        int xfixes_ev = 0, xfixes_err = 0;
        xfixes_ready_ = (XFixesQueryExtension(dpy_, &xfixes_ev, &xfixes_err) != False);
        xfixes_ev_base_ = xfixes_ev;

        atom_clipboard_ = XInternAtom(dpy_, "CLIPBOARD", False);
        atom_targets_ = XInternAtom(dpy_, "TARGETS", False);
        atom_uri_list_ = XInternAtom(dpy_, "text/uri-list", False);
        atom_gnome_files_ = XInternAtom(dpy_, "x-special/gnome-copied-files", False);
        atom_utf8_ = XInternAtom(dpy_, "UTF8_STRING", False);
        atom_prop_ = XInternAtom(dpy_, "NETHRLINK_CLIP_PROP", False);
        atom_libinput_tapping_ = XInternAtom(dpy_, "libinput Tapping Enabled", False);
        atom_libinput_scroll_methods_ = XInternAtom(dpy_, "libinput Scroll Methods Available", False);
        atom_synaptics_edges_ = XInternAtom(dpy_, "Synaptics Edges", False);

        sel_win_ = XCreateSimpleWindow(dpy_, root_, -10, -10, 1, 1, 0, 0, 0);
        if (xfixes_ready_ && atom_clipboard_ != 0L) {
            XFixesSelectSelectionInput(dpy_, root_, atom_clipboard_, XFixesSetSelectionOwnerNotifyMask);
        }

        init_cinnamon_gestures_guard();

        // Create a 1x1 transparent cursor used during XGrabPointer so X11 hides
        // the cursor without relying solely on XFixes hide-refcounts.
        Pixmap blank_pm = XCreatePixmap(dpy_, root_, 1, 1, 1);
        if (blank_pm != 0L) {
            XColor dummy{};
            blank_cursor_ = XCreatePixmapCursor(dpy_, blank_pm, blank_pm, &dummy, &dummy, 0, 0);
            XFreePixmap(dpy_, blank_pm);
        }

        int ev = 0, err = 0;
        if (XQueryExtension(dpy_, "XInputExtension", &xi_opcode_, &ev, &err)) {
            int major = 2, minor = 2;
            if (XIQueryVersion(dpy_, &major, &minor) != Success) {
                major = 2;
                minor = 0;
            }
            if (XIQueryVersion(dpy_, &major, &minor) == Success) {
                xi2_minor_ = minor;
                XIEventMask masks[2]{};
                unsigned char master_mask_bytes[(XI_LASTEVENT + 7) / 8]{};
                unsigned char all_mask_bytes[(XI_LASTEVENT + 7) / 8]{};
                XISetMask(master_mask_bytes, XI_RawMotion);
                XISetMask(master_mask_bytes, XI_DeviceChanged);
                masks[0].deviceid = XIAllMasterDevices;
                masks[0].mask_len = sizeof(master_mask_bytes);
                masks[0].mask = master_mask_bytes;

                // XI_HierarchyChanged is only valid when selected on XIAllDevices.
                XISetMask(all_mask_bytes, XI_HierarchyChanged);
                masks[1].deviceid = XIAllDevices;
                masks[1].mask_len = sizeof(all_mask_bytes);
                masks[1].mask = all_mask_bytes;

                ScopedXErrorGuard xi_guard(dpy_);
                XISelectEvents(dpy_, root_, masks, 2);
                XSync(dpy_, False);
                if (!xi_guard.had_error()) {
                    xi2_ready_ = true;
                    refresh_xi2_scroll_devices(true);
                } else {
                    std::fprintf(stderr,
                        "[NethrLink][Hook] XISelectEvents failed (req=%u minor=%u err=%d); retrying minimal XI2 mask\n",
                        static_cast<unsigned>(ScopedXErrorGuard::last_request_code),
                        static_cast<unsigned>(ScopedXErrorGuard::last_minor_code),
                        ScopedXErrorGuard::last_error_code);
                    ScopedXErrorGuard fallback_guard(dpy_);
                    unsigned char min_mask_bytes[(XI_LASTEVENT + 7) / 8]{};
                    XISetMask(min_mask_bytes, XI_RawMotion);
                    XIEventMask min_mask{};
                    min_mask.deviceid = XIAllMasterDevices;
                    min_mask.mask_len = sizeof(min_mask_bytes);
                    min_mask.mask = min_mask_bytes;
                    XISelectEvents(dpy_, root_, &min_mask, 1);
                    XSync(dpy_, False);
                    if (!fallback_guard.had_error()) {
                        xi2_ready_ = true;
                        refresh_xi2_scroll_devices(true);
                    }
                }
            }
        }

        monitors_ = enumerate_monitors();
        // Initialize last_q_x_/y_ to current pointer so first poll doesn't treat startup as motion
        Window root_ret = 0L, child_ret = 0L;
        int rx = 0, ry = 0, wx = 0, wy = 0;
        unsigned int qmask = 0;
        if (XQueryPointer(dpy_, root_, &root_ret, &child_ret, &rx, &ry, &wx, &wy, &qmask)) {
            last_q_x_ = rx;
            last_q_y_ = ry;
            last_q_mask_ = qmask;
        }
        XSync(dpy_, False);

        if (verbose_) {
            std::fprintf(stderr,
                "[NethrLink][Hook] Init backend=%s xi2=%s xfixes=%s monitors=%zu ptr=(%d,%d)\n",
                backend_name().c_str(),
                xi2_ready_ ? "yes" : "no",
                xfixes_ready_ ? "yes" : "no",
                monitors_.size(),
                last_q_x_, last_q_y_);
            for (const auto& m : monitors_) {
                std::fprintf(stderr,
                    "[NethrLink][Hook] Monitor %s (%s): x=%.0f y=%.0f %dx%d scale=%.2f\n",
                    m.id.c_str(), m.name.c_str(), m.x, m.y, m.width_px, m.height_px, m.dpi_scale);
            }
        }
        return true;
    }

    void shutdown() override {
        set_remote_capture(false);
        restore_cinnamon_gestures_if_needed();
        cleanup_cinnamon_gestures_guard();
        for (int fd : evdev_fds_) {
            if (fd >= 0) ::close(fd);
        }
        evdev_fds_.clear();
        if (dpy_) {
            if (sel_win_ != 0L) {
                XDestroyWindow(dpy_, sel_win_);
                sel_win_ = 0L;
            }
            if (blank_cursor_ != 0L) {
                XFreeCursor(dpy_, blank_cursor_);
                blank_cursor_ = 0L;
            }
            XCloseDisplay(dpy_);
            dpy_ = nullptr;
        }
    }

    std::vector<ScreenNode> enumerate_monitors() override {
        std::vector<ScreenNode> out;
        if (!dpy_) {
            out.push_back(ScreenNode{
                .id = "pc-0",
                .name = "Primary Display",
                .is_pc = true,
                .transport = TransportType::Local,
                .x = 0.0,
                .y = 0.0,
                .width_px = 1920,
                .height_px = 1080,
                .dpi_scale = 1.0,
                .connected = true,
            });
            monitors_ = out;
            return out;
        }

        XRRScreenResources* res = XRRGetScreenResourcesCurrent(dpy_, root_);
        if (res) {
            int idx = 0;
            for (int i = 0; i < res->noutput; ++i) {
                XRROutputInfo* info = XRRGetOutputInfo(dpy_, res, res->outputs[i]);
                if (!info) continue;
                if (info->connection == RR_Connected && info->crtc != 0L) {
                    XRRCrtcInfo* crtc = XRRGetCrtcInfo(dpy_, res, info->crtc);
                    if (crtc && crtc->width > 0 && crtc->height > 0) {
                        ScreenNode node;
                        node.id = "pc-" + std::to_string(idx++);
                        node.name = info->name ? std::string(info->name) : ("Display " + std::to_string(idx));
                        node.is_pc = true;
                        node.transport = TransportType::Local;
                        node.x = static_cast<double>(crtc->x);
                        node.y = static_cast<double>(crtc->y);
                        node.width_px = static_cast<int>(crtc->width);
                        node.height_px = static_cast<int>(crtc->height);
                        node.dpi_scale = 1.0;
                        node.connected = true;
                        out.push_back(std::move(node));
                    }
                    if (crtc) XRRFreeCrtcInfo(crtc);
                }
                XRRFreeOutputInfo(info);
            }
            XRRFreeScreenResources(res);
        }

        if (out.empty()) {
            int scr = DefaultScreen(dpy_);
            out.push_back(ScreenNode{
                .id = "pc-0",
                .name = "Primary Display",
                .is_pc = true,
                .transport = TransportType::Local,
                .x = 0.0,
                .y = 0.0,
                .width_px = DisplayWidth(dpy_, scr),
                .height_px = DisplayHeight(dpy_, scr),
                .dpi_scale = 1.0,
                .connected = true,
            });
        }
        monitors_ = out;
        return out;
    }

    void poll_events() override {
        if (!dpy_) {
            poll_evdev_fallback();
            return;
        }

        // If remote capture is active and a grab attempt failed momentarily, retry grabbing.
        if (remote_capture_) {
            if (!pointer_grabbed_) {
                if (acquire_pointer_grab()) {
                    warp_remote_to_center();
                }
            }
            if (!keyboard_grabbed_) {
                int kg = XGrabKeyboard(
                    dpy_, root_, False,
                    GrabModeAsync, GrabModeAsync, CurrentTime
                );
                keyboard_grabbed_ = (kg == GrabSuccess);
            }
        }

        // Poll current pointer position when in local PC mode
        if (!remote_capture_) {
            Window root_ret = 0L, child_ret = 0L;
            int rx = 0, ry = 0, wx = 0, wy = 0;
            unsigned int mask = 0;
            if (XQueryPointer(dpy_, root_, &root_ret, &child_ret, &rx, &ry, &wx, &wy, &mask)) {
                last_q_mask_ = mask;
                if (rx != last_q_x_ || ry != last_q_y_) {
                    int prev_x = last_q_x_;
                    int prev_y = last_q_y_;
                    last_q_x_ = rx;
                    last_q_y_ = ry;
                    if (const auto* mon = find_monitor_at(rx, ry)) {
                        double lx = rx - mon->x;
                        double ly = ry - mon->y;
                        const bool local_btn_held = (mask & (Button1Mask | Button2Mask | Button3Mask)) != 0;
                        if (!xi2_ready_ && !in_warp_cooldown() && !local_btn_held) {
                            // Fallback when XI2 RawMotion is unavailable: if moving onto outer boundary, nudge past edge
                            if (rx >= static_cast<int>(mon->right()) - 1 && prev_x < rx && is_outer_edge(*mon, rx, ry, Edge::Right)) {
                                lx = mon->logical_width() + 1.0;
                            } else if (rx <= static_cast<int>(mon->x) && prev_x > rx && is_outer_edge(*mon, rx, ry, Edge::Left)) {
                                lx = -1.0;
                            } else if (ry <= static_cast<int>(mon->y) && prev_y > ry && is_outer_edge(*mon, rx, ry, Edge::Top)) {
                                ly = -1.0;
                            } else if (ry >= static_cast<int>(mon->bottom()) - 1 && prev_y < ry && is_outer_edge(*mon, rx, ry, Edge::Bottom)) {
                                ly = mon->logical_height() + 1.0;
                            }
                        }
                        if (callbacks_.on_local_pointer_abs) {
                            callbacks_.on_local_pointer_abs(mon->id, lx, ly);
                        }
                    }
                }
            }
        }

        double accum_dx = 0.0;
        double accum_dy = 0.0;
        double accum_scroll_dx = 0.0;
        double accum_scroll_dy = 0.0;
        bool accum_scroll_discrete = false;
        bool has_accum_scroll = false;
        auto flush_remote_motion = [&]() {
            if (!remote_capture_ || !callbacks_.on_remote_pointer_delta) {
                accum_dx = 0.0;
                accum_dy = 0.0;
                return;
            }
            if (accum_dx != 0.0 || accum_dy != 0.0) {
                double dx = accum_dx;
                double dy = accum_dy;
                accum_dx = 0.0;
                accum_dy = 0.0;
                callbacks_.on_remote_pointer_delta(dx, dy);
            }
        };
        auto flush_remote_scroll = [&]() {
            if (!has_accum_scroll) return;
            double sdx = accum_scroll_dx;
            double sdy = accum_scroll_dy;
            bool sdisc = accum_scroll_discrete;
            accum_scroll_dx = 0.0;
            accum_scroll_dy = 0.0;
            accum_scroll_discrete = false;
            has_accum_scroll = false;
            if (remote_capture_ && callbacks_.on_scroll && (sdx != 0.0 || sdy != 0.0)) {
                callbacks_.on_scroll(sdx, sdy, sdisc);
            }
        };
        auto push_remote_scroll = [&](double sdx, double sdy, bool discrete) {
            if (sdx == 0.0 && sdy == 0.0) return;
            if (has_accum_scroll && accum_scroll_discrete != discrete) {
                flush_remote_scroll();
            }
            accum_scroll_dx += sdx;
            accum_scroll_dy += sdy;
            accum_scroll_discrete = discrete;
            has_accum_scroll = true;
        };

        const bool capture_at_start = remote_capture_;
        bool local_raw_moved = false;
        while (XPending(dpy_) > 0) {
            XEvent ev{};
            XNextEvent(dpy_, &ev);

            if (xfixes_ready_ && ev.type == xfixes_ev_base_ + XFixesSelectionNotify) {
                auto* xfe = reinterpret_cast<XFixesSelectionNotifyEvent*>(&ev);
                if (xfe->selection == atom_clipboard_) {
                    ++clipboard_seq_;
                }
                continue;
            }

            if (ev.type == SelectionRequest && ev.xselectionrequest.requestor != 0L) {
                handle_selection_request(ev.xselectionrequest);
                continue;
            }

            if (xi2_ready_ && ev.type == GenericEvent && ev.xcookie.extension == xi_opcode_) {
                if (XGetEventData(dpy_, &ev.xcookie)) {
                    if (ev.xcookie.evtype == XI_DeviceChanged || ev.xcookie.evtype == XI_HierarchyChanged) {
                        refresh_xi2_scroll_devices(false);
                    } else if (ev.xcookie.evtype == XI_Motion && remote_capture_ && pointer_grabbed_xi2_) {
                        auto* xiev = static_cast<XIDeviceEvent*>(ev.xcookie.data);
                        const double rx = xiev->root_x;
                        const double ry = xiev->root_y;
                        if (std::isfinite(rx) && std::isfinite(ry)) {
                            bool skip_warp_motion = false;
                            if (warp_in_flight_ &&
                                static_cast<long>(xiev->serial - remote_warp_serial_) >= 0) {
                                warp_in_flight_ = false;
                                remote_last_x_ = static_cast<double>(center_x_);
                                remote_last_y_ = static_cast<double>(center_y_);
                                if (std::abs(rx - static_cast<double>(center_x_)) <= 0.5 &&
                                    std::abs(ry - static_cast<double>(center_y_)) <= 0.5) {
                                    skip_warp_motion = true;
                                }
                            }
                            if (!skip_warp_motion && callbacks_.on_remote_pointer_delta) {
                                const double dx = rx - remote_last_x_;
                                const double dy = ry - remote_last_y_;
                                remote_last_x_ = rx;
                                remote_last_y_ = ry;
                                if (dx != 0.0 || dy != 0.0) {
                                    accum_dx += dx;
                                    accum_dy += dy;
                                }
                            }
                        }
                        // Extract smooth scroll valuators (touchpad & high-res mouse wheels)
                        if (xiev->valuators.values && xiev->valuators.mask_len > 0) {
                            double scroll_dx = 0.0;
                            double scroll_dy = 0.0;
                            bool any_touchpad_axis = false;
                            int val_idx = 0;
                            const int max_v = xiev->valuators.mask_len * 8;
                            for (int v = 0; v < max_v; ++v) {
                                if (!XIMaskIsSet(xiev->valuators.mask, v)) continue;
                                double cur_val = xiev->valuators.values[val_idx++];
                                if (!std::isfinite(cur_val)) continue;
                                if (auto* axis = find_scroll_axis(xiev->sourceid, v)) {
                                    if (axis->has_last) {
                                        const double delta = cur_val - axis->last_value;
                                        const double notches = delta / axis->increment;
                                        const double max_notches = axis->first_after_seed ? 8.0 : 30.0;
                                        axis->first_after_seed = false;
                                        if (std::abs(notches) <= max_notches) {
                                            if (axis->scroll_type == XIScrollTypeVertical) {
                                                scroll_dy -= notches;
                                            } else if (axis->scroll_type == XIScrollTypeHorizontal) {
                                                scroll_dx += notches;
                                            }
                                            if (axis->is_touchpad) {
                                                any_touchpad_axis = true;
                                            }
                                        }
                                    }
                                    axis->last_value = cur_val;
                                    axis->has_last = true;
                                }
                            }
                            if ((scroll_dx != 0.0 || scroll_dy != 0.0) && callbacks_.on_scroll) {
                                flush_remote_motion();
                                if (remote_capture_) {
                                    const bool shift_held = (xiev->mods.effective & ShiftMask) != 0;
                                    if (shift_held && !any_touchpad_axis && scroll_dx == 0.0 && scroll_dy != 0.0) {
                                        scroll_dx = -scroll_dy;
                                        scroll_dy = 0.0;
                                    }
                                    const bool exact_notch_x = (scroll_dx == 0.0) ||
                                        (std::abs(scroll_dx - std::round(scroll_dx)) < 1e-4 && std::abs(scroll_dx) >= 1.0);
                                    const bool exact_notch_y = (scroll_dy == 0.0) ||
                                        (std::abs(scroll_dy - std::round(scroll_dy)) < 1e-4 && std::abs(scroll_dy) >= 1.0);
                                    const bool discrete = !any_touchpad_axis && exact_notch_x && exact_notch_y;
                                    push_remote_scroll(scroll_dx, scroll_dy, discrete);
                                }
                            }
                        }
                    } else if ((ev.xcookie.evtype == XI_ButtonPress || ev.xcookie.evtype == XI_ButtonRelease) &&
                               remote_capture_ && pointer_grabbed_xi2_) {
                        auto* xiev = static_cast<XIDeviceEvent*>(ev.xcookie.data);
                        if (!warp_in_flight_ && std::isfinite(xiev->root_x) && std::isfinite(xiev->root_y)) {
                            const double dx = xiev->root_x - remote_last_x_;
                            const double dy = xiev->root_y - remote_last_y_;
                            if (std::abs(dx) > 1e-4 || std::abs(dy) > 1e-4) {
                                remote_last_x_ = xiev->root_x;
                                remote_last_y_ = xiev->root_y;
                                accum_dx += dx;
                                accum_dy += dy;
                            }
                        }
                        flush_remote_motion();
                        if (remote_capture_) {
                            const bool down = (ev.xcookie.evtype == XI_ButtonPress);
                            const int btn_num = xiev->detail;
                            const bool emulated = (xiev->flags & XIPointerEmulated) != 0;
                            if (btn_num >= 4 && btn_num <= 7) {
                                const int stype = (btn_num == 4 || btn_num == 5)
                                    ? XIScrollTypeVertical
                                    : XIScrollTypeHorizontal;
                                if (down && !(emulated && device_has_scroll_axis(xiev->sourceid, stype))) {
                                    const bool shift_held = (xiev->mods.effective & ShiftMask) != 0;
                                    if (btn_num == 4) {
                                        if (shift_held) push_remote_scroll(-1.0, 0.0, true);
                                        else push_remote_scroll(0.0, 1.0, true);
                                    } else if (btn_num == 5) {
                                        if (shift_held) push_remote_scroll(1.0, 0.0, true);
                                        else push_remote_scroll(0.0, -1.0, true);
                                    } else if (btn_num == 6) {
                                        push_remote_scroll(-1.0, 0.0, true);
                                    } else if (btn_num == 7) {
                                        push_remote_scroll(1.0, 0.0, true);
                                    }
                                }
                            } else {
                                flush_remote_scroll();
                                MouseButton btn = MouseButton::Left;
                                if (btn_num == 2) btn = MouseButton::Middle;
                                else if (btn_num == 3) btn = MouseButton::Right;
                                else if (btn_num == 8) btn = MouseButton::Back;
                                else if (btn_num == 9) btn = MouseButton::Forward;
                                if (callbacks_.on_mouse_button) {
                                    callbacks_.on_mouse_button(btn, down);
                                }
                            }
                        }
                    } else if (ev.xcookie.evtype == XI_RawMotion) {
                        auto* raw = static_cast<XIRawEvent*>(ev.xcookie.data);
                        double dx = 0.0, dy = 0.0;
                        double* val = raw->valuators.values ? raw->valuators.values : raw->raw_values;
                        if (val && raw->valuators.mask && raw->valuators.mask_len > 0) {
                            const int max_bits = raw->valuators.mask_len * 8;
                            if (max_bits > 0 && XIMaskIsSet(raw->valuators.mask, 0)) dx = *val++;
                            if (max_bits > 1 && XIMaskIsSet(raw->valuators.mask, 1)) dy = *val++;
                        }
                        if (!std::isfinite(dx)) dx = 0.0;
                        if (!std::isfinite(dy)) dy = 0.0;

                        if (remote_capture_ && !pointer_grabbed_) {
                            // Xorg suppresses XI_RawMotion during XGrabPointer; only use XI_RawMotion
                            // in remote mode if pointer_grabbed_ is false.
                            if ((dx != 0.0 || dy != 0.0) && !in_warp_cooldown()) {
                                accum_dx += dx;
                                accum_dy += dy;
                            }
                        } else if (!remote_capture_ && (dx != 0.0 || dy != 0.0) && !in_warp_cooldown() &&
                                   (last_q_mask_ & (Button1Mask | Button2Mask | Button3Mask)) == 0) {
                            local_raw_moved = true;
                            // X11 clamps XQueryPointer inside [mon->x, mon->right()-1].
                            // When already at an outer screen boundary and user pushes outward,
                            // project the raw delta past the boundary so WorkspaceEngine evaluates crossing.
                            if (const auto* mon = find_monitor_at(last_q_x_, last_q_y_)) {
                                double lx = last_q_x_ - mon->x;
                                double ly = last_q_y_ - mon->y;
                                bool pushed = false;

                                const double proj_x = static_cast<double>(last_q_x_) + dx;
                                const double proj_y = static_cast<double>(last_q_y_) + dy;

                                if (dx > 0.0 &&
                                    (last_q_x_ >= static_cast<int>(mon->right()) - 1 || proj_x >= mon->right()) &&
                                    is_outer_edge(*mon, last_q_x_, last_q_y_, Edge::Right)) {
                                    lx = mon->logical_width() + std::max(1.0, dx);
                                    pushed = true;
                                } else if (dx < 0.0 &&
                                           (last_q_x_ <= static_cast<int>(mon->x) || proj_x < mon->x) &&
                                           is_outer_edge(*mon, last_q_x_, last_q_y_, Edge::Left)) {
                                    lx = std::min(-1.0, dx);
                                    pushed = true;
                                }

                                if (dy > 0.0 &&
                                    (last_q_y_ >= static_cast<int>(mon->bottom()) - 1 || proj_y >= mon->bottom()) &&
                                    is_outer_edge(*mon, last_q_x_, last_q_y_, Edge::Bottom)) {
                                    ly = mon->logical_height() + std::max(1.0, dy);
                                    pushed = true;
                                } else if (dy < 0.0 &&
                                           (last_q_y_ <= static_cast<int>(mon->y) || proj_y < mon->y) &&
                                           is_outer_edge(*mon, last_q_x_, last_q_y_, Edge::Top)) {
                                    ly = std::min(-1.0, dy);
                                    pushed = true;
                                }

                                if (pushed && callbacks_.on_local_pointer_abs) {
                                    if (verbose_) {
                                        std::fprintf(stderr,
                                            "[NethrLink][Hook] Outer-edge push on %s: ptr=(%d,%d) raw=(%.2f,%.2f) -> local=(%.1f,%.1f)\n",
                                            mon->id.c_str(), last_q_x_, last_q_y_, dx, dy, lx, ly);
                                    }
                                    callbacks_.on_local_pointer_abs(mon->id, lx, ly);
                                }
                            }
                        }
                    }
                    XFreeEventData(dpy_, &ev.xcookie);
                }
                if (remote_capture_ != capture_at_start) {
                    drain_grabbed_events();
                    break;
                }
                continue;
            }

            if (!remote_capture_) continue;

            switch (ev.type) {
                case ButtonPress:
                case ButtonRelease: {
                    if (!warp_in_flight_) {
                        const double dx = static_cast<double>(ev.xbutton.x_root) - remote_last_x_;
                        const double dy = static_cast<double>(ev.xbutton.y_root) - remote_last_y_;
                        if (dx != 0.0 || dy != 0.0) {
                            remote_last_x_ = static_cast<double>(ev.xbutton.x_root);
                            remote_last_y_ = static_cast<double>(ev.xbutton.y_root);
                            accum_dx += dx;
                            accum_dy += dy;
                        }
                    }
                    flush_remote_motion();
                    if (!remote_capture_) break;
                    bool down = (ev.type == ButtonPress);
                    const bool shift_held = (ev.xbutton.state & ShiftMask) != 0;
                    if (ev.xbutton.button == 4 && down) {
                        // X11 Button 4 = wheel up (+dy), or horizontal left (-dx) when Shift is held
                        if (shift_held) push_remote_scroll(-1.0, 0.0, true);
                        else push_remote_scroll(0.0, 1.0, true);
                    } else if (ev.xbutton.button == 5 && down) {
                        // X11 Button 5 = wheel down (-dy), or horizontal right (+dx) when Shift is held
                        if (shift_held) push_remote_scroll(1.0, 0.0, true);
                        else push_remote_scroll(0.0, -1.0, true);
                    } else if (ev.xbutton.button == 6 && down) {
                        // X11 Button 6 = horizontal scroll left (viewport left / pan content right -> -dx)
                        push_remote_scroll(-1.0, 0.0, true);
                    } else if (ev.xbutton.button == 7 && down) {
                        // X11 Button 7 = horizontal scroll right (viewport right / pan content left -> +dx)
                        push_remote_scroll(1.0, 0.0, true);
                    } else {
                        flush_remote_scroll();
                        MouseButton btn = MouseButton::Left;
                        if (ev.xbutton.button == 2) btn = MouseButton::Middle;
                        else if (ev.xbutton.button == 3) btn = MouseButton::Right;
                        else if (ev.xbutton.button == 8) btn = MouseButton::Back;
                        else if (ev.xbutton.button == 9) btn = MouseButton::Forward;
                        if (callbacks_.on_mouse_button) callbacks_.on_mouse_button(btn, down);
                    }
                    break;
                }
                case KeyPress:
                case KeyRelease: {
                    flush_remote_motion();
                    flush_remote_scroll();
                    if (!remote_capture_) break;
                    bool down = (ev.type == KeyPress);
                    KeySym base_ks = XLookupKeysym(&ev.xkey, 0);
                    char str_buf[16]{};
                    KeySym shifted_ks = NoSymbol;
                    int str_len = XLookupString(&ev.xkey, str_buf, sizeof(str_buf), &shifted_ks, nullptr);

                    auto kc = xkeysym_to_keycode(base_ks);
                    if (kc == nethrlink::KeyCode::Unknown && shifted_ks != NoSymbol) {
                        kc = xkeysym_to_keycode(shifted_ks);
                    }
                    unsigned int st = ev.xkey.state;
                    uint32_t uc = 0;
                    if (down && !is_non_text_keycode(kc) && !(st & (ControlMask | Mod1Mask | Mod4Mask))) {
                        if (str_len == 1) {
                            unsigned char ch = static_cast<unsigned char>(str_buf[0]);
                            if (ch >= 0x20 && ch != 0x7F) {
                                uc = ch;
                            }
                        } else if (shifted_ks != NoSymbol) {
                            uc = keysym_to_unicode(shifted_ks);
                        } else {
                            uc = keysym_to_unicode(base_ks);
                        }
                    }

                    if (down && (base_ks == XK_Escape || shifted_ks == XK_Escape) &&
                        (st & ControlMask) && (st & ShiftMask) && (st & Mod1Mask)) {
                        if (verbose_) {
                            std::fprintf(stderr, "[NethrLink][Hook] Panic hotkey Ctrl+Alt+Shift+Esc pressed\n");
                        }
                        if (callbacks_.on_panic_hotkey) callbacks_.on_panic_hotkey();
                        if (remote_capture_ != capture_at_start) {
                            drain_grabbed_events();
                            break;
                        }
                        break;
                    }
                    if (callbacks_.on_key_event && kc != nethrlink::KeyCode::Unknown) {
                        callbacks_.on_key_event(kc, down, uc);
                    }
                    if (remote_capture_ != capture_at_start) {
                        drain_grabbed_events();
                        break;
                    }
                    break;
                }
                case MotionNotify: {
                    if (remote_capture_ && callbacks_.on_remote_pointer_delta) {
                        if (warp_in_flight_ &&
                            static_cast<long>(ev.xmotion.serial - remote_warp_serial_) >= 0) {
                            warp_in_flight_ = false;
                            remote_last_x_ = static_cast<double>(center_x_);
                            remote_last_y_ = static_cast<double>(center_y_);
                            if (ev.xmotion.x_root == center_x_ && ev.xmotion.y_root == center_y_) {
                                break;
                            }
                        }
                        double dx = static_cast<double>(ev.xmotion.x_root) - remote_last_x_;
                        double dy = static_cast<double>(ev.xmotion.y_root) - remote_last_y_;
                        remote_last_x_ = static_cast<double>(ev.xmotion.x_root);
                        remote_last_y_ = static_cast<double>(ev.xmotion.y_root);
                        if (dx != 0.0 || dy != 0.0) {
                            accum_dx += dx;
                            accum_dy += dy;
                        }
                    }
                    break;
                }
                default:
                    break;
            }
        }

        flush_remote_motion();
        flush_remote_scroll();

        if (!remote_capture_ && local_raw_moved) {
            Window root_ret = 0L, child_ret = 0L;
            int rx = 0, ry = 0, wx = 0, wy = 0;
            unsigned int mask = 0;
            if (XQueryPointer(dpy_, root_, &root_ret, &child_ret, &rx, &ry, &wx, &wy, &mask)) {
                last_q_mask_ = mask;
                if (rx != last_q_x_ || ry != last_q_y_) {
                    last_q_x_ = rx;
                    last_q_y_ = ry;
                    if (const auto* mon = find_monitor_at(rx, ry)) {
                        if (callbacks_.on_local_pointer_abs) {
                            callbacks_.on_local_pointer_abs(mon->id, rx - mon->x, ry - mon->y);
                        }
                    }
                }
            }
        }

        // Keep the grabbed pointer away from root screen boundaries so relative deltas never clamp.
        if (remote_capture_ && pointer_grabbed_ && !warp_in_flight_ &&
            (std::abs(remote_last_x_ - static_cast<double>(center_x_)) > 120.0 ||
             std::abs(remote_last_y_ - static_cast<double>(center_y_)) > 120.0)) {
            remote_warp_serial_ = NextRequest(dpy_);
            warp_in_flight_ = true;
            XWarpPointer(dpy_, 0L, root_, 0, 0, 0, 0, center_x_, center_y_);
            XFlush(dpy_);
        }
    }

    void set_remote_capture(bool capture) override {
        if (capture) {
            if (remote_capture_) return;
            remote_capture_ = true;
            if (!dpy_) return;

            int scr = DefaultScreen(dpy_);
            center_x_ = DisplayWidth(dpy_, scr) / 2;
            center_y_ = DisplayHeight(dpy_, scr) / 2;

            refresh_xi2_scroll_devices(true);
            acquire_pointer_grab();

            int kg = XGrabKeyboard(
                dpy_, root_, False,
                GrabModeAsync, GrabModeAsync, CurrentTime
            );
            keyboard_grabbed_ = (kg == GrabSuccess);

            if (xfixes_ready_ && !xfixes_hidden_) {
                XFixesHideCursor(dpy_, root_);
                xfixes_hidden_ = true;
            }

            disable_cinnamon_gestures_if_enabled();
            warp_remote_to_center();
            XSync(dpy_, False);
            drain_grabbed_events();
            warp_in_flight_ = false;
            remote_last_x_ = static_cast<double>(center_x_);
            remote_last_y_ = static_cast<double>(center_y_);
            if (verbose_) {
                std::fprintf(stderr,
                    "[NethrLink][Hook] Remote capture ON: ptr_grab=%d(xi2=%d) XGrabKeyboard=%d center=(%d,%d)\n",
                    pointer_grabbed_ ? 1 : 0, pointer_grabbed_xi2_ ? 1 : 0, kg, center_x_, center_y_);
            }
        } else {
            const bool had_state = remote_capture_ || pointer_grabbed_ || keyboard_grabbed_ || xfixes_hidden_;
            remote_capture_ = false;
            warp_in_flight_ = false;
            if (!dpy_ || !had_state) return;

            if (pointer_grabbed_xi2_ && master_pointer_id_ > 0) {
                XIUngrabDevice(dpy_, master_pointer_id_, CurrentTime);
            }
            if (pointer_grabbed_ && !pointer_grabbed_xi2_) {
                XUngrabPointer(dpy_, CurrentTime);
            }
            XUngrabKeyboard(dpy_, CurrentTime);
            pointer_grabbed_ = false;
            pointer_grabbed_xi2_ = false;
            keyboard_grabbed_ = false;

            if (xfixes_ready_ && xfixes_hidden_) {
                XFixesShowCursor(dpy_, root_);
                xfixes_hidden_ = false;
            }

            restore_cinnamon_gestures_if_needed();
            XSync(dpy_, False);
            drain_grabbed_events();
            if (verbose_) {
                std::fprintf(stderr, "[NethrLink][Hook] Remote capture OFF (grabs released, cursor shown)\n");
            }
        }
    }

    void warp_cursor_global(double gx, double gy) override {
        if (!dpy_) return;
        int ix = static_cast<int>(std::llround(gx));
        int iy = static_cast<int>(std::llround(gy));
        set_warp_cooldown(50);
        XWarpPointer(dpy_, 0L, root_, 0, 0, 0, 0, ix, iy);
        last_q_x_ = ix;
        last_q_y_ = iy;
        XSync(dpy_, False);
        drain_motion_events();
        if (verbose_) {
            std::fprintf(stderr, "[NethrLink][Hook] Warped cursor global -> (%d,%d)\n", ix, iy);
        }
    }

    void warp_cursor_on_screen(const std::string& screen_id, double local_x, double local_y) override {
        const ScreenNode* target = nullptr;
        for (const auto& m : monitors_) {
            if (m.id == screen_id) {
                target = &m;
                break;
            }
        }
        if (!target && !monitors_.empty()) {
            target = &monitors_.front();
        }
        if (!target) {
            warp_cursor_global(local_x, local_y);
            return;
        }
        double gx = (target->x + std::clamp(local_x, 0.0, std::max(0.0, target->logical_width() - 1.0))) * target->dpi_scale;
        double gy = (target->y + std::clamp(local_y, 0.0, std::max(0.0, target->logical_height() - 1.0))) * target->dpi_scale;
        warp_cursor_global(gx, gy);
    }

    void set_verbose(bool verbose) override {
        verbose_ = verbose;
    }

    std::string get_clipboard_text() override {
        char* txt = SDL_GetClipboardText();
        if (!txt) return {};
        std::string res(txt);
        SDL_free(txt);
        return res;
    }

    void set_clipboard_text(const std::string& text) override {
        owned_file_paths_.clear();
        owned_uri_list_.clear();
        owned_gnome_files_.clear();
        SDL_SetClipboardText(text.c_str());
    }

    uint64_t clipboard_sequence() const override {
        return clipboard_seq_;
    }

    std::vector<std::string> get_clipboard_files() override {
        if (!dpy_ || sel_win_ == 0L || atom_clipboard_ == 0L) return {};
        Window owner = XGetSelectionOwner(dpy_, atom_clipboard_);
        if (owner == 0L) return {};
        if (owner == sel_win_) {
            return owned_file_paths_;
        }
        std::string gnome_raw = query_x11_selection(atom_gnome_files_);
        if (!gnome_raw.empty()) {
            auto files = parse_uri_list_payload(gnome_raw, true);
            if (!files.empty()) return files;
        }
        std::string uri_raw = query_x11_selection(atom_uri_list_);
        if (!uri_raw.empty()) {
            return parse_uri_list_payload(uri_raw, false);
        }
        return {};
    }

    bool set_clipboard_files(const std::vector<std::string>& paths) override {
        if (!dpy_ || sel_win_ == 0L || atom_clipboard_ == 0L || paths.empty()) return false;
        owned_file_paths_ = paths;
        owned_uri_list_.clear();
        owned_gnome_files_ = "copy\n";
        for (size_t i = 0; i < paths.size(); ++i) {
            std::string uri = url_encode_path(paths[i]);
            owned_uri_list_ += uri + "\r\n";
            owned_gnome_files_ += uri;
            if (i + 1 < paths.size()) owned_gnome_files_ += "\n";
        }
        XSetSelectionOwner(dpy_, atom_clipboard_, sel_win_, CurrentTime);
        XFlush(dpy_);
        return XGetSelectionOwner(dpy_, atom_clipboard_) == sel_win_;
    }

    std::string backend_name() const override {
        if (!dpy_) return "evdev";
        return is_wayland_ ? "XWayland + XI2" : "X11 + XFixes/XI2";
    }

private:
    std::string query_x11_selection(Atom target_atom) {
        if (!dpy_ || sel_win_ == 0L || target_atom == 0L) return {};
        XDeleteProperty(dpy_, sel_win_, atom_prop_);
        XConvertSelection(dpy_, atom_clipboard_, target_atom, atom_prop_, sel_win_, CurrentTime);
        XFlush(dpy_);

        const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(120);
        while (std::chrono::steady_clock::now() < deadline) {
            XEvent ev{};
            if (XCheckTypedWindowEvent(dpy_, sel_win_, SelectionNotify, &ev)) {
                if (ev.xselection.property == 0L) return {};
                Atom actual_type = 0L;
                int actual_format = 0;
                unsigned long nitems = 0, bytes_after = 0;
                unsigned char* prop_data = nullptr;
                std::string result;
                if (XGetWindowProperty(
                        dpy_, sel_win_, atom_prop_, 0, 65536, True, AnyPropertyType,
                        &actual_type, &actual_format, &nitems, &bytes_after, &prop_data) == Success &&
                    prop_data) {
                    if (actual_format == 8 && nitems > 0) {
                        result.assign(reinterpret_cast<const char*>(prop_data), nitems);
                    }
                    XFree(prop_data);
                }
                return result;
            }
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
        }
        return {};
    }

    void handle_selection_request(const XSelectionRequestEvent& req) {
        XEvent reply{};
        reply.type = SelectionNotify;
        reply.xselection.display = req.display;
        reply.xselection.requestor = req.requestor;
        reply.xselection.selection = req.selection;
        reply.xselection.target = req.target;
        reply.xselection.time = req.time;
        reply.xselection.property = 0L;

        if (req.selection == atom_clipboard_ && !owned_file_paths_.empty()) {
            Atom prop = (req.property != 0L) ? req.property : req.target;
            if (req.target == atom_targets_) {
                Atom targets[] = {atom_targets_, atom_uri_list_, atom_gnome_files_, atom_utf8_, XA_STRING};
                XChangeProperty(dpy_, req.requestor, prop, XA_ATOM, 32, PropModeReplace,
                                reinterpret_cast<const unsigned char*>(targets),
                                static_cast<int>(sizeof(targets) / sizeof(targets[0])));
                reply.xselection.property = prop;
            } else if (req.target == atom_uri_list_) {
                XChangeProperty(dpy_, req.requestor, prop, atom_uri_list_, 8, PropModeReplace,
                                reinterpret_cast<const unsigned char*>(owned_uri_list_.data()),
                                static_cast<int>(owned_uri_list_.size()));
                reply.xselection.property = prop;
            } else if (req.target == atom_gnome_files_) {
                XChangeProperty(dpy_, req.requestor, prop, atom_gnome_files_, 8, PropModeReplace,
                                reinterpret_cast<const unsigned char*>(owned_gnome_files_.data()),
                                static_cast<int>(owned_gnome_files_.size()));
                reply.xselection.property = prop;
            } else if (req.target == atom_utf8_ || req.target == XA_STRING) {
                std::string joined;
                for (size_t i = 0; i < owned_file_paths_.size(); ++i) {
                    joined += owned_file_paths_[i];
                    if (i + 1 < owned_file_paths_.size()) joined += "\n";
                }
                XChangeProperty(dpy_, req.requestor, prop, req.target, 8, PropModeReplace,
                                reinterpret_cast<const unsigned char*>(joined.data()),
                                static_cast<int>(joined.size()));
                reply.xselection.property = prop;
            }
        }
        XSendEvent(dpy_, req.requestor, False, 0, &reply);
        XFlush(dpy_);
    }

    std::string gesture_marker_path() const {
        const char* home = std::getenv("HOME");
        std::filesystem::path dir = home ? (std::filesystem::path(home) / ".config" / "nethrlink") : std::filesystem::current_path();
        return (dir / ".restore_cinnamon_gestures").string();
    }

    void init_cinnamon_gestures_guard() {
#ifdef NETHRLINK_HAS_GIO
        GSettingsSchemaSource* src = g_settings_schema_source_get_default();
        if (!src) return;
        GSettingsSchema* schema = g_settings_schema_source_lookup(src, "org.cinnamon.gestures", TRUE);
        if (!schema) return;
        cinnamon_gestures_ = g_settings_new_full(schema, nullptr, nullptr);
        g_settings_schema_unref(schema);
        if (cinnamon_gestures_) {
            std::error_code ec;
            std::string marker = gesture_marker_path();
            if (std::filesystem::exists(marker, ec)) {
                g_settings_set_boolean(cinnamon_gestures_, "enabled", TRUE);
                g_settings_sync();
                std::filesystem::remove(marker, ec);
            }
        }
#endif
    }

    void disable_cinnamon_gestures_if_enabled() {
#ifdef NETHRLINK_HAS_GIO
        if (!cinnamon_gestures_ || cinnamon_gestures_disabled_by_us_) return;
        if (g_settings_get_boolean(cinnamon_gestures_, "enabled")) {
            std::error_code ec;
            std::filesystem::path mp(gesture_marker_path());
            std::filesystem::create_directories(mp.parent_path(), ec);
            std::ofstream ofs(mp, std::ios::trunc);
            if (ofs) ofs << "1\n";
            g_settings_set_boolean(cinnamon_gestures_, "enabled", FALSE);
            g_settings_sync();
            cinnamon_gestures_disabled_by_us_ = true;
            if (verbose_) {
                std::fprintf(stderr, "[NethrLink][Hook] Temporarily paused Cinnamon touchpad gestures for remote ownership\n");
            }
        }
#endif
    }

    void restore_cinnamon_gestures_if_needed() {
#ifdef NETHRLINK_HAS_GIO
        if (!cinnamon_gestures_ || !cinnamon_gestures_disabled_by_us_) return;
        g_settings_set_boolean(cinnamon_gestures_, "enabled", TRUE);
        g_settings_sync();
        cinnamon_gestures_disabled_by_us_ = false;
        std::error_code ec;
        std::filesystem::remove(gesture_marker_path(), ec);
        if (verbose_) {
            std::fprintf(stderr, "[NethrLink][Hook] Restored Cinnamon touchpad gestures for LocalPc\n");
        }
#endif
    }

    void cleanup_cinnamon_gestures_guard() {
#ifdef NETHRLINK_HAS_GIO
        if (cinnamon_gestures_) {
            g_object_unref(cinnamon_gestures_);
            cinnamon_gestures_ = nullptr;
        }
#endif
    }

    bool is_outer_edge(const ScreenNode& cur, int gx, int gy, Edge edge) const {
        int probe_x = gx;
        int probe_y = gy;
        if (edge == Edge::Left) probe_x = static_cast<int>(cur.x) - 1;
        else if (edge == Edge::Right) probe_x = static_cast<int>(cur.right());
        else if (edge == Edge::Top) probe_y = static_cast<int>(cur.y) - 1;
        else if (edge == Edge::Bottom) probe_y = static_cast<int>(cur.bottom());

        for (const auto& m : monitors_) {
            if (m.id == cur.id) continue;
            if (probe_x >= m.x && probe_x < m.right() && probe_y >= m.y && probe_y < m.bottom()) {
                return false;
            }
        }
        return true;
    }

    void set_warp_cooldown(int ms) {
        warp_ignore_until_ = std::chrono::steady_clock::now() + std::chrono::milliseconds(ms);
    }

    bool in_warp_cooldown() const {
        return std::chrono::steady_clock::now() < warp_ignore_until_;
    }

    void warp_remote_to_center() {
        if (!dpy_) return;
        set_warp_cooldown(20);
        remote_warp_serial_ = NextRequest(dpy_);
        warp_in_flight_ = true;
        remote_last_x_ = static_cast<double>(center_x_);
        remote_last_y_ = static_cast<double>(center_y_);
        XWarpPointer(dpy_, 0L, root_, 0, 0, 0, 0, center_x_, center_y_);
        XFlush(dpy_);
    }

    void drain_motion_events() {
        if (!dpy_) return;
        XEvent ev{};
        while (XCheckMaskEvent(dpy_, PointerMotionMask, &ev)) {
            // discard synthetic warp motion
        }
        while (XCheckTypedEvent(dpy_, GenericEvent, &ev)) {
            if (XGetEventData(dpy_, &ev.xcookie)) {
                XFreeEventData(dpy_, &ev.xcookie);
            }
        }
    }

    struct ScrollAxisState {
        int source_id = 0;
        int valuator_num = 0;
        int scroll_type = 0;
        double increment = 120.0;
        double last_value = 0.0;
        bool has_last = false;
        bool first_after_seed = false;
        bool is_touchpad = false;
    };

    static uint64_t make_axis_key(int source_id, int valuator_num) noexcept {
        return (static_cast<uint64_t>(static_cast<uint32_t>(source_id)) << 32) |
               static_cast<uint32_t>(valuator_num);
    }

    ScrollAxisState* find_scroll_axis(int source_id, int valuator_num) {
        auto it = scroll_axes_.find(make_axis_key(source_id, valuator_num));
        return (it != scroll_axes_.end()) ? &it->second : nullptr;
    }

    bool device_has_scroll_axis(int source_id, int scroll_type) const {
        for (const auto& [_, ax] : scroll_axes_) {
            if (ax.source_id == source_id && ax.scroll_type == scroll_type) {
                return true;
            }
        }
        return false;
    }

    bool detect_xi2_touchpad(int deviceid, const char* name) const {
        if (name) {
            std::string lower_name(name);
            std::transform(lower_name.begin(), lower_name.end(), lower_name.begin(),
                [](unsigned char ch) { return static_cast<char>(std::tolower(ch)); });
            if (lower_name.find("touchpad") != std::string::npos ||
                lower_name.find("trackpad") != std::string::npos ||
                lower_name.find("clickpad") != std::string::npos ||
                lower_name.find("synaptics") != std::string::npos ||
                lower_name.find("syna") != std::string::npos ||
                lower_name.find("trackpoint") != std::string::npos ||
                lower_name.find("elan") != std::string::npos ||
                lower_name.find("alps") != std::string::npos ||
                lower_name.find("bcm5974") != std::string::npos ||
                lower_name.find("ftcs") != std::string::npos) {
                return true;
            }
        }
        if (!dpy_) return false;
        auto has_prop_nonzero_byte0 = [&](Atom prop) -> bool {
            if (prop == 0L) return false;
            Atom type_ret = 0L;
            int format_ret = 0;
            unsigned long num_items = 0;
            unsigned long bytes_after = 0;
            unsigned char* data = nullptr;
            bool hit = false;
            if (XIGetProperty(dpy_, deviceid, prop, 0, 8, False, AnyPropertyType,
                              &type_ret, &format_ret, &num_items, &bytes_after, &data) == Success) {
                if (data && type_ret != 0L && num_items > 0) {
                    hit = (data[0] != 0);
                }
                if (data) XFree(data);
            }
            return hit;
        };
        if (has_prop_nonzero_byte0(atom_libinput_scroll_methods_)) {
            return true;
        }
        if (atom_libinput_tapping_ != 0L || atom_synaptics_edges_ != 0L) {
            int nprops = 0;
            Atom* props = XIListProperties(dpy_, deviceid, &nprops);
            bool found = false;
            if (props) {
                for (int i = 0; i < nprops; ++i) {
                    if (props[i] == atom_libinput_tapping_ || props[i] == atom_synaptics_edges_) {
                        found = true;
                        break;
                    }
                }
                XFree(props);
            }
            if (found) return true;
        }
        return false;
    }

    void refresh_xi2_scroll_devices(bool seed_current_values) {
        if (!dpy_ || !xi2_ready_) return;
        int ndevices = 0;
        XIDeviceInfo* devs = XIQueryDevice(dpy_, XIAllDevices, &ndevices);
        if (!devs) return;

        std::unordered_map<uint64_t, ScrollAxisState> updated;
        for (int i = 0; i < ndevices; ++i) {
            const XIDeviceInfo& info = devs[i];
            if (!info.enabled) continue;
            if (info.use == XIMasterPointer) {
                master_pointer_id_ = info.deviceid;
                continue;
            }
            if (info.use != XISlavePointer) continue;

            std::unordered_map<int, double> val_by_num;
            bool is_touchpad_dev = detect_xi2_touchpad(info.deviceid, info.name);
            for (int c = 0; c < info.num_classes; ++c) {
                if (info.classes[c]->type == XIValuatorClass) {
                    const auto* vc = reinterpret_cast<const XIValuatorClassInfo*>(info.classes[c]);
                    val_by_num[vc->number] = vc->value;
#ifdef XITouchClass
                } else if (info.classes[c]->type == XITouchClass) {
                    const auto* tc = reinterpret_cast<const XITouchClassInfo*>(info.classes[c]);
                    if (tc->mode == XIDependentTouch) {
                        is_touchpad_dev = true;
                    }
#endif
                }
            }
            for (int c = 0; c < info.num_classes; ++c) {
                if (info.classes[c]->type != XIScrollClass) continue;
                const auto* sc = reinterpret_cast<const XIScrollClassInfo*>(info.classes[c]);
                if (std::abs(sc->increment) < 1e-6) continue;
                const uint64_t key = make_axis_key(info.deviceid, sc->number);
                ScrollAxisState st;
                st.source_id = info.deviceid;
                st.valuator_num = sc->number;
                st.scroll_type = sc->scroll_type;
                st.increment = sc->increment;
                st.is_touchpad = is_touchpad_dev;
                if (seed_current_values) {
                    if (auto vit = val_by_num.find(sc->number); vit != val_by_num.end()) {
                        st.last_value = vit->second;
                        st.has_last = true;
                        st.first_after_seed = true;
                    }
                } else if (auto prev = scroll_axes_.find(key); prev != scroll_axes_.end()) {
                    st.last_value = prev->second.last_value;
                    st.has_last = prev->second.has_last;
                    st.first_after_seed = prev->second.first_after_seed;
                } else if (auto vit = val_by_num.find(sc->number); vit != val_by_num.end()) {
                    st.last_value = vit->second;
                    st.has_last = true;
                    st.first_after_seed = true;
                }
                updated[key] = st;
            }
        }
        XIFreeDeviceInfo(devs);
        scroll_axes_ = std::move(updated);
    }

    bool acquire_pointer_grab() {
        if (!dpy_) return false;
        Cursor grab_cursor = (blank_cursor_ != 0L) ? blank_cursor_ : 0L;
        if (xi2_ready_ && xi2_minor_ >= 1 && master_pointer_id_ > 0) {
            XIEventMask mask{};
            unsigned char mask_bytes[(XI_LASTEVENT + 7) / 8]{};
            XISetMask(mask_bytes, XI_Motion);
            XISetMask(mask_bytes, XI_ButtonPress);
            XISetMask(mask_bytes, XI_ButtonRelease);
            mask.deviceid = master_pointer_id_;
            mask.mask_len = sizeof(mask_bytes);
            mask.mask = mask_bytes;
            int rc = XIGrabDevice(
                dpy_, master_pointer_id_, root_, CurrentTime, grab_cursor,
                XIGrabModeAsync, XIGrabModeAsync, False, &mask
            );
            if (rc == GrabSuccess) {
                pointer_grabbed_ = true;
                pointer_grabbed_xi2_ = true;
                return true;
            }
        }
        int pg = XGrabPointer(
            dpy_, root_, False,
            ButtonPressMask | ButtonReleaseMask | PointerMotionMask,
            GrabModeAsync, GrabModeAsync, root_, grab_cursor, CurrentTime
        );
        pointer_grabbed_ = (pg == GrabSuccess);
        pointer_grabbed_xi2_ = false;
        return pointer_grabbed_;
    }

    void drain_grabbed_events() {
        if (!dpy_) return;
        XEvent ev{};
        while (XCheckMaskEvent(dpy_, PointerMotionMask | ButtonPressMask | ButtonReleaseMask | KeyPressMask | KeyReleaseMask, &ev)) {
            // discard queued events captured prior to ungrabbing
        }
        while (XCheckTypedEvent(dpy_, GenericEvent, &ev)) {
            if (XGetEventData(dpy_, &ev.xcookie)) {
                XFreeEventData(dpy_, &ev.xcookie);
            }
        }
    }

    const ScreenNode* find_monitor_at(int gx, int gy) const {
        for (const auto& m : monitors_) {
            if (gx >= m.x && gx < m.right() && gy >= m.y && gy < m.bottom()) {
                return &m;
            }
        }
        return monitors_.empty() ? nullptr : &monitors_.front();
    }

    bool open_evdev_fallback() {
        DIR* dir = ::opendir("/dev/input");
        if (!dir) return true; // Non-fatal headless fallback
        struct dirent* ent = nullptr;
        while ((ent = ::readdir(dir)) != nullptr) {
            if (std::strncmp(ent->d_name, "event", 5) != 0) continue;
            std::string path = std::string("/dev/input/") + ent->d_name;
            int fd = ::open(path.c_str(), O_RDONLY | O_NONBLOCK);
            if (fd >= 0) {
                evdev_fds_.push_back(fd);
            }
        }
        ::closedir(dir);
        monitors_ = enumerate_monitors();
        return true;
    }

    void poll_evdev_fallback() {
        struct input_event ev{};
        double scroll_x = 0.0;
        double scroll_y = 0.0;
        for (int fd : evdev_fds_) {
            while (::read(fd, &ev, sizeof(ev)) == static_cast<ssize_t>(sizeof(ev))) {
                if (!remote_capture_ || ev.type != EV_REL) continue;
                if (ev.code == REL_X && callbacks_.on_remote_pointer_delta) {
                    callbacks_.on_remote_pointer_delta(static_cast<double>(ev.value), 0.0);
                } else if (ev.code == REL_Y && callbacks_.on_remote_pointer_delta) {
                    callbacks_.on_remote_pointer_delta(0.0, static_cast<double>(ev.value));
                } else if (ev.code == REL_WHEEL) {
                    scroll_y += static_cast<double>(ev.value);
                } else if (ev.code == REL_HWHEEL) {
                    scroll_x += static_cast<double>(ev.value);
                }
            }
        }
        if ((scroll_x != 0.0 || scroll_y != 0.0) && remote_capture_ && callbacks_.on_scroll) {
            callbacks_.on_scroll(scroll_x, scroll_y, true);
        }
    }

    HookCallbacks callbacks_;
    Display* dpy_ = nullptr;
    Window root_ = 0;
    Window sel_win_ = 0;
    Cursor blank_cursor_ = 0;
    int xi_opcode_ = 0;
    int xfixes_ev_base_ = 0;
    Atom atom_clipboard_ = 0;
    Atom atom_targets_ = 0;
    Atom atom_uri_list_ = 0;
    Atom atom_gnome_files_ = 0;
    Atom atom_utf8_ = 0;
    Atom atom_prop_ = 0;
    Atom atom_libinput_tapping_ = 0;
    Atom atom_libinput_scroll_methods_ = 0;
    Atom atom_synaptics_edges_ = 0;
    uint64_t clipboard_seq_ = 1;
    std::vector<std::string> owned_file_paths_;
    std::string owned_uri_list_;
    std::string owned_gnome_files_;
#ifdef NETHRLINK_HAS_GIO
    GSettings* cinnamon_gestures_ = nullptr;
    bool cinnamon_gestures_disabled_by_us_ = false;
#endif
    bool xi2_ready_ = false;
    int xi2_minor_ = 0;
    int master_pointer_id_ = 0;
    std::unordered_map<uint64_t, ScrollAxisState> scroll_axes_;
    bool xfixes_ready_ = false;
    bool xfixes_hidden_ = false;
    bool pointer_grabbed_ = false;
    bool pointer_grabbed_xi2_ = false;
    bool keyboard_grabbed_ = false;
    bool is_wayland_ = false;
    bool remote_capture_ = false;
    bool verbose_ = false;
    bool warp_in_flight_ = false;
    unsigned long remote_warp_serial_ = 0;
    std::chrono::steady_clock::time_point warp_ignore_until_{};
    int last_q_x_ = 0;
    int last_q_y_ = 0;
    unsigned int last_q_mask_ = 0;
    double remote_last_x_ = 960.0;
    double remote_last_y_ = 540.0;
    int center_x_ = 960;
    int center_y_ = 540;
    std::vector<ScreenNode> monitors_;
    std::vector<int> evdev_fds_;
};

} // namespace

std::unique_ptr<IInputHook> create_platform_input_hook() {
    return std::make_unique<LinuxInputHook>();
}

} // namespace nethrlink::desktop
