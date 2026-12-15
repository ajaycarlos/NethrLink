#include "platform/input_hook.hpp"

#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <shellapi.h>
#include <shlobj.h>

#include <algorithm>
#include <cmath>
#include <cstring>
#include <filesystem>
#include <string>
#include <vector>

namespace nethrlink::desktop {

namespace {

// Dynamic Win8.1/Win10 DPI function pointers so Win7 (64-bit) loads cleanly without missing imports.
using FnSetProcessDpiAwarenessContext = BOOL(WINAPI*)(HANDLE);
using FnSetProcessDpiAwareness = HRESULT(WINAPI*)(int);
using FnGetDpiForMonitor = HRESULT(WINAPI*)(HMONITOR, int, UINT*, UINT*);

struct DynamicDpiApi {
    FnSetProcessDpiAwarenessContext set_context = nullptr;
    FnSetProcessDpiAwareness set_awareness = nullptr;
    FnGetDpiForMonitor get_monitor_dpi = nullptr;

    DynamicDpiApi() {
        HMODULE u32 = GetModuleHandleA("user32.dll");
        if (u32) {
            set_context = reinterpret_cast<FnSetProcessDpiAwarenessContext>(
                GetProcAddress(u32, "SetProcessDpiAwarenessContext")
            );
        }
        HMODULE shcore = LoadLibraryA("shcore.dll");
        if (shcore) {
            set_awareness = reinterpret_cast<FnSetProcessDpiAwareness>(
                GetProcAddress(shcore, "SetProcessDpiAwareness")
            );
            get_monitor_dpi = reinterpret_cast<FnGetDpiForMonitor>(
                GetProcAddress(shcore, "GetDpiForMonitor")
            );
        }
    }

    void enable_best_dpi_awareness() const {
        // DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2 = (HANDLE)-4
        if (set_context && set_context(reinterpret_cast<HANDLE>(static_cast<intptr_t>(-4)))) {
            return;
        }
        // PROCESS_PER_MONITOR_DPI_AWARE = 2
        if (set_awareness && SUCCEEDED(set_awareness(2))) {
            return;
        }
        SetProcessDPIAware(); // Windows Vista/7 fallback
    }

