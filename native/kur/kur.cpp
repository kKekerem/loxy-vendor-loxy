/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * Installs a Loxy system package (item 406). It is the "update-binary" of the package: recovery has checked the signature
 * of the whole file and starts it with
 *
 *   update-binary <version> <pipe to recovery> <package> [retry]
 *
 * where the package is a file or "@map", the blocks on the flash where Android left the file.
 *
 *  1. Everything in the package is unpacked and checked once without writing anything. If one byte is wrong it ends here and
 *     the phone starts as it was.
 *  2. The pieces are written to the system partition, and to no other. A piece that is there already is not written again:
 *     an update that was cut off (the battery, a restart) goes on where it stopped, for recovery starts it anew by itself.
 *  3. What was written is read back from the flash and compared; a piece that differs is written once more.
 */

#include <errno.h>
#include <fcntl.h>
#include <inttypes.h>
#include <linux/fs.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mount.h>
#include <sys/stat.h>
#include <sys/sysmacros.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#define ZSTD_STATIC_LINKING_ONLY
#include <zstd.h>

#include "dizin.h"

#ifdef __ANDROID__
#include <sys/system_properties.h>
#endif

using loxy::Dizin;
using loxy::Parca;

namespace {

FILE* gBoru = nullptr;
std::mutex gBoruKilidi;

/** A command to recovery: "set_progress 0.5", "log ...", "ui_print ...". */
__attribute__((format(printf, 1, 2))) void de(const char* bicim, ...) {
    std::lock_guard<std::mutex> k(gBoruKilidi);
    va_list a;
    va_start(a, bicim);
    vfprintf(gBoru, bicim, a);
    va_end(a);
    fputc('\n', gBoru);
    fflush(gBoru);
}

bool okuTam(int fd, void* nereye, size_t boy, uint64_t yer) {
    uint8_t* p = static_cast<uint8_t*>(nereye);
    while (boy > 0) {
        ssize_t n = TEMP_FAILURE_RETRY(pread64(fd, p, boy, static_cast<off64_t>(yer)));
        if (n <= 0) return false;
        p += n;
        yer += static_cast<uint64_t>(n);
        boy -= static_cast<size_t>(n);
    }
    return true;
}

bool yazTam(int fd, const void* ne, size_t boy, uint64_t yer) {
    const uint8_t* p = static_cast<const uint8_t*>(ne);
    while (boy > 0) {
        ssize_t n = TEMP_FAILURE_RETRY(pwrite64(fd, p, boy, static_cast<off64_t>(yer)));
        if (n <= 0) return false;
        p += n;
        yer += static_cast<uint64_t>(n);
        boy -= static_cast<size_t>(n);
    }
    return true;
}

/** The package: a file, or the blocks named by a map that Android's uncrypt made ("@/cache/recovery/block.map"). */
class Paket {
  public:
    ~Paket() {
        if (mFd >= 0) close(mFd);
    }

    bool ac(const std::string& ad) {
        if (ad.empty()) return false;
        if (ad[0] != '@') {
            mFd = open(ad.c_str(), O_RDONLY | O_CLOEXEC);
            struct stat s;
            if (mFd < 0 || fstat(mFd, &s) != 0) return false;
            mBoy = static_cast<uint64_t>(s.st_size);
            mAraliklar = {{0, 0, mBoy}};
            return mBoy > 0;
        }
        FILE* f = fopen(ad.c_str() + 1, "re");
        if (f == nullptr) return false;
        char aygit[512];
        uint64_t boy = 0;
        uint32_t blok = 0;
        size_t sayi = 0;
        bool oldu = fscanf(f, "%511s %" SCNu64 " %" SCNu32 " %zu", aygit, &boy, &blok, &sayi) == 4 && boy > 0 && blok > 0;
        uint64_t yer = 0;
        for (size_t i = 0; oldu && i < sayi; i++) {
            uint64_t bas, son;
            oldu = fscanf(f, "%" SCNu64 " %" SCNu64, &bas, &son) == 2 && son > bas;
            if (!oldu) break;
            mAraliklar.push_back({yer, bas * blok, (son - bas) * blok});
            yer += (son - bas) * blok;
        }
        fclose(f);
        if (!oldu || yer < boy) return false;
        mFd = open(aygit, O_RDONLY | O_CLOEXEC);
        mBoy = boy;
        return mFd >= 0;
    }

