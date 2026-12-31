#include "nethrlink/protocol.hpp"

#include <algorithm>
#include <cctype>
#include <cstring>

namespace nethrlink::proto {

namespace {

void write_u8(std::vector<uint8_t>& buf, uint8_t v) {
    buf.push_back(v);
}

void write_u16(std::vector<uint8_t>& buf, uint16_t v) {
    buf.push_back(static_cast<uint8_t>((v >> 8) & 0xff));
    buf.push_back(static_cast<uint8_t>(v & 0xff));
}

void write_i16(std::vector<uint8_t>& buf, int16_t v) {
    write_u16(buf, static_cast<uint16_t>(v));
}

void write_u32(std::vector<uint8_t>& buf, uint32_t v) {
    buf.push_back(static_cast<uint8_t>((v >> 24) & 0xff));
    buf.push_back(static_cast<uint8_t>((v >> 16) & 0xff));
    buf.push_back(static_cast<uint8_t>((v >> 8) & 0xff));
    buf.push_back(static_cast<uint8_t>(v & 0xff));
}

void write_u64(std::vector<uint8_t>& buf, uint64_t v) {
    for (int i = 7; i >= 0; --i) {
        buf.push_back(static_cast<uint8_t>((v >> (i * 8)) & 0xff));
    }
}

void write_str16(std::vector<uint8_t>& buf, const std::string& s) {
    size_t len = std::min<size_t>(s.size(), 4096);
    if (s.size() > 4096) {
        while (len > 0 && (static_cast<uint8_t>(s[len]) & 0xC0) == 0x80) {
            --len;
        }
    }
    const uint16_t ulen = static_cast<uint16_t>(len);
    write_u16(buf, ulen);
    buf.insert(buf.end(), s.begin(), s.begin() + ulen);
}

struct Reader {
    std::span<const uint8_t> data;
    size_t pos = 0;

    bool has(size_t n) const noexcept { return pos <= data.size() && n <= data.size() - pos; }

    bool read_u8(uint8_t& out) noexcept {
        if (!has(1)) return false;
        out = data[pos++];
        return true;
    }

    bool read_u16(uint16_t& out) noexcept {
        if (!has(2)) return false;
        out = static_cast<uint16_t>((data[pos] << 8) | data[pos + 1]);
        pos += 2;
        return true;
    }

    bool read_i16(int16_t& out) noexcept {
        uint16_t u = 0;
        if (!read_u16(u)) return false;
        out = static_cast<int16_t>(u);
        return true;
    }

    bool read_u32(uint32_t& out) noexcept {
        if (!has(4)) return false;
        out = (static_cast<uint32_t>(data[pos]) << 24) |
              (static_cast<uint32_t>(data[pos + 1]) << 16) |
              (static_cast<uint32_t>(data[pos + 2]) << 8) |
              static_cast<uint32_t>(data[pos + 3]);
        pos += 4;
        return true;
    }

    bool read_u64(uint64_t& out) noexcept {
        if (!has(8)) return false;
        uint64_t v = 0;
        for (int i = 0; i < 8; ++i) {
            v = (v << 8) | data[pos + i];
        }
        pos += 8;
        out = v;
        return true;
    }

