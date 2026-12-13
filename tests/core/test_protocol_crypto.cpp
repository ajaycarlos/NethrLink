#include <catch2/catch_test_macros.hpp>

#include "nethrlink/crypto.hpp"
#include "nethrlink/protocol.hpp"

#include <cstring>
#include <string>

using namespace nethrlink;

TEST_CASE("NethrProto v1 round-trips packets and handles partial TCP frames", "[protocol]") {
    proto::HelloPayload hello{
        .udp_port = 55124,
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
    REQUIRE(decoded.udp_port == 55124);
    REQUIRE(decoded.capabilities == 0x0F);
    REQUIRE(decoded.device_id == "pixel-8-abc");
    REQUIRE(decoded.device_name == "Pixel 8 Pro");

    // Malformed magic triggers protocol error
    std::vector<uint8_t> bad(24, 0xFF);
    decoder.push_bytes(bad);
    REQUIRE_FALSE(decoder.next_packet(pkt, err));
    REQUIRE(err);
}

TEST_CASE("Crypto SHA-256, HMAC-SHA256, and ChaCha20-Poly1305 AEAD match standard vectors", "[crypto]") {
    // SHA-256("abc") = ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad
    const std::string abc = "abc";
    auto digest = crypto::sha256(
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(abc.data()), abc.size())
    );
    REQUIRE(crypto::to_hex(digest) == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");

    // RFC 4231 Test Case 2: key = "Jefe", data = "what do ya want for nothing?"
    const std::string k = "Jefe";
    const std::string d = "what do ya want for nothing?";
    auto mac = crypto::hmac_sha256(
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(k.data()), k.size()),
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(d.data()), d.size())
    );
    REQUIRE(crypto::to_hex(mac) == "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843");

    // ChaCha20-Poly1305 AEAD round-trip + tamper detection
    crypto::Key256 key{};
    crypto::Nonce96 nonce{};
    REQUIRE(crypto::random_bytes(key));
    REQUIRE(crypto::random_bytes(nonce));

    const std::string msg = "NethrLink encrypted control frame";
    const std::string aad = "hdr-seq-1";
    auto ct = crypto::aead_encrypt(
        key,
        nonce,
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(aad.data()), aad.size()),
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(msg.data()), msg.size())
    );

    std::vector<uint8_t> pt;
    REQUIRE(crypto::aead_decrypt(
        key,
        nonce,
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(aad.data()), aad.size()),
        ct,
        pt
    ));
    REQUIRE(std::string(pt.begin(), pt.end()) == msg);

    // Tamper ciphertext -> authentication must fail
    ct[0] ^= 0x01;
    REQUIRE_FALSE(crypto::aead_decrypt(
        key,
        nonce,
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(aad.data()), aad.size()),
        ct,
        pt
    ));
}

TEST_CASE("Pairing PIN and HMAC proof verify properly", "[crypto]") {
    std::string pin = crypto::generate_pin();
    REQUIRE(pin.size() == 6);

    std::array<uint8_t, 16> nonce{};
    REQUIRE(crypto::random_bytes(nonce));

    auto proof = crypto::compute_pairing_proof(pin, nonce, "android-1");
    auto expected = crypto::compute_pairing_proof(pin, nonce, "android-1");
    auto wrong = crypto::compute_pairing_proof("000000", nonce, "android-1");
    REQUIRE(crypto::constant_time_equal(proof, expected));
    if (pin != "000000") {
        REQUIRE_FALSE(crypto::constant_time_equal(proof, wrong));
    }

    const std::string uri = crypto::build_pairing_uri("192.168.93.99", 41234, "654321", "deadbeef");
    REQUIRE(uri == "nethrlink://pair?host=192.168.93.99&port=41234&pin=654321&token=deadbeef");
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
}