    double query_monitor_scale(HMONITOR mon) const {
        if (get_monitor_dpi) {
            UINT dx = 96, dy = 96;
            // MDT_EFFECTIVE_DPI = 0
            if (SUCCEEDED(get_monitor_dpi(mon, 0, &dx, &dy)) && dx > 0) {
                return static_cast<double>(dx) / 96.0;
            }
        }
        HDC hdc = GetDC(nullptr);
        double scale = 1.0;
        if (hdc) {
            int dpi = GetDeviceCaps(hdc, LOGPIXELSX);
            if (dpi > 0) scale = static_cast<double>(dpi) / 96.0;
            ReleaseDC(nullptr, hdc);
        }
        return scale;
    }
};

KeyCode vk_to_keycode(DWORD vk) {
    if (vk >= 'A' && vk <= 'Z') {
        return static_cast<KeyCode>(static_cast<uint16_t>(KeyCode::A) + (vk - 'A'));
    }
    if (vk >= '1' && vk <= '9') {
        return static_cast<KeyCode>(static_cast<uint16_t>(KeyCode::Num1) + (vk - '1'));
    }
    if (vk == '0') return KeyCode::Num0;
    if (vk >= VK_F1 && vk <= VK_F12) {
        return static_cast<KeyCode>(static_cast<uint16_t>(KeyCode::F1) + (vk - VK_F1));
    }

    switch (vk) {
        case VK_RETURN:     return KeyCode::Enter;
        case VK_ESCAPE:     return KeyCode::Escape;
        case VK_BACK:       return KeyCode::Backspace;
        case VK_TAB:        return KeyCode::Tab;
        case VK_SPACE:      return KeyCode::Space;
        case VK_OEM_MINUS:  return KeyCode::Minus;
        case VK_OEM_PLUS:   return KeyCode::Equal;
        case VK_OEM_4:      return KeyCode::LeftBracket;
        case VK_OEM_6:      return KeyCode::RightBracket;
        case VK_OEM_5:      return KeyCode::Backslash;
        case VK_OEM_1:      return KeyCode::Semicolon;
        case VK_OEM_7:      return KeyCode::Apostrophe;
        case VK_OEM_3:      return KeyCode::Grave;
        case VK_OEM_COMMA:  return KeyCode::Comma;
        case VK_OEM_PERIOD: return KeyCode::Period;
        case VK_OEM_2:      return KeyCode::Slash;
        case VK_CAPITAL:    return KeyCode::CapsLock;
        case VK_HOME:       return KeyCode::Home;
        case VK_END:        return KeyCode::End;
        case VK_PRIOR:      return KeyCode::PageUp;
        case VK_NEXT:       return KeyCode::PageDown;
        case VK_INSERT:     return KeyCode::Insert;
        case VK_DELETE:     return KeyCode::Delete;
        case VK_RIGHT:      return KeyCode::Right;
        case VK_LEFT:       return KeyCode::Left;
        case VK_DOWN:       return KeyCode::Down;
        case VK_UP:         return KeyCode::Up;
        case VK_LCONTROL:
        case VK_CONTROL:    return KeyCode::LeftCtrl;
        case VK_RCONTROL:   return KeyCode::RightCtrl;
        case VK_LSHIFT:
        case VK_SHIFT:      return KeyCode::LeftShift;
        case VK_RSHIFT:     return KeyCode::RightShift;
        case VK_LMENU:
        case VK_MENU:       return KeyCode::LeftAlt;
        case VK_RMENU:      return KeyCode::RightAlt;
        case VK_LWIN:       return KeyCode::LeftSuper;
        case VK_RWIN:       return KeyCode::RightSuper;
        case VK_BROWSER_BACK: return KeyCode::BrowserBack;
        case VK_BROWSER_HOME: return KeyCode::AppHome;
        case VK_VOLUME_UP:    return KeyCode::VolumeUp;
        case VK_VOLUME_DOWN:  return KeyCode::VolumeDown;
        case VK_VOLUME_MUTE:  return KeyCode::Mute;
        case VK_MEDIA_PLAY_PAUSE: return KeyCode::MediaPlayPause;
        case VK_SNAPSHOT:   return KeyCode::PrintScreen;
        case VK_SCROLL:     return KeyCode::ScrollLock;
        case VK_PAUSE:      return KeyCode::Pause;
        default:            return KeyCode::Unknown;
    }
}

class Win32InputHook* g_instance = nullptr;

class Win32InputHook final : public IInputHook {
public:
    bool initialize(const HookCallbacks& callbacks) override {
        callbacks_ = callbacks;
        dpi_api_.enable_best_dpi_awareness();
        monitors_ = enumerate_monitors();
        g_instance = this;

        mouse_hook_ = SetWindowsHookExW(WH_MOUSE_LL, &Win32InputHook::mouse_proc, nullptr, 0);
        kbd_hook_ = SetWindowsHookExW(WH_KEYBOARD_LL, &Win32InputHook::kbd_proc, nullptr, 0);
        init_raw_input_window();
        return mouse_hook_ != nullptr && kbd_hook_ != nullptr;
    }

    void shutdown() override {
        set_remote_capture(false);
        shutdown_raw_input_window();
        if (mouse_hook_) {
            UnhookWindowsHookEx(mouse_hook_);
            mouse_hook_ = nullptr;
        }
        if (kbd_hook_) {
            UnhookWindowsHookEx(kbd_hook_);
            kbd_hook_ = nullptr;
        }
        if (g_instance == this) {
            g_instance = nullptr;
        }
    }

