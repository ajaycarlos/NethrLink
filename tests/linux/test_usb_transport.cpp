#include <catch2/catch_test_macros.hpp>

#include "net/usb_transport.hpp"
#include "nethrlink/protocol.hpp"

#include <arpa/inet.h>
#include <array>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <mutex>
#include <netinet/in.h>
#include <sys/socket.h>
#include <thread>
#include <unistd.h>

using namespace nethrlink::desktop;

namespace {

int bind_ephemeral_loopback(uint16_t& out_port) {
    int fd = ::socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return -1;
    sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    addr.sin_port = 0;
    if (::bind(fd, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0 || ::listen(fd, 4) != 0) {
        ::close(fd);
        return -1;
    }
    socklen_t len = sizeof(addr);
    if (::getsockname(fd, reinterpret_cast<sockaddr*>(&addr), &len) != 0) {
        ::close(fd);
        return -1;
    }
    out_port = ntohs(addr.sin_port);
    return fd;
}

} // namespace

TEST_CASE("UsbTransportServer rejects malformed magic frames and joins workers on stop", "[net]") {
    uint16_t port = 0;
    int listen_fd = bind_ephemeral_loopback(port);
    REQUIRE(listen_fd >= 0);

    std::thread peer([listen_fd]() {
        int cli = ::accept(listen_fd, nullptr, nullptr);
        if (cli >= 0) {
            std::array<uint8_t, 20> bad_frame{};
            ::send(cli, bad_frame.data(), bad_frame.size(), 0);
            std::this_thread::sleep_for(std::chrono::milliseconds(50));
            ::close(cli);
        }
    });

    std::mutex mtx;
    std::condition_variable cv;
    bool failed = false;
    std::string reason;

    UsbTransportServer srv;
    UsbTransportCallbacks cbs;
    cbs.on_connect_failed = [&](const std::string&, const std::string& msg) {
        {
            std::lock_guard<std::mutex> lk(mtx);
            failed = true;
            reason = msg;
        }
        cv.notify_all();
    };
    REQUIRE(srv.start(cbs));
    REQUIRE(srv.connect_adb_forwarded("TESTSERIAL", "TestTab", port));

    {
        std::unique_lock<std::mutex> lk(mtx);
        REQUIRE(cv.wait_for(lk, std::chrono::seconds(3), [&]() { return failed; }));
    }
    REQUIRE(reason.find("framing") != std::string::npos);

    srv.stop();
    peer.join();
    ::close(listen_fd);
}

TEST_CASE("UsbTransportServer stop safely tears down active session without UAF", "[net]") {
    uint16_t port = 0;
    int listen_fd = bind_ephemeral_loopback(port);
    REQUIRE(listen_fd >= 0);

    std::atomic<bool> stop_peer{false};
    std::thread peer([listen_fd, &stop_peer]() {
        int cli = ::accept(listen_fd, nullptr, nullptr);
        if (cli >= 0) {
            while (!stop_peer.load()) {
                std::this_thread::sleep_for(std::chrono::milliseconds(10));
            }
            ::close(cli);
        }
    });

    UsbTransportServer srv;
    REQUIRE(srv.start({}));
    REQUIRE(srv.connect_adb_forwarded("TESTSTOP", "StopTab", port));
    std::this_thread::sleep_for(std::chrono::milliseconds(20));

    srv.stop();
    stop_peer.store(true);
    peer.join();
    ::close(listen_fd);
}
