#include "net/wifi_transport.hpp"

#include <algorithm>
#include <cerrno>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <vector>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <winsock2.h>
#include <ws2tcpip.h>
using socklen_t_nl = int;
#define CLOSE_SOCKET(s) closesocket(static_cast<SOCKET>(s))
#define SHUTDOWN_SOCKET(s) ::shutdown(static_cast<SOCKET>(s), SD_BOTH)
#else
#include <arpa/inet.h>
#include <fcntl.h>
#include <ifaddrs.h>
#include <net/if.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <sys/socket.h>
#include <sys/wait.h>
#include <unistd.h>
using socklen_t_nl = socklen_t;
#define CLOSE_SOCKET(s) ::close(static_cast<int>(s))
#define SHUTDOWN_SOCKET(s) ::shutdown(static_cast<int>(s), SHUT_RDWR)
#endif

namespace nethrlink::desktop {

namespace {

void shutdown_and_close_sock(intptr_t& sock) {
    if (sock >= 0) {
        SHUTDOWN_SOCKET(sock);
        CLOSE_SOCKET(sock);
        sock = -1;
    }
}

void set_fd_cloexec(intptr_t sock) {
#ifndef _WIN32
    if (sock >= 0) {
        int flags = ::fcntl(static_cast<int>(sock), F_GETFD, 0);
        if (flags >= 0) {
            ::fcntl(static_cast<int>(sock), F_SETFD, flags | FD_CLOEXEC);
        }
    }
#else
    (void)sock;
#endif
}

#ifndef _WIN32
#include <netinet/ip.h>
#endif

void set_low_delay_tos(intptr_t sock) {
    if (sock < 0) return;
    int tos = 0x10; // IPTOS_LOWDELAY
#ifdef _WIN32
    setsockopt(static_cast<SOCKET>(sock), IPPROTO_IP, IP_TOS, reinterpret_cast<const char*>(&tos), sizeof(tos));
#else
    setsockopt(static_cast<int>(sock), IPPROTO_IP, IP_TOS, &tos, sizeof(tos));
#endif
}

void enable_tcp_keepalive(intptr_t sock) {
    if (sock < 0) return;
    int ka = 1;
#ifdef _WIN32
    setsockopt(static_cast<SOCKET>(sock), SOL_SOCKET, SO_KEEPALIVE, reinterpret_cast<const char*>(&ka), sizeof(ka));
#else
    setsockopt(static_cast<int>(sock), SOL_SOCKET, SO_KEEPALIVE, &ka, sizeof(ka));
#ifdef TCP_KEEPIDLE
    int idle = 5;
    setsockopt(static_cast<int>(sock), IPPROTO_TCP, TCP_KEEPIDLE, &idle, sizeof(idle));
#endif
#ifdef TCP_KEEPINTVL
    int intvl = 2;
    setsockopt(static_cast<int>(sock), IPPROTO_TCP, TCP_KEEPINTVL, &intvl, sizeof(intvl));
#endif
#ifdef TCP_KEEPCNT
    int cnt = 3;
    setsockopt(static_cast<int>(sock), IPPROTO_TCP, TCP_KEEPCNT, &cnt, sizeof(cnt));
#endif
#endif
}

uint16_t extract_sockaddr_port(const sockaddr_storage& ss) {
    if (ss.ss_family == AF_INET) {
        return ntohs(reinterpret_cast<const sockaddr_in*>(&ss)->sin_port);
    }
    if (ss.ss_family == AF_INET6) {
        return ntohs(reinterpret_cast<const sockaddr_in6*>(&ss)->sin6_port);
    }
    return 0;
}

bool wait_readable(intptr_t sock, int timeout_ms) {
    if (sock < 0) return false;
#ifdef _WIN32
    fd_set rfds;
    FD_ZERO(&rfds);
    FD_SET(static_cast<SOCKET>(sock), &rfds);
    timeval tv{};
    tv.tv_sec = timeout_ms / 1000;
    tv.tv_usec = (timeout_ms % 1000) * 1000;
    int rc = ::select(0, &rfds, nullptr, nullptr, &tv);
    return rc > 0;
#else
    struct pollfd pfd{static_cast<int>(sock), POLLIN, 0};
    int rc = ::poll(&pfd, 1, timeout_ms);
    return rc > 0;
#endif
}

uint64_t now_us() {
    using namespace std::chrono;
    return static_cast<uint64_t>(duration_cast<microseconds>(steady_clock::now().time_since_epoch()).count());
}

void init_sockets_once() {
#ifdef _WIN32
    static bool done = []() {
        WSADATA wsa{};
        WSAStartup(MAKEWORD(2, 2), &wsa);
        return true;
    }();
    (void)done;
#endif
}

bool send_all_tcp(intptr_t sock, std::span<const uint8_t> data) {
    size_t sent = 0;
    while (sent < data.size()) {
#ifdef _WIN32
        int n = ::send(static_cast<SOCKET>(sock), reinterpret_cast<const char*>(data.data() + sent),
                       static_cast<int>(data.size() - sent), 0);
#else
        ssize_t n = ::send(static_cast<int>(sock), data.data() + sent, data.size() - sent, MSG_NOSIGNAL);
#endif
        if (n <= 0) return false;
        sent += static_cast<size_t>(n);
    }
    return true;
}

std::string get_hostname_str() {
    char buf[128]{};
    if (gethostname(buf, sizeof(buf) - 1) == 0 && buf[0] != '\0') {
        return std::string(buf);
    }
    return "NethrLink-PC";
}

std::string sanitize_filename(const std::string& raw) {
    std::string base = std::filesystem::path(raw).filename().string();
    std::string out;
    out.reserve(base.size());
    for (unsigned char c : base) {
        if (c < 0x20 || c == '/' || c == '\\' || c == ':' || c == '*' ||
            c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
            out.push_back('_');
        } else {
            out.push_back(static_cast<char>(c));
        }
    }
    if (out.empty() || out == "." || out == "..") {
        out = "nethrlink_file";
    }
    return out;
}

std::filesystem::path make_unique_path(const std::filesystem::path& dir, const std::string& safe_name) {
    std::filesystem::path candidate = dir / safe_name;
    std::error_code ec;
    if (!std::filesystem::exists(candidate, ec)) {
        return candidate;
    }
    std::string stem = candidate.stem().string();
    std::string ext = candidate.extension().string();
    for (int i = 1; i < 10000; ++i) {
        std::filesystem::path next = dir / (stem + " (" + std::to_string(i) + ")" + ext);
        if (!std::filesystem::exists(next, ec)) {
            return next;
        }
    }
    return dir / (stem + "_" + std::to_string(now_us()) + ext);
}

std::string guess_mime_type(const std::string& name) {
    auto ext = std::filesystem::path(name).extension().string();
    for (auto& ch : ext) ch = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    if (ext == ".png") return "image/png";
    if (ext == ".jpg" || ext == ".jpeg") return "image/jpeg";
    if (ext == ".webp") return "image/webp";
    if (ext == ".gif") return "image/gif";
    if (ext == ".pdf") return "application/pdf";
    if (ext == ".txt" || ext == ".log" || ext == ".md") return "text/plain";
    if (ext == ".mp4") return "video/mp4";
    if (ext == ".mp3") return "audio/mpeg";
    if (ext == ".zip") return "application/zip";
    if (ext == ".apk") return "application/vnd.android.package-archive";
    return "application/octet-stream";
}

uint64_t make_incoming_key(const std::string& device_id, uint32_t transfer_id) {
    uint64_t h = 1469598103934665603ULL;
    for (unsigned char c : device_id) {
        h ^= c;
        h *= 1099511628211ULL;
    }
    return (h << 32) ^ static_cast<uint64_t>(transfer_id);
}

} // namespace

std::string NetTransportServer::default_downloads_dir() {
    std::filesystem::path base;
#ifdef _WIN32
    if (const char* up = std::getenv("USERPROFILE")) {
        base = std::filesystem::path(up) / "Downloads" / "NethrLink";
    } else {
        base = std::filesystem::current_path() / "Downloads" / "NethrLink";
    }
#else
    if (const char* home = std::getenv("HOME")) {
        base = std::filesystem::path(home) / "Downloads" / "NethrLink";
    } else {
        base = std::filesystem::current_path() / "Downloads" / "NethrLink";
    }
#endif
    std::error_code ec;
    std::filesystem::create_directories(base, ec);
    return base.string();
}

NetTransportServer::~NetTransportServer() {
    stop();
}

std::string NetTransportServer::detect_local_lan_ip() {
    init_sockets_once();
    intptr_t s = static_cast<intptr_t>(::socket(AF_INET, SOCK_DGRAM, 0));
    std::string ip = "127.0.0.1";
    if (s >= 0) {
        set_fd_cloexec(s);
        sockaddr_in dst{};
        dst.sin_family = AF_INET;
        dst.sin_port = htons(53);
        inet_pton(AF_INET, "8.8.8.8", &dst.sin_addr);

        if (::connect(static_cast<int>(s), reinterpret_cast<sockaddr*>(&dst), sizeof(dst)) == 0) {
            sockaddr_in local{};
            socklen_t_nl len = sizeof(local);
            if (getsockname(static_cast<int>(s), reinterpret_cast<sockaddr*>(&local), &len) == 0) {
                char str[INET_ADDRSTRLEN]{};
                if (inet_ntop(AF_INET, &local.sin_addr, str, sizeof(str))) {
                    ip = str;
                }
            }
        }
        CLOSE_SOCKET(s);
    }
    if (ip != "127.0.0.1" && !ip.empty()) {
        return ip;
    }

#ifndef _WIN32
    // Fallback for offline hotspots / air-gapped LANs where 8.8.8.8 has no default route.
    struct ifaddrs* ifa = nullptr;
    if (::getifaddrs(&ifa) == 0 && ifa != nullptr) {
        int best_score = -10000;
        std::string best_ip;
        for (struct ifaddrs* cur = ifa; cur != nullptr; cur = cur->ifa_next) {
            if (!cur->ifa_addr || cur->ifa_addr->sa_family != AF_INET) continue;
            if ((cur->ifa_flags & IFF_UP) == 0 || (cur->ifa_flags & IFF_LOOPBACK) != 0) continue;
            const auto* sin = reinterpret_cast<const sockaddr_in*>(cur->ifa_addr);
            char buf[INET_ADDRSTRLEN]{};
            if (!inet_ntop(AF_INET, &sin->sin_addr, buf, sizeof(buf))) continue;
            std::string cand(buf);
            if (cand == "127.0.0.1" || cand.rfind("169.254.", 0) == 0) continue;

            std::string ifname = cur->ifa_name ? cur->ifa_name : "";
            int score = 0;
            if (ifname.rfind("wl", 0) == 0) score += 100;
            else if (ifname.rfind("en", 0) == 0 || ifname.rfind("eth", 0) == 0) score += 80;
            else score += 40;
            if (ifname.rfind("virbr", 0) == 0 || ifname.rfind("docker", 0) == 0 ||
                ifname.rfind("veth", 0) == 0 || ifname.rfind("br-", 0) == 0 ||
                ifname.rfind("tun", 0) == 0) {
                score -= 120;
            }
            if (cand.rfind("192.168.", 0) == 0 || cand.rfind("10.", 0) == 0 || cand.rfind("172.", 0) == 0) {
                score += 20;
            }
            if (score > best_score) {
                best_score = score;
                best_ip = std::move(cand);
            }
        }
        ::freeifaddrs(ifa);
        if (!best_ip.empty()) return best_ip;
    }
#endif
    return ip;
}

std::string NetTransportServer::current_local_ip() const {
    std::lock_guard<std::mutex> lk(local_ip_mtx_);
    return last_detected_ip_;
}

FirewallStatus NetTransportServer::check_firewall_status(uint16_t tcp_port, uint16_t udp_port) {
    FirewallStatus st;
#ifdef _WIN32
    st.backend = "windows-firewall";
    st.active = true;
    st.rule_known_allowed = true;
    st.fix_command = "netsh advfirewall firewall add rule name=\"NethrLink TCP\" dir=in action=allow protocol=TCP localport=" +
                     std::to_string(tcp_port);
    (void)udp_port;
    return st;
#else
    bool ufw_enabled = false;
    {
        std::ifstream ifs("/etc/ufw/ufw.conf");
        std::string line;
        while (std::getline(ifs, line)) {
            if (line.rfind("ENABLED=yes", 0) == 0) {
                ufw_enabled = true;
                break;
            }
        }
    }
    if (ufw_enabled) {
        st.active = true;
        st.backend = "ufw";
        st.can_elevate_fix = (::access("/usr/bin/pkexec", X_OK) == 0 || ::access("/bin/pkexec", X_OK) == 0);
        st.fix_command = "sudo ufw allow " + std::to_string(tcp_port) + "/tcp && sudo ufw allow " +
                           std::to_string(udp_port) + "/udp";

        // user.rules is usually 0640 root:root, but check if readable (e.g. root or custom permissions).
        std::ifstream rules("/etc/ufw/user.rules");
        if (rules.is_open()) {
            std::string content((std::istreambuf_iterator<char>(rules)), std::istreambuf_iterator<char>());
            std::string tcp_needle = "--dport " + std::to_string(tcp_port) + " ";
            if (content.find(tcp_needle) != std::string::npos) {
                st.rule_known_allowed = true;
                st.summary = "UFW active — TCP " + std::to_string(tcp_port) + " rule present.";
                return st;
            }
        }
        st.rule_known_allowed = false;
        st.summary = "UFW firewall is active — TCP " + std::to_string(tcp_port) +
                     " may be blocked if not explicitly allowed.";
        return st;
    }

    std::error_code ec;
    if (std::filesystem::exists("/run/firewalld/firewalld.pid", ec)) {
        st.active = true;
        st.backend = "firewalld";
        st.can_elevate_fix = false;
        st.rule_known_allowed = false;
        st.fix_command = "sudo firewall-cmd --add-port=" + std::to_string(tcp_port) +
                         "/tcp --add-port=" + std::to_string(udp_port) + "/udp --permanent && sudo firewall-cmd --reload";
        st.summary = "firewalld is active — ensure TCP " + std::to_string(tcp_port) + " & UDP " +
                     std::to_string(udp_port) + " are allowed.";
        return st;
    }

    st.backend = "none";
    st.active = false;
    st.rule_known_allowed = true;
    return st;
#endif
}

bool NetTransportServer::try_allow_firewall_ports(uint16_t tcp_port, uint16_t udp_port, std::string& out_message) {
#ifdef _WIN32
    (void)tcp_port;
    (void)udp_port;
    out_message = "Use Windows Defender Firewall settings if prompted.";
    return false;
#else
    const std::string shell_cmd =
        "ufw allow " + std::to_string(tcp_port) + "/tcp comment 'NethrLink Wi-Fi Control' && "
        "ufw allow " + std::to_string(udp_port) + "/udp comment 'NethrLink Low-Latency Input'";
    pid_t pid = ::fork();
    if (pid < 0) {
        out_message = "Failed to spawn pkexec";
        return false;
    }
    if (pid == 0) {
        for (int fd = 3; fd < 1024; ++fd) ::close(fd);
        ::execlp("pkexec", "pkexec", "/bin/sh", "-c", shell_cmd.c_str(), static_cast<char*>(nullptr));
        ::_exit(127);
    }
    int status = 0;
    if (::waitpid(pid, &status, 0) <= 0) {
        out_message = "Failed waiting for pkexec";
        return false;
    }
    const int code = WIFEXITED(status) ? WEXITSTATUS(status) : -1;
    if (code == 0) {
        out_message = "UFW firewall updated: allowed TCP " + std::to_string(tcp_port) +
                      " & UDP " + std::to_string(udp_port);
        return true;
    }
    if (code == 126 || code == 127) {
        out_message = "Authentication cancelled or pkexec unavailable — run the sudo command in Terminal.";
    } else {
        out_message = "UFW command exited with code " + std::to_string(code);
    }
    return false;
#endif
}

bool NetTransportServer::start(const PairingState& pairing, const NetCallbacks& callbacks) {
    if (running_.exchange(true)) return true;
    init_sockets_once();
    pairing_ = pairing;
    callbacks_ = callbacks;
    {
        std::lock_guard<std::mutex> lk(local_ip_mtx_);
        last_detected_ip_ = pairing_.local_ip.empty() ? detect_local_lan_ip() : pairing_.local_ip;
    }

    // Dual-stack TCP control listener (AF_INET6 with IPV6_V6ONLY=0, fallback to AF_INET;
    // falls back to ephemeral port if configured port is busy, never stealing 127.0.0.1 ADB forwards).
    tcp_listen_sock_ = static_cast<intptr_t>(::socket(AF_INET6, SOCK_STREAM, 0));
    if (tcp_listen_sock_ >= 0) {
        set_fd_cloexec(tcp_listen_sock_);
        int opt = 1;
        int v6only = 0;
        setsockopt(static_cast<int>(tcp_listen_sock_), SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&opt), sizeof(opt));
        if (setsockopt(static_cast<int>(tcp_listen_sock_), IPPROTO_IPV6, IPV6_V6ONLY, reinterpret_cast<const char*>(&v6only), sizeof(v6only)) != 0) {
            CLOSE_SOCKET(tcp_listen_sock_);
            tcp_listen_sock_ = -1;
        } else {
            sockaddr_in6 addr6{};
            addr6.sin6_family = AF_INET6;
            addr6.sin6_addr = in6addr_any;
            addr6.sin6_port = htons(pairing_.tcp_port);
            if (::bind(static_cast<int>(tcp_listen_sock_), reinterpret_cast<sockaddr*>(&addr6), sizeof(addr6)) != 0) {
                std::fprintf(stderr, "[NethrLink][Net] TCP6 port %u busy (%s); trying ephemeral Wi-Fi port\n",
                             pairing_.tcp_port, std::strerror(errno));
                addr6.sin6_port = htons(0);
                if (::bind(static_cast<int>(tcp_listen_sock_), reinterpret_cast<sockaddr*>(&addr6), sizeof(addr6)) != 0) {
                    CLOSE_SOCKET(tcp_listen_sock_);
                    tcp_listen_sock_ = -1;
                }
            }
        }
    }

