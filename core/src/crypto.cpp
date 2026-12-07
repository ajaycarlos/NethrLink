#include "nethrlink/crypto.hpp"

#include <algorithm>
#include <array>
#include <cstring>
#include <sstream>

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <bcrypt.h>
#else
#include <fcntl.h>
#include <unistd.h>
#endif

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

uint32_t load_le32(const uint8_t* p) noexcept {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

void store_le32(uint8_t* p, uint32_t v) noexcept {
    p[0] = static_cast<uint8_t>(v & 0xff);
    p[1] = static_cast<uint8_t>((v >> 8) & 0xff);
    p[2] = static_cast<uint8_t>((v >> 16) & 0xff);
    p[3] = static_cast<uint8_t>((v >> 24) & 0xff);
}

void store_le64(uint8_t* p, uint64_t v) noexcept {
    for (int i = 0; i < 8; ++i) {
        p[i] = static_cast<uint8_t>((v >> (i * 8)) & 0xff);
    }
}

void chacha20_quarter_round(uint32_t& a, uint32_t& b, uint32_t& c, uint32_t& d) noexcept {
    a += b; d ^= a; d = rotl32(d, 16);
    c += d; b ^= c; b = rotl32(b, 12);
    a += b; d ^= a; d = rotl32(d, 8);
    c += d; b ^= c; b = rotl32(b, 7);
}

std::array<uint8_t, 64> chacha20_block(const Key256& key, uint32_t counter, const Nonce96& nonce) noexcept {
    std::array<uint32_t, 16> state = {
        0x61707865u, 0x3320646eu, 0x79622d32u, 0x6b206574u,
        load_le32(key.data() + 0),  load_le32(key.data() + 4),
        load_le32(key.data() + 8),  load_le32(key.data() + 12),
        load_le32(key.data() + 16), load_le32(key.data() + 20),
        load_le32(key.data() + 24), load_le32(key.data() + 28),
        counter,
        load_le32(nonce.data() + 0),
        load_le32(nonce.data() + 4),
        load_le32(nonce.data() + 8),
    };

    auto working = state;
    for (int i = 0; i < 10; ++i) {
        chacha20_quarter_round(working[0], working[4], working[8],  working[12]);
        chacha20_quarter_round(working[1], working[5], working[9],  working[13]);
        chacha20_quarter_round(working[2], working[6], working[10], working[14]);
        chacha20_quarter_round(working[3], working[7], working[11], working[15]);
        chacha20_quarter_round(working[0], working[5], working[10], working[15]);
        chacha20_quarter_round(working[1], working[6], working[11], working[12]);
        chacha20_quarter_round(working[2], working[7], working[8],  working[13]);
        chacha20_quarter_round(working[3], working[4], working[9],  working[14]);
    }

    std::array<uint8_t, 64> out{};
    for (int i = 0; i < 16; ++i) {
        store_le32(out.data() + i * 4, working[i] + state[i]);
    }
    return out;
}

void chacha20_xor(const Key256& key, uint32_t initial_counter, const Nonce96& nonce,
                  std::span<const uint8_t> in, uint8_t* out) {
    uint32_t counter = initial_counter;
    size_t offset = 0;
    while (offset < in.size()) {
        auto ks = chacha20_block(key, counter++, nonce);
        size_t chunk = std::min<size_t>(64, in.size() - offset);
        for (size_t i = 0; i < chunk; ++i) {
            out[offset + i] = in[offset + i] ^ ks[i];
        }
        offset += chunk;
    }
}

// Portable 26-bit limb Poly1305 (works identically on 32-bit and 64-bit builds).
struct Poly1305 {
    uint32_t r[5]{};
    uint32_t h[5]{};
    uint32_t pad[4]{};

    explicit Poly1305(const uint8_t key32[32]) {
        r[0] = (load_le32(key32 + 0)) & 0x3ffffffu;
        r[1] = (load_le32(key32 + 3) >> 2) & 0x3ffff03u;
        r[2] = (load_le32(key32 + 6) >> 4) & 0x3ffc0ffu;
        r[3] = (load_le32(key32 + 9) >> 6) & 0x3f03fffu;
        r[4] = (load_le32(key32 + 12) >> 8) & 0x00fffffu;

        pad[0] = load_le32(key32 + 16);
        pad[1] = load_le32(key32 + 20);
        pad[2] = load_le32(key32 + 24);
        pad[3] = load_le32(key32 + 28);
    }

    void block(const uint8_t* m, size_t len, bool is_final_partial) {
        uint8_t buf[16]{};
        std::memcpy(buf, m, len);
        uint32_t hibit = is_final_partial ? 0u : (1u << 24);
        if (is_final_partial && len < 16) {
            buf[len] = 1;
        } else if (is_final_partial && len == 16) {
            hibit = (1u << 24);
        }

        h[0] += (load_le32(buf + 0)) & 0x3ffffffu;
        h[1] += (load_le32(buf + 3) >> 2) & 0x3ffffffu;
        h[2] += (load_le32(buf + 6) >> 4) & 0x3ffffffu;
        h[3] += (load_le32(buf + 9) >> 6) & 0x3ffffffu;
        h[4] += (load_le32(buf + 12) >> 8) | hibit;

        uint32_t s1 = r[1] * 5;
        uint32_t s2 = r[2] * 5;
        uint32_t s3 = r[3] * 5;
        uint32_t s4 = r[4] * 5;

        uint64_t d0 = static_cast<uint64_t>(h[0]) * r[0] + static_cast<uint64_t>(h[1]) * s4 +
                      static_cast<uint64_t>(h[2]) * s3 + static_cast<uint64_t>(h[3]) * s2 +
                      static_cast<uint64_t>(h[4]) * s1;
        uint64_t d1 = static_cast<uint64_t>(h[0]) * r[1] + static_cast<uint64_t>(h[1]) * r[0] +
                      static_cast<uint64_t>(h[2]) * s4 + static_cast<uint64_t>(h[3]) * s3 +
                      static_cast<uint64_t>(h[4]) * s2;
        uint64_t d2 = static_cast<uint64_t>(h[0]) * r[2] + static_cast<uint64_t>(h[1]) * r[1] +
                      static_cast<uint64_t>(h[2]) * r[0] + static_cast<uint64_t>(h[3]) * s4 +
                      static_cast<uint64_t>(h[4]) * s3;
        uint64_t d3 = static_cast<uint64_t>(h[0]) * r[3] + static_cast<uint64_t>(h[1]) * r[2] +
                      static_cast<uint64_t>(h[2]) * r[1] + static_cast<uint64_t>(h[3]) * r[0] +
                      static_cast<uint64_t>(h[4]) * s4;
        uint64_t d4 = static_cast<uint64_t>(h[0]) * r[4] + static_cast<uint64_t>(h[1]) * r[3] +
                      static_cast<uint64_t>(h[2]) * r[2] + static_cast<uint64_t>(h[3]) * r[1] +
                      static_cast<uint64_t>(h[4]) * r[0];

        uint32_t c = static_cast<uint32_t>(d0 >> 26); h[0] = static_cast<uint32_t>(d0) & 0x3ffffffu; d1 += c;
        c = static_cast<uint32_t>(d1 >> 26); h[1] = static_cast<uint32_t>(d1) & 0x3ffffffu; d2 += c;
        c = static_cast<uint32_t>(d2 >> 26); h[2] = static_cast<uint32_t>(d2) & 0x3ffffffu; d3 += c;
        c = static_cast<uint32_t>(d3 >> 26); h[3] = static_cast<uint32_t>(d3) & 0x3ffffffu; d4 += c;
        c = static_cast<uint32_t>(d4 >> 26); h[4] = static_cast<uint32_t>(d4) & 0x3ffffffu;
        h[0] += c * 5;
        c = h[0] >> 26; h[0] &= 0x3ffffffu;
        h[1] += c;
    }

    void update(std::span<const uint8_t> data) {
        size_t pos = 0;
        while (pos + 16 <= data.size()) {
            block(data.data() + pos, 16, false);
            pos += 16;
        }
        if (pos < data.size()) {
            block(data.data() + pos, data.size() - pos, true);
        }
    }

    Tag128 finish() {
        uint32_t c = h[1] >> 26; h[1] &= 0x3ffffffu;
        h[2] += c; c = h[2] >> 26; h[2] &= 0x3ffffffu;
        h[3] += c; c = h[3] >> 26; h[3] &= 0x3ffffffu;
        h[4] += c; c = h[4] >> 26; h[4] &= 0x3ffffffu;
        h[0] += c * 5; c = h[0] >> 26; h[0] &= 0x3ffffffu;
        h[1] += c;

        uint32_t g[5]{};
        g[0] = h[0] + 5; c = g[0] >> 26; g[0] &= 0x3ffffffu;
        g[1] = h[1] + c; c = g[1] >> 26; g[1] &= 0x3ffffffu;
        g[2] = h[2] + c; c = g[2] >> 26; g[2] &= 0x3ffffffu;
        g[3] = h[3] + c; c = g[3] >> 26; g[3] &= 0x3ffffffu;
        g[4] = h[4] + c - (1u << 26);

        uint32_t mask = (g[4] >> 31) - 1u;
        for (int i = 0; i < 5; ++i) {
            h[i] = (h[i] & ~mask) | (g[i] & mask);
        }

        h[0] = (h[0]) | (h[1] << 26);
        h[1] = (h[1] >> 6) | (h[2] << 20);
        h[2] = (h[2] >> 12) | (h[3] << 14);
        h[3] = (h[3] >> 18) | (h[4] << 8);

        uint64_t f = static_cast<uint64_t>(h[0]) + pad[0]; h[0] = static_cast<uint32_t>(f);
        f = static_cast<uint64_t>(h[1]) + pad[1] + (f >> 32); h[1] = static_cast<uint32_t>(f);
        f = static_cast<uint64_t>(h[2]) + pad[2] + (f >> 32); h[2] = static_cast<uint32_t>(f);
        f = static_cast<uint64_t>(h[3]) + pad[3] + (f >> 32); h[3] = static_cast<uint32_t>(f);

        Tag128 tag{};
        store_le32(tag.data() + 0, h[0]);
        store_le32(tag.data() + 4, h[1]);
        store_le32(tag.data() + 8, h[2]);
        store_le32(tag.data() + 12, h[3]);
        return tag;
    }
};

Tag128 compute_aead_tag(
    const Key256& key,
    const Nonce96& nonce,
    std::span<const uint8_t> aad,
    std::span<const uint8_t> ciphertext
) {
    auto otk_block = chacha20_block(key, 0, nonce);
    Poly1305 poly(otk_block.data());

    auto pad16 = [&](size_t len) {
        size_t rem = len % 16;
        if (rem != 0) {
            std::array<uint8_t, 16> zeros{};
            poly.update(std::span<const uint8_t>(zeros.data(), 16 - rem));
        }
    };

    poly.update(aad);
    pad16(aad.size());
    poly.update(ciphertext);
    pad16(ciphertext.size());

    std::array<uint8_t, 16> lengths{};
    store_le64(lengths.data(), static_cast<uint64_t>(aad.size()));
    store_le64(lengths.data() + 8, static_cast<uint64_t>(ciphertext.size()));
    poly.update(lengths);
    return poly.finish();
}

} // namespace