    bool read_str16(std::string& out) {
        uint16_t len = 0;
        if (!read_u16(len) || !has(len)) return false;
        out.assign(reinterpret_cast<const char*>(data.data() + pos), len);
        pos += len;
        return true;
    }
};

} // namespace

std::vector<uint8_t> encode_packet(
    MsgType type,
    uint32_t seq,
    uint64_t timestamp_us,
    std::span<const uint8_t> payload,
    uint8_t flags
) {
    if (payload.size() > kMaxPayloadSize) {
        return {};
    }
    std::vector<uint8_t> out;
    out.reserve(kHeaderSize + payload.size());
    write_u16(out, kMagic);
    write_u8(out, kProtocolVersion);
    write_u8(out, flags);
    write_u8(out, static_cast<uint8_t>(type));
    write_u8(out, 0);
    write_u16(out, static_cast<uint16_t>(payload.size()));
    write_u32(out, seq);
    write_u64(out, timestamp_us);
    out.insert(out.end(), payload.begin(), payload.end());
    return out;
}

std::optional<size_t> try_decode_packet(std::span<const uint8_t> data, Packet& out_packet) {
    if (data.size() < kHeaderSize) {
        return 0;
    }

    Reader r{data};
    uint16_t magic = 0;
    uint8_t ver = 0;
    uint8_t flags = 0;
    uint8_t type_raw = 0;
    uint8_t reserved = 0;
    uint16_t payload_len = 0;
    uint32_t seq = 0;
    uint64_t ts = 0;

    r.read_u16(magic);
    r.read_u8(ver);
    r.read_u8(flags);
    r.read_u8(type_raw);
    r.read_u8(reserved);
    r.read_u16(payload_len);
    r.read_u32(seq);
    r.read_u64(ts);

    if (magic != kMagic || ver != kProtocolVersion || payload_len > kMaxPayloadSize) {
        return std::nullopt;
    }
    if (data.size() < kHeaderSize + payload_len) {
        return 0;
    }

    out_packet.header = Header{
        .magic = magic,
        .version = ver,
        .flags = flags,
        .msg_type = static_cast<MsgType>(type_raw),
        .reserved = reserved,
        .payload_len = payload_len,
        .seq = seq,
        .timestamp_us = ts,
    };
    out_packet.payload.assign(
        data.begin() + kHeaderSize,
        data.begin() + kHeaderSize + payload_len
    );
    return kHeaderSize + payload_len;
}

std::vector<uint8_t> serialize(const HelloPayload& p) {
    std::vector<uint8_t> out;
    write_u32(out, p.capabilities);
    write_str16(out, p.device_id);
    write_str16(out, p.device_name);
    return out;
}

bool deserialize(std::span<const uint8_t> data, HelloPayload& out) {
    Reader r{data};
    return r.read_u32(out.capabilities) &&
           r.read_str16(out.device_id) &&
           r.read_str16(out.device_name);
}

std::vector<uint8_t> serialize(const DisplayMetricsPayload& p) {
    std::vector<uint8_t> out;
    write_u16(out, p.width_px);
    write_u16(out, p.height_px);
    write_u16(out, p.density_dpi);
    write_u16(out, p.orientation);
    write_u8(out, p.battery_pct);
    write_u8(out, p.active);
    return out;
}

bool deserialize(std::span<const uint8_t> data, DisplayMetricsPayload& out) {
    Reader r{data};
    return r.read_u16(out.width_px) &&
           r.read_u16(out.height_px) &&
           r.read_u16(out.density_dpi) &&
           r.read_u16(out.orientation) &&
           r.read_u8(out.battery_pct) &&
           r.read_u8(out.active);
}

std::vector<uint8_t> serialize(const PointerMovePayload& p) {
    std::vector<uint8_t> out;
    write_u16(out, p.norm_x);
    write_u16(out, p.norm_y);
    write_i16(out, p.dx_px);
    write_i16(out, p.dy_px);
    write_u8(out, p.visible);
    return out;
}

bool deserialize(std::span<const uint8_t> data, PointerMovePayload& out) {
    Reader r{data};
    return r.read_u16(out.norm_x) &&
           r.read_u16(out.norm_y) &&
           r.read_i16(out.dx_px) &&
           r.read_i16(out.dy_px) &&
           r.read_u8(out.visible);
}

std::vector<uint8_t> serialize(const PointerButtonPayload& p) {
    std::vector<uint8_t> out;
    write_u8(out, static_cast<uint8_t>(p.button));
    write_u8(out, p.pressed);
    write_u16(out, p.norm_x);
    write_u16(out, p.norm_y);
    return out;
}

bool deserialize(std::span<const uint8_t> data, PointerButtonPayload& out) {
    Reader r{data};
    uint8_t b = 0;
    if (!r.read_u8(b) || !r.read_u8(out.pressed) || !r.read_u16(out.norm_x) || !r.read_u16(out.norm_y)) {
        return false;
    }
    out.button = static_cast<MouseButton>(b);
    return true;
}

std::vector<uint8_t> serialize(const PointerScrollPayload& p) {
    std::vector<uint8_t> out;
    write_i16(out, p.delta_x);
    write_i16(out, p.delta_y);
    write_u16(out, p.norm_x);
    write_u16(out, p.norm_y);
    write_u8(out, p.flags);
    return out;
}

bool deserialize(std::span<const uint8_t> data, PointerScrollPayload& out) {
    Reader r{data};
    if (!r.read_i16(out.delta_x) ||
        !r.read_i16(out.delta_y) ||
        !r.read_u16(out.norm_x) ||
        !r.read_u16(out.norm_y)) {
        return false;
    }
    if (!r.read_u8(out.flags)) {
        out.flags = 0;
    }
    return true;
}

std::vector<uint8_t> serialize(const KeyEventPayload& p) {
    std::vector<uint8_t> out;
    write_u16(out, p.key_code);
    write_u8(out, p.pressed);
    write_u8(out, p.modifiers);
    write_u32(out, p.unicode_cp);
    return out;
}

bool deserialize(std::span<const uint8_t> data, KeyEventPayload& out) {
    Reader r{data};
    return r.read_u16(out.key_code) &&
           r.read_u8(out.pressed) &&
           r.read_u8(out.modifiers) &&
           r.read_u32(out.unicode_cp);
}

std::vector<uint8_t> serialize(const TextPayload& p) {
    std::vector<uint8_t> out;
    write_str16(out, p.text);
    return out;
}

bool deserialize(std::span<const uint8_t> data, TextPayload& out) {
    Reader r{data};
    return r.read_str16(out.text);
}

std::vector<uint8_t> serialize(const CursorStylePayload& p) {
    std::vector<uint8_t> out;
    write_u32(out, p.fill_argb);
    write_u32(out, p.border_argb);
    write_u64(out, p.revision);
    write_str16(out, p.origin_id);
    write_str16(out, p.scope.empty() ? "global" : p.scope);
    return out;
}

bool deserialize(std::span<const uint8_t> data, CursorStylePayload& out) {
    Reader r{data};
    if (!r.read_u32(out.fill_argb) || !r.read_u32(out.border_argb) || !r.read_u64(out.revision)) {
        return false;
    }
    if (!r.read_str16(out.origin_id)) return false;
    if (!r.read_str16(out.scope)) return false;
    if (out.scope.empty()) out.scope = "global";
    return true;
}

bool cursor_style_should_apply(
    const CursorStylePayload& current,
    const CursorStylePayload& incoming,
    const std::string& local_device_id
) noexcept {
    const bool scope_matches = incoming.scope.empty() ||
        incoming.scope == "global" ||
        (!local_device_id.empty() && incoming.scope == local_device_id);
    if (!scope_matches) return false;
    if (incoming.revision > current.revision) return true;
    if (incoming.revision < current.revision) return false;
    return incoming.origin_id > current.origin_id;
}

std::string sanitize_transfer_filename(const std::string& raw) {
    size_t slash = raw.find_last_of("/\\");
    std::string base = (slash == std::string::npos) ? raw : raw.substr(slash + 1);
    std::string out;
    out.reserve(base.size());
    for (unsigned char c : base) {
        if (c < 0x20 || c == 0x7F || c == '/' || c == '\\' || c == ':' || c == '*' ||
            c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
            out.push_back('_');
        } else {
            out.push_back(static_cast<char>(c));
        }
    }
    while (!out.empty() && (out.back() == ' ' || out.back() == '.')) {
        out.pop_back();
    }
    if (out.empty() || out == "." || out == "..") {
        return "nethrlink_file";
    }
    // Guard reserved Windows device names (CON, PRN, AUX, NUL, COM1..9, LPT1..9)
    std::string stem = out;
    auto dot = stem.find('.');
    if (dot != std::string::npos) stem.resize(dot);
    std::string upper;
    upper.reserve(stem.size());
    for (unsigned char c : stem) upper.push_back(static_cast<char>(std::toupper(c)));
    if (upper == "CON" || upper == "PRN" || upper == "AUX" || upper == "NUL" ||
        ((upper.size() == 4) && (upper.rfind("COM", 0) == 0 || upper.rfind("LPT", 0) == 0) &&
         upper[3] >= '1' && upper[3] <= '9')) {
        out = "_" + out;
    }
    if (out.size() > 180) {
        auto ext_pos = out.find_last_of('.');
        if (ext_pos != std::string::npos && out.size() - ext_pos <= 16) {
            std::string ext = out.substr(ext_pos);
            out = out.substr(0, 180 - ext.size()) + ext;
        } else {
            out.resize(180);
        }
    }
    return out;
}

FileSafetyCheck classify_transfer_file(const std::string& file_name, const std::string& mime_type) {
    if (file_name.empty()) {
        return {FileSafetyLevel::Blocked, "Empty file name"};
    }
    if (file_name.find('\0') != std::string::npos) {
        return {FileSafetyLevel::Blocked, "Invalid character in file name"};
    }
    std::string ext;
    auto dot = file_name.find_last_of('.');
    if (dot != std::string::npos) {
        ext = file_name.substr(dot);
        for (auto& c : ext) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    std::string lower_mime = mime_type;
    for (auto& c : lower_mime) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));

