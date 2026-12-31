#include "net/usb_transport.hpp"

#include <algorithm>
#include <cctype>
#include <cerrno>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <vector>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <winsock2.h>
#include <ws2tcpip.h>
using socklen_t_nl = int;
using native_socket_t = SOCKET;
#define CLOSE_SOCKET(s) closesocket(static_cast<SOCKET>(s))
#define SHUTDOWN_SOCKET(s) ::shutdown(static_cast<SOCKET>(s), SD_BOTH)
#else
#include <arpa/inet.h>
#include <fcntl.h>
#include <netinet/in.h>
#include <netinet/ip.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <sys/socket.h>
#include <unistd.h>
using socklen_t_nl = socklen_t;
using native_socket_t = int;
#define CLOSE_SOCKET(s) ::close(static_cast<int>(s))
#define SHUTDOWN_SOCKET(s) ::shutdown(static_cast<int>(s), SHUT_RDWR)
#endif

namespace nethrlink::desktop {

namespace {

void shutdown_and_close_sock(std::atomic<intptr_t>& sock, std::mutex* send_mtx = nullptr) {
    const intptr_t fd = sock.exchange(-1);
    if (fd >= 0) {
        SHUTDOWN_SOCKET(fd);
        if (send_mtx) {
            std::lock_guard<std::mutex> lk(*send_mtx);
            CLOSE_SOCKET(fd);
        } else {
            CLOSE_SOCKET(fd);
        }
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
    return proto::sanitize_transfer_filename(raw);
}

bool is_path_within_dir(const std::filesystem::path& candidate, const std::filesystem::path& root_dir) {
    std::error_code ec;
    auto canon_root = std::filesystem::weakly_canonical(root_dir, ec);
    if (ec) return false;
    auto canon_cand = std::filesystem::weakly_canonical(candidate, ec);
    if (ec) return false;
    auto root_it = canon_root.begin();
    auto cand_it = canon_cand.begin();
    for (; root_it != canon_root.end(); ++root_it, ++cand_it) {
        if (cand_it == canon_cand.end() || *root_it != *cand_it) {
            return false;
        }
    }
    return true;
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

std::string UsbTransportServer::default_downloads_dir() {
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

UsbTransportServer::~UsbTransportServer() {
    stop();
}

bool UsbTransportServer::start(const UsbTransportCallbacks& callbacks) {
    if (running_.exchange(true)) return true;
    init_sockets_once();
    callbacks_ = callbacks;
    hb_thread_ = std::thread(&UsbTransportServer::heartbeat_loop, this);
    return true;
}

void UsbTransportServer::stop() {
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

    if (hb_thread_.joinable()) hb_thread_.join();
    {
        std::unique_lock<std::mutex> lk(workers_mtx_);
        workers_cv_.wait(lk, [this]() { return active_workers_ == 0; });
    }
}

void UsbTransportServer::begin_worker() {
    std::lock_guard<std::mutex> lk(workers_mtx_);
    ++active_workers_;
}

void UsbTransportServer::end_worker() {
    {
        std::lock_guard<std::mutex> lk(workers_mtx_);
        if (active_workers_ > 0) --active_workers_;
    }
    workers_cv_.notify_all();
}

bool UsbTransportServer::connect_adb_forwarded(const std::string& serial, const std::string& name, uint16_t local_port) {
    init_sockets_once();
    intptr_t sock = static_cast<intptr_t>(::socket(AF_INET, SOCK_STREAM, 0));
    if (sock < 0) return false;
    set_fd_cloexec(sock);

    int nodelay = 1;
    setsockopt(static_cast<native_socket_t>(sock), IPPROTO_TCP, TCP_NODELAY, reinterpret_cast<const char*>(&nodelay), sizeof(nodelay));
    set_low_delay_tos(sock);
    enable_tcp_keepalive(sock);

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
    u_long nonblocking = 1;
    if (ioctlsocket(static_cast<SOCKET>(sock), FIONBIO, &nonblocking) != 0) {
        CLOSE_SOCKET(sock);
        return false;
    }
    int rc = ::connect(static_cast<SOCKET>(sock), reinterpret_cast<sockaddr*>(&addr), sizeof(addr));
    if (rc != 0) {
        int werr = WSAGetLastError();
        if (werr != WSAEWOULDBLOCK && werr != WSAEINPROGRESS) {
            CLOSE_SOCKET(sock);
            return false;
        }
        fd_set wfds;
        fd_set efds;
        FD_ZERO(&wfds);
        FD_ZERO(&efds);
        FD_SET(static_cast<SOCKET>(sock), &wfds);
        FD_SET(static_cast<SOCKET>(sock), &efds);
        timeval tv{};
        tv.tv_sec = 3;
        tv.tv_usec = 0;
        int sel = ::select(0, nullptr, &wfds, &efds, &tv);
        int so_err = 0;
        int slen = sizeof(so_err);
        if (sel <= 0 ||
            !FD_ISSET(static_cast<SOCKET>(sock), &wfds) ||
            ::getsockopt(static_cast<SOCKET>(sock), SOL_SOCKET, SO_ERROR, reinterpret_cast<char*>(&so_err), &slen) != 0 ||
            so_err != 0) {
            CLOSE_SOCKET(sock);
            return false;
        }
    }
    nonblocking = 0;
    ioctlsocket(static_cast<SOCKET>(sock), FIONBIO, &nonblocking);
#endif

    auto session = std::make_shared<PeerSession>();
    session->device_id = "adb:" + serial;
    session->device_name = name;
    session->tcp_sock.store(sock);

    std::shared_ptr<PeerSession> old_session;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(session->device_id);
        if (it != sessions_.end()) {
            old_session = it->second;
        }
        sessions_[session->device_id] = session;
    }
    if (old_session) {
        old_session->disconnect_requested.store(true);
        shutdown_and_close_sock(old_session->tcp_sock, &old_session->send_mtx);
    }

    begin_worker();
    try {
        std::thread([this, session = std::move(session)]() mutable {
            struct WorkerScope {
                UsbTransportServer* srv;
                ~WorkerScope() { srv->end_worker(); }
            } scope{this};
            handle_tcp_client(std::move(session));
        }).detach();
    } catch (...) {
        end_worker();
        {
            std::lock_guard<std::mutex> lk(sessions_mtx_);
            auto it = sessions_.find(session->device_id);
            if (it != sessions_.end() && it->second == session) {
                sessions_.erase(it);
            }
        }
        shutdown_and_close_sock(session->tcp_sock, &session->send_mtx);
        return false;
    }
    return true;
}

void UsbTransportServer::disconnect_device(const std::string& device_id) {
    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end()) return;
        sess = it->second;
    }
    sess->disconnect_requested.store(true);
    send_tcp_packet(sess, proto::MsgType::Disconnect, {});
    close_session(device_id, "Disconnected by user");
}

void UsbTransportServer::disconnect_all() {
    std::vector<std::shared_ptr<PeerSession>> all;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        for (auto& [_, s] : sessions_) all.push_back(s);
        sessions_.clear();
    }
    for (auto& s : all) {
        s->disconnect_requested.store(true);
        send_tcp_packet(s, proto::MsgType::Disconnect, {});
        shutdown_and_close_sock(s->tcp_sock, &s->send_mtx);
    }
}

bool UsbTransportServer::is_device_connected(const std::string& device_id) const {
    if (device_id.empty()) return false;
    std::lock_guard<std::mutex> lk(const_cast<std::mutex&>(sessions_mtx_));
    auto it = sessions_.find(device_id);
    return it != sessions_.end() && it->second->handshake_completed;
}

void UsbTransportServer::send_input_action(const InputAction& action) {
    if (action.target_device_id.empty()) return;

    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(action.target_device_id);
        if (it == sessions_.end() || !it->second->handshake_completed) return;
        sess = it->second;
    }