    std::vector<ScreenNode> enumerate_monitors() override {
        struct EnumCtx {
            std::vector<ScreenNode> list;
            const DynamicDpiApi* dpi;
        } ctx{{}, &dpi_api_};

        auto enum_fn = +[](HMONITOR hMon, HDC, LPRECT, LPARAM lParam) WINAPI -> BOOL {
            auto* c = reinterpret_cast<EnumCtx*>(lParam);
            MONITORINFOEXW mi{};
            mi.cbSize = sizeof(mi);
            if (GetMonitorInfoW(hMon, &mi)) {
                ScreenNode node;
                int idx = static_cast<int>(c->list.size());
                node.id = "pc-" + std::to_string(idx);
                char name_buf[64]{};
                WideCharToMultiByte(CP_UTF8, 0, mi.szDevice, -1, name_buf, sizeof(name_buf), nullptr, nullptr);
                node.name = name_buf[0] ? std::string(name_buf) : ("Monitor " + std::to_string(idx + 1));
                node.is_pc = true;
                node.transport = TransportType::Local;
                node.dpi_scale = c->dpi->query_monitor_scale(hMon);
                node.width_px = mi.rcMonitor.right - mi.rcMonitor.left;
                node.height_px = mi.rcMonitor.bottom - mi.rcMonitor.top;
                node.x = static_cast<double>(mi.rcMonitor.left) / node.dpi_scale;
                node.y = static_cast<double>(mi.rcMonitor.top) / node.dpi_scale;
                node.connected = true;
                c->list.push_back(std::move(node));
            }
            return TRUE;
        };
        EnumDisplayMonitors(nullptr, nullptr, enum_fn, reinterpret_cast<LPARAM>(&ctx));

        if (ctx.list.empty()) {
            ctx.list.push_back(ScreenNode{
                .id = "pc-0",
                .name = "Primary Display",
                .is_pc = true,
                .width_px = GetSystemMetrics(SM_CXSCREEN),
                .height_px = GetSystemMetrics(SM_CYSCREEN),
                .dpi_scale = 1.0,
                .connected = true,
            });
        }
        monitors_ = ctx.list;
        return ctx.list;
    }

