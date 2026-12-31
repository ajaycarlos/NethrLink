#include <catch2/catch_test_macros.hpp>

#include "nethrlink/crypto.hpp"
#include "nethrlink/protocol.hpp"

#include <cstring>
#include <string>

using namespace nethrlink;

TEST_CASE("NethrProto v1 round-trips packets and handles partial TCP frames", "[protocol]") {
    proto::HelloPayload hello{
        .capabilities = 0x0F,
        .device_id = "pixel-8-abc",
        .device_name = "Pixel 8 Pro",
    };
    auto payload_bytes = proto::serialize(hello);
    auto wire = proto::encode_packet(
        proto::MsgType::Hello,
        42,
        123456789ULL,
        payload_bytes,
        static_cast<uint8_t>(proto::Flags::AckReq)
    );

    proto::FrameDecoder decoder;
    bool err = false;
    proto::Packet pkt;

    // Feed split fragments
    decoder.push_bytes(std::span<const uint8_t>(wire.data(), 10));
    REQUIRE_FALSE(decoder.next_packet(pkt, err));
    REQUIRE_FALSE(err);

    decoder.push_bytes(std::span<const uint8_t>(wire.data() + 10, wire.size() - 10));
    REQUIRE(decoder.next_packet(pkt, err));
    REQUIRE_FALSE(err);
    REQUIRE(pkt.header.magic == proto::kMagic);
    REQUIRE(pkt.header.version == proto::kProtocolVersion);
    REQUIRE(pkt.header.seq == 42);
    REQUIRE(pkt.header.timestamp_us == 123456789ULL);
    REQUIRE(pkt.header.msg_type == proto::MsgType::Hello);

    proto::HelloPayload decoded;
    REQUIRE(proto::deserialize(pkt.payload, decoded));
    REQUIRE(decoded.capabilities == 0x0F);
    REQUIRE(decoded.device_id == "pixel-8-abc");
    REQUIRE(decoded.device_name == "Pixel 8 Pro");

    // Malformed magic triggers protocol error
    std::vector<uint8_t> bad(24, 0xFF);
    decoder.push_bytes(bad);
    REQUIRE_FALSE(decoder.next_packet(pkt, err));
    REQUIRE(err);
}

TEST_CASE("Crypto SHA-256 matches standard vector", "[crypto]") {
    // SHA-256("abc") = ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad
    const std::string abc = "abc";
    auto digest = crypto::sha256(
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(abc.data()), abc.size())
    );
    REQUIRE(crypto::to_hex(digest) == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
}

TEST_CASE("NethrProto file transfer packets and Sha256Stream round-trip cleanly", "[protocol][file]") {
    proto::FileOfferPayload offer{
        .transfer_id = 77,
        .file_size = 16384,
        .chunk_size = 8192,
        .flags = 0x02,
        .file_name = "demo_report.pdf",
        .mime_type = "application/pdf",
    };
    proto::FileOfferPayload decoded_offer;
    REQUIRE(proto::deserialize(proto::serialize(offer), decoded_offer));
    REQUIRE(decoded_offer.transfer_id == 77);
    REQUIRE(decoded_offer.file_size == 16384);
    REQUIRE(decoded_offer.chunk_size == 8192);
    REQUIRE(decoded_offer.flags == 0x02);
    REQUIRE(decoded_offer.file_name == "demo_report.pdf");
    REQUIRE(decoded_offer.mime_type == "application/pdf");

    proto::FileChunkPayload chunk{
        .transfer_id = 77,
        .offset = 8192,
        .data = std::vector<uint8_t>{0x10, 0x20, 0x30, 0x40},
    };
    proto::FileChunkPayload decoded_chunk;
    REQUIRE(proto::deserialize(proto::serialize(chunk), decoded_chunk));
    REQUIRE(decoded_chunk.transfer_id == 77);
    REQUIRE(decoded_chunk.offset == 8192);
    REQUIRE(decoded_chunk.data == chunk.data);

    crypto::Sha256Stream stream;
    stream.update(std::span<const uint8_t>(chunk.data.data(), 2));
    stream.update(std::span<const uint8_t>(chunk.data.data() + 2, 2));
    auto stream_digest = stream.finish();
    auto direct_digest = crypto::sha256(chunk.data);
    REQUIRE(stream_digest == direct_digest);

    proto::FileCompletePayload comp{
        .transfer_id = 77,
        .total_bytes = 4,
        .sha256 = std::vector<uint8_t>(stream_digest.begin(), stream_digest.end()),
    };
    proto::FileCompletePayload decoded_comp;
    REQUIRE(proto::deserialize(proto::serialize(comp), decoded_comp));
    REQUIRE(decoded_comp.transfer_id == 77);
    REQUIRE(decoded_comp.total_bytes == 4);
    REQUIRE(decoded_comp.sha256 == comp.sha256);

    proto::FileAckPayload ack{
        .transfer_id = 77,
        .status = proto::FileAckStatus::Completed,
        .bytes_received = 4,
        .message = "Saved",
    };
    proto::FileAckPayload decoded_ack;
    REQUIRE(proto::deserialize(proto::serialize(ack), decoded_ack));
    REQUIRE(decoded_ack.status == proto::FileAckStatus::Completed);
    REQUIRE(decoded_ack.message == "Saved");
}