    uint64_t boy() const { return mBoy; }

    bool oku(void* nereye, size_t boy, uint64_t yer) const {
        if (boy > mBoy || yer > mBoy - boy) return false;
        uint8_t* p = static_cast<uint8_t*>(nereye);
        auto a = std::upper_bound(mAraliklar.begin(), mAraliklar.end(), yer, [](uint64_t y, const Aralik& x) { return y < x.pakette; });
        for (--a; boy > 0; ++a) {
            uint64_t icinde = yer - a->pakette;
            size_t n = static_cast<size_t>(std::min<uint64_t>(boy, a->boy - icinde));
            if (!okuTam(mFd, p, n, a->aygitta + icinde)) return false;
            p += n;
            yer += n;
            boy -= n;
        }
        return true;
    }

  private:
    struct Aralik {
        uint64_t pakette, aygitta, boy;
    };
    std::vector<Aralik> mAraliklar;
    uint64_t mBoy = 0;
    int mFd = -1;
};

uint32_t s2(const uint8_t* p) {
    return p[0] | uint32_t{p[1]} << 8;
}
uint32_t s4(const uint8_t* p) {
    return s2(p) | s2(p + 2) << 16;
}

struct Girdi {
    uint64_t yer = 0;
    uint64_t boy = 0;
};

/** Where the stored entry [ad] of the zip lies. The end of the zip may carry a comment: the signature is in it. */
bool bul(const Paket& p, const std::string& ad, Girdi* g) {
    size_t n = static_cast<size_t>(std::min<uint64_t>(p.boy(), 65535 + 22));
    std::vector<uint8_t> son(n);
    if (n < 22 || !p.oku(son.data(), n, p.boy() - n)) return false;
    // the record that reaches exactly to the end of the file is the real one
    size_t i = n - 22;
    while (!(s4(&son[i]) == 0x06054b50 && i + 22 + s2(&son[i + 20]) == n)) {
        if (i-- == 0) return false;
    }
    uint32_t sayi = s2(&son[i + 10]), boy = s4(&son[i + 12]), yer = s4(&son[i + 16]);
    std::vector<uint8_t> liste(boy);
    if (boy > (16u << 20) || !p.oku(liste.data(), boy, yer)) return false;
    size_t k = 0;
    for (uint32_t s = 0; s < sayi; s++) {
        if (k + 46 > liste.size() || s4(&liste[k]) != 0x02014b50) return false;
        uint32_t adBoy = s2(&liste[k + 28]), ek = s2(&liste[k + 30]), not_ = s2(&liste[k + 32]);
        if (k + 46 + adBoy > liste.size()) return false;
        if (std::string(reinterpret_cast<char*>(&liste[k + 46]), adBoy) == ad) {
            uint8_t bas[30];
            uint32_t basYeri = s4(&liste[k + 42]);
            if (s2(&liste[k + 10]) != 0 || !p.oku(bas, sizeof(bas), basYeri) || s4(bas) != 0x04034b50) return false;
            g->boy = s4(&liste[k + 24]);
            g->yer = uint64_t{basYeri} + 30 + s2(&bas[26]) + s2(&bas[28]);
            return g->boy <= p.boy() && g->yer <= p.boy() - g->boy;
        }
        k += 46 + adBoy + ek + not_;
    }
    return false;
}

/** Buffers of one worker; the piece's one lies on whole blocks, as reading past the page cache asks for. */
struct Tampon {
    explicit Tampon(size_t boy, size_t sikisik) : sikisik(sikisik), acan(ZSTD_createDCtx()) {
        if (posix_memalign(reinterpret_cast<void**>(&ham), 4096, boy) != 0) ham = nullptr;
    }
    ~Tampon() {
        free(ham);
        ZSTD_freeDCtx(acan);
    }
    uint8_t* ham = nullptr;
    std::vector<uint8_t> sikisik;
    ZSTD_DCtx* acan;
};

struct Kurulum {
    Paket paket;
    Girdi veri;
    Dizin d;
    int hedef = -1;
    /** The same partition, read past the page cache: from the flash itself. */
    int hedefDogrudan = -1;
    size_t enBuyuk = 0;
    std::atomic<uint32_t> yazilan{0}, duran{0}, yeniden{0};