    void poll_events() override {
        MSG msg{};
        while (PeekMessageW(&msg, nullptr, 0, 0, PM_REMOVE)) {
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
        flush_accumulated_motion();
        flush_accumulated_scroll();
    }

    void set_remote_capture(bool capture) override {
        if (remote_capture_ == capture) return;
        remote_capture_ = capture;
        accum_dx_ = 0.0;
        accum_dy_ = 0.0;
        accum_scroll_dx_ = 0.0;
        accum_scroll_dy_ = 0.0;
        has_accum_scroll_ = false;
        if (capture) {
            anchor_x_ = GetSystemMetrics(SM_CXSCREEN) / 2;
            anchor_y_ = GetSystemMetrics(SM_CYSCREEN) / 2;
            SetCursorPos(anchor_x_, anchor_y_);
            ShowCursor(FALSE);
        } else {
            ShowCursor(TRUE);
        }
    }

    void warp_cursor_global(double gx, double gy) override {
        SetCursorPos(static_cast<int>(std::llround(gx)), static_cast<int>(std::llround(gy)));
    }

    void warp_cursor_on_screen(const std::string& screen_id, double local_x, double local_y) override {
        const ScreenNode* target = nullptr;
        for (const auto& m : monitors_) {
            if (m.id == screen_id) {
                target = &m;
                break;
            }
        }
        if (!target && !monitors_.empty()) target = &monitors_.front();
        if (!target) {
            warp_cursor_global(local_x, local_y);
            return;
        }
        double gx = (target->x + std::clamp(local_x, 0.0, std::max(0.0, target->logical_width() - 1.0))) * target->dpi_scale;
        double gy = (target->y + std::clamp(local_y, 0.0, std::max(0.0, target->logical_height() - 1.0))) * target->dpi_scale;
        warp_cursor_global(gx, gy);
    }

    std::string get_clipboard_text() override {
        if (!OpenClipboard(nullptr)) return {};
        std::string out;
        HANDLE h = GetClipboardData(CF_UNICODETEXT);
        if (h) {
            const wchar_t* wstr = static_cast<const wchar_t*>(GlobalLock(h));
            if (wstr) {
                int len = WideCharToMultiByte(CP_UTF8, 0, wstr, -1, nullptr, 0, nullptr, nullptr);
                if (len > 1) {
                    out.resize(static_cast<size_t>(len - 1));
                    WideCharToMultiByte(CP_UTF8, 0, wstr, -1, out.data(), len, nullptr, nullptr);
                }
                GlobalUnlock(h);
            }
        }
        CloseClipboard();
        return out;
    }

    void set_clipboard_text(const std::string& text) override {
        if (!OpenClipboard(nullptr)) return;
        EmptyClipboard();
        int wlen = MultiByteToWideChar(CP_UTF8, 0, text.c_str(), -1, nullptr, 0);
        if (wlen > 0) {
            HGLOBAL h = GlobalAlloc(GMEM_MOVEABLE, static_cast<size_t>(wlen) * sizeof(wchar_t));
            if (h) {
                wchar_t* dst = static_cast<wchar_t*>(GlobalLock(h));
                if (dst) {
                    MultiByteToWideChar(CP_UTF8, 0, text.c_str(), -1, dst, wlen);
                    GlobalUnlock(h);
                    SetClipboardData(CF_UNICODETEXT, h);
                } else {
                    GlobalFree(h);
                }
            }
        }
        CloseClipboard();
    }

    uint64_t clipboard_sequence() const override {
        return static_cast<uint64_t>(GetClipboardSequenceNumber());
    }

    std::vector<std::string> get_clipboard_files() override {
        std::vector<std::string> out;
        if (!IsClipboardFormatAvailable(CF_HDROP)) return out;
        if (!OpenClipboard(nullptr)) return out;
        HDROP hDrop = static_cast<HDROP>(GetClipboardData(CF_HDROP));
        if (hDrop) {
            UINT count = DragQueryFileW(hDrop, 0xFFFFFFFFu, nullptr, 0);
            for (UINT i = 0; i < count; ++i) {
                UINT len = DragQueryFileW(hDrop, i, nullptr, 0);
                if (len == 0) continue;
                std::wstring ws(len + 1, L'\0');
                if (DragQueryFileW(hDrop, i, ws.data(), len + 1) > 0) {
                    ws.resize(len);
                    int u8len = WideCharToMultiByte(CP_UTF8, 0, ws.c_str(), -1, nullptr, 0, nullptr, nullptr);
                    if (u8len > 1) {
                        std::string u8(static_cast<size_t>(u8len - 1), '\0');
                        WideCharToMultiByte(CP_UTF8, 0, ws.c_str(), -1, u8.data(), u8len, nullptr, nullptr);
                        std::error_code ec;
                        if (std::filesystem::is_regular_file(u8, ec)) {
                            out.push_back(std::move(u8));
                        }
                    }
                }
            }
        }
        CloseClipboard();
        return out;
    }

    bool set_clipboard_files(const std::vector<std::string>& paths) override {
        if (paths.empty()) return false;
        std::vector<std::wstring> wpaths;
        size_t total_chars = 1; // double-null terminator
        for (const auto& p : paths) {
            int wlen = MultiByteToWideChar(CP_UTF8, 0, p.c_str(), -1, nullptr, 0);
            if (wlen > 1) {
                std::wstring ws(static_cast<size_t>(wlen), L'\0');
                MultiByteToWideChar(CP_UTF8, 0, p.c_str(), -1, ws.data(), wlen);
                ws.resize(static_cast<size_t>(wlen - 1));
                total_chars += ws.size() + 1;
                wpaths.push_back(std::move(ws));
            }
        }
        if (wpaths.empty()) return false;
        size_t bytes = sizeof(DROPFILES) + total_chars * sizeof(wchar_t);
        HGLOBAL hMem = GlobalAlloc(GHND, bytes);
        if (!hMem) return false;
        auto* df = static_cast<DROPFILES*>(GlobalLock(hMem));
        if (!df) {
            GlobalFree(hMem);
            return false;
        }
        df->pFiles = sizeof(DROPFILES);
        df->fWide = TRUE;
        wchar_t* dst = reinterpret_cast<wchar_t*>(reinterpret_cast<uint8_t*>(df) + sizeof(DROPFILES));
        for (const auto& wp : wpaths) {
            std::memcpy(dst, wp.data(), (wp.size() + 1) * sizeof(wchar_t));
            dst += wp.size() + 1;
        }
        *dst = L'\0';
        GlobalUnlock(hMem);
        if (!OpenClipboard(nullptr)) {
            GlobalFree(hMem);
            return false;
        }
        EmptyClipboard();
        if (!SetClipboardData(CF_HDROP, hMem)) {
            GlobalFree(hMem);
            CloseClipboard();
            return false;
        }
        CloseClipboard();
        return true;
    }

    std::string backend_name() const override {
        return raw_input_ready_ ? "Win32 RawInput + LL Hooks (Win7/10/11)" : "Win32 Low-Level Hooks (Win7/10/11)";
    }

private:
    void init_raw_input_window() {
        HINSTANCE hinst = GetModuleHandleW(nullptr);
        WNDCLASSW wc{};
        wc.lpfnWndProc = &Win32InputHook::raw_wnd_proc;
        wc.hInstance = hinst;
        wc.lpszClassName = L"NethrLinkRawInputMsgWin";
        RegisterClassW(&wc);

        raw_hwnd_ = CreateWindowExW(
            0, L"NethrLinkRawInputMsgWin", L"NethrLinkRawInput",
            0, 0, 0, 0, 0, HWND_MESSAGE, nullptr, hinst, nullptr
        );
        if (!raw_hwnd_) return;

        RAWINPUTDEVICE rid{};
        rid.usUsagePage = 0x01;
        rid.usUsage = 0x02;
        rid.dwFlags = RIDEV_INPUTSINK;
        rid.hwndTarget = raw_hwnd_;
        raw_input_ready_ = (RegisterRawInputDevices(&rid, 1, sizeof(rid)) == TRUE);
    }

    void shutdown_raw_input_window() {
        if (raw_input_ready_) {
            RAWINPUTDEVICE rid{};
            rid.usUsagePage = 0x01;
            rid.usUsage = 0x02;
            rid.dwFlags = RIDEV_REMOVE;
            rid.hwndTarget = nullptr;
            RegisterRawInputDevices(&rid, 1, sizeof(rid));
            raw_input_ready_ = false;
        }
        if (raw_hwnd_) {
            DestroyWindow(raw_hwnd_);
            raw_hwnd_ = nullptr;
        }
    }

    void flush_accumulated_motion() {
        if (!remote_capture_ || !callbacks_.on_remote_pointer_delta) {
            accum_dx_ = 0.0;
            accum_dy_ = 0.0;
            return;
        }
        if (accum_dx_ != 0.0 || accum_dy_ != 0.0) {
            double dx = accum_dx_;
            double dy = accum_dy_;
            accum_dx_ = 0.0;
            accum_dy_ = 0.0;
            callbacks_.on_remote_pointer_delta(dx, dy);
        }
    }

    void flush_accumulated_scroll() {
        if (!has_accum_scroll_) return;
        double sdx = accum_scroll_dx_;
        double sdy = accum_scroll_dy_;
        bool sdisc = accum_scroll_discrete_;
        accum_scroll_dx_ = 0.0;
        accum_scroll_dy_ = 0.0;
        accum_scroll_discrete_ = false;
        has_accum_scroll_ = false;
        if (remote_capture_ && callbacks_.on_scroll && (sdx != 0.0 || sdy != 0.0)) {
            callbacks_.on_scroll(sdx, sdy, sdisc);
        }
    }

    void push_accumulated_scroll(double sdx, double sdy, bool discrete) {
        if (sdx == 0.0 && sdy == 0.0) return;
        if (has_accum_scroll_ && accum_scroll_discrete_ != discrete) {
            flush_accumulated_scroll();
        }
        accum_scroll_dx_ += sdx;
        accum_scroll_dy_ += sdy;
        accum_scroll_discrete_ = discrete;
        has_accum_scroll_ = true;
    }

    bool is_outer_edge(const ScreenNode& cur, double px, double py, Edge edge) const {
        double probe_x = px;
        double probe_y = py;
        const double mx0 = cur.x * cur.dpi_scale;
        const double my0 = cur.y * cur.dpi_scale;
        const double mx1 = mx0 + cur.width_px;
        const double my1 = my0 + cur.height_px;
        if (edge == Edge::Left) probe_x = mx0 - 1.0;
        else if (edge == Edge::Right) probe_x = mx1;
        else if (edge == Edge::Top) probe_y = my0 - 1.0;
        else if (edge == Edge::Bottom) probe_y = my1;

        for (const auto& m : monitors_) {
            if (m.id == cur.id) continue;
            double ox0 = m.x * m.dpi_scale;
            double oy0 = m.y * m.dpi_scale;
            double ox1 = ox0 + m.width_px;
            double oy1 = oy0 + m.height_px;
            if (probe_x >= ox0 && probe_x < ox1 && probe_y >= oy0 && probe_y < oy1) {
                return false;
            }
        }
        return true;
    }

    static LRESULT CALLBACK raw_wnd_proc(HWND hwnd, UINT msg, WPARAM wparam, LPARAM lparam) {
        if (msg == WM_INPUT && g_instance) {
            UINT size = 0;
            GetRawInputData(reinterpret_cast<HRAWINPUT>(lparam), RID_INPUT, nullptr, &size, sizeof(RAWINPUTHEADER));
            if (size > 0 && size <= 256) {
                uint8_t buf[256]{};
                if (GetRawInputData(reinterpret_cast<HRAWINPUT>(lparam), RID_INPUT, buf, &size, sizeof(RAWINPUTHEADER)) == size) {
                    const auto* raw = reinterpret_cast<const RAWINPUT*>(buf);
                    if (raw->header.dwType == RIM_TYPEMOUSE) {
                        const RAWMOUSE& m = raw->data.mouse;
                        if ((m.usButtonFlags & (RI_MOUSE_WHEEL | RI_MOUSE_HWHEEL)) != 0) {
                            g_instance->last_raw_wheel_tick_ = GetTickCount64();
                        }
                        if (!g_instance->remote_capture_ && g_instance->callbacks_.on_local_pointer_abs &&
                            (m.usFlags & MOUSE_MOVE_ABSOLUTE) == 0 && (m.lLastX != 0 || m.lLastY != 0)) {
                            const double dx = static_cast<double>(m.lLastX);
                            const double dy = static_cast<double>(m.lLastY);
                            POINT pt{};
                            if (GetCursorPos(&pt)) {
                                if (const auto* mon = g_instance->find_monitor_at(pt.x, pt.y)) {
                                    const double mx0 = mon->x * mon->dpi_scale;
                                    const double my0 = mon->y * mon->dpi_scale;
                                    const double mx1 = mx0 + mon->width_px;
                                    const double my1 = my0 + mon->height_px;
                                    double lx = (pt.x / mon->dpi_scale) - mon->x;
                                    double ly = (pt.y / mon->dpi_scale) - mon->y;
                                    bool pushed = false;
                                    if (dx > 0.0 && pt.x >= static_cast<LONG>(mx1) - 1 &&
                                        g_instance->is_outer_edge(*mon, pt.x, pt.y, Edge::Right)) {
                                        lx = mon->logical_width() + std::max(1.0, dx / mon->dpi_scale);
                                        pushed = true;
                                    } else if (dx < 0.0 && pt.x <= static_cast<LONG>(mx0) &&
                                               g_instance->is_outer_edge(*mon, pt.x, pt.y, Edge::Left)) {
                                        lx = std::min(-1.0, dx / mon->dpi_scale);
                                        pushed = true;
                                    }
                                    if (dy > 0.0 && pt.y >= static_cast<LONG>(my1) - 1 &&
                                        g_instance->is_outer_edge(*mon, pt.x, pt.y, Edge::Bottom)) {
                                        ly = mon->logical_height() + std::max(1.0, dy / mon->dpi_scale);
                                        pushed = true;
                                    } else if (dy < 0.0 && pt.y <= static_cast<LONG>(my0) &&
                                               g_instance->is_outer_edge(*mon, pt.x, pt.y, Edge::Top)) {
                                        ly = std::min(-1.0, dy / mon->dpi_scale);
                                        pushed = true;
                                    }
                                    if (pushed) {
                                        g_instance->callbacks_.on_local_pointer_abs(mon->id, lx, ly);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return DefWindowProcW(hwnd, msg, wparam, lparam);
    }

    const ScreenNode* find_monitor_at(double px, double py) const {
        for (const auto& m : monitors_) {
            double mx0 = m.x * m.dpi_scale;
            double my0 = m.y * m.dpi_scale;
            double mx1 = mx0 + m.width_px;
            double my1 = my0 + m.height_px;
            if (px >= mx0 && px < mx1 && py >= my0 && py < my1) {
                return &m;
            }
        }
        return monitors_.empty() ? nullptr : &monitors_.front();
    }

    static LRESULT CALLBACK mouse_proc(int code, WPARAM wparam, LPARAM lparam) {
        if (code == HC_ACTION && g_instance) {
            auto* info = reinterpret_cast<MSLLHOOKSTRUCT*>(lparam);
            if ((info->flags & LLMHF_INJECTED) == 0) {
                if (!g_instance->remote_capture_) {
                    if (wparam == WM_MOUSEMOVE) {
                        if (const auto* mon = g_instance->find_monitor_at(info->pt.x, info->pt.y)) {
                            if (g_instance->callbacks_.on_local_pointer_abs) {
                                double lx = (info->pt.x / mon->dpi_scale) - mon->x;
                                double ly = (info->pt.y / mon->dpi_scale) - mon->y;
                                g_instance->callbacks_.on_local_pointer_abs(mon->id, lx, ly);
                            }
                        }
                    }
                } else {
                    switch (wparam) {
                        case WM_MOUSEMOVE: {
                            double dx = static_cast<double>(info->pt.x - g_instance->anchor_x_);
                            double dy = static_cast<double>(info->pt.y - g_instance->anchor_y_);
                            if (dx != 0.0 || dy != 0.0) {
                                g_instance->accum_dx_ += dx;
                                g_instance->accum_dy_ += dy;
                                // Returning 1 already blocks OS cursor displacement; only re-center
                                // if OS cursor drifted significantly to avoid SetCursorPos lag double-counting.
                                if (std::abs(dx) > 40.0 || std::abs(dy) > 40.0) {
                                    SetCursorPos(g_instance->anchor_x_, g_instance->anchor_y_);
                                }
                            }
                            return 1;
                        }
                        case WM_LBUTTONDOWN:
                        case WM_LBUTTONUP:
                            g_instance->flush_accumulated_motion();
                            g_instance->flush_accumulated_scroll();
                            if (g_instance->callbacks_.on_mouse_button)
                                g_instance->callbacks_.on_mouse_button(MouseButton::Left, wparam == WM_LBUTTONDOWN);
                            return 1;
                        case WM_RBUTTONDOWN:
                        case WM_RBUTTONUP:
                            g_instance->flush_accumulated_motion();
                            g_instance->flush_accumulated_scroll();
                            if (g_instance->callbacks_.on_mouse_button)
                                g_instance->callbacks_.on_mouse_button(MouseButton::Right, wparam == WM_RBUTTONDOWN);
                            return 1;
                        case WM_MBUTTONDOWN:
                        case WM_MBUTTONUP:
                            g_instance->flush_accumulated_motion();
                            g_instance->flush_accumulated_scroll();
                            if (g_instance->callbacks_.on_mouse_button)
                                g_instance->callbacks_.on_mouse_button(MouseButton::Middle, wparam == WM_MBUTTONDOWN);
                            return 1;
                        case WM_XBUTTONDOWN:
                        case WM_XBUTTONUP: {
                            g_instance->flush_accumulated_motion();
                            g_instance->flush_accumulated_scroll();
                            WORD xb = HIWORD(info->mouseData);
                            MouseButton btn = (xb == XBUTTON2) ? MouseButton::Forward : MouseButton::Back;
                            if (g_instance->callbacks_.on_mouse_button)
                                g_instance->callbacks_.on_mouse_button(btn, wparam == WM_XBUTTONDOWN);
                            return 1;
                        }
                        case WM_MOUSEWHEEL: {
                            // Win32 WM_MOUSEWHEEL > 0 = wheel up (+dy), or horizontal left (-dx) when Shift is held
                            g_instance->flush_accumulated_motion();
                            short wheel = static_cast<short>(HIWORD(info->mouseData));
                            const ULONGLONG now_tick = GetTickCount64();
                            if ((wheel % 120) != 0) {
                                g_instance->smooth_scroll_until_tick_ = now_tick + 260ULL;
                            }
                            const bool raw_mouse_wheel = (now_tick - g_instance->last_raw_wheel_tick_) <= 40ULL;
                            const bool discrete = ((wheel % 120) == 0) &&
                                (raw_mouse_wheel || now_tick > g_instance->smooth_scroll_until_tick_);
                            const bool shift_held = (GetAsyncKeyState(VK_SHIFT) & 0x8000) != 0;
                            if (shift_held) {
                                g_instance->push_accumulated_scroll(-static_cast<double>(wheel) / 120.0, 0.0, discrete);
                            } else {
                                g_instance->push_accumulated_scroll(0.0, static_cast<double>(wheel) / 120.0, discrete);
                            }
                            return 1;
                        }
                        case WM_MOUSEHWHEEL: {
                            // Win32 WM_MOUSEHWHEEL > 0 = tilt/scroll right (+dx); < 0 = tilt/scroll left (-dx)
                            g_instance->flush_accumulated_motion();
                            short wheel = static_cast<short>(HIWORD(info->mouseData));
                            const ULONGLONG now_tick = GetTickCount64();
                            if ((wheel % 120) != 0) {
                                g_instance->smooth_scroll_until_tick_ = now_tick + 260ULL;
                            }
                            const bool raw_mouse_wheel = (now_tick - g_instance->last_raw_wheel_tick_) <= 40ULL;
                            const bool discrete = ((wheel % 120) == 0) &&
                                (raw_mouse_wheel || now_tick > g_instance->smooth_scroll_until_tick_);
                            g_instance->push_accumulated_scroll(static_cast<double>(wheel) / 120.0, 0.0, discrete);
                            return 1;
                        }
                        default:
                            break;
                    }
                }
            }
        }
        return CallNextHookEx(nullptr, code, wparam, lparam);
    }

    static LRESULT CALLBACK kbd_proc(int code, WPARAM wparam, LPARAM lparam) {
        if (code == HC_ACTION && g_instance) {
            auto* info = reinterpret_cast<KBDLLHOOKSTRUCT*>(lparam);
            bool down = (wparam == WM_KEYDOWN || wparam == WM_SYSKEYDOWN);
            if (down && info->vkCode == VK_ESCAPE) {
                bool ctrl = (GetAsyncKeyState(VK_CONTROL) & 0x8000) != 0;
                bool alt = (GetAsyncKeyState(VK_MENU) & 0x8000) != 0;
                bool shift = (GetAsyncKeyState(VK_SHIFT) & 0x8000) != 0;
                if (ctrl && alt && shift) {
                    if (g_instance->callbacks_.on_panic_hotkey) {
                        g_instance->callbacks_.on_panic_hotkey();
                    }
                    return 1;
                }
            }

            if (g_instance->remote_capture_) {
                g_instance->flush_accumulated_motion();
                g_instance->flush_accumulated_scroll();
                KeyCode kc = vk_to_keycode(info->vkCode);
                uint32_t uc = 0;
                if (down) {
                    bool ctrl = (GetAsyncKeyState(VK_CONTROL) & 0x8000) != 0;
                    bool alt = (GetAsyncKeyState(VK_MENU) & 0x8000) != 0;
                    bool win = ((GetAsyncKeyState(VK_LWIN) | GetAsyncKeyState(VK_RWIN)) & 0x8000) != 0;
                    if (!ctrl && !alt && !win) {
                        BYTE kbd_state[256]{};
                        if (GetAsyncKeyState(VK_SHIFT) & 0x8000) kbd_state[VK_SHIFT] = 0x80;
                        if (GetKeyState(VK_CAPITAL) & 0x0001) kbd_state[VK_CAPITAL] = 0x01;
                        wchar_t wbuf[4]{};
                        int rc = ToUnicode(info->vkCode, info->scanCode, kbd_state, wbuf, 4, 0);
                        if (rc == 1 && wbuf[0] >= 0x20) {
                            uc = static_cast<uint32_t>(wbuf[0]);
                        }
                    }
                }
                if (kc != KeyCode::Unknown && g_instance->callbacks_.on_key_event) {
                    g_instance->callbacks_.on_key_event(kc, down, uc);
                }
                return 1;
            }
        }
        return CallNextHookEx(nullptr, code, wparam, lparam);
    }

    DynamicDpiApi dpi_api_;
    HookCallbacks callbacks_;
    HHOOK mouse_hook_ = nullptr;
    HHOOK kbd_hook_ = nullptr;
    HWND raw_hwnd_ = nullptr;
    bool raw_input_ready_ = false;
    double accum_dx_ = 0.0;
    double accum_dy_ = 0.0;
    double accum_scroll_dx_ = 0.0;
    double accum_scroll_dy_ = 0.0;
    bool accum_scroll_discrete_ = false;
    bool has_accum_scroll_ = false;
    bool remote_capture_ = false;
    ULONGLONG last_raw_wheel_tick_ = 0;
    ULONGLONG smooth_scroll_until_tick_ = 0;
    int anchor_x_ = 500;
    int anchor_y_ = 500;
    std::vector<ScreenNode> monitors_;
};

} // namespace

std::unique_ptr<IInputHook> create_platform_input_hook() {
    return std::make_unique<Win32InputHook>();
}

} // namespace nethrlink::desktop
