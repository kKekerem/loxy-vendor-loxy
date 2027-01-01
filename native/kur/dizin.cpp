/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include "dizin.h"

#include <inttypes.h>
#include <stdio.h>
#include <string.h>

#include <sstream>

namespace loxy {

namespace {

constexpr uint32_t K[64] = {
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be,
        0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa,
        0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85,
        0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3,
        0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f,
        0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2};

inline uint32_t don(uint32_t x, int n) {
    return (x >> n) | (x << (32 - n));
}

void blok(uint32_t s[8], const uint8_t* p) {
    uint32_t w[64];
    for (int i = 0; i < 16; i++) {
        w[i] = (uint32_t{p[4 * i]} << 24) | (uint32_t{p[4 * i + 1]} << 16) | (uint32_t{p[4 * i + 2]} << 8) | p[4 * i + 3];
    }
    for (int i = 16; i < 64; i++) {
        uint32_t a = don(w[i - 15], 7) ^ don(w[i - 15], 18) ^ (w[i - 15] >> 3);
        uint32_t b = don(w[i - 2], 17) ^ don(w[i - 2], 19) ^ (w[i - 2] >> 10);
        w[i] = w[i - 16] + a + w[i - 7] + b;
    }
    uint32_t a = s[0], b = s[1], c = s[2], d = s[3], e = s[4], f = s[5], g = s[6], h = s[7];
    for (int i = 0; i < 64; i++) {
        uint32_t t1 = h + (don(e, 6) ^ don(e, 11) ^ don(e, 25)) + ((e & f) ^ (~e & g)) + K[i] + w[i];
        uint32_t t2 = (don(a, 2) ^ don(a, 13) ^ don(a, 22)) + ((a & b) ^ (a & c) ^ (b & c));
        h = g;
        g = f;
        f = e;
        e = d + t1;
        d = c;
        c = b;
        b = a;
        a = t1 + t2;
    }
    s[0] += a;
    s[1] += b;
    s[2] += c;
    s[3] += d;
    s[4] += e;
    s[5] += f;
    s[6] += g;
    s[7] += h;
}

int hane(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    return -1;
}

}  // namespace

Ozet ozetle(const void* veri, size_t boy) {
    uint32_t s[8] = {0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19};
    const uint8_t* p = static_cast<const uint8_t*>(veri);
    size_t kalan = boy;
    for (; kalan >= 64; kalan -= 64, p += 64) blok(s, p);
    uint8_t son[128] = {};
    if (kalan > 0) memcpy(son, p, kalan);
    son[kalan] = 0x80;
    size_t uc = kalan < 56 ? 64 : 128;
    uint64_t bit = static_cast<uint64_t>(boy) * 8;
    for (int i = 0; i < 8; i++) son[uc - 1 - i] = static_cast<uint8_t>(bit >> (8 * i));
    blok(s, son);
    if (uc == 128) blok(s, son + 64);
    Ozet o;
    for (int i = 0; i < 32; i++) o[i] = static_cast<uint8_t>(s[i / 4] >> (24 - 8 * (i % 4)));
    return o;
}

std::string onaltilik(const Ozet& o) {
    std::string s;
    for (uint8_t b : o) {
        s += "0123456789abcdef"[b >> 4];
        s += "0123456789abcdef"[b & 15];
    }
    return s;
}

bool oku(const std::string& metin, uint64_t veriBoyu, Dizin* d) {
    std::istringstream g(metin);
    std::string ad, deger;
    if (!(g >> ad >> deger) || ad != "loxy-kur" || deger != "1") return false;
    if (!(g >> ad >> d->cihaz) || ad != "cihaz") return false;
    if (!(g >> ad >> d->bolum) || ad != "bolum") return false;
    if (!(g >> ad >> d->yapi) || ad != "yapi") return false;
    if (!(g >> ad >> d->boyut) || ad != "boyut") return false;
    if (!(g >> ad >> d->parca) || ad != "parca") return false;
    // both are whole blocks of the flash; a piece has to fit into memory several times
    if (d->boyut == 0 || d->boyut % 4096 != 0 || d->parca == 0 || d->parca % 4096 != 0 || d->parca > (64u << 20)) return false;
    uint64_t sayi = (d->boyut + d->parca - 1) / d->parca;
    if (sayi > 1000000) return false;
    d->parcalar.clear();
    for (uint64_t i = 0; i < sayi; i++) {
        Parca p;
        std::string o;
        if (!(g >> o >> p.yer >> p.boy) || o.size() != 64) return false;
        for (int k = 0; k < 32; k++) {
            int ust = hane(o[2 * k]), alt = hane(o[2 * k + 1]);
            if (ust < 0 || alt < 0) return false;
            p.ozet[k] = static_cast<uint8_t>(ust << 4 | alt);
        }
        if (p.boy > veriBoyu || p.yer > veriBoyu - p.boy) return false;
        d->parcalar.push_back(p);
    }
    return !(g >> ad);  // nothing may follow
}

std::string yaz(const Dizin& d) {
    std::ostringstream g;
    g << "loxy-kur 1\ncihaz " << d.cihaz << "\nbolum " << d.bolum << "\nyapi " << d.yapi << "\nboyut " << d.boyut << "\nparca " << d.parca << "\n";
    for (const Parca& p : d.parcalar) g << onaltilik(p.ozet) << ' ' << p.yer << ' ' << p.boy << '\n';
    return g.str();
}

}  // namespace loxy