    if (tcp_listen_sock_ < 0) {
        tcp_listen_sock_ = static_cast<intptr_t>(::socket(AF_INET, SOCK_STREAM, 0));
        if (tcp_listen_sock_ >= 0) {
            set_fd_cloexec(tcp_listen_sock_);
            int opt = 1;
            setsockopt(static_cast<int>(tcp_listen_sock_), SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&opt), sizeof(opt));

            sockaddr_in tcp_addr{};
            tcp_addr.sin_family = AF_INET;
            tcp_addr.sin_addr.s_addr = htonl(INADDR_ANY);
            tcp_addr.sin_port = htons(pairing_.tcp_port);
            if (::bind(static_cast<int>(tcp_listen_sock_), reinterpret_cast<sockaddr*>(&tcp_addr), sizeof(tcp_addr)) != 0) {
                std::fprintf(stderr, "[NethrLink][Net] TCP port %u busy (%s); trying ephemeral Wi-Fi port\n",
                             pairing_.tcp_port, std::strerror(errno));
                tcp_addr.sin_port = htons(0);
                if (::bind(static_cast<int>(tcp_listen_sock_), reinterpret_cast<sockaddr*>(&tcp_addr), sizeof(tcp_addr)) != 0) {
                    CLOSE_SOCKET(tcp_listen_sock_);
                    tcp_listen_sock_ = -1;
                }
            }
        }
    }

    if (tcp_listen_sock_ >= 0) {
        sockaddr_storage bound{};
        socklen_t_nl blen = sizeof(bound);
        if (::getsockname(static_cast<int>(tcp_listen_sock_), reinterpret_cast<sockaddr*>(&bound), &blen) == 0) {
            uint16_t p = extract_sockaddr_port(bound);
            if (p > 0) bound_tcp_port_.store(p);
        }
        if (::listen(static_cast<int>(tcp_listen_sock_), 16) != 0) {
            CLOSE_SOCKET(tcp_listen_sock_);
            tcp_listen_sock_ = -1;
        }
    }

    // UDP low-latency input socket
    udp_sock_ = static_cast<intptr_t>(::socket(AF_INET, SOCK_DGRAM, 0));
    if (udp_sock_ >= 0) {
        set_fd_cloexec(udp_sock_);
        set_low_delay_tos(udp_sock_);
        int opt = 1;
        setsockopt(static_cast<int>(udp_sock_), SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&opt), sizeof(opt));
        sockaddr_in udp_addr{};
        udp_addr.sin_family = AF_INET;
        udp_addr.sin_addr.s_addr = htonl(INADDR_ANY);
        udp_addr.sin_port = htons(pairing_.udp_port);
        if (::bind(static_cast<int>(udp_sock_), reinterpret_cast<sockaddr*>(&udp_addr), sizeof(udp_addr)) != 0) {
            udp_addr.sin_port = htons(0);
            if (::bind(static_cast<int>(udp_sock_), reinterpret_cast<sockaddr*>(&udp_addr), sizeof(udp_addr)) != 0) {
                CLOSE_SOCKET(udp_sock_);
                udp_sock_ = -1;
            }
        }
        if (udp_sock_ >= 0) {
            sockaddr_in ubound{};
            socklen_t_nl ulen = sizeof(ubound);
            if (::getsockname(static_cast<int>(udp_sock_), reinterpret_cast<sockaddr*>(&ubound), &ulen) == 0) {
                uint16_t up = ntohs(ubound.sin_port);
                if (up > 0) bound_udp_port_.store(up);
            }
        }
    }

    // UDP LAN discovery broadcast socket
    disc_sock_ = static_cast<intptr_t>(::socket(AF_INET, SOCK_DGRAM, 0));
    if (disc_sock_ >= 0) {
        set_fd_cloexec(disc_sock_);
        int bcast = 1;
        setsockopt(static_cast<int>(disc_sock_), SOL_SOCKET, SO_BROADCAST, reinterpret_cast<const char*>(&bcast), sizeof(bcast));
    }

    if (tcp_listen_sock_ >= 0) accept_thread_ = std::thread(&NetTransportServer::accept_loop, this);
    if (udp_sock_ >= 0) udp_thread_ = std::thread(&NetTransportServer::udp_loop, this);
    if (disc_sock_ >= 0) disc_thread_ = std::thread(&NetTransportServer::discovery_loop, this);
    hb_thread_ = std::thread(&NetTransportServer::heartbeat_loop, this);
    return true;
}