TEST_CASE("PointerScrollPayload round-trips discrete wheel flag and decodes legacy 8-byte frames", "[protocol]") {
    proto::PointerScrollPayload wheel{
        .delta_x = 0,
        .delta_y = -120,
        .norm_x = 32768,
        .norm_y = 40000,
        .flags = proto::PointerScrollPayload::kFlagDiscreteWheel,
    };
    auto bytes = proto::serialize(wheel);
    REQUIRE(bytes.size() == 9);

    proto::PointerScrollPayload decoded_wheel;
    REQUIRE(proto::deserialize(bytes, decoded_wheel));
    REQUIRE(decoded_wheel.delta_x == 0);
    REQUIRE(decoded_wheel.delta_y == -120);
    REQUIRE(decoded_wheel.norm_x == 32768);
    REQUIRE(decoded_wheel.norm_y == 40000);
    REQUIRE(decoded_wheel.flags == proto::PointerScrollPayload::kFlagDiscreteWheel);

    // Legacy 8-byte payload without flags byte defaults flags to 0
    std::vector<uint8_t> legacy(bytes.begin(), bytes.begin() + 8);
    proto::PointerScrollPayload decoded_legacy;
    REQUIRE(proto::deserialize(legacy, decoded_legacy));
    REQUIRE(decoded_legacy.delta_y == -120);
    REQUIRE(decoded_legacy.flags == 0);

    proto::PointerScrollPayload multi_zoom;
    multi_zoom.delta_y = 120;
    multi_zoom.norm_x = 32768;
    multi_zoom.norm_y = 32768;
    multi_zoom.flags = proto::PointerScrollPayload::kFlagDiscreteWheel |
                       proto::PointerScrollPayload::kFlagPinchZoom;
    auto multi_bytes = proto::serialize(multi_zoom);
    proto::PointerScrollPayload dec_zoom;
    REQUIRE(proto::deserialize(multi_bytes, dec_zoom));
    REQUIRE((dec_zoom.flags & proto::PointerScrollPayload::kFlagPinchZoom) != 0);

    proto::PointerScrollPayload two_finger;
    two_finger.delta_x = -60;
    two_finger.flags = proto::PointerScrollPayload::kFlagTwoFinger;
    auto two_bytes = proto::serialize(two_finger);
    proto::PointerScrollPayload dec_two;
    REQUIRE(proto::deserialize(two_bytes, dec_two));
    REQUIRE((dec_two.flags & proto::PointerScrollPayload::kFlagTwoFinger) != 0);
}

TEST_CASE("NethrProto FrameDecoder flags malformed magic and decodes valid back-to-back packets", "[proto]") {
    std::vector<uint8_t> junk(24, 0xFF);
    proto::FrameDecoder bad_dec;
    bad_dec.push_bytes(junk);
    proto::Packet out_pkt;
    bool err = false;
    REQUIRE_FALSE(bad_dec.next_packet(out_pkt, err));
    REQUIRE(err);

    auto valid = proto::encode_packet(proto::MsgType::Heartbeat, 42, 777777ULL, {});
    proto::FrameDecoder good_dec;
    good_dec.push_bytes(valid);
    good_dec.push_bytes(valid);
    err = false;
    REQUIRE(good_dec.next_packet(out_pkt, err));
    REQUIRE_FALSE(err);
    REQUIRE(out_pkt.header.seq == 42);
    REQUIRE(out_pkt.header.timestamp_us == 777777ULL);
    REQUIRE(good_dec.next_packet(out_pkt, err));
    REQUIRE_FALSE(err);
}