    switch (action.type) {
        case InputAction::Type::PointerMove: {
            proto::PointerMovePayload p{
                .norm_x = action.norm_x,
                .norm_y = action.norm_y,
                .dx_px = action.dx,
                .dy_px = action.dy,
                .visible = 1,
            };
            send_tcp_packet(sess, proto::MsgType::PointerMove, proto::serialize(p));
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
            const uint8_t flags = static_cast<uint8_t>(
                action.scroll_flags |
                (action.discrete_wheel ? proto::PointerScrollPayload::kFlagDiscreteWheel : 0)
            );
            proto::PointerScrollPayload p{
                .delta_x = action.dx,
                .delta_y = action.dy,
                .norm_x = action.norm_x,
                .norm_y = action.norm_y,
                .flags = flags,
            };
            send_tcp_packet(sess, proto::MsgType::PointerScroll, proto::serialize(p));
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

void UsbTransportServer::send_clipboard(const std::string& device_id, const std::string& text) {
    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end() || !it->second->handshake_completed) return;
        sess = it->second;
    }
    proto::TextPayload tp{.text = text};
    send_tcp_packet(sess, proto::MsgType::ClipboardSync, proto::serialize(tp));
}

void UsbTransportServer::send_cursor_style(const std::string& device_id, const proto::CursorStylePayload& style) {
    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end() || !it->second->handshake_completed) return;
        sess = it->second;
    }
    send_tcp_packet(sess, proto::MsgType::CursorStyle, proto::serialize(style));
}

