#pragma once

#include <array>
#include <cstdint>
#include <span>
#include <string>
#include <vector>

namespace nethrlink::crypto {

using Hash256 = std::array<uint8_t, 32>;
using Key256 = std::array<uint8_t, 32>;
using Nonce96 = std::array<uint8_t, 12>;
using Tag128 = std::array<uint8_t, 16>;

// Fill buffer with OS cryptographic random bytes.
bool random_bytes(std::span<uint8_t> out);

// Generate a 6-digit numeric pairing PIN (e.g., "482910").
std::string generate_pin();

// Generate lowercase hex string from bytes.
std::string to_hex(std::span<const uint8_t> data);

// Compute SHA-256 digest (RFC 6234).
Hash256 sha256(std::span<const uint8_t> data);

class Sha256Stream {
public:
    Sha256Stream();
    void update(std::span<const uint8_t> data);
    Hash256 finish();

private:
    void compress_block(const uint8_t block[64]);
    std::array<uint32_t, 8> state_;
    std::array<uint8_t, 64> buf_{};
    size_t buf_len_ = 0;
    uint64_t total_bytes_ = 0;
};

// Compute HMAC-SHA256 (RFC 2104).
Hash256 hmac_sha256(std::span<const uint8_t> key, std::span<const uint8_t> data);

// Constant-time equality comparison for digests/tags.
bool constant_time_equal(std::span<const uint8_t> a, std::span<const uint8_t> b);

// Derive 256-bit session key using HKDF-SHA256 (RFC 5869).
Key256 hkdf_sha256(
    std::span<const uint8_t> salt,
    std::span<const uint8_t> ikm,
    std::span<const uint8_t> info
);

// ChaCha20-Poly1305 AEAD encrypt (RFC 8439): writes ciphertext (same length as plaintext) + 16-byte tag.
std::vector<uint8_t> aead_encrypt(
    const Key256& key,
    const Nonce96& nonce,
    std::span<const uint8_t> aad,
    std::span<const uint8_t> plaintext
);

// ChaCha20-Poly1305 AEAD decrypt: input is ciphertext || 16-byte tag. Returns false on auth failure.
bool aead_decrypt(
    const Key256& key,
    const Nonce96& nonce,
    std::span<const uint8_t> aad,
    std::span<const uint8_t> ciphertext_and_tag,
    std::vector<uint8_t>& plaintext_out
);

// Compute pairing challenge response MAC = HMAC-SHA256(pin, nonce || device_id).
Hash256 compute_pairing_proof(
    const std::string& pin,
    std::span<const uint8_t> challenge_nonce,
    const std::string& device_id
);

// Build QR pairing URI: nethrlink://pair?host=<ip>&port=<tcp_port>&pin=<6digit>&token=<hex>
std::string build_pairing_uri(
    const std::string& host,
    uint16_t port,
    const std::string& pin,
    const std::string& session_token_hex
);

} // namespace nethrlink::crypto
