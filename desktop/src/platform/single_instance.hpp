#pragma once

#include <memory>

namespace nethrlink::desktop {

class SingleInstanceGuard {
public:
    ~SingleInstanceGuard();

    // Returns true if this process is the primary instance.
    // Returns false if another instance is already running (and notifies it to show its window).
    bool acquire_or_notify_existing();

    // Non-blocking poll on primary instance; returns true if a secondary launch requested window show.
    bool poll_show_request();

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