uint32_t UsbTransportServer::send_file(const std::string& device_id, const std::string& local_path, uint16_t flags) {
    std::error_code ec;
    std::filesystem::path p(local_path);
    auto st = std::filesystem::symlink_status(p, ec);
    if (ec || std::filesystem::is_symlink(st) || !std::filesystem::is_regular_file(st)) {
        return 0;
    }
    uint64_t fsize = std::filesystem::file_size(p, ec);
    if (ec || fsize > proto::kMaxTransferFileBytes) {
        if (callbacks_.on_file_transfer_updated && !ec && fsize > proto::kMaxTransferFileBytes) {
            callbacks_.on_file_transfer_updated(FileTransferStatus{
                .transfer_id = next_transfer_id_.fetch_add(1),
                .device_id = device_id,
                .device_name = device_id,
                .file_name = sanitize_filename(p.filename().string()),
                .local_path = local_path,
                .direction = FileTransferDirection::Outgoing,
                .bytes_transferred = 0,
                .total_bytes = fsize,
                .completed = false,
                .failed = true,
                .message = "Blocked: exceeds 512 MiB limit",
            });
        }
        return 0;
    }
    const std::string safe_out_name = sanitize_filename(p.filename().string());
    const auto safety = proto::classify_transfer_file(safe_out_name, guess_mime_type(safe_out_name));
    if (safety.level == proto::FileSafetyLevel::Blocked) {
        return 0;
    }

    std::shared_ptr<PeerSession> sess;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end() || !it->second->handshake_completed) return 0;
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
            .message = (safety.level == proto::FileSafetyLevel::Warning) ? ("Sending (" + safety.reason + ")...") : "Sending...",
        });
    }

    begin_worker();
    const std::string sending_msg = (safety.level == proto::FileSafetyLevel::Warning)
        ? ("Sending (" + safety.reason + ")...")
        : "Sending...";
    try {
        std::thread([this, sess, tx, flags, sending_msg]() {
            struct WorkerScope {
                UsbTransportServer* srv;
                ~WorkerScope() { srv->end_worker(); }
            } scope{this};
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
                        .message = sending_msg,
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
    } catch (...) {
        end_worker();
        std::lock_guard<std::mutex> lk(transfers_mtx_);
        outgoing_transfers_.erase(tx->transfer_id);
    }

    return tid;
}

void UsbTransportServer::cancel_file_transfer(const std::string& device_id, uint32_t transfer_id, const std::string& reason) {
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
        if (it != sessions_.end() && it->second->handshake_completed) sess = it->second;
    }
    if (sess) {
        proto::FileCancelPayload cp{.transfer_id = transfer_id, .reason = reason};
        send_tcp_packet(sess, proto::MsgType::FileCancel, proto::serialize(cp));
    }
}

bool UsbTransportServer::send_tcp_packet(
    const std::shared_ptr<PeerSession>& session,
    proto::MsgType type,
    std::span<const uint8_t> payload
) {
    std::lock_guard<std::mutex> lk(session->send_mtx);
    const intptr_t sock = session->tcp_sock.load();
    if (sock < 0) return false;
    uint32_t seq = session->tx_seq++;
    uint64_t ts = now_us();
    auto wire = proto::encode_packet(type, seq, ts, payload, 0);
    if (wire.empty()) return false;
    return send_all_tcp(sock, wire);
}