    /** Piece [i] of the new system in [t].ham; false when the package does not give it as the index says. */
    bool parca(size_t i, Tampon* t) const {
        const Parca& p = d.parcalar[i];
        size_t n = d.boy(i);
        if (p.boy == 0) {
            memset(t->ham, 0, n);
        } else {
            if (!paket.oku(t->sikisik.data(), p.boy, veri.yer + p.yer)) return false;
            size_t cikan = ZSTD_decompressDCtx(t->acan, t->ham, n, t->sikisik.data(), p.boy);
            if (ZSTD_isError(cikan) || cikan != n) return false;
        }
        return loxy::ozetle(t->ham, n) == p.ozet;
    }

    /** Runs [is] for every piece on all cores; the bar goes from [bas] to [son]. False when one of them said so. */
    bool hepsi(float bas, float son, const std::function<bool(size_t, Tampon*)>& is) {
        std::atomic<size_t> sira{0}, biten{0};
        std::atomic<bool> iyi{true};
        size_t sayi = d.parcalar.size();
        std::vector<std::thread> isciler;
        unsigned kac = std::clamp(std::thread::hardware_concurrency(), 1u, 6u);
        for (unsigned w = 0; w < kac; w++) {
            isciler.emplace_back([&] {
                Tampon t(d.parca, enBuyuk);
                if (t.ham == nullptr || t.acan == nullptr) {
                    iyi = false;
                    return;
                }
                for (size_t i; iyi && (i = sira++) < sayi;) {
                    if (!is(i, &t)) {
                        iyi = false;
                        return;
                    }
                    size_t b = ++biten;
                    de("set_progress %.4f", bas + (son - bas) * static_cast<float>(b) / static_cast<float>(sayi));
                }
            });
        }
        for (std::thread& t : isciler) t.join();
        return iyi;
    }

    bool dene() {
        return hepsi(0.f, 0.15f, [this](size_t i, Tampon* t) {
            if (d.parcalar[i].boy == 0 || parca(i, t)) return true;
            de("log loxy_parca_bozuk: %zu", i);
            return false;
        });
    }

    bool yazParca(size_t i, Tampon* t) {
        // a bad read gets two more chances
        for (int kez = 0; kez < 3; kez++) {
            if (parca(i, t)) return yazTam(hedef, t->ham, d.boy(i), static_cast<uint64_t>(i) * d.parca);
        }
        return false;
    }

    bool yaz() {
        return hepsi(0.15f, 0.8f, [this](size_t i, Tampon* t) {
            size_t n = d.boy(i);
            uint64_t yer = static_cast<uint64_t>(i) * d.parca;
            if (okuTam(hedef, t->ham, n, yer) && loxy::ozetle(t->ham, n) == d.parcalar[i].ozet) {
                duran++;
                return true;
            }
            if (!yazParca(i, t)) {
                de("log loxy_yazma_hatasi: %zu errno %d", i, errno);
                return false;
            }
            yazilan++;
            return true;
        });
    }

    bool bosalt() const { return fsync(hedef) == 0 && (ioctl(hedef, BLKFLSBUF, 0) == 0 || errno == ENOTTY || errno == EINVAL); }