void NetTransportServer::stop() {
    if (!running_.exchange(false)) return;
    {
        std::lock_guard<std::mutex> lk(transfers_mtx_);
        for (auto& [_, tx] : outgoing_transfers_) {
            tx->cancelled.store(true);
        }
        for (auto& [_, inc] : incoming_transfers_) {
            if (inc->ofs.is_open()) inc->ofs.close();
            std::error_code ec;
            std::filesystem::remove(inc->temp_path, ec);
        }
        incoming_transfers_.clear();
    }
    disconnect_all();

    shutdown_and_close_sock(tcp_listen_sock_);
    shutdown_and_close_sock(udp_sock_);
    shutdown_and_close_sock(disc_sock_);

    if (accept_thread_.joinable()) accept_thread_.join();
    if (udp_thread_.joinable()) udp_thread_.join();
    if (disc_thread_.joinable()) disc_thread_.join();
    if (hb_thread_.joinable()) hb_thread_.join();
}

void NetTransportServer::update_pairing(const PairingState& pairing) {
    std::lock_guard<std::mutex> lk(pairing_mtx_);
    pairing_ = pairing;
}

bool NetTransportServer::connect_adb_forwarded(const std::string& serial, const std::string& name, uint16_t local_port) {
    init_sockets_once();
    intptr_t sock = static_cast<intptr_t>(::socket(AF_INET, SOCK_STREAM, 0));
    if (sock < 0) return false;

    int nodelay = 1;
    setsockopt(static_cast<int>(sock), IPPROTO_TCP, TCP_NODELAY, reinterpret_cast<const char*>(&nodelay), sizeof(nodelay));
    set_low_delay_tos(sock);

    sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_port = htons(local_port);
    inet_pton(AF_INET, "127.0.0.1", &addr.sin_addr);

#ifndef _WIN32
    int flags = ::fcntl(static_cast<int>(sock), F_GETFL, 0);
    if (flags >= 0) ::fcntl(static_cast<int>(sock), F_SETFL, flags | O_NONBLOCK);
    int rc = ::connect(static_cast<int>(sock), reinterpret_cast<sockaddr*>(&addr), sizeof(addr));
    if (rc != 0) {
        if (errno != EINPROGRESS) {
            CLOSE_SOCKET(sock);
            return false;
        }
        struct pollfd pfd{static_cast<int>(sock), POLLOUT, 0};
        int pr = ::poll(&pfd, 1, 3000);
        int so_err = 0;
        socklen_t slen = sizeof(so_err);
        if (pr <= 0 || ::getsockopt(static_cast<int>(sock), SOL_SOCKET, SO_ERROR, &so_err, &slen) != 0 || so_err != 0) {
            CLOSE_SOCKET(sock);
            return false;
        }
    }
    if (flags >= 0) ::fcntl(static_cast<int>(sock), F_SETFL, flags);
#else
    if (::connect(static_cast<int>(sock), reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) != 0) {
        CLOSE_SOCKET(sock);
        return false;
    }
#endif

    auto session = std::make_shared<PeerSession>();
    session->device_id = "adb:" + serial;
    session->device_name = name;
    session->transport = TransportType::UsbAdb;
    session->tcp_sock = sock;
    session->authenticated = true; // ADB RSA trust already verified by USB debugging

    std::shared_ptr<PeerSession> old_session;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(session->device_id);
        if (it != sessions_.end()) {
            old_session = it->second;
            sessions_.erase(it);
        }
    }
    if (old_session && old_session->tcp_sock >= 0) {
        shutdown_and_close_sock(old_session->tcp_sock);
    }

    std::thread(&NetTransportServer::handle_tcp_client, this, session).detach();
    return true;
}