bool random_bytes(std::span<uint8_t> out) {
    if (out.empty()) {
        return true;
    }
#ifdef _WIN32
    return BCryptGenRandom(
               nullptr,
               out.data(),
               static_cast<ULONG>(out.size()),
               BCRYPT_USE_SYSTEM_PREFERRED_RNG
           ) == 0;
#else
    int fd = ::open("/dev/urandom", O_RDONLY);
    if (fd < 0) {
        return false;
    }
    size_t total = 0;
    while (total < out.size()) {
        ssize_t n = ::read(fd, out.data() + total, out.size() - total);
        if (n <= 0) {
            ::close(fd);
            return false;
        }
        total += static_cast<size_t>(n);
    }
    ::close(fd);
    return true;
#endif
}

std::string generate_pin() {
    uint32_t val = 0;
    std::span<uint8_t> raw(reinterpret_cast<uint8_t*>(&val), sizeof(val));
    if (!random_bytes(raw)) {
        val = 482910u;
    }
    uint32_t pin_num = val % 1000000u;
    char buf[8]{};
    std::snprintf(buf, sizeof(buf), "%06u", pin_num);
    return std::string(buf);
}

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

Hash256 hmac_sha256(std::span<const uint8_t> key, std::span<const uint8_t> data) {
    std::array<uint8_t, 64> key_block{};
    if (key.size() > 64) {
        auto hashed = sha256(key);
        std::memcpy(key_block.data(), hashed.data(), 32);
    } else if (!key.empty()) {
        std::memcpy(key_block.data(), key.data(), key.size());
    }

    std::vector<uint8_t> inner(64 + data.size());
    std::array<uint8_t, 64 + 32> outer{};
    for (size_t i = 0; i < 64; ++i) {
        inner[i] = key_block[i] ^ 0x36u;
        outer[i] = key_block[i] ^ 0x5cu;
    }
    if (!data.empty()) {
        std::memcpy(inner.data() + 64, data.data(), data.size());
    }
    auto inner_hash = sha256(inner);
    std::memcpy(outer.data() + 64, inner_hash.data(), 32);
    return sha256(outer);
}

