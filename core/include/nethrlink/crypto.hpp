#pragma once

#include <array>
#include <cstdint>
#include <span>
#include <string>

namespace nethrlink::crypto {

using Hash256 = std::array<uint8_t, 32>;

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

} // namespace nethrlink::crypto
