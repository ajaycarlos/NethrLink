#include "nethrlink/crypto.hpp"

#include <algorithm>
#include <array>
#include <cstring>

namespace nethrlink::crypto {

namespace {

constexpr std::array<uint32_t, 64> kSha256K = {
    0x428a2f98u, 0x71374491u, 0xb5c0fbcfu, 0xe9b5dba5u, 0x3956c25bu, 0x59f111f1u, 0x923f82a4u, 0xab1c5ed5u,
    0xd807aa98u, 0x12835b01u, 0x243185beu, 0x550c7dc3u, 0x72be5d74u, 0x80deb1feu, 0x9bdc06a7u, 0xc19bf174u,
    0xe49b69c1u, 0xefbe4786u, 0x0fc19dc6u, 0x240ca1ccu, 0x2de92c6fu, 0x4a7484aau, 0x5cb0a9dcu, 0x76f988dau,
    0x983e5152u, 0xa831c66du, 0xb00327c8u, 0xbf597fc7u, 0xc6e00bf3u, 0xd5a79147u, 0x06ca6351u, 0x14292967u,
    0x27b70a85u, 0x2e1b2138u, 0x4d2c6dfcu, 0x53380d13u, 0x650a7354u, 0x766a0abbu, 0x81c2c92eu, 0x92722c85u,
    0xa2bfe8a1u, 0xa81a664bu, 0xc24b8b70u, 0xc76c51a3u, 0xd192e819u, 0xd6990624u, 0xf40e3585u, 0x106aa070u,
    0x19a4c116u, 0x1e376c08u, 0x2748774cu, 0x34b0bcb5u, 0x391c0cb3u, 0x4ed8aa4au, 0x5b9cca4fu, 0x682e6ff3u,
    0x748f82eeu, 0x78a5636fu, 0x84c87814u, 0x8cc70208u, 0x90befffau, 0xa4506cebu, 0xbef9a3f7u, 0xc67178f2u,
};

constexpr uint32_t rotr32(uint32_t v, unsigned n) noexcept {
    return (v >> n) | (v << (32 - n));
}

constexpr uint32_t rotl32(uint32_t v, unsigned n) noexcept {
    return (v << n) | (v >> (32 - n));
}

uint32_t load_be32(const uint8_t* p) noexcept {
    return (static_cast<uint32_t>(p[0]) << 24) |
           (static_cast<uint32_t>(p[1]) << 16) |
           (static_cast<uint32_t>(p[2]) << 8) |
           static_cast<uint32_t>(p[3]);
}

void store_be32(uint8_t* p, uint32_t v) noexcept {
    p[0] = static_cast<uint8_t>((v >> 24) & 0xff);
    p[1] = static_cast<uint8_t>((v >> 16) & 0xff);
    p[2] = static_cast<uint8_t>((v >> 8) & 0xff);
    p[3] = static_cast<uint8_t>(v & 0xff);
}

} // namespace

std::string to_hex(std::span<const uint8_t> data) {
    static constexpr char kHex[] = "0123456789abcdef";
    std::string out;
    out.reserve(data.size() * 2);
    for (uint8_t b : data) {
        out.push_back(kHex[(b >> 4) & 0x0f]);
        out.push_back(kHex[b & 0x0f]);
    }
    return out;
}

Sha256Stream::Sha256Stream()
    : state_{
        0x6a09e667u, 0xbb67ae85u, 0x3c6ef372u, 0xa54ff53au,
        0x510e527fu, 0x9b05688cu, 0x1f83d9abu, 0x5be0cd19u,
    } {}

void Sha256Stream::compress_block(const uint8_t block[64]) {
    std::array<uint32_t, 64> w{};
    for (int i = 0; i < 16; ++i) {
        w[i] = load_be32(block + i * 4);
    }
    for (int i = 16; i < 64; ++i) {
        uint32_t s0 = rotr32(w[i - 15], 7) ^ rotr32(w[i - 15], 18) ^ (w[i - 15] >> 3);
        uint32_t s1 = rotr32(w[i - 2], 17) ^ rotr32(w[i - 2], 19) ^ (w[i - 2] >> 10);
        w[i] = w[i - 16] + s0 + w[i - 7] + s1;
    }

    uint32_t a = state_[0], b = state_[1], c = state_[2], d = state_[3];
    uint32_t e = state_[4], f = state_[5], g = state_[6], hh = state_[7];

    for (int i = 0; i < 64; ++i) {
        uint32_t S1 = rotr32(e, 6) ^ rotr32(e, 11) ^ rotr32(e, 25);
        uint32_t ch = (e & f) ^ ((~e) & g);
        uint32_t temp1 = hh + S1 + ch + kSha256K[i] + w[i];
        uint32_t S0 = rotr32(a, 2) ^ rotr32(a, 13) ^ rotr32(a, 22);
        uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
        uint32_t temp2 = S0 + maj;

        hh = g;
        g = f;
        f = e;
        e = d + temp1;
        d = c;
        c = b;
        b = a;
        a = temp1 + temp2;
    }

    state_[0] += a; state_[1] += b; state_[2] += c; state_[3] += d;
    state_[4] += e; state_[5] += f; state_[6] += g; state_[7] += hh;
}

void Sha256Stream::update(std::span<const uint8_t> data) {
    size_t off = 0;
    total_bytes_ += data.size();
    if (buf_len_ > 0) {
        size_t take = std::min(64 - buf_len_, data.size());
        std::memcpy(buf_.data() + buf_len_, data.data(), take);
        buf_len_ += take;
        off += take;
        if (buf_len_ == 64) {
            compress_block(buf_.data());
            buf_len_ = 0;
        }
    }
    while (off + 64 <= data.size()) {
        compress_block(data.data() + off);
        off += 64;
    }
    if (off < data.size()) {
        buf_len_ = data.size() - off;
        std::memcpy(buf_.data(), data.data() + off, buf_len_);
    }
}

Hash256 Sha256Stream::finish() {
    uint64_t bit_len = total_bytes_ * 8ULL;
    uint8_t pad_one = 0x80;
    update(std::span<const uint8_t>(&pad_one, 1));
    uint8_t zero = 0x00;
    while (buf_len_ != 56) {
        update(std::span<const uint8_t>(&zero, 1));
    }
    std::array<uint8_t, 8> len_be{};
    for (int i = 0; i < 8; ++i) {
        len_be[7 - i] = static_cast<uint8_t>((bit_len >> (i * 8)) & 0xff);
    }
    // Directly append final 8 bytes and compress without changing bit_len
    std::memcpy(buf_.data() + 56, len_be.data(), 8);
    compress_block(buf_.data());

    Hash256 digest{};
    for (int i = 0; i < 8; ++i) {
        store_be32(digest.data() + i * 4, state_[i]);
    }
    return digest;
}

Hash256 sha256(std::span<const uint8_t> data) {
    Sha256Stream s;
    s.update(data);
    return s.finish();
}

} // namespace nethrlink::crypto
