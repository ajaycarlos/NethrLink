#pragma once

#include "nethrlink/types.hpp"

#include <cstdint>
#include <optional>
#include <span>
#include <string>
#include <vector>

namespace nethrlink::proto {

constexpr uint16_t kMagic = 0x4E4C; // "NL"
constexpr uint8_t kProtocolVersion = 1;
constexpr size_t kHeaderSize = 20;
constexpr uint16_t kMaxPayloadSize = 16384;

enum class Flags : uint8_t {
    None   = 0,
    AckReq = 1 << 1,
};

constexpr Flags operator|(Flags a, Flags b) noexcept {
    return static_cast<Flags>(static_cast<uint8_t>(a) | static_cast<uint8_t>(b));
}

constexpr bool has_flag(uint8_t mask, Flags f) noexcept {
    return (mask & static_cast<uint8_t>(f)) != 0;
}

enum class MsgType : uint8_t {
    Hello          = 0x01,
    HelloAck       = 0x02,
    DisplayMetrics = 0x07,
    PointerMove    = 0x10,
    PointerButton  = 0x11,
    PointerScroll  = 0x12,
    KeyEvent       = 0x13,
    TextUtf8       = 0x14,
    ClipboardSync  = 0x15,
    ReleaseAll     = 0x16,
    CursorStyle    = 0x17,
    Heartbeat      = 0x20,
    HeartbeatAck   = 0x21,
    Disconnect     = 0x30,
    FileOffer      = 0x40,
    FileChunk      = 0x41,
    FileComplete   = 0x42,
    FileAck        = 0x43,
    FileCancel     = 0x44,
};

struct Header {
    uint16_t magic = kMagic;
    uint8_t version = kProtocolVersion;
    uint8_t flags = 0;
    MsgType msg_type = MsgType::Heartbeat;
    uint8_t reserved = 0;
    uint16_t payload_len = 0;
    uint32_t seq = 0;
    uint64_t timestamp_us = 0;
};

struct Packet {
    Header header;
    std::vector<uint8_t> payload;
};

struct HelloPayload {
    uint32_t capabilities = 0; // bit 0: pointer, bit 1: keyboard, bit 2: clipboard, bit 3: adb_input
    std::string device_id;
    std::string device_name;
};

struct DisplayMetricsPayload {
    uint16_t width_px = 1080;
    uint16_t height_px = 2400;
    uint16_t density_dpi = 420;
    uint16_t orientation = 0; // 0, 90, 180, 270
    uint8_t battery_pct = 100;
    uint8_t active = 1;
};

struct PointerMovePayload {
    // Normalized [0..65535] coordinates across oriented Android display
    uint16_t norm_x = 0;
    uint16_t norm_y = 0;
    int16_t dx_px = 0;
    int16_t dy_px = 0;
    uint8_t visible = 1;
};

struct PointerButtonPayload {
    MouseButton button = MouseButton::Left;
    uint8_t pressed = 1; // 1 = down, 0 = up
    uint16_t norm_x = 0;
    uint16_t norm_y = 0;
};

struct PointerScrollPayload {
    // Canonical viewport-scroll sign convention (120 = 1 wheel notch):
    // - delta_x < 0: scroll/swipe viewport left (pan content right); delta_x > 0: scroll viewport right (pan content left).
    // - delta_y > 0: scroll viewport up / wheel up (pan content down); delta_y < 0: scroll viewport down / wheel down (pan content up).
    static constexpr uint8_t kFlagDiscreteWheel = 0x01;
    static constexpr uint8_t kFlagPinchZoom     = 0x02;
    static constexpr uint8_t kFlagTwoFinger     = 0x04;

