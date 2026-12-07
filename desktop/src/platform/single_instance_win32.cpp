#include "platform/single_instance.hpp"

#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>

namespace nethrlink::desktop {

namespace {
constexpr UINT kTrayShowExistingMsg = WM_APP + 43;
}

SingleInstanceGuard::~SingleInstanceGuard() {
    release();
}

bool SingleInstanceGuard::acquire_or_notify_existing() {
    HANDLE mtx = CreateMutexW(nullptr, TRUE, L"Local\\NethrLinkSingleInstanceMutex");
    if (!mtx) {
        return true;
    }
    if (GetLastError() == ERROR_ALREADY_EXISTS) {
        HWND tray_hwnd = FindWindowW(L"NethrLinkTrayWindowClass", L"NethrLinkTray");
        if (tray_hwnd) {
            PostMessageW(tray_hwnd, kTrayShowExistingMsg, 0, 0);
        }
        CloseHandle(mtx);
        return false;
    }
    mutex_handle_ = mtx;
    return true;
}

SingleInstanceGuard::IpcRequest SingleInstanceGuard::poll_ipc_request() {
    return IpcRequest::None;
}

void SingleInstanceGuard::release() {
    if (mutex_handle_) {
        ReleaseMutex(static_cast<HANDLE>(mutex_handle_));
        CloseHandle(static_cast<HANDLE>(mutex_handle_));
        mutex_handle_ = nullptr;
    }
}

} // namespace nethrlink::desktop
