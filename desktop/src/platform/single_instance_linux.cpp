#include "platform/single_instance.hpp"

#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <sys/file.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <unistd.h>

namespace nethrlink::desktop {

namespace {

void build_ipc_paths(char* lock_out, size_t lock_sz, char* sock_out, size_t sock_sz) {
    const char* runtime = std::getenv("XDG_RUNTIME_DIR");
    if (runtime && runtime[0] != '\0') {
        std::snprintf(lock_out, lock_sz, "%s/nethrlink.lock", runtime);
        std::snprintf(sock_out, sock_sz, "%s/nethrlink.sock", runtime);
    } else {
        unsigned uid = static_cast<unsigned>(::getuid());
        std::snprintf(lock_out, lock_sz, "/tmp/nethrlink-%u.lock", uid);
        std::snprintf(sock_out, sock_sz, "/tmp/nethrlink-%u.sock", uid);
    }
}

bool notify_existing_socket(const char* sock_path) {
    int fd = ::socket(AF_UNIX, SOCK_STREAM, 0);
    if (fd < 0) return false;
    sockaddr_un addr{};
    addr.sun_family = AF_UNIX;
    if (std::strlen(sock_path) >= sizeof(addr.sun_path)) {
        ::close(fd);
        return false;
    }
    std::strcpy(addr.sun_path, sock_path);
    if (::connect(fd, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0) {
        ::close(fd);
        return false;
    }
    const char msg[] = "SHOW\n";
    ssize_t wr = ::write(fd, msg, sizeof(msg) - 1);
    (void)wr;
    ::close(fd);
    return true;
}

} // namespace

SingleInstanceGuard::~SingleInstanceGuard() {
    release();
}

bool SingleInstanceGuard::acquire_or_notify_existing() {
    char lock_path[256]{};
    build_ipc_paths(lock_path, sizeof(lock_path), sock_path_, sizeof(sock_path_));

    lock_fd_ = ::open(lock_path, O_CREAT | O_RDWR, 0600);
    if (lock_fd_ < 0) {
        // If we cannot open lock file, allow app to run rather than blocking startup.
        return true;
    }

    if (::flock(lock_fd_, LOCK_EX | LOCK_NB) != 0) {
        if (errno == EWOULDBLOCK || errno == EAGAIN) {
            notify_existing_socket(sock_path_);
            ::close(lock_fd_);
            lock_fd_ = -1;
            return false;
        }
        return true;
    }

    ::unlink(sock_path_);
    listen_fd_ = ::socket(AF_UNIX, SOCK_STREAM | SOCK_NONBLOCK, 0);
    if (listen_fd_ >= 0) {
        sockaddr_un addr{};
        addr.sun_family = AF_UNIX;
        if (std::strlen(sock_path_) < sizeof(addr.sun_path)) {
            std::strcpy(addr.sun_path, sock_path_);
            if (::bind(listen_fd_, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) == 0) {
                ::chmod(sock_path_, 0600);
                ::listen(listen_fd_, 4);
            } else {
                ::close(listen_fd_);
                listen_fd_ = -1;
            }
        } else {
            ::close(listen_fd_);
            listen_fd_ = -1;
        }
    }
    return true;
}

bool SingleInstanceGuard::poll_show_request() {
    if (listen_fd_ < 0) return false;
    bool requested = false;
    for (;;) {
        int cfd = ::accept(listen_fd_, nullptr, nullptr);
        if (cfd < 0) break;
        char buf[32]{};
        ssize_t n = ::read(cfd, buf, sizeof(buf) - 1);
        if (n > 0 && std::strncmp(buf, "SHOW", 4) == 0) {
            requested = true;
        }
        ::close(cfd);
    }
    return requested;
}

void SingleInstanceGuard::release() {
    if (listen_fd_ >= 0) {
        ::close(listen_fd_);
        listen_fd_ = -1;
    }
    if (sock_path_[0] != '\0') {
        ::unlink(sock_path_);
        sock_path_[0] = '\0';
    }
    if (lock_fd_ >= 0) {
        ::flock(lock_fd_, LOCK_UN);
        ::close(lock_fd_);
        lock_fd_ = -1;
    }
}

} // namespace nethrlink::desktop
