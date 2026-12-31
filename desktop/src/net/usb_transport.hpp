#pragma once

#include "app_state.hpp"
#include "nethrlink/crypto.hpp"
#include "nethrlink/protocol.hpp"
#include "nethrlink/state_machine.hpp"

#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <fstream>
#include <functional>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace nethrlink::desktop {

struct UsbTransportCallbacks {
    std::function<void(const ManagedDevice& dev)> on_device_connected;
    std::function<void(const std::string& device_id, const std::string& reason)> on_connect_failed;
    std::function<void(const std::string& device_id, const proto::DisplayMetricsPayload& metrics)> on_metrics_updated;
    std::function<void(const std::string& device_id, double rtt_ms)> on_latency_updated;
    std::function<void(const std::string& device_id, const std::string& reason)> on_device_disconnected;
    std::function<void(const std::string& device_id, const std::string& text)> on_remote_clipboard;
    std::function<void(const std::string& device_id, const proto::CursorStylePayload& style)> on_cursor_style;
    std::function<void(const FileTransferStatus& status)> on_file_transfer_updated;
};

class UsbTransportServer {
public:
    UsbTransportServer() = default;
    ~UsbTransportServer();

    bool start(const UsbTransportCallbacks& callbacks);
    void stop();

    // Initiate outbound TCP link to an ADB-forwarded local port (127.0.0.1:local_port).
    bool connect_adb_forwarded(const std::string& serial, const std::string& name, uint16_t local_port);

    void disconnect_device(const std::string& device_id);
    void disconnect_all();
    bool is_device_connected(const std::string& device_id) const;

    void send_input_action(const InputAction& action);
    void send_clipboard(const std::string& device_id, const std::string& text);
    void send_cursor_style(const std::string& device_id, const proto::CursorStylePayload& style);
    uint32_t send_file(const std::string& device_id, const std::string& local_path, uint16_t flags = 0);
    void cancel_file_transfer(const std::string& device_id, uint32_t transfer_id, const std::string& reason = "Cancelled");
    static std::string default_downloads_dir();

private:
    struct PeerSession {
        std::string device_id;
        std::string device_name;
        std::atomic<intptr_t> tcp_sock{-1};
        bool handshake_completed = false;
        std::atomic<bool> disconnect_requested{false};
        std::string close_reason;
        proto::FrameDecoder decoder;
        std::atomic<uint32_t> tx_seq{1};
        uint64_t last_heartbeat_us = 0;
        std::atomic<uint64_t> last_rx_us{0};
        std::mutex send_mtx;
    };

    struct IncomingTransfer {
        uint32_t transfer_id = 0;
        std::string device_id;
        std::string device_name;
        std::string file_name;
        std::string temp_path;
        std::string final_path;
        uint64_t total_bytes = 0;
        uint64_t bytes_received = 0;
        uint16_t flags = 0;
        std::ofstream ofs;
        crypto::Sha256Stream hasher;
    };

    struct OutgoingTransfer {
        uint32_t transfer_id = 0;
        std::string device_id;
        std::string device_name;
        std::string file_name;
        std::string local_path;
        uint64_t total_bytes = 0;
        std::atomic<bool> cancelled{false};
    };

    void heartbeat_loop();
    void handle_tcp_client(std::shared_ptr<PeerSession> session);
    bool send_tcp_packet(const std::shared_ptr<PeerSession>& session, proto::MsgType type, std::span<const uint8_t> payload);
    void process_packet(const std::shared_ptr<PeerSession>& session, const proto::Packet& pkt);
    void close_session(const std::string& device_id, const std::string& reason = "Disconnected");
    void close_session_if_match(const std::shared_ptr<PeerSession>& session, const std::string& reason = "Disconnected");
    void begin_worker();
    void end_worker();

    std::atomic<bool> running_{false};
    UsbTransportCallbacks callbacks_;

    std::mutex transfers_mtx_;
    std::atomic<uint32_t> next_transfer_id_{1};
    std::map<uint64_t, std::shared_ptr<IncomingTransfer>> incoming_transfers_;
    std::map<uint32_t, std::shared_ptr<OutgoingTransfer>> outgoing_transfers_;

    std::mutex sessions_mtx_;
    std::map<std::string, std::shared_ptr<PeerSession>> sessions_;

    std::mutex workers_mtx_;
    std::condition_variable workers_cv_;
    size_t active_workers_ = 0;

    std::thread hb_thread_;
};

} // namespace nethrlink::desktop