void NetTransportServer::disconnect_device(const std::string& device_id) {
    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end()) return;
        sess = it->second;
    }
    send_tcp_packet(sess, proto::MsgType::Disconnect, {});
    close_session(device_id);
}

void NetTransportServer::disconnect_all() {
    std::vector<std::shared_ptr<PeerSession>> all;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        for (auto& [_, s] : sessions_) all.push_back(s);
    }
    for (auto& s : all) {
        send_tcp_packet(s, proto::MsgType::Disconnect, {});
        shutdown_and_close_sock(s->tcp_sock);
    }
    std::lock_guard<std::mutex> lk(sessions_mtx_);
    sessions_.clear();
}

bool NetTransportServer::is_device_connected(const std::string& device_id) const {
    if (device_id.empty()) return false;
    std::lock_guard<std::mutex> lk(const_cast<std::mutex&>(sessions_mtx_));
    auto it = sessions_.find(device_id);
    return it != sessions_.end() && it->second->authenticated && it->second->handshake_completed;
}

void NetTransportServer::send_input_action(const InputAction& action) {
    if (action.target_device_id.empty()) return;

    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(action.target_device_id);
        if (it == sessions_.end() || !it->second->authenticated) return;
        sess = it->second;
    }

    const uint64_t cur_us = now_us();
    const bool udp_ready = (sess->transport == TransportType::Wifi) &&
                           sess->udp_verified.load() &&
                           (cur_us - sess->last_udp_ack_us.load() < 5000000ULL);

    switch (action.type) {
        case InputAction::Type::PointerMove: {
            proto::PointerMovePayload p{
                .norm_x = action.norm_x,
                .norm_y = action.norm_y,
                .dx_px = action.dx,
                .dy_px = action.dy,
                .visible = 1,
            };
            auto bytes = proto::serialize(p);
            if (action.reliable || !udp_ready || !send_udp_packet(sess, proto::MsgType::PointerMove, bytes)) {
                send_tcp_packet(sess, proto::MsgType::PointerMove, bytes);
            }
            break;
        }
        case InputAction::Type::PointerButton: {
            proto::PointerButtonPayload p{
                .button = action.button,
                .pressed = static_cast<uint8_t>(action.pressed ? 1 : 0),
                .norm_x = action.norm_x,
                .norm_y = action.norm_y,
            };
            send_tcp_packet(sess, proto::MsgType::PointerButton, proto::serialize(p));
            break;
        }
        case InputAction::Type::PointerScroll: {
            proto::PointerScrollPayload p{
                .delta_x = action.dx,
                .delta_y = action.dy,
                .norm_x = action.norm_x,
                .norm_y = action.norm_y,
                .flags = action.discrete_wheel ? proto::PointerScrollPayload::kFlagDiscreteWheel : uint8_t{0},
            };
            auto bytes = proto::serialize(p);
            if (!udp_ready || !send_udp_packet(sess, proto::MsgType::PointerScroll, bytes)) {
                send_tcp_packet(sess, proto::MsgType::PointerScroll, bytes);
            }
            break;
        }
        case InputAction::Type::KeyEvent: {
            proto::KeyEventPayload p{
                .key_code = static_cast<uint16_t>(action.key),
                .pressed = static_cast<uint8_t>(action.pressed ? 1 : 0),
                .modifiers = static_cast<uint8_t>(action.modifiers),
                .unicode_cp = action.unicode_cp,
            };
            send_tcp_packet(sess, proto::MsgType::KeyEvent, proto::serialize(p));
            break;
        }
        case InputAction::Type::ReleaseAll: {
            send_tcp_packet(sess, proto::MsgType::ReleaseAll, {});
            break;
        }
        default:
            break;
    }
}

void NetTransportServer::send_clipboard(const std::string& device_id, const std::string& text) {
    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end() || !it->second->authenticated) return;
        sess = it->second;
    }
    proto::TextPayload tp{.text = text};
    send_tcp_packet(sess, proto::MsgType::ClipboardSync, proto::serialize(tp));
}

uint32_t NetTransportServer::send_file(const std::string& device_id, const std::string& local_path, uint16_t flags) {
    std::error_code ec;
    std::filesystem::path p(local_path);
    if (!std::filesystem::is_regular_file(p, ec)) return 0;
    uint64_t fsize = std::filesystem::file_size(p, ec);
    if (ec) return 0;

    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end() || !it->second->authenticated) return 0;
        sess = it->second;
    }

    uint32_t tid = next_transfer_id_.fetch_add(1);
    auto tx = std::make_shared<OutgoingTransfer>();
    tx->transfer_id = tid;
    tx->device_id = device_id;
    tx->device_name = sess->device_name.empty() ? device_id : sess->device_name;
    tx->file_name = sanitize_filename(p.filename().string());
    tx->local_path = local_path;
    tx->total_bytes = fsize;
    {
        std::lock_guard<std::mutex> lk(transfers_mtx_);
        outgoing_transfers_[tid] = tx;
    }

    if (callbacks_.on_file_transfer_updated) {
        callbacks_.on_file_transfer_updated(FileTransferStatus{
            .transfer_id = tid,
            .device_id = device_id,
            .device_name = tx->device_name,
            .file_name = tx->file_name,
            .local_path = local_path,
            .direction = FileTransferDirection::Outgoing,
            .bytes_transferred = 0,
            .total_bytes = fsize,
            .completed = false,
            .failed = false,
            .message = "Sending...",
        });
    }

    std::thread([this, sess, tx, flags]() {
        constexpr uint32_t kChunkSize = 8192;
        std::ifstream ifs(tx->local_path, std::ios::binary);
        if (!ifs) {
            if (callbacks_.on_file_transfer_updated) {
                callbacks_.on_file_transfer_updated(FileTransferStatus{
                    .transfer_id = tx->transfer_id,
                    .device_id = tx->device_id,
                    .device_name = tx->device_name,
                    .file_name = tx->file_name,
                    .local_path = tx->local_path,
                    .direction = FileTransferDirection::Outgoing,
                    .bytes_transferred = 0,
                    .total_bytes = tx->total_bytes,
                    .completed = false,
                    .failed = true,
                    .message = "Failed to open local file",
                });
            }
            std::lock_guard<std::mutex> lk(transfers_mtx_);
            outgoing_transfers_.erase(tx->transfer_id);
            return;
        }

        proto::FileOfferPayload offer{
            .transfer_id = tx->transfer_id,
            .file_size = tx->total_bytes,
            .chunk_size = kChunkSize,
            .flags = flags,
            .file_name = tx->file_name,
            .mime_type = guess_mime_type(tx->file_name),
        };
        if (!send_tcp_packet(sess, proto::MsgType::FileOffer, proto::serialize(offer))) {
            if (callbacks_.on_file_transfer_updated) {
                callbacks_.on_file_transfer_updated(FileTransferStatus{
                    .transfer_id = tx->transfer_id,
                    .device_id = tx->device_id,
                    .device_name = tx->device_name,
                    .file_name = tx->file_name,
                    .local_path = tx->local_path,
                    .direction = FileTransferDirection::Outgoing,
                    .bytes_transferred = 0,
                    .total_bytes = tx->total_bytes,
                    .completed = false,
                    .failed = true,
                    .message = "Link disconnected",
                });
            }
            std::lock_guard<std::mutex> lk(transfers_mtx_);
            outgoing_transfers_.erase(tx->transfer_id);
            return;
        }

        crypto::Sha256Stream hasher;
        std::vector<uint8_t> buf(kChunkSize);
        uint64_t offset = 0;
        uint64_t last_report = 0;
        bool failed = false;
        std::string err_msg;

        while (running_.load() && !tx->cancelled.load()) {
            ifs.read(reinterpret_cast<char*>(buf.data()), static_cast<std::streamsize>(buf.size()));
            std::streamsize got = ifs.gcount();
            if (got <= 0) break;

            hasher.update(std::span<const uint8_t>(buf.data(), static_cast<size_t>(got)));
            proto::FileChunkPayload chunk;
            chunk.transfer_id = tx->transfer_id;
            chunk.offset = offset;
            chunk.data.assign(buf.data(), buf.data() + got);
            if (!send_tcp_packet(sess, proto::MsgType::FileChunk, proto::serialize(chunk))) {
                failed = true;
                err_msg = "Transfer interrupted";
                break;
            }
            offset += static_cast<uint64_t>(got);
            if (offset - last_report >= 65536 || offset == tx->total_bytes) {
                last_report = offset;
                if (callbacks_.on_file_transfer_updated) {
                    callbacks_.on_file_transfer_updated(FileTransferStatus{
                        .transfer_id = tx->transfer_id,
                        .device_id = tx->device_id,
                        .device_name = tx->device_name,
                        .file_name = tx->file_name,
                        .local_path = tx->local_path,
                        .direction = FileTransferDirection::Outgoing,
                        .bytes_transferred = offset,
                        .total_bytes = tx->total_bytes,
                        .completed = false,
                        .failed = false,
                        .message = "Sending...",
                    });
                }
            }
        }

        if (tx->cancelled.load() || !running_.load()) {
            proto::FileCancelPayload cp{.transfer_id = tx->transfer_id, .reason = "Cancelled"};
            send_tcp_packet(sess, proto::MsgType::FileCancel, proto::serialize(cp));
            failed = true;
            err_msg = "Cancelled";
        } else if (!failed) {
            auto digest = hasher.finish();
            proto::FileCompletePayload comp{
                .transfer_id = tx->transfer_id,
                .total_bytes = offset,
                .sha256 = std::vector<uint8_t>(digest.begin(), digest.end()),
            };
            if (!send_tcp_packet(sess, proto::MsgType::FileComplete, proto::serialize(comp))) {
                failed = true;
                err_msg = "Failed to send completion";
            }
        }

        if (failed && callbacks_.on_file_transfer_updated) {
            callbacks_.on_file_transfer_updated(FileTransferStatus{
                .transfer_id = tx->transfer_id,
                .device_id = tx->device_id,
                .device_name = tx->device_name,
                .file_name = tx->file_name,
                .local_path = tx->local_path,
                .direction = FileTransferDirection::Outgoing,
                .bytes_transferred = offset,
                .total_bytes = tx->total_bytes,
                .completed = false,
                .failed = true,
                .message = err_msg,
            });
            std::lock_guard<std::mutex> lk(transfers_mtx_);
            outgoing_transfers_.erase(tx->transfer_id);
        }
    }).detach();

    return tid;
}

