#include "platform/tray.hpp"

#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <shellapi.h>

#include <cstring>
#include <string>

namespace nethrlink::desktop {

namespace {

constexpr UINT kTrayMsg = WM_APP + 42;
constexpr UINT kTrayShowExistingMsg = WM_APP + 43;
constexpr UINT kCmdShow = 1001;
constexpr UINT kCmdReclaim = 1002;
constexpr UINT kCmdSnapToPc = 1005;
constexpr UINT kCmdDisconnect = 1003;
constexpr UINT kCmdQuit = 1004;

class Win32TrayIcon final : public ITrayIcon {
public:
    bool initialize(const TrayCallbacks& callbacks, const std::string& assets_dir) override {
        callbacks_ = callbacks;
        (void)assets_dir;
        if (added_) return true;

        HINSTANCE hInst = GetModuleHandleW(nullptr);
        WNDCLASSW wc{};
        wc.lpfnWndProc = &Win32TrayIcon::wnd_proc;
        wc.hInstance = hInst;
        wc.lpszClassName = L"NethrLinkTrayWindowClass";
        RegisterClassW(&wc);

        hwnd_ = CreateWindowExW(
            0, wc.lpszClassName, L"NethrLinkTray", 0,
            0, 0, 0, 0, HWND_MESSAGE, nullptr, hInst, this
        );
        if (!hwnd_) return false;

        SetWindowLongPtrW(hwnd_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));

        nid_.cbSize = sizeof(NOTIFYICONDATAW);
        nid_.hWnd = hwnd_;
        nid_.uID = 1;
        nid_.uFlags = NIF_ICON | NIF_MESSAGE | NIF_TIP;
        nid_.uCallbackMessage = kTrayMsg;
        nid_.hIcon = LoadIconW(hInst, MAKEINTRESOURCEW(1));
        if (!nid_.hIcon) {
            nid_.hIcon = LoadIconW(nullptr, reinterpret_cast<LPCWSTR>(IDI_APPLICATION));
        }
        wcscpy_s(nid_.szTip, L"NethrLink - Idle");
        Shell_NotifyIconW(NIM_ADD, &nid_);
        added_ = true;
        return true;
    }

    void set_state(TrayState state, const std::string& tooltip) override {
        state_ = state;
        if (!added_) return;
        std::wstring tip(tooltip.begin(), tooltip.end());
        if (tip.empty()) {
            tip = (state == TrayState::ActiveRemote) ? L"NethrLink - Active" : L"NethrLink - Idle";
        }
        wcsncpy_s(nid_.szTip, tip.c_str(), _TRUNCATE);
        nid_.uFlags = NIF_TIP;
        Shell_NotifyIconW(NIM_MODIFY, &nid_);
    }

    void poll_events() override {
        MSG msg{};
        while (PeekMessageW(&msg, hwnd_, 0, 0, PM_REMOVE)) {
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
    }

    void shutdown() override {
        if (added_) {
            Shell_NotifyIconW(NIM_DELETE, &nid_);
            added_ = false;
        }
        if (hwnd_) {
            DestroyWindow(hwnd_);
            hwnd_ = nullptr;
        }
        UnregisterClassW(L"NethrLinkTrayWindowClass", GetModuleHandleW(nullptr));
    }

private:
    static LRESULT CALLBACK wnd_proc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) {
        auto* self = reinterpret_cast<Win32TrayIcon*>(GetWindowLongPtrW(hwnd, GWLP_USERDATA));
        if (msg == kTrayShowExistingMsg && self) {
            if (self->callbacks_.on_show_window) self->callbacks_.on_show_window();
            return 0;
        }
        if (msg == kTrayMsg && self) {
            if (lp == WM_LBUTTONDBLCLK && self->callbacks_.on_show_window) {
                self->callbacks_.on_show_window();
            } else if (lp == WM_RBUTTONUP) {
                POINT pt{};
                GetCursorPos(&pt);
                HMENU menu = CreatePopupMenu();
                const UINT ctrl_flags = (self->state_ == TrayState::ActiveRemote)
                    ? MF_STRING
                    : (MF_STRING | MF_DISABLED | MF_GRAYED);
                AppendMenuW(menu, MF_STRING, kCmdShow, L"Open NethrLink");
                AppendMenuW(menu, ctrl_flags, kCmdReclaim, L"Reclaim Control (Ctrl+Alt+Shift+Esc)");
                AppendMenuW(menu, ctrl_flags, kCmdSnapToPc, L"Snap to PC");
                AppendMenuW(menu, MF_STRING, kCmdDisconnect, L"Disconnect All Devices");
                AppendMenuW(menu, MF_SEPARATOR, 0, nullptr);
                AppendMenuW(menu, MF_STRING, kCmdQuit, L"Quit NethrLink");
                SetForegroundWindow(hwnd);
                UINT cmd = TrackPopupMenu(menu, TPM_RETURNCMD | TPM_NONOTIFY, pt.x, pt.y, 0, hwnd, nullptr);
                DestroyMenu(menu);
                if (cmd == kCmdShow && self->callbacks_.on_show_window) self->callbacks_.on_show_window();
                else if ((cmd == kCmdReclaim || cmd == kCmdSnapToPc) && self->state_ == TrayState::ActiveRemote && self->callbacks_.on_reclaim_control) self->callbacks_.on_reclaim_control();
                else if (cmd == kCmdDisconnect && self->callbacks_.on_disconnect_all) self->callbacks_.on_disconnect_all();
                else if (cmd == kCmdQuit && self->callbacks_.on_quit) self->callbacks_.on_quit();
            }
            return 0;
        }
        return DefWindowProcW(hwnd, msg, wp, lp);
    }

    TrayCallbacks callbacks_;
    TrayState state_ = TrayState::Disconnected;
    HWND hwnd_ = nullptr;
    NOTIFYICONDATAW nid_{};
    bool added_ = false;
};

} // namespace

std::unique_ptr<ITrayIcon> create_platform_tray() {
    return std::make_unique<Win32TrayIcon>();
}

} // namespace nethrlink::desktop