void UsbTransportServer::handle_tcp_client(std::shared_ptr<PeerSession> session) {
    const uint64_t start_us = now_us();
    session->last_heartbeat_us = start_us;
    session->last_rx_us.store(start_us);

    proto::HelloPayload srv_hello{
        .capabilities = 0x1F,
        .device_id = "nethrlink-desktop",
        .device_name = get_hostname_str(),
    };
    if (!send_tcp_packet(session, proto::MsgType::Hello, proto::serialize(srv_hello))) {
        std::string dev_id = session->device_id;
        close_session_if_match(session, "Failed to send Hello (link closed)");
        if (!dev_id.empty() && callbacks_.on_connect_failed) {
            callbacks_.on_connect_failed(dev_id, "Failed to send Hello (link closed)");
        }
        return;
    }

    std::string fail_reason = "Connection closed before handshake";
    std::vector<uint8_t> rx_buf(4096);
    while (running_.load()) {
        const intptr_t cur_sock = session->tcp_sock.load();
        if (cur_sock < 0) {
            fail_reason = session->close_reason.empty()
                ? (session->disconnect_requested.load() ? "Closed locally" : "USB transport socket closed")
                : session->close_reason;
            break;
        }
        if (!wait_readable(cur_sock, session->handshake_completed ? 100 : 250)) {
            if (!running_.load()) {
                fail_reason = "Desktop app stopping";
                break;
            }
            if (!session->handshake_completed) {
                if (now_us() - session->last_heartbeat_us > 4000000ULL && session->last_heartbeat_us > 0) {
                    fail_reason = "Handshake timed out - open NethrLink on Android";
                    break;
                }
            }
            continue;
        }
        int n = ::recv(
            static_cast<native_socket_t>(cur_sock),
            reinterpret_cast<char*>(rx_buf.data()),
            static_cast<int>(rx_buf.size()),
            0
        );
        if (n == 0) {
            fail_reason = session->handshake_completed
                ? "Android closed USB connection (EOF)"
                : "Android closed connection before handshake";
            break;
        }
        if (n < 0) {
#ifndef _WIN32
            if (errno == EINTR) continue;
            fail_reason = session->disconnect_requested.load()
                ? "Closed locally"
                : (std::string("TCP recv error: ") + std::strerror(errno));
#else
            int werr = WSAGetLastError();
            if (werr == WSAEINTR) continue;
            fail_reason = session->disconnect_requested.load()
                ? "Closed locally"
                : ("TCP recv error (WSA " + std::to_string(werr) + ")");
#endif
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
            fail_reason = session->handshake_completed
                ? "Protocol framing error"
                : "Protocol framing error during handshake";
            break;
        }
    }

    const bool did_handshake = session->handshake_completed;
    const std::string dev_id = session->device_id;
    close_session_if_match(session, fail_reason);
    if (!did_handshake && !dev_id.empty() && callbacks_.on_connect_failed) {
        callbacks_.on_connect_failed(dev_id, fail_reason);
    }
}