    constexpr const char* kWarnExts[] = {
        ".exe", ".msi", ".bat", ".cmd", ".ps1", ".sh", ".vbs", ".js",
        ".jar", ".apk", ".scr", ".com", ".dmg", ".deb", ".rpm", ".appimage"
    };
    for (const char* w : kWarnExts) {
        if (ext == w) {
            return {FileSafetyLevel::Warning, std::string("Warning: executable/script file (") + ext + ")"};
        }
    }
    if (lower_mime.find("executable") != std::string::npos ||
        lower_mime.find("x-msdownload") != std::string::npos ||
        lower_mime.find("android.package-archive") != std::string::npos ||
        lower_mime.find("x-sh") != std::string::npos) {
        return {FileSafetyLevel::Warning, "Warning: executable MIME type (" + lower_mime + ")"};
    }
    return {FileSafetyLevel::Safe, ""};
}

std::vector<uint8_t> serialize(const HeartbeatPayload& p) {
    std::vector<uint8_t> out;
    write_u64(out, p.send_timestamp_us);
    return out;
}

bool deserialize(std::span<const uint8_t> data, HeartbeatPayload& out) {
    Reader r{data};
    return r.read_u64(out.send_timestamp_us);
}

std::vector<uint8_t> serialize(const FileOfferPayload& p) {
    std::vector<uint8_t> out;
    write_u32(out, p.transfer_id);
    write_u64(out, p.file_size);
    write_u32(out, p.chunk_size);
    write_u16(out, p.flags);
    write_str16(out, p.file_name);
    write_str16(out, p.mime_type);
    return out;
}