    bool karsilastir() {
        if (!bosalt()) return false;
        std::atomic<bool> degisti{false};
        bool iyi = hepsi(0.8f, 1.f, [this, &degisti](size_t i, Tampon* t) {
            size_t n = d.boy(i);
            uint64_t yer = static_cast<uint64_t>(i) * d.parca;
            for (int kez = 0; kez < 3; kez++) {
                if (okuTam(hedefDogrudan, t->ham, n, yer) && loxy::ozetle(t->ham, n) == d.parcalar[i].ozet) return true;
                yeniden++;
                degisti = true;
                if (!yazParca(i, t) || fsync(hedef) != 0) return false;
            }
            de("log loxy_okunan_farkli: %zu", i);
            return false;
        });
        return iyi && (!degisti || bosalt());
    }
};

#ifdef __ANDROID__
std::string ozellik(const char* ad) {
    char d[PROP_VALUE_MAX] = {};
    __system_property_get(ad, d);
    return d;
}

/** The system partition of this phone, "" when it is not to be found. */
std::string bolumYolu(const std::string& ad) {
    for (const char* k : {"/dev/block/by-name/", "/dev/block/platform/bootdevice/by-name/"}) {
        std::string y = k + ad;
        if (access(y.c_str(), F_OK) == 0) return y;
    }
    return "";
}

/** Nobody may be using the partition: recovery mounts it in some of its menus. */
bool ayir(int fd) {
    struct stat s;
    if (fstat(fd, &s) != 0 || !S_ISBLK(s.st_mode)) return false;
    for (int kez = 0; kez < 2; kez++) {
        FILE* f = fopen("/proc/self/mountinfo", "re");
        if (f == nullptr) return false;
        std::vector<std::string> yerler;
        char satir[4096];
        while (fgets(satir, sizeof(satir), f) != nullptr) {
            unsigned buyuk, kucuk;
            char kok[1024], yer[1024];
            if (sscanf(satir, "%*d %*d %u:%u %1023s %1023s", &buyuk, &kucuk, kok, yer) == 4 && makedev(buyuk, kucuk) == s.st_rdev) yerler.push_back(yer);
        }
        fclose(f);
        if (yerler.empty()) return true;
        for (auto y = yerler.rbegin(); y != yerler.rend(); ++y) umount2(y->c_str(), 0);
    }
    return false;
}
#endif

/** It ends before anything was written: the phone goes back to Android as it was, and Android says why. */
int vazgec(const char* neden) {
    de("log loxy_sonuc: %s", neden);
    de("ui_print %s", neden);
    // recovery treats a failure as something the user has to deal with in its menu; nothing happened here
    return EXIT_SUCCESS;
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 4) return EXIT_FAILURE;
    gBoru = fdopen(atoi(argv[2]), "w");
    if (gBoru == nullptr) return EXIT_FAILURE;
    de("progress 1.0 0");

    Kurulum k;
    Girdi dizinYeri;
    if (!k.paket.ac(argv[3])) return vazgec("paket_acilmadi");
    if (!bul(k.paket, "loxy/sistem.dizin", &dizinYeri) || !bul(k.paket, "loxy/sistem.veri", &k.veri) || dizinYeri.boy > (64u << 20)) {
        return vazgec("paket_eksik");
    }
    std::string metin(static_cast<size_t>(dizinYeri.boy), '\0');
    if (!k.paket.oku(metin.data(), metin.size(), dizinYeri.yer) || !loxy::oku(metin, k.veri.boy, &k.d)) return vazgec("dizin_bozuk");
    for (const Parca& p : k.d.parcalar) k.enBuyuk = std::max<size_t>(k.enBuyuk, p.boy);

    // boot is shared with the iOS dual boot, everything else belongs to the phone itself: the system partition or nothing
    if (k.d.bolum != "system") return vazgec("bolum_yasak");
#ifdef __ANDROID__
    if (k.d.cihaz != ozellik("ro.product.system.device") && k.d.cihaz != ozellik("ro.product.vendor.device")) return vazgec("baska_telefon");
    std::string yol = bolumYolu(k.d.bolum);
#else
    const char* deneme = getenv("LOXY_KUR_HEDEF");  // a file on the computer, for the tests
    std::string yol = deneme != nullptr ? deneme : "";
#endif
    k.hedef = open(yol.c_str(), O_RDWR | O_CLOEXEC);
    if (k.hedef < 0) return vazgec("bolum_yok");
#ifdef __ANDROID__
    if (!ayir(k.hedef)) return vazgec("bolum_kullanimda");
#endif
    uint64_t boy = 0;
    struct stat s;
    if (ioctl(k.hedef, BLKGETSIZE64, &boy) != 0 && fstat(k.hedef, &s) == 0) boy = static_cast<uint64_t>(s.st_size);
    if (boy != k.d.boyut) return vazgec("bolum_boyu");
    k.hedefDogrudan = open(yol.c_str(), O_RDONLY | O_DIRECT | O_CLOEXEC);
    if (k.hedefDogrudan < 0) k.hedefDogrudan = k.hedef;

    if (!k.dene()) return vazgec("paket_bozuk");
    bool iyi = k.yaz() && k.karsilastir();
    de("log loxy_yazilan: %u", k.yazilan.load());
    de("log loxy_duran: %u", k.duran.load());
    de("log loxy_yeniden: %u", k.yeniden.load());
    sync();
    if (!iyi) {
        // half of the new system lies there: recovery restarts and does it again
        de("log loxy_sonuc: yarim");
        de("retry_update");
        return EXIT_FAILURE;
    }
    de("log loxy_sonuc: kuruldu %" PRIu64, k.d.yapi);
    de("set_progress 1.0");
    return EXIT_SUCCESS;
}