void NetTransportServer::cancel_file_transfer(const std::string& device_id, uint32_t transfer_id, const std::string& reason) {
    {
        std::lock_guard<std::mutex> lk(transfers_mtx_);
        if (auto it = outgoing_transfers_.find(transfer_id); it != outgoing_transfers_.end()) {
            it->second->cancelled.store(true);
        }
        uint64_t key = make_incoming_key(device_id, transfer_id);
        if (auto it = incoming_transfers_.find(key); it != incoming_transfers_.end()) {
            if (it->second->ofs.is_open()) it->second->ofs.close();
            std::error_code ec;
            std::filesystem::remove(it->second->temp_path, ec);
            incoming_transfers_.erase(it);
        }
    }
    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it != sessions_.end() && it->second->authenticated) sess = it->second;
    }
    if (sess) {
        proto::FileCancelPayload cp{.transfer_id = transfer_id, .reason = reason};
        send_tcp_packet(sess, proto::MsgType::FileCancel, proto::serialize(cp));
    }
}

bool NetTransportServer::send_tcp_packet(
    const std::shared_ptr<PeerSession>& session,
    proto::MsgType type,
    std::span<const uint8_t> payload
) {
    std::lock_guard<std::mutex> lk(session->send_mtx);
    if (session->tcp_sock < 0) return false;
    uint32_t seq = session->tx_seq++;
    uint64_t ts = now_us();

    std::vector<uint8_t> final_payload(payload.begin(), payload.end());
    uint8_t flags = 0;
    if (session->encryption_active) {
        crypto::Nonce96 nonce{};
        nonce[0] = static_cast<uint8_t>((seq >> 24) & 0xff);
        nonce[1] = static_cast<uint8_t>((seq >> 16) & 0xff);
        nonce[2] = static_cast<uint8_t>((seq >> 8) & 0xff);
        nonce[3] = static_cast<uint8_t>(seq & 0xff);
        std::array<uint8_t, 2> aad{static_cast<uint8_t>(type), proto::kProtocolVersion};
        final_payload = crypto::aead_encrypt(session->session_key, nonce, aad, payload);
        flags |= static_cast<uint8_t>(proto::Flags::Encrypted);
    }

    auto wire = proto::encode_packet(type, seq, ts, final_payload, flags);
    return send_all_tcp(session->tcp_sock, wire);
}

bool NetTransportServer::send_udp_packet(
    const std::shared_ptr<PeerSession>& session,
    proto::MsgType type,
    std::span<const uint8_t> payload
) {
    if (udp_sock_ < 0 || session->udp_port == 0 || session->udp_ip_net == 0) return false;
    uint32_t seq = session->tx_seq++;
    uint64_t ts = now_us();
    uint8_t flags = static_cast<uint8_t>(proto::Flags::UdpFrame);

    std::vector<uint8_t> final_payload(payload.begin(), payload.end());
    if (session->encryption_active) {
        crypto::Nonce96 nonce{};
        nonce[0] = 0x55;
        nonce[1] = static_cast<uint8_t>((seq >> 16) & 0xff);
        nonce[2] = static_cast<uint8_t>((seq >> 8) & 0xff);
        nonce[3] = static_cast<uint8_t>(seq & 0xff);
        std::array<uint8_t, 2> aad{static_cast<uint8_t>(type), proto::kProtocolVersion};
        final_payload = crypto::aead_encrypt(session->session_key, nonce, aad, payload);
        flags |= static_cast<uint8_t>(proto::Flags::Encrypted);
    }

    auto wire = proto::encode_packet(type, seq, ts, final_payload, flags);
    sockaddr_in dst{};
    dst.sin_family = AF_INET;
    dst.sin_addr.s_addr = session->udp_ip_net;
    dst.sin_port = htons(session->udp_port);

    int sent = ::sendto(
        static_cast<int>(udp_sock_),
        reinterpret_cast<const char*>(wire.data()),
        static_cast<int>(wire.size()),
        0,
        reinterpret_cast<sockaddr*>(&dst),
        sizeof(dst)
    );
    return sent == static_cast<int>(wire.size());
}

void NetTransportServer::accept_loop() {
    while (running_.load() && tcp_listen_sock_ >= 0) {
        if (!wait_readable(tcp_listen_sock_, 100)) {
            continue;
        }
        sockaddr_storage client_addr{};
        socklen_t_nl len = sizeof(client_addr);
        intptr_t csock = static_cast<intptr_t>(
            ::accept(static_cast<int>(tcp_listen_sock_), reinterpret_cast<sockaddr*>(&client_addr), &len)
        );
        if (csock < 0) {
            if (!running_.load()) break;
            std::this_thread::sleep_for(std::chrono::milliseconds(20));
            continue;
        }
        set_fd_cloexec(csock);

        int nodelay = 1;
        setsockopt(static_cast<int>(csock), IPPROTO_TCP, TCP_NODELAY, reinterpret_cast<const char*>(&nodelay), sizeof(nodelay));
        set_low_delay_tos(csock);
        enable_tcp_keepalive(csock);

        auto session = std::make_shared<PeerSession>();
        session->transport = TransportType::Wifi;
        session->tcp_sock = csock;
        if (client_addr.ss_family == AF_INET) {
            session->udp_ip_net = reinterpret_cast<const sockaddr_in*>(&client_addr)->sin_addr.s_addr;
        } else if (client_addr.ss_family == AF_INET6) {
            const auto* sin6 = reinterpret_cast<const sockaddr_in6*>(&client_addr);
            if (IN6_IS_ADDR_V4MAPPED(&sin6->sin6_addr)) {
                uint32_t v4 = 0;
                std::memcpy(&v4, sin6->sin6_addr.s6_addr + 12, 4);
                session->udp_ip_net = v4;
            } else {
                session->udp_is_ipv6 = true;
                std::memcpy(session->udp_ip6.data(), sin6->sin6_addr.s6_addr, 16);
            }
        }
        std::thread(&NetTransportServer::handle_tcp_client, this, session).detach();
    }
}