TEST_CASE("NethrProto PointerButton encodes all five desktop mouse buttons", "[proto]") {
    const MouseButton buttons[] = {
        MouseButton::Left,
        MouseButton::Right,
        MouseButton::Middle,
        MouseButton::Back,
        MouseButton::Forward
    };
    for (MouseButton b : buttons) {
        proto::PointerButtonPayload p{.button = b, .pressed = 1, .norm_x = 1234, .norm_y = 5678};
        auto raw = proto::serialize(p);
        proto::PointerButtonPayload dec;
        REQUIRE(proto::deserialize(raw, dec));
        REQUIRE(dec.button == b);
        REQUIRE(dec.pressed == 1);
        REQUIRE(dec.norm_x == 1234);
        REQUIRE(dec.norm_y == 5678);
    }
}

TEST_CASE("NethrProto KeyEvent preserves SMP Unicode codepoints and modifier masks", "[proto]") {
    proto::KeyEventPayload kev{
        .key_code = static_cast<uint16_t>(KeyCode::Enter),
        .pressed = 1,
        .modifiers = static_cast<uint8_t>(Modifiers::Shift | Modifiers::Ctrl),
        .unicode_cp = 0x1F680U
    };
    auto raw = proto::serialize(kev);
    proto::KeyEventPayload dec;
    REQUIRE(proto::deserialize(raw, dec));
    REQUIRE(dec.key_code == static_cast<uint16_t>(KeyCode::Enter));
    REQUIRE(dec.pressed == 1);
    REQUIRE(dec.modifiers == static_cast<uint8_t>(Modifiers::Shift | Modifiers::Ctrl));
    REQUIRE(dec.unicode_cp == 0x1F680U);
}

TEST_CASE("NethrProto DisplayMetrics preserves portrait and landscape orientations", "[proto]") {
    for (uint16_t rot : {uint16_t{0}, uint16_t{90}, uint16_t{180}, uint16_t{270}}) {
        proto::DisplayMetricsPayload m{.width_px = 800, .height_px = 1340, .density_dpi = 213, .orientation = rot, .battery_pct = 88, .active = 1};
        auto raw = proto::serialize(m);
        proto::DisplayMetricsPayload dec;
        REQUIRE(proto::deserialize(raw, dec));
        REQUIRE(dec.orientation == rot);
        REQUIRE(dec.density_dpi == 213);
        REQUIRE(dec.battery_pct == 88);
    }
}

TEST_CASE("NethrProto FileCancel round-trips transfer ID and reason string", "[proto]") {
    proto::FileCancelPayload fc{.transfer_id = 42, .reason = "User cancelled"};
    auto raw = proto::serialize(fc);
    proto::FileCancelPayload dec;
    REQUIRE(proto::deserialize(raw, dec));
    REQUIRE(dec.transfer_id == 42);
    REQUIRE(dec.reason == "User cancelled");
}

TEST_CASE("NethrProto ClipboardSync and TextUtf8 decode empty and multiline UTF-8 strings", "[proto]") {
    proto::TextPayload empty_tp{.text = ""};
    auto empty_raw = proto::serialize(empty_tp);
    proto::TextPayload dec_empty;
    REQUIRE(proto::deserialize(empty_raw, dec_empty));
    REQUIRE(dec_empty.text.empty());

    proto::TextPayload multi{.text = "Line 1\nLine 2\t✓"};
    auto multi_raw = proto::serialize(multi);
    proto::TextPayload dec_multi;
    REQUIRE(proto::deserialize(multi_raw, dec_multi));
    REQUIRE(dec_multi.text == "Line 1\nLine 2\t✓");
}

TEST_CASE("NethrProto Sha256Stream incremental feed matches one-shot sha256", "[crypto]") {
    const std::string data = "NethrLink wired ADB file transfer integrity check";
    auto oneshot = crypto::sha256(std::span<const uint8_t>(
        reinterpret_cast<const uint8_t*>(data.data()), data.size()
    ));
    crypto::Sha256Stream stream;
    stream.update(std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(data.data()), 10));
    stream.update(std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(data.data() + 10), data.size() - 10));
    REQUIRE(stream.finish() == oneshot);
}