    int16_t delta_x = 0;
    int16_t delta_y = 0;
    uint16_t norm_x = 0;
    uint16_t norm_y = 0;
    uint8_t flags = 0;
};

struct KeyEventPayload {
    uint16_t key_code = 0; // KeyCode
    uint8_t pressed = 1;   // 1 = down, 0 = up
    uint8_t modifiers = 0; // Modifiers bitmask
    uint32_t unicode_cp = 0;
};

constexpr uint32_t kDefaultCursorFillArgb   = 0xFFFFFFFFu;
constexpr uint32_t kDefaultCursorBorderArgb = 0xFF000000u;
constexpr uint64_t kMaxTransferFileBytes    = 512ULL * 1024ULL * 1024ULL; // 512 MiB cap

enum class FileCollisionPolicy : uint8_t {
    Rename = 0,
    Skip   = 1,
};

enum class FileSafetyLevel : uint8_t {
    Safe    = 0,
    Warning = 1,
    Blocked = 2,
};

struct FileSafetyCheck {
    FileSafetyLevel level = FileSafetyLevel::Safe;
    std::string reason;
};

struct CursorStylePayload {
    uint32_t fill_argb = kDefaultCursorFillArgb;
    uint32_t border_argb = kDefaultCursorBorderArgb;
    uint64_t revision = 0; // monotonic wall-clock ms
    std::string origin_id; // deterministic tie-breaker
    std::string scope = "global"; // "global" or specific device_id
};

// Pure last-writer-wins check with deterministic origin tie-break and scope filtering.
bool cursor_style_should_apply(
    const CursorStylePayload& current,
    const CursorStylePayload& incoming,
    const std::string& local_device_id = ""
) noexcept;

// Pure MIME / extension safety check for file copy-paste and transfers.
FileSafetyCheck classify_transfer_file(const std::string& file_name, const std::string& mime_type);

// Returns sanitized base filename, rejecting traversal/control/reserved Windows device names.
std::string sanitize_transfer_filename(const std::string& raw);

struct TextPayload {
    std::string text;
};

struct HeartbeatPayload {
    uint64_t send_timestamp_us = 0;
};

enum class FileAckStatus : uint8_t {
    Accepted  = 0,
    Progress  = 1,
    Completed = 2,
    Error     = 3,
    Cancelled = 4,
};

struct FileOfferPayload {
    uint32_t transfer_id = 0;
    uint64_t file_size = 0;
    uint32_t chunk_size = 8192;
    uint16_t flags = 0;
    std::string file_name;
    std::string mime_type;
};

struct FileChunkPayload {
    uint32_t transfer_id = 0;
    uint64_t offset = 0;
    std::vector<uint8_t> data;
};

struct FileCompletePayload {
    uint32_t transfer_id = 0;
    uint64_t total_bytes = 0;
    std::vector<uint8_t> sha256; // 32 bytes
};

struct FileAckPayload {
    uint32_t transfer_id = 0;
    FileAckStatus status = FileAckStatus::Accepted;
    uint64_t bytes_received = 0;
    std::string message;
};

struct FileCancelPayload {
    uint32_t transfer_id = 0;
    std::string reason;
};

// Encode header + payload into big-endian wire bytes.
std::vector<uint8_t> encode_packet(
    MsgType type,
    uint32_t seq,
    uint64_t timestamp_us,
    std::span<const uint8_t> payload = {},
    uint8_t flags = 0
);

// Decode a single complete packet from buffer. Returns bytes consumed on success, 0 if incomplete, or std::nullopt on malformed header.
std::optional<size_t> try_decode_packet(std::span<const uint8_t> data, Packet& out_packet);

// Payload serializers / deserializers
std::vector<uint8_t> serialize(const HelloPayload& p);
bool deserialize(std::span<const uint8_t> data, HelloPayload& out);

std::vector<uint8_t> serialize(const DisplayMetricsPayload& p);
bool deserialize(std::span<const uint8_t> data, DisplayMetricsPayload& out);

std::vector<uint8_t> serialize(const PointerMovePayload& p);
bool deserialize(std::span<const uint8_t> data, PointerMovePayload& out);

std::vector<uint8_t> serialize(const PointerButtonPayload& p);
bool deserialize(std::span<const uint8_t> data, PointerButtonPayload& out);

std::vector<uint8_t> serialize(const PointerScrollPayload& p);
bool deserialize(std::span<const uint8_t> data, PointerScrollPayload& out);

std::vector<uint8_t> serialize(const KeyEventPayload& p);
bool deserialize(std::span<const uint8_t> data, KeyEventPayload& out);

std::vector<uint8_t> serialize(const TextPayload& p);
bool deserialize(std::span<const uint8_t> data, TextPayload& out);

std::vector<uint8_t> serialize(const CursorStylePayload& p);
bool deserialize(std::span<const uint8_t> data, CursorStylePayload& out);

std::vector<uint8_t> serialize(const HeartbeatPayload& p);
bool deserialize(std::span<const uint8_t> data, HeartbeatPayload& out);

std::vector<uint8_t> serialize(const FileOfferPayload& p);
bool deserialize(std::span<const uint8_t> data, FileOfferPayload& out);

std::vector<uint8_t> serialize(const FileChunkPayload& p);
bool deserialize(std::span<const uint8_t> data, FileChunkPayload& out);

std::vector<uint8_t> serialize(const FileCompletePayload& p);
bool deserialize(std::span<const uint8_t> data, FileCompletePayload& out);

std::vector<uint8_t> serialize(const FileAckPayload& p);
bool deserialize(std::span<const uint8_t> data, FileAckPayload& out);

std::vector<uint8_t> serialize(const FileCancelPayload& p);
bool deserialize(std::span<const uint8_t> data, FileCancelPayload& out);

// Streaming TCP frame accumulator
class FrameDecoder {
public:
    void push_bytes(std::span<const uint8_t> bytes);
    bool next_packet(Packet& out_packet, bool& protocol_error);
    void clear();

private:
    std::vector<uint8_t> buffer_;
};

} // namespace nethrlink::proto