void NetTransportServer::handle_tcp_client(std::shared_ptr<PeerSession> session) {
    const uint64_t start_us = now_us();
    session->last_heartbeat_us = start_us;
    session->last_rx_us.store(start_us);
    // Send server Hello + PairChallenge if Wi-Fi
    proto::HelloPayload srv_hello{
        .udp_port = bound_udp_port_.load(),
        .capabilities = 0x1F,
        .device_id = "nethrlink-desktop",
        .device_name = get_hostname_str(),
    };
    if (!send_tcp_packet(session, proto::MsgType::Hello, proto::serialize(srv_hello))) {
        std::string dev_id = session->device_id;
        close_session_if_match(session);
        if (!dev_id.empty() && callbacks_.on_connect_failed) {
            callbacks_.on_connect_failed(dev_id, "Failed to send Hello (link closed)");
        }
        return;
    }

    if (!session->authenticated) {
        crypto::random_bytes(session->challenge_nonce);
        proto::PairChallengePayload ch{
            .nonce = std::vector<uint8_t>(session->challenge_nonce.begin(), session->challenge_nonce.end())
        };
        send_tcp_packet(session, proto::MsgType::PairChallenge, proto::serialize(ch));
    }

    std::string fail_reason = "Connection closed before handshake";
    std::vector<uint8_t> rx_buf(4096);
    while (running_.load() && session->tcp_sock >= 0) {
        if (!wait_readable(session->tcp_sock, session->handshake_completed ? 100 : 250)) {
            if (!running_.load()) break;
            if (!session->handshake_completed) {
                // Check total 4000ms handshake deadline cleanly
                if (now_us() - session->last_heartbeat_us > 4000000ULL && session->last_heartbeat_us > 0) {
                    fail_reason = "Handshake timed out — open NethrLink on Android";
                    break;
                }
            }
            continue;
        }
        int n = ::recv(
            static_cast<int>(session->tcp_sock),
            reinterpret_cast<char*>(rx_buf.data()),
            static_cast<int>(rx_buf.size()),
            0
        );
        if (n == 0) {
            fail_reason = "Android closed connection — ensure NethrLink app is open";
            break;
        }
        if (n < 0) {
            fail_reason = std::string("TCP recv error: ") + std::strerror(errno);
            break;
        }

        session->last_rx_us.store(now_us());
        session->decoder.push_bytes(std::span<const uint8_t>(rx_buf.data(), static_cast<size_t>(n)));
        proto::Packet pkt;
        bool err = false;
        while (session->decoder.next_packet(pkt, err)) {
            process_packet(session, pkt);
        }
        if (err) {
            fail_reason = "Protocol framing error during handshake";
            break;
        }
    }

    const bool did_handshake = session->handshake_completed;
    const std::string dev_id = session->device_id;
    close_session_if_match(session);
    if (!did_handshake && !dev_id.empty() && callbacks_.on_connect_failed) {
        callbacks_.on_connect_failed(dev_id, fail_reason);
    }
}