bool constant_time_equal(std::span<const uint8_t> a, std::span<const uint8_t> b) {
    if (a.size() != b.size()) {
        return false;
    }
    uint8_t diff = 0;
    for (size_t i = 0; i < a.size(); ++i) {
        diff |= static_cast<uint8_t>(a[i] ^ b[i]);
    }
    return diff == 0;
}

Key256 hkdf_sha256(
    std::span<const uint8_t> salt,
    std::span<const uint8_t> ikm,
    std::span<const uint8_t> info
) {
    std::array<uint8_t, 32> zero_salt{};
    auto prk = hmac_sha256(salt.empty() ? std::span<const uint8_t>(zero_salt) : salt, ikm);
    std::vector<uint8_t> t_in(info.size() + 1);
    if (!info.empty()) {
        std::memcpy(t_in.data(), info.data(), info.size());
    }
    t_in[info.size()] = 0x01;
    return hmac_sha256(prk, t_in);
}

std::vector<uint8_t> aead_encrypt(
    const Key256& key,
    const Nonce96& nonce,
    std::span<const uint8_t> aad,
    std::span<const uint8_t> plaintext
) {
    std::vector<uint8_t> out(plaintext.size() + 16);
    chacha20_xor(key, 1, nonce, plaintext, out.data());
    auto tag = compute_aead_tag(
        key,
        nonce,
        aad,
        std::span<const uint8_t>(out.data(), plaintext.size())
    );
    std::memcpy(out.data() + plaintext.size(), tag.data(), 16);
    return out;
}

