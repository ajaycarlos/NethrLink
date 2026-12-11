#pragma once

#include "app_state.hpp"
#include "nethrlink/crypto.hpp"
#include "nethrlink/protocol.hpp"
#include "nethrlink/state_machine.hpp"

#include <atomic>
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

struct NetCallbacks {
    std::function<void(const ManagedDevice& dev)> on_device_connected;
    std::function<void(const std::string& device_id, const std::string& reason)> on_connect_failed;
    std::function<void(const std::string& device_id, const proto::DisplayMetricsPayload& metrics)> on_metrics_updated;
    std::function<void(const std::string& device_id, double rtt_ms)> on_latency_updated;
    std::function<void(const std::string& device_id)> on_device_disconnected;
    std::function<void(const std::string& device_id, const std::string& text)> on_remote_clipboard;
    std::function<void(const FileTransferStatus& status)> on_file_transfer_updated;
};

class NetTransportServer {
public:
    NetTransportServer() = default;
    ~NetTransportServer();

    bool start(const PairingState& pairing, const NetCallbacks& callbacks);
    void stop();

    uint16_t bound_tcp_port() const noexcept { return bound_tcp_port_.load(); }
    uint16_t bound_udp_port() const noexcept { return bound_udp_port_.load(); }
    std::string current_local_ip() const;

    void update_pairing(const PairingState& pairing);

    // Initiate outbound TCP link to an ADB-forwarded local port (127.0.0.1:local_port)
    bool connect_adb_forwarded(const std::string& serial, const std::string& name, uint16_t local_port);

    void disconnect_device(const std::string& device_id);
    void disconnect_all();
    bool is_device_connected(const std::string& device_id) const;

    void send_input_action(const InputAction& action);
    void send_clipboard(const std::string& device_id, const std::string& text);
    uint32_t send_file(const std::string& device_id, const std::string& local_path, uint16_t flags = 0);
    void cancel_file_transfer(const std::string& device_id, uint32_t transfer_id, const std::string& reason = "Cancelled");
    static std::string default_downloads_dir();

    static std::string detect_local_lan_ip();
    static FirewallStatus check_firewall_status(uint16_t tcp_port, uint16_t udp_port);
    static bool try_allow_firewall_ports(uint16_t tcp_port, uint16_t udp_port, std::string& out_message);

private:
    struct PeerSession {
        std::string device_id;
        std::string device_name;
        TransportType transport = TransportType::Wifi;
        intptr_t tcp_sock = -1;
        uint32_t udp_ip_net = 0;
        std::array<uint8_t, 16> udp_ip6{};
        bool udp_is_ipv6 = false;
        uint16_t udp_port = 0;
        bool authenticated = false;
        bool handshake_completed = false;
        bool encryption_active = false;
        crypto::Key256 session_key{};
        std::array<uint8_t, 16> challenge_nonce{};
        proto::FrameDecoder decoder;
        std::atomic<uint32_t> tx_seq{1};
        uint64_t last_heartbeat_us = 0;
        std::atomic<uint64_t> last_rx_us{0};
        std::atomic<uint64_t> last_udp_ack_us{0};
        std::atomic<bool> udp_verified{false};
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

    std::mutex transfers_mtx_;
    std::atomic<uint32_t> next_transfer_id_{1};
    std::map<uint64_t, std::shared_ptr<IncomingTransfer>> incoming_transfers_;
    std::map<uint32_t, std::shared_ptr<OutgoingTransfer>> outgoing_transfers_;

    void accept_loop();
    void udp_loop();
    void discovery_loop();
    void heartbeat_loop();

    void handle_tcp_client(std::shared_ptr<PeerSession> session);
    bool send_tcp_packet(const std::shared_ptr<PeerSession>& session, proto::MsgType type, std::span<const uint8_t> payload);
    bool send_udp_packet(const std::shared_ptr<PeerSession>& session, proto::MsgType type, std::span<const uint8_t> payload);
    void process_packet(const std::shared_ptr<PeerSession>& session, const proto::Packet& pkt);
    void close_session(const std::string& device_id);
    void close_session_if_match(const std::shared_ptr<PeerSession>& session);

    std::atomic<bool> running_{false};
    PairingState pairing_;
    std::mutex pairing_mtx_;
    NetCallbacks callbacks_;

    intptr_t tcp_listen_sock_ = -1;
    intptr_t udp_sock_ = -1;
    intptr_t disc_sock_ = -1;
    std::atomic<uint16_t> bound_tcp_port_{55123};
    std::atomic<uint16_t> bound_udp_port_{55124};
    mutable std::mutex local_ip_mtx_;
    std::string last_detected_ip_;

    std::mutex sessions_mtx_;
    std::map<std::string, std::shared_ptr<PeerSession>> sessions_;

    std::thread accept_thread_;
    std::thread udp_thread_;
    std::thread disc_thread_;
    std::thread hb_thread_;
};

} // namespace nethrlink::desktop