bool deserialize(std::span<const uint8_t> data, FileOfferPayload& out) {
    Reader r{data};
    return r.read_u32(out.transfer_id) &&
           r.read_u64(out.file_size) &&
           r.read_u32(out.chunk_size) &&
           r.read_u16(out.flags) &&
           r.read_str16(out.file_name) &&
           r.read_str16(out.mime_type);
}

std::vector<uint8_t> serialize(const FileChunkPayload& p) {
    std::vector<uint8_t> out;
    write_u32(out, p.transfer_id);
    write_u64(out, p.offset);
    uint16_t len = static_cast<uint16_t>(std::min<size_t>(p.data.size(), kMaxPayloadSize - 16));
    write_u16(out, len);
    out.insert(out.end(), p.data.begin(), p.data.begin() + len);
    return out;
}

bool deserialize(std::span<const uint8_t> data, FileChunkPayload& out) {
    Reader r{data};
    uint16_t len = 0;
    if (!r.read_u32(out.transfer_id) || !r.read_u64(out.offset) || !r.read_u16(len) || !r.has(len)) {
        return false;
    }
    out.data.assign(data.begin() + r.pos, data.begin() + r.pos + len);
    return true;
}

std::vector<uint8_t> serialize(const FileCompletePayload& p) {
    std::vector<uint8_t> out;
    write_u32(out, p.transfer_id);
    write_u64(out, p.total_bytes);
    uint16_t len = static_cast<uint16_t>(std::min<size_t>(p.sha256.size(), 64));
    write_u16(out, len);
    out.insert(out.end(), p.sha256.begin(), p.sha256.begin() + len);
    return out;
}

bool deserialize(std::span<const uint8_t> data, FileCompletePayload& out) {
    Reader r{data};
    uint16_t len = 0;
    if (!r.read_u32(out.transfer_id) || !r.read_u64(out.total_bytes) || !r.read_u16(len) || !r.has(len)) {
        return false;
    }
    out.sha256.assign(data.begin() + r.pos, data.begin() + r.pos + len);
    return true;
}

std::vector<uint8_t> serialize(const FileAckPayload& p) {
    std::vector<uint8_t> out;
    write_u32(out, p.transfer_id);
    write_u8(out, static_cast<uint8_t>(p.status));
    write_u64(out, p.bytes_received);
    write_str16(out, p.message);
    return out;
}

bool deserialize(std::span<const uint8_t> data, FileAckPayload& out) {
    Reader r{data};
    uint8_t st = 0;
    if (!r.read_u32(out.transfer_id) || !r.read_u8(st) || !r.read_u64(out.bytes_received) || !r.read_str16(out.message)) {
        return false;
    }
    out.status = static_cast<FileAckStatus>(st);
    return true;
}

std::vector<uint8_t> serialize(const FileCancelPayload& p) {
    std::vector<uint8_t> out;
    write_u32(out, p.transfer_id);
    write_str16(out, p.reason);
    return out;
}

bool deserialize(std::span<const uint8_t> data, FileCancelPayload& out) {
    Reader r{data};
    return r.read_u32(out.transfer_id) && r.read_str16(out.reason);
}

void FrameDecoder::push_bytes(std::span<const uint8_t> bytes) {
    buffer_.insert(buffer_.end(), bytes.begin(), bytes.end());
}

bool FrameDecoder::next_packet(Packet& out_packet, bool& protocol_error) {
    protocol_error = false;
    auto res = try_decode_packet(buffer_, out_packet);
    if (!res.has_value()) {
        protocol_error = true;
        buffer_.clear();
        return false;
    }
    if (*res == 0) {
        return false;
    }
    buffer_.erase(buffer_.begin(), buffer_.begin() + static_cast<ptrdiff_t>(*res));
    return true;
}

void FrameDecoder::clear() {
    buffer_.clear();
}

} // namespace nethrlink::proto