bool aead_decrypt(
    const Key256& key,
    const Nonce96& nonce,
    std::span<const uint8_t> aad,
    std::span<const uint8_t> ciphertext_and_tag,
    std::vector<uint8_t>& plaintext_out
) {
    if (ciphertext_and_tag.size() < 16) {
        return false;
    }
    size_t ct_len = ciphertext_and_tag.size() - 16;
    auto ct = ciphertext_and_tag.subspan(0, ct_len);
    auto provided_tag = ciphertext_and_tag.subspan(ct_len, 16);
    auto expected_tag = compute_aead_tag(key, nonce, aad, ct);
    if (!constant_time_equal(provided_tag, expected_tag)) {
        return false;
    }
    plaintext_out.resize(ct_len);
    chacha20_xor(key, 1, nonce, ct, plaintext_out.data());
    return true;
}

Hash256 compute_pairing_proof(
    const std::string& pin,
    std::span<const uint8_t> challenge_nonce,
    const std::string& device_id
) {
    std::vector<uint8_t> msg;
    msg.reserve(challenge_nonce.size() + device_id.size());
    msg.insert(msg.end(), challenge_nonce.begin(), challenge_nonce.end());
    msg.insert(msg.end(), device_id.begin(), device_id.end());
    return hmac_sha256(
        std::span<const uint8_t>(reinterpret_cast<const uint8_t*>(pin.data()), pin.size()),
        msg
    );
}

std::string build_pairing_uri(
    const std::string& host,
    uint16_t port,
    const std::string& pin,
    const std::string& session_token_hex
) {
    std::ostringstream oss;
    oss << "nethrlink://pair?host=" << host
        << "&port=" << port
        << "&pin=" << pin
        << "&token=" << session_token_hex;
    return oss.str();
}

} // namespace nethrlink::crypto