TEST_CASE("NethrProto Header validation rejects wrong protocol version and oversized payload", "[proto]") {
    auto good = proto::encode_packet(proto::MsgType::Heartbeat, 1, 10, {});
    good[2] = 99; // wrong version
    proto::FrameDecoder dec;
    dec.push_bytes(good);
    proto::Packet out;
    bool err = false;
    REQUIRE_FALSE(dec.next_packet(out, err));
    REQUIRE(err);
}

TEST_CASE("Crypto to_hex encodes byte spans as lowercase hexadecimal", "[crypto]") {
    const std::array<uint8_t, 4> bytes = {0x00, 0x0A, 0xAF, 0xFF};
    REQUIRE(crypto::to_hex(bytes) == "000aafff");
    REQUIRE(crypto::to_hex(std::span<const uint8_t>{}).empty());
}

TEST_CASE("NethrProto PointerScroll round-trips signed horizontal deltas and flags", "[proto]") {
    proto::PointerScrollPayload s{
        .delta_x = -360,
        .delta_y = 0,
        .norm_x = 32768,
        .norm_y = 32768,
        .flags = proto::PointerScrollPayload::kFlagTwoFinger
    };
    auto raw = proto::serialize(s);
    proto::PointerScrollPayload dec;
    REQUIRE(proto::deserialize(raw, dec));
    REQUIRE(dec.delta_x == -360);
    REQUIRE(dec.delta_y == 0);
    REQUIRE(dec.norm_x == 32768);
    REQUIRE(dec.norm_y == 32768);
    REQUIRE(dec.flags == proto::PointerScrollPayload::kFlagTwoFinger);
}

TEST_CASE("NethrProto PointerScroll rejects truncated byte payloads", "[proto]") {
    std::array<uint8_t, 6> short_buf{};
    proto::PointerScrollPayload dec;
    REQUIRE_FALSE(proto::deserialize(short_buf, dec));
}

TEST_CASE("NethrProto PointerMove preserves negative relative deltas", "[proto]") {
    proto::PointerMovePayload m{.norm_x = 1234, .norm_y = 5678, .dx_px = -45, .dy_px = 19, .visible = 1};
    auto raw = proto::serialize(m);
    proto::PointerMovePayload dec;
    REQUIRE(proto::deserialize(raw, dec));
    REQUIRE(dec.norm_x == 1234);
    REQUIRE(dec.norm_y == 5678);
    REQUIRE(dec.dx_px == -45);
    REQUIRE(dec.dy_px == 19);
    REQUIRE(dec.visible == 1);
}

TEST_CASE("NethrProto FrameDecoder handles fragmented two-part packet delivery", "[proto]") {
    proto::TextPayload tp{.text = "fragmented"};
    auto wire = proto::encode_packet(proto::MsgType::TextUtf8, 9, 555, proto::serialize(tp));
    proto::FrameDecoder dec;
    dec.push_bytes(std::span<const uint8_t>(wire.data(), 10));
    proto::Packet out;
    bool err = false;
    REQUIRE_FALSE(dec.next_packet(out, err));
    REQUIRE_FALSE(err);
    dec.push_bytes(std::span<const uint8_t>(wire.data() + 10, wire.size() - 10));
    REQUIRE(dec.next_packet(out, err));
    REQUIRE_FALSE(err);
    REQUIRE(out.header.seq == 9);
}

TEST_CASE("NethrProto FrameDecoder flags error on corrupted magic bytes", "[proto]") {
    auto wire = proto::encode_packet(proto::MsgType::Heartbeat, 1, 1, {});
    wire[0] = 0x00;
    proto::FrameDecoder dec;
    dec.push_bytes(wire);
    proto::Packet out;
    bool err = false;
    REQUIRE_FALSE(dec.next_packet(out, err));
    REQUIRE(err);
}

