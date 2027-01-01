/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * On the computer: cuts a system image into pieces and packs each of them (see dizin.h).
 *
 *   loxy_paket <system.img> <device> <build time, utc> <sistem.dizin> <sistem.veri> [level, 1-22]
 *
 * guncelleme/sistem_paketi.py makes the zip of it and signs it.
 */

#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <condition_variable>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include <zstd.h>

#include "dizin.h"

namespace {

constexpr uint32_t PARCA = 16u << 20;

bool bos(const uint8_t* p, size_t n) {
    return p[0] == 0 && memcmp(p, p + 1, n - 1) == 0;
}

[[noreturn]] void dur(const char* ne) {
    fprintf(stderr, "HATA: %s (%s)\n", ne, strerror(errno));
    exit(1);
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 6) {
        fprintf(stderr, "loxy_paket <system.img> <cihaz> <yapi> <sistem.dizin> <sistem.veri> [seviye]\n");
        return 2;
    }
    int fd = open(argv[1], O_RDONLY | O_CLOEXEC);
    struct stat s;
    if (fd < 0 || fstat(fd, &s) != 0) dur("imaj acilmadi");
    loxy::Dizin d;
    d.cihaz = argv[2];
    d.bolum = "system";
    d.yapi = strtoull(argv[3], nullptr, 10);
    d.boyut = static_cast<uint64_t>(s.st_size);
    d.parca = PARCA;
    if (d.yapi == 0 || d.boyut == 0 || d.boyut % 4096 != 0) dur("imajin boyu ya da yapi zamani yanlis");
    int seviye = argc > 6 ? atoi(argv[6]) : 19;
    size_t sayi = static_cast<size_t>((d.boyut + PARCA - 1) / PARCA);
    d.parcalar.resize(sayi);

    FILE* cikti = fopen(argv[5], "wb");
    if (cikti == nullptr) dur("cikti acilmadi");
    std::mutex kilit;
    std::condition_variable sirasi;
    size_t alinan = 0, yazilan = 0;
    uint64_t yer = 0;
    std::vector<std::thread> isciler;
    unsigned kac = std::clamp(std::thread::hardware_concurrency(), 1u, 16u);
    for (unsigned w = 0; w < kac; w++) {
        isciler.emplace_back([&] {
            std::vector<uint8_t> ham(PARCA), dar(ZSTD_compressBound(PARCA));
            ZSTD_CCtx* c = ZSTD_createCCtx();
            for (;;) {
                size_t i;
                {
                    std::lock_guard<std::mutex> k(kilit);
                    if (alinan == sayi) break;
                    i = alinan++;
                }
                size_t n = d.boy(i), var = 0;
                while (var < n) {
                    ssize_t o = pread(fd, ham.data() + var, n - var, static_cast<off_t>(i * uint64_t{PARCA} + var));
                    if (o <= 0) dur("imaj okunamadi");
                    var += static_cast<size_t>(o);
                }
                size_t boy = 0;
                if (!bos(ham.data(), n)) {
                    boy = ZSTD_compressCCtx(c, dar.data(), dar.size(), ham.data(), n, seviye);
                    if (ZSTD_isError(boy)) dur("sikistirilamadi");
                }
                loxy::Ozet o = loxy::ozetle(ham.data(), n);
                std::unique_lock<std::mutex> k(kilit);
                sirasi.wait(k, [&] { return yazilan == i; });
                d.parcalar[i].ozet = o;
                d.parcalar[i].yer = yer;
                d.parcalar[i].boy = static_cast<uint32_t>(boy);
                if (boy > 0 && fwrite(dar.data(), 1, boy, cikti) != boy) dur("yazilamadi");
                yer += boy;
                yazilan++;
                sirasi.notify_all();
            }
            ZSTD_freeCCtx(c);
        });
    }
    for (std::thread& t : isciler) t.join();
    if (fclose(cikti) != 0) dur("yazilamadi");
    // a zip without the 64 bit extension, which the installer does not read
    if (yer >= (uint64_t{4} << 30) - (1u << 20)) dur("paket 4 GB'tan buyuk");
    std::string metin = loxy::yaz(d);
    FILE* f = fopen(argv[4], "wb");
    if (f == nullptr || fwrite(metin.data(), 1, metin.size(), f) != metin.size() || fclose(f) != 0) dur("dizin yazilamadi");
    printf("%zu parca, %llu -> %llu bayt\n", sayi, static_cast<unsigned long long>(d.boyut), static_cast<unsigned long long>(yer));
    return 0;
}