void NetTransportServer::process_packet(const std::shared_ptr<PeerSession>& session, const proto::Packet& pkt) {
    std::vector<uint8_t> plain_payload = pkt.payload;
    if (proto::has_flag(pkt.header.flags, proto::Flags::Encrypted) && session->encryption_active) {
        crypto::Nonce96 nonce{};
        nonce[0] = static_cast<uint8_t>((pkt.header.seq >> 24) & 0xff);
        nonce[1] = static_cast<uint8_t>((pkt.header.seq >> 16) & 0xff);
        nonce[2] = static_cast<uint8_t>((pkt.header.seq >> 8) & 0xff);
        nonce[3] = static_cast<uint8_t>(pkt.header.seq & 0xff);
        std::array<uint8_t, 2> aad{static_cast<uint8_t>(pkt.header.msg_type), pkt.header.version};
        if (!crypto::aead_decrypt(session->session_key, nonce, aad, pkt.payload, plain_payload)) {
            return;
        }
    }

    switch (pkt.header.msg_type) {
        case proto::MsgType::Hello:
        case proto::MsgType::HelloAck: {
            proto::HelloPayload hp;
            if (proto::deserialize(plain_payload, hp)) {
                if (session->device_id.empty()) {
                    session->device_id = hp.device_id.empty() ? "wifi-device" : hp.device_id;
                }
                if (!hp.device_name.empty()) session->device_name = hp.device_name;
                session->udp_port = hp.udp_port;
                if (session->authenticated) {
                    session->handshake_completed = true;
                    std::shared_ptr<PeerSession> replaced;
                    {
                        std::lock_guard<std::mutex> lk(sessions_mtx_);
                        auto it = sessions_.find(session->device_id);
                        if (it != sessions_.end() && it->second != session) {
                            replaced = it->second;
                        }
                        sessions_[session->device_id] = session;
                    }
                    if (replaced && replaced->tcp_sock >= 0) {
                        shutdown_and_close_sock(replaced->tcp_sock);
                    }
                    if (callbacks_.on_device_connected) {
                        ManagedDevice dev;
                        dev.id = session->device_id;
                        dev.name = session->device_name;
                        dev.transport = session->transport;
                        dev.connected = true;
                        dev.status_message = "USB Connected";
                        callbacks_.on_device_connected(dev);
                    }
                }
            }
            break;
        }
        case proto::MsgType::PairResponse: {
            proto::PairResponsePayload pr;
            if (proto::deserialize(plain_payload, pr)) {
                std::string pin;
                {
                    std::lock_guard<std::mutex> lk(pairing_mtx_);
                    pin = pairing_.pin;
                }
                auto expected = crypto::compute_pairing_proof(pin, session->challenge_nonce, pr.device_id);
                if (crypto::constant_time_equal(expected, pr.hmac_proof)) {
                    session->authenticated = true;
                    if (!pr.device_id.empty()) session->device_id = pr.device_id;
                    const std::string info = "nethrlink-session-v1";
                    session->session_key = crypto::hkdf_sha256(
                        session->challenge_nonce,
                        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(pin.data()), pin.size()),
                        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(info.data()), info.size())
                    );
                    send_tcp_packet(session, proto::MsgType::PairOk, {});
                    session->encryption_active = true;
                    session->handshake_completed = true;
                    std::shared_ptr<PeerSession> replaced;
                    {
                        std::lock_guard<std::mutex> lk(sessions_mtx_);
                        auto it = sessions_.find(session->device_id);
                        if (it != sessions_.end() && it->second != session) {
                            replaced = it->second;
                        }
                        sessions_[session->device_id] = session;
                    }
                    if (replaced && replaced->tcp_sock >= 0) {
                        shutdown_and_close_sock(replaced->tcp_sock);
                    }
                    if (callbacks_.on_device_connected) {
                        ManagedDevice dev;
                        dev.id = session->device_id;
                        dev.name = session->device_name.empty() ? session->device_id : session->device_name;
                        dev.transport = session->transport;
                        dev.connected = true;
                        dev.status_message = "Wi-Fi Encrypted";
                        callbacks_.on_device_connected(dev);
                    }
                    // Kick off immediate UDP reachability probe
                    if (session->udp_port > 0 && session->udp_ip_net != 0) {
                        proto::HeartbeatPayload probe{.send_timestamp_us = now_us()};
                        send_udp_packet(session, proto::MsgType::Heartbeat, proto::serialize(probe));
                    }
                } else {
                    send_tcp_packet(session, proto::MsgType::PairFail, {});
                }
            }
            break;
        }
        case proto::MsgType::DisplayMetrics: {
            proto::DisplayMetricsPayload dm;
            if (session->authenticated && proto::deserialize(plain_payload, dm)) {
                if (callbacks_.on_metrics_updated) {
                    callbacks_.on_metrics_updated(session->device_id, dm);
                }
            }
            break;
        }
        case proto::MsgType::Heartbeat: {
            proto::HeartbeatPayload hb;
            if (proto::deserialize(plain_payload, hb)) {
                send_tcp_packet(session, proto::MsgType::HeartbeatAck, proto::serialize(hb));
            }
            break;
        }
        case proto::MsgType::HeartbeatAck: {
            proto::HeartbeatPayload hb;
            if (proto::deserialize(plain_payload, hb) && hb.send_timestamp_us > 0) {
                uint64_t rtt_us = now_us() - hb.send_timestamp_us;
                double rtt_ms = static_cast<double>(rtt_us) / 1000.0;
                if (callbacks_.on_latency_updated) {
                    callbacks_.on_latency_updated(session->device_id, rtt_ms);
                }
            }
            break;
        }
        case proto::MsgType::ClipboardSync: {
            proto::TextPayload tp;
            if (session->authenticated && proto::deserialize(plain_payload, tp)) {
                if (callbacks_.on_remote_clipboard) {
                    callbacks_.on_remote_clipboard(session->device_id, tp.text);
                }
            }
            break;
        }
        case proto::MsgType::FileOffer: {
            proto::FileOfferPayload fo;
            if (session->authenticated && proto::deserialize(plain_payload, fo)) {
                std::string safe = sanitize_filename(fo.file_name);
                std::filesystem::path dir(default_downloads_dir());
                std::filesystem::path final_p = make_unique_path(dir, safe);
                std::filesystem::path temp_p = final_p;
                temp_p += ".part";

                auto inc = std::make_shared<IncomingTransfer>();
                inc->transfer_id = fo.transfer_id;
                inc->device_id = session->device_id;
                inc->device_name = session->device_name.empty() ? session->device_id : session->device_name;
                inc->file_name = final_p.filename().string();
                inc->temp_path = temp_p.string();
                inc->final_path = final_p.string();
                inc->total_bytes = fo.file_size;
                inc->flags = fo.flags;
                inc->ofs.open(inc->temp_path, std::ios::binary | std::ios::trunc);
                if (!inc->ofs) {
                    proto::FileAckPayload ack{
                        .transfer_id = fo.transfer_id,
                        .status = proto::FileAckStatus::Error,
                        .bytes_received = 0,
                        .message = "Cannot write to Downloads/NethrLink",
                    };
                    send_tcp_packet(session, proto::MsgType::FileAck, proto::serialize(ack));
                    break;
                }
                {
                    std::lock_guard<std::mutex> lk(transfers_mtx_);
                    incoming_transfers_[make_incoming_key(session->device_id, fo.transfer_id)] = inc;
                }
                proto::FileAckPayload ack{
                    .transfer_id = fo.transfer_id,
                    .status = proto::FileAckStatus::Accepted,
                    .bytes_received = 0,
                    .message = "Accepted",
                };
                send_tcp_packet(session, proto::MsgType::FileAck, proto::serialize(ack));
                if (callbacks_.on_file_transfer_updated) {
                    callbacks_.on_file_transfer_updated(FileTransferStatus{
                        .transfer_id = inc->transfer_id,
                        .device_id = inc->device_id,
                        .device_name = inc->device_name,
                        .file_name = inc->file_name,
                        .local_path = inc->final_path,
                        .direction = FileTransferDirection::Incoming,
                        .bytes_transferred = 0,
                        .total_bytes = inc->total_bytes,
                        .completed = false,
                        .failed = false,
                        .message = "Receiving...",
                    });
                }
            }
            break;
        }
        case proto::MsgType::FileChunk: {
            proto::FileChunkPayload fc;
            if (session->authenticated && proto::deserialize(plain_payload, fc)) {
                std::shared_ptr<IncomingTransfer> inc;
                {
                    std::lock_guard<std::mutex> lk(transfers_mtx_);
                    auto it = incoming_transfers_.find(make_incoming_key(session->device_id, fc.transfer_id));
                    if (it != incoming_transfers_.end()) inc = it->second;
                }
                if (inc && inc->ofs.is_open() && !fc.data.empty()) {
                    inc->ofs.write(reinterpret_cast<const char*>(fc.data.data()), static_cast<std::streamsize>(fc.data.size()));
                    inc->hasher.update(fc.data);
                    inc->bytes_received += fc.data.size();
                    if (callbacks_.on_file_transfer_updated &&
                        ((inc->bytes_received % 65536) < fc.data.size() || inc->bytes_received >= inc->total_bytes)) {
                        callbacks_.on_file_transfer_updated(FileTransferStatus{
                            .transfer_id = inc->transfer_id,
                            .device_id = inc->device_id,
                            .device_name = inc->device_name,
                            .file_name = inc->file_name,
                            .local_path = inc->final_path,
                            .direction = FileTransferDirection::Incoming,
                            .bytes_transferred = inc->bytes_received,
                            .total_bytes = inc->total_bytes,
                            .completed = false,
                            .failed = false,
                            .message = "Receiving...",
                        });
                    }
                }
            }
            break;
        }
        case proto::MsgType::FileComplete: {
            proto::FileCompletePayload comp;
            if (session->authenticated && proto::deserialize(plain_payload, comp)) {
                std::shared_ptr<IncomingTransfer> inc;
                uint64_t key = make_incoming_key(session->device_id, comp.transfer_id);
                {
                    std::lock_guard<std::mutex> lk(transfers_mtx_);
                    auto it = incoming_transfers_.find(key);
                    if (it != incoming_transfers_.end()) {
                        inc = it->second;
                        incoming_transfers_.erase(it);
                    }
                }
                if (!inc) break;
                if (inc->ofs.is_open()) inc->ofs.close();
                auto digest = inc->hasher.finish();
                bool size_ok = (inc->bytes_received == comp.total_bytes);
                bool hash_ok = (comp.sha256.size() == 32 &&
                                std::equal(digest.begin(), digest.end(), comp.sha256.begin()));
                std::error_code ec;
                if (size_ok && hash_ok) {
                    std::filesystem::rename(inc->temp_path, inc->final_path, ec);
                }
                if (size_ok && hash_ok && !ec) {
                    proto::FileAckPayload ack{
                        .transfer_id = inc->transfer_id,
                        .status = proto::FileAckStatus::Completed,
                        .bytes_received = inc->bytes_received,
                        .message = inc->final_path,
                    };
                    send_tcp_packet(session, proto::MsgType::FileAck, proto::serialize(ack));
                    if (callbacks_.on_file_transfer_updated) {
                        callbacks_.on_file_transfer_updated(FileTransferStatus{
                            .transfer_id = inc->transfer_id,
                            .device_id = inc->device_id,
                            .device_name = inc->device_name,
                            .file_name = inc->file_name,
                            .local_path = inc->final_path,
                            .direction = FileTransferDirection::Incoming,
                            .bytes_transferred = inc->bytes_received,
                            .total_bytes = inc->total_bytes,
                            .completed = true,
                            .failed = false,
                            .message = "Saved to Downloads/NethrLink",
                        });
                    }
                } else {
                    std::filesystem::remove(inc->temp_path, ec);
                    proto::FileAckPayload ack{
                        .transfer_id = inc->transfer_id,
                        .status = proto::FileAckStatus::Error,
                        .bytes_received = inc->bytes_received,
                        .message = "Checksum or size mismatch",
                    };
                    send_tcp_packet(session, proto::MsgType::FileAck, proto::serialize(ack));
                    if (callbacks_.on_file_transfer_updated) {
                        callbacks_.on_file_transfer_updated(FileTransferStatus{
                            .transfer_id = inc->transfer_id,
                            .device_id = inc->device_id,
                            .device_name = inc->device_name,
                            .file_name = inc->file_name,
                            .local_path = inc->final_path,
                            .direction = FileTransferDirection::Incoming,
                            .bytes_transferred = inc->bytes_received,
                            .total_bytes = inc->total_bytes,
                            .completed = false,
                            .failed = true,
                            .message = "Checksum verification failed",
                        });
                    }
                }
            }
            break;
        }
        case proto::MsgType::FileAck: {
            proto::FileAckPayload ack;
            if (session->authenticated && proto::deserialize(plain_payload, ack)) {
                std::shared_ptr<OutgoingTransfer> tx;
                {
                    std::lock_guard<std::mutex> lk(transfers_mtx_);
                    auto it = outgoing_transfers_.find(ack.transfer_id);
                    if (it != outgoing_transfers_.end()) {
                        tx = it->second;
                        if (ack.status == proto::FileAckStatus::Completed ||
                            ack.status == proto::FileAckStatus::Error ||
                            ack.status == proto::FileAckStatus::Cancelled) {
                            outgoing_transfers_.erase(it);
                        }
                    }
                }
                if (tx && callbacks_.on_file_transfer_updated) {
                    const bool done = (ack.status == proto::FileAckStatus::Completed);
                    const bool fail = (ack.status == proto::FileAckStatus::Error ||
                                       ack.status == proto::FileAckStatus::Cancelled);
                    if (fail) tx->cancelled.store(true);
                    callbacks_.on_file_transfer_updated(FileTransferStatus{
                        .transfer_id = tx->transfer_id,
                        .device_id = tx->device_id,
                        .device_name = tx->device_name,
                        .file_name = tx->file_name,
                        .local_path = tx->local_path,
                        .direction = FileTransferDirection::Outgoing,
                        .bytes_transferred = done ? tx->total_bytes : ack.bytes_received,
                        .total_bytes = tx->total_bytes,
                        .completed = done,
                        .failed = fail,
                        .message = done ? (ack.message.empty() ? "Delivered to device" : ack.message) : ack.message,
                    });
                }
            }
            break;
        }
        case proto::MsgType::FileCancel: {
            proto::FileCancelPayload fc;
            if (session->authenticated && proto::deserialize(plain_payload, fc)) {
                uint64_t key = make_incoming_key(session->device_id, fc.transfer_id);
                std::shared_ptr<IncomingTransfer> inc;
                {
                    std::lock_guard<std::mutex> lk(transfers_mtx_);
                    if (auto it = incoming_transfers_.find(key); it != incoming_transfers_.end()) {
                        inc = it->second;
                        incoming_transfers_.erase(it);
                    }
                    if (auto it = outgoing_transfers_.find(fc.transfer_id); it != outgoing_transfers_.end()) {
                        it->second->cancelled.store(true);
                    }
                }
                if (inc) {
                    if (inc->ofs.is_open()) inc->ofs.close();
                    std::error_code ec;
                    std::filesystem::remove(inc->temp_path, ec);
                    if (callbacks_.on_file_transfer_updated) {
                        callbacks_.on_file_transfer_updated(FileTransferStatus{
                            .transfer_id = inc->transfer_id,
                            .device_id = inc->device_id,
                            .device_name = inc->device_name,
                            .file_name = inc->file_name,
                            .local_path = inc->final_path,
                            .direction = FileTransferDirection::Incoming,
                            .bytes_transferred = inc->bytes_received,
                            .total_bytes = inc->total_bytes,
                            .completed = false,
                            .failed = true,
                            .message = fc.reason.empty() ? "Cancelled" : fc.reason,
                        });
                    }
                }
            }
            break;
        }
        case proto::MsgType::Disconnect: {
            close_session_if_match(session);
            break;
        }
        default:
            break;
    }
}