void UsbTransportServer::process_packet(const std::shared_ptr<PeerSession>& session, const proto::Packet& pkt) {
    switch (pkt.header.msg_type) {
        case proto::MsgType::Hello:
        case proto::MsgType::HelloAck: {
            proto::HelloPayload hp;
            if (proto::deserialize(pkt.payload, hp)) {
                if (!hp.device_name.empty()) session->device_name = hp.device_name;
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
                if (replaced) {
                    replaced->disconnect_requested.store(true);
                    shutdown_and_close_sock(replaced->tcp_sock, &replaced->send_mtx);
                }
                if (callbacks_.on_device_connected) {
                    ManagedDevice dev;
                    dev.id = session->device_id;
                    dev.name = session->device_name;
                    dev.transport = TransportType::UsbAdb;
                    dev.connected = true;
                    dev.status_message = "Connected";
                    callbacks_.on_device_connected(dev);
                }
            }
            break;
        }
        case proto::MsgType::DisplayMetrics: {
            proto::DisplayMetricsPayload dm;
            if (session->handshake_completed && proto::deserialize(pkt.payload, dm)) {
                if (callbacks_.on_metrics_updated) {
                    callbacks_.on_metrics_updated(session->device_id, dm);
                }
            }
            break;
        }
        case proto::MsgType::Heartbeat: {
            proto::HeartbeatPayload hb;
            if (proto::deserialize(pkt.payload, hb)) {
                send_tcp_packet(session, proto::MsgType::HeartbeatAck, proto::serialize(hb));
            }
            break;
        }
        case proto::MsgType::HeartbeatAck: {
            proto::HeartbeatPayload hb;
            if (proto::deserialize(pkt.payload, hb) && hb.send_timestamp_us > 0) {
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
            if (session->handshake_completed && proto::deserialize(pkt.payload, tp)) {
                if (callbacks_.on_remote_clipboard) {
                    callbacks_.on_remote_clipboard(session->device_id, tp.text);
                }
            }
            break;
        }
        case proto::MsgType::CursorStyle: {
            proto::CursorStylePayload cs;
            if (session->handshake_completed && proto::deserialize(pkt.payload, cs)) {
                if (callbacks_.on_cursor_style) {
                    callbacks_.on_cursor_style(session->device_id, cs);
                }
            }
            break;
        }
        case proto::MsgType::FileOffer: {
            proto::FileOfferPayload fo;
            if (session->handshake_completed && proto::deserialize(pkt.payload, fo)) {
                std::string safe = sanitize_filename(fo.file_name);
                if (fo.file_size > proto::kMaxTransferFileBytes) {
                    proto::FileAckPayload ack{
                        .transfer_id = fo.transfer_id,
                        .status = proto::FileAckStatus::Error,
                        .bytes_received = 0,
                        .message = "File exceeds 512 MiB limit",
                    };
                    send_tcp_packet(session, proto::MsgType::FileAck, proto::serialize(ack));
                    if (callbacks_.on_file_transfer_updated) {
                        callbacks_.on_file_transfer_updated(FileTransferStatus{
                            .transfer_id = fo.transfer_id,
                            .device_id = session->device_id,
                            .device_name = session->device_name.empty() ? session->device_id : session->device_name,
                            .file_name = safe,
                            .local_path = "",
                            .direction = FileTransferDirection::Incoming,
                            .bytes_transferred = 0,
                            .total_bytes = fo.file_size,
                            .completed = false,
                            .failed = true,
                            .message = "Rejected: exceeds 512 MiB limit",
                        });
                    }
                    break;
                }
                const auto safety = proto::classify_transfer_file(safe, fo.mime_type);
                if (safety.level == proto::FileSafetyLevel::Blocked) {
                    proto::FileAckPayload ack{
                        .transfer_id = fo.transfer_id,
                        .status = proto::FileAckStatus::Error,
                        .bytes_received = 0,
                        .message = safety.reason,
                    };
                    send_tcp_packet(session, proto::MsgType::FileAck, proto::serialize(ack));
                    break;
                }
                std::filesystem::path dir(default_downloads_dir());
                std::filesystem::path final_p = make_unique_path(dir, safe);
                if (!is_path_within_dir(final_p, dir)) {
                    proto::FileAckPayload ack{
                        .transfer_id = fo.transfer_id,
                        .status = proto::FileAckStatus::Error,
                        .bytes_received = 0,
                        .message = "Blocked invalid destination path",
                    };
                    send_tcp_packet(session, proto::MsgType::FileAck, proto::serialize(ack));
                    break;
                }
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
            if (session->handshake_completed && proto::deserialize(pkt.payload, fc)) {
                std::shared_ptr<IncomingTransfer> inc;
                {
                    std::lock_guard<std::mutex> lk(transfers_mtx_);
                    auto it = incoming_transfers_.find(make_incoming_key(session->device_id, fc.transfer_id));
                    if (it != incoming_transfers_.end()) inc = it->second;
                }
                if (inc && inc->ofs.is_open() && !fc.data.empty()) {
                    if (fc.offset != inc->bytes_received ||
                        fc.data.size() > inc->total_bytes - inc->bytes_received ||
                        inc->bytes_received + fc.data.size() > proto::kMaxTransferFileBytes) {
                        uint64_t key = make_incoming_key(session->device_id, fc.transfer_id);
                        {
                            std::lock_guard<std::mutex> lk(transfers_mtx_);
                            incoming_transfers_.erase(key);
                        }
                        inc->ofs.close();
                        std::error_code ec;
                        std::filesystem::remove(inc->temp_path, ec);
                        proto::FileAckPayload ack{
                            .transfer_id = inc->transfer_id,
                            .status = proto::FileAckStatus::Error,
                            .bytes_received = inc->bytes_received,
                            .message = "Invalid file chunk bounds",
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
                                .message = "Invalid file chunk bounds",
                            });
                        }
                        break;
                    }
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
            if (session->handshake_completed && proto::deserialize(pkt.payload, comp)) {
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
            if (session->handshake_completed && proto::deserialize(pkt.payload, ack)) {
                std::shared_ptr<OutgoingTransfer> tx;
                {
                    std::lock_guard<std::mutex> lk(transfers_mtx_);
                    auto it = outgoing_transfers_.find(ack.transfer_id);
                    if (it != outgoing_transfers_.end() && it->second->device_id == session->device_id) {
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
            if (session->handshake_completed && proto::deserialize(pkt.payload, fc)) {
                uint64_t key = make_incoming_key(session->device_id, fc.transfer_id);
                std::shared_ptr<IncomingTransfer> inc;
                {
                    std::lock_guard<std::mutex> lk(transfers_mtx_);
                    if (auto it = incoming_transfers_.find(key); it != incoming_transfers_.end()) {
                        inc = it->second;
                        incoming_transfers_.erase(it);
                    }
                    if (auto it = outgoing_transfers_.find(fc.transfer_id);
                        it != outgoing_transfers_.end() && it->second->device_id == session->device_id) {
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
            close_session_if_match(session, "Android requested disconnect");
            break;
        }
        default:
            break;
    }
}

void UsbTransportServer::close_session(const std::string& device_id, const std::string& reason) {
    if (device_id.empty()) return;
    std::shared_ptr<PeerSession> removed;
    bool was_active = false;
    {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(device_id);
        if (it == sessions_.end()) return;
        removed = it->second;
        was_active = removed->handshake_completed;
        if (removed->close_reason.empty()) removed->close_reason = reason;
        sessions_.erase(it);
    }
    removed->disconnect_requested.store(true);
    shutdown_and_close_sock(removed->tcp_sock, &removed->send_mtx);
    std::fprintf(stderr, "[NethrLink][USB] Session %s (%s) closed: %s\n",
        device_id.c_str(), removed->device_name.c_str(), reason.c_str());
    if (was_active && callbacks_.on_device_disconnected) {
        callbacks_.on_device_disconnected(device_id, reason);
    }
}

void UsbTransportServer::close_session_if_match(const std::shared_ptr<PeerSession>& session, const std::string& reason) {
    if (!session) return;
    bool was_active = false;
    if (!session->device_id.empty()) {
        std::lock_guard<std::mutex> lk(sessions_mtx_);
        auto it = sessions_.find(session->device_id);
        if (it != sessions_.end() && it->second == session) {
            was_active = session->handshake_completed;
            if (session->close_reason.empty()) session->close_reason = reason;
            sessions_.erase(it);
        }
    }
    shutdown_and_close_sock(session->tcp_sock, &session->send_mtx);
    if (was_active) {
        std::fprintf(stderr, "[NethrLink][USB] Session %s (%s) ended: %s\n",
            session->device_id.c_str(), session->device_name.c_str(), reason.c_str());
        if (callbacks_.on_device_disconnected) {
            callbacks_.on_device_disconnected(session->device_id, reason);
        }
    }
}

void UsbTransportServer::heartbeat_loop() {
    while (running_.load()) {
        std::vector<std::shared_ptr<PeerSession>> snapshot;
        {
            std::lock_guard<std::mutex> lk(sessions_mtx_);
            for (const auto& [_, s] : sessions_) {
                if (s->handshake_completed) snapshot.push_back(s);
            }
        }
        const uint64_t cur_us = now_us();
        proto::HeartbeatPayload hb{.send_timestamp_us = cur_us};
        auto bytes = proto::serialize(hb);
        for (const auto& s : snapshot) {
            const uint64_t last_rx = s->last_rx_us.load();
            if (last_rx > 0 && (cur_us - last_rx) > 12000000ULL) {
                close_session_if_match(s, "Idle heartbeat timeout (>12s without RX)");
                continue;
            }
            if (!send_tcp_packet(s, proto::MsgType::Heartbeat, bytes)) {
                close_session_if_match(s, "Heartbeat write failed (link closed)");
            }
        }
        for (int i = 0; i < 20 && running_.load(); ++i) {
            std::this_thread::sleep_for(std::chrono::milliseconds(100));
        }
    }
}

} // namespace nethrlink::desktop
