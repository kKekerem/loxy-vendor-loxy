/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <stddef.h>
#include <stdint.h>

#include <array>
#include <string>
#include <vector>

/**
 * The index of a Loxy system package (item 406), shared by the program that makes it (paket.cpp, on the computer) and the
 * one that installs it (kur.cpp, in recovery). A package is a zip whose entries are only stored:
 *
 *   loxy/sistem.dizin   this index, as text
 *   loxy/sistem.veri    the image in pieces of one size, each a zstd frame of its own
 *
 * The index:
 *   loxy-kur 1
 *   cihaz begonia
 *   bolum system
 *   yapi 1766600000            ro.build.date.utc of the build
 *   boyut 3758096384           bytes; exactly the size of the partition
 *   parca 16777216             bytes of a piece (the last one may be shorter)
 *   <sha-256 of the piece> <where it begins in sistem.veri> <its length there; 0 = nothing but zeros>
 *   ...                        one line for every piece
 */
namespace loxy {

using Ozet = std::array<uint8_t, 32>;

Ozet ozetle(const void* veri, size_t boy);
std::string onaltilik(const Ozet& o);

struct Parca {
    Ozet ozet;
    uint64_t yer = 0;
    uint32_t boy = 0;
};

struct Dizin {
    std::string cihaz;
    std::string bolum;
    uint64_t yapi = 0;
    uint64_t boyut = 0;
    uint32_t parca = 0;
    std::vector<Parca> parcalar;

    /** How many bytes of the image piece [i] is. */
    size_t boy(size_t i) const {
        uint64_t bas = static_cast<uint64_t>(i) * parca;
        return static_cast<size_t>(boyut - bas < parca ? boyut - bas : parca);
    }
};

/** False when [metin] is no index this program understands, or one that contradicts itself. */
bool oku(const std::string& metin, uint64_t veriBoyu, Dizin* d);
std::string yaz(const Dizin& d);

}  // namespace loxy