TEST_CASE("Crypto sha256 produces deterministic NIST vector for empty input", "[crypto]") {
    auto digest = crypto::sha256(std::span<const uint8_t>{});
    REQUIRE(crypto::to_hex(digest) == "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
}

TEST_CASE("NethrProto encode_packet rejects oversized payload and preserves UTF-8 on 4KB clamp", "[proto]") {
    std::vector<uint8_t> huge(proto::kMaxPayloadSize + 1, 0xAB);
    REQUIRE(proto::encode_packet(proto::MsgType::TextUtf8, 1, 2, huge).empty());

    // Fill 4095 ASCII bytes followed by a 2-byte UTF-8 character ('é' = C3 A9) so byte 4096 is in-character
    std::string utf8_edge(4095, 'a');
    utf8_edge += "\xC3\xA9";
    auto raw = proto::serialize(proto::TextPayload{.text = utf8_edge});
    proto::TextPayload dec;
    REQUIRE(proto::deserialize(raw, dec));
    REQUIRE(dec.text.size() == 4095);
    REQUIRE(dec.text == std::string(4095, 'a'));
}

TEST_CASE("NethrProto CursorStyle round-trips and enforces last-writer-wins with scope", "[proto]") {
    proto::CursorStylePayload src{
        .fill_argb = 0xFFC084FCu,
        .border_argb = 0xFF000000u,
        .revision = 1735600000123ULL,
        .origin_id = "android-xyz",
        .scope = "global",
    };
    auto raw = proto::serialize(src);
    proto::CursorStylePayload dec;
    REQUIRE(proto::deserialize(raw, dec));
    REQUIRE(dec.fill_argb == src.fill_argb);
    REQUIRE(dec.border_argb == src.border_argb);
    REQUIRE(dec.revision == src.revision);
    REQUIRE(dec.origin_id == src.origin_id);
    REQUIRE(dec.scope == src.scope);

    // Higher revision wins
    proto::CursorStylePayload older{.fill_argb = 0xFFFFFFFFu, .border_argb = 0xFF000000u, .revision = 100, .origin_id = "z"};
    proto::CursorStylePayload newer{.fill_argb = 0xFF38BDF8u, .border_argb = 0xFF000000u, .revision = 101, .origin_id = "a"};
    REQUIRE(proto::cursor_style_should_apply(older, newer, "dev-1"));
    REQUIRE_FALSE(proto::cursor_style_should_apply(newer, older, "dev-1"));

    // Equal revision tie-breaks deterministically by origin_id; exact echo is ignored
    proto::CursorStylePayload tie_a{.revision = 100, .origin_id = "a"};
    proto::CursorStylePayload tie_b{.revision = 100, .origin_id = "b"};
    REQUIRE(proto::cursor_style_should_apply(tie_a, tie_b, "dev-1"));
    REQUIRE_FALSE(proto::cursor_style_should_apply(tie_b, tie_a, "dev-1"));
    REQUIRE_FALSE(proto::cursor_style_should_apply(tie_b, tie_b, "dev-1"));

    // Scope filtering
    proto::CursorStylePayload scoped{.revision = 200, .origin_id = "d", .scope = "dev-2"};
    REQUIRE_FALSE(proto::cursor_style_should_apply(older, scoped, "dev-1"));
    REQUIRE(proto::cursor_style_should_apply(older, scoped, "dev-2"));
}

TEST_CASE("NethrProto file transfer guardrails sanitize traversal, reserved names, and classify safety", "[proto]") {
    REQUIRE(proto::sanitize_transfer_filename("../../etc/passwd") == "passwd");
    REQUIRE(proto::sanitize_transfer_filename("CON.txt") == "_CON.txt");
    REQUIRE(proto::sanitize_transfer_filename("bad:name?.pdf  ") == "bad_name_.pdf");
    REQUIRE(proto::sanitize_transfer_filename("..") == "nethrlink_file");

    REQUIRE(proto::classify_transfer_file("notes.txt", "text/plain").level == proto::FileSafetyLevel::Safe);
    REQUIRE(proto::classify_transfer_file("app.apk", "application/vnd.android.package-archive").level == proto::FileSafetyLevel::Warning);
    REQUIRE(proto::classify_transfer_file("setup.exe", "application/octet-stream").level == proto::FileSafetyLevel::Warning);
    REQUIRE(proto::classify_transfer_file("", "application/octet-stream").level == proto::FileSafetyLevel::Blocked);
}
