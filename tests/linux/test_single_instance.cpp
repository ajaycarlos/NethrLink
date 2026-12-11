#include <catch2/catch_test_macros.hpp>

#include "platform/single_instance.hpp"

#include <cstdlib>
#include <filesystem>
#include <string>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>

namespace fs = std::filesystem;

namespace {

struct ScopedRuntimeDir {
    fs::path dir;
    std::string old_xdg;
    bool had_old = false;

    ScopedRuntimeDir() {
        if (const char* cur = std::getenv("XDG_RUNTIME_DIR")) {
            had_old = true;
            old_xdg = cur;
        }
        dir = fs::temp_directory_path() / ("nethrlink_test_rt_" + std::to_string(::getpid()));
        fs::create_directories(dir);
        ::setenv("XDG_RUNTIME_DIR", dir.c_str(), 1);
    }

    ~ScopedRuntimeDir() {
        if (had_old) {
            ::setenv("XDG_RUNTIME_DIR", old_xdg.c_str(), 1);
        } else {
            ::unsetenv("XDG_RUNTIME_DIR");
        }
        std::error_code ec;
        fs::remove_all(dir, ec);
    }
};

bool send_unix_msg(const fs::path& sock_path, const char* msg) {
    int fd = ::socket(AF_UNIX, SOCK_STREAM, 0);
    if (fd < 0) return false;
    sockaddr_un addr{};
    addr.sun_family = AF_UNIX;
    if (sock_path.string().size() >= sizeof(addr.sun_path)) {
        ::close(fd);
        return false;
    }
    std::snprintf(addr.sun_path, sizeof(addr.sun_path), "%s", sock_path.c_str());
    if (::connect(fd, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0) {
        ::close(fd);
        return false;
    }
    ssize_t n = ::write(fd, msg, std::char_traits<char>::length(msg));
    ::close(fd);
    return n > 0;
}

} // namespace

TEST_CASE("SingleInstanceGuard acquires lock, handles SHOW/QUIT IPC, and releases cleanly", "[linux][single_instance]") {
    ScopedRuntimeDir rt;
    nethrlink::desktop::SingleInstanceGuard guard;

    REQUIRE(guard.acquire_or_notify_existing());
    REQUIRE(fs::exists(rt.dir / "nethrlink.lock"));
    REQUIRE(fs::exists(rt.dir / "nethrlink.sock"));
    REQUIRE(guard.poll_ipc_request() == nethrlink::desktop::SingleInstanceGuard::IpcRequest::None);

    REQUIRE(send_unix_msg(rt.dir / "nethrlink.sock", "SHOW\n"));
    REQUIRE(guard.poll_ipc_request() == nethrlink::desktop::SingleInstanceGuard::IpcRequest::Show);

    REQUIRE(send_unix_msg(rt.dir / "nethrlink.sock", "QUIT\n"));
    REQUIRE(guard.poll_ipc_request() == nethrlink::desktop::SingleInstanceGuard::IpcRequest::Quit);

    guard.release();
    REQUIRE_FALSE(fs::exists(rt.dir / "nethrlink.sock"));
}