void NetTransportServer::close_session(const std::string& device_id) {
    if (device_id.empty()) return;
    std::shared_ptr<PeerSession> removed;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end()) return;
        removed = it->second;
        sessions_.erase(it);
    }
    if (removed->tcp_sock >= 0) {
        shutdown_and_close_sock(removed->tcp_sock);
    }
    if (callbacks_.on_device_disconnected) {
        callbacks_.on_device_disconnected(device_id);
    }
}

void NetTransportServer::close_session_if_match(const std::shared_ptr<PeerSession>& session) {
    if (!session) return;
    bool was_active = false;
    if (!session->device_id.empty()) {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(session->device_id);
        if (it != sessions_.end() && it->second == session) {
            sessions_.erase(it);
            was_active = true;
        }
    }
    if (session->tcp_sock >= 0) {
        shutdown_and_close_sock(session->tcp_sock);
    }
    if (was_active && callbacks_.on_device_disconnected) {
        callbacks_.on_device_disconnected(session->device_id);
    }
}

void NetTransportServer::udp_loop() {
    std::vector<uint8_t> buf(2048);
    while (running_.load() && udp_sock_ >= 0) {
        if (!wait_readable(udp_sock_, 100)) {
            continue;
        }
        sockaddr_in src{};
        socklen_t_nl srclen = sizeof(src);
        int n = ::recvfrom(
            static_cast<int>(udp_sock_),
            reinterpret_cast<char*>(buf.data()),
            static_cast<int>(buf.size()),
            0,
            reinterpret_cast<sockaddr*>(&src),
            &srclen
        );
        if (n <= 0) {
            if (!running_.load()) break;
            std::this_thread::sleep_for(std::chrono::milliseconds(10));
            continue;
        }
        proto::Packet pkt;
        auto consumed = proto::try_decode_packet(std::span<const uint8_t>(buf.data(), static_cast<size_t>(n)), pkt);
        if (consumed.has_value() && *consumed > 0 && pkt.header.msg_type == proto::MsgType::HeartbeatAck) {
            const uint64_t rx_now = now_us();
            const uint16_t src_port = ntohs(src.sin_port);
            std::vector<std::shared_ptr<PeerSession>> matched;
            {
                std::lock_guard<std::mutex> lk(sessions_mtx_);
                for (const auto& [_, s] : sessions_) {
                    if (s->udp_ip_net == src.sin_addr.s_addr) {
                        matched.push_back(s);
                    }
                }
            }
            for (const auto& s : matched) {
                std::vector<uint8_t> plain = pkt.payload;
                if (proto::has_flag(pkt.header.flags, proto::Flags::Encrypted) && s->encryption_active) {
                    crypto::Nonce96 nonce{};
                    nonce[0] = 0x55;
                    nonce[1] = static_cast<uint8_t>((pkt.header.seq >> 16) & 0xff);
                    nonce[2] = static_cast<uint8_t>((pkt.header.seq >> 8) & 0xff);
                    nonce[3] = static_cast<uint8_t>(pkt.header.seq & 0xff);
                    std::array<uint8_t, 2> aad{static_cast<uint8_t>(pkt.header.msg_type), pkt.header.version};
                    if (!crypto::aead_decrypt(s->session_key, nonce, aad, pkt.payload, plain)) {
                        continue;
                    }
                }
                s->last_rx_us.store(rx_now);
                s->last_udp_ack_us.store(rx_now);
                s->udp_verified.store(true);
                if (s->udp_port == 0 && src_port > 0) {
                    s->udp_port = src_port;
                }
                proto::HeartbeatPayload hb;
                if (proto::deserialize(plain, hb) && hb.send_timestamp_us > 0) {
                    double rtt_ms = static_cast<double>(rx_now - hb.send_timestamp_us) / 1000.0;
                    if (callbacks_.on_latency_updated) {
                        callbacks_.on_latency_updated(s->device_id, rtt_ms);
                    }
                }
            }
        }
    }
}

void NetTransportServer::discovery_loop() {
    sockaddr_in bcast_addr{};
    bcast_addr.sin_family = AF_INET;
    bcast_addr.sin_addr.s_addr = htonl(INADDR_BROADCAST);
    bcast_addr.sin_port = htons(55125);

    const std::string host = get_hostname_str();
    while (running_.load() && disc_sock_ >= 0) {
        std::string ip = detect_local_lan_ip();
        if (ip == "127.0.0.1" || ip.empty()) {
            std::lock_guard<std::mutex> lk(pairing_mtx_);
            if (!pairing_.local_ip.empty()) ip = pairing_.local_ip;
        }
        {
            std::lock_guard<std::mutex> lk(local_ip_mtx_);
            last_detected_ip_ = ip;
        }
        const uint16_t tcp_p = bound_tcp_port_.load();
        const uint16_t udp_p = bound_udp_port_.load();
        std::string beacon = "NETHRLINK_DISCOVER|1|" + host + "|" + ip + "|" +
                             std::to_string(tcp_p) + "|" + std::to_string(udp_p);
        ::sendto(
            static_cast<int>(disc_sock_),
            beacon.data(),
            static_cast<int>(beacon.size()),
            0,
            reinterpret_cast<sockaddr*>(&bcast_addr),
            sizeof(bcast_addr)
        );
        for (int i = 0; i < 20 && running_.load(); ++i) {
            std::this_thread::sleep_for(std::chrono::milliseconds(100));
        }
    }
}

void NetTransportServer::heartbeat_loop() {
    while (running_.load()) {
        std::vector<std::shared_ptr<PeerSession>> snapshot;
        {
            std::lock_guard<std::mutex> lk(sessions_mtx_);
            for (const auto& [_, s] : sessions_) {
                if (s->authenticated) snapshot.push_back(s);
            }
        }
        const uint64_t cur_us = now_us();
        proto::HeartbeatPayload hb{.send_timestamp_us = cur_us};
        auto bytes = proto::serialize(hb);
        for (const auto& s : snapshot) {
            const uint64_t last_rx = s->last_rx_us.load();
            if (s->handshake_completed && last_rx > 0 && (cur_us - last_rx) > 6500000ULL) {
                close_session_if_match(s);
                continue;
            }
            if (!send_tcp_packet(s, proto::MsgType::Heartbeat, bytes)) {
                close_session_if_match(s);
                continue;
            }
            if (s->transport == TransportType::Wifi && s->udp_port > 0 && s->udp_ip_net != 0) {
                send_udp_packet(s, proto::MsgType::Heartbeat, bytes);
            }
        }
        for (int i = 0; i < 15 && running_.load(); ++i) {
            std::this_thread::sleep_for(std::chrono::milliseconds(100));
        }
    }
}

} // namespace nethrlink::desktop
