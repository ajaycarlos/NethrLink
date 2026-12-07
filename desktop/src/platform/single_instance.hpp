#pragma once

#include <memory>

namespace nethrlink::desktop {

class SingleInstanceGuard {
public:
    enum class IpcRequest {
        None,
        Show,
        Quit,
    };

    ~SingleInstanceGuard();

    // Returns true if this process is the primary instance.
    // On Linux, cleanly terminates/replaces any prior running instance or stale AppImage
    // so launching a new build never stacks duplicate tray icons.
    bool acquire_or_notify_existing();

    // Non-blocking poll on primary instance for SHOW/QUIT IPC requests.
    IpcRequest poll_ipc_request();

    bool poll_show_request() { return poll_ipc_request() == IpcRequest::Show; }

    void release();

private:
#ifdef _WIN32
    void* mutex_handle_ = nullptr;
#else
    int lock_fd_ = -1;
    int listen_fd_ = -1;
    char sock_path_[256]{};
#endif
};

} // namespace nethrlink::desktop
