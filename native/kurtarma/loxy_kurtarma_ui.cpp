/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include <stdlib.h>
#include <time.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdarg>
#include <cstdio>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include <android-base/stringprintf.h>
#include <android-base/strings.h>

#include "loxy_kaynak.h"
#include "loxy_sahne.h"
#include "minui/minui.h"
#include "recovery_ui/device.h"
#include "recovery_ui/screen_ui.h"

using android::base::StartsWith;
using android::base::StringPrintf;
using loxy::Sahne;

/**
 * Items 406.6 and 406.8: recovery while it installs an update shows the first two stages of loxy::Sahne; the boot animation
 * goes on with the third. AOSP's robot, its bar and its translated pictures are not used.
 *
 * What native/kur tells it beyond recovery's own commands comes as "ui_print loxy_…" (see there). The log it shows is the
 * system's whole log, nothing left out: the kernel's from its first line on (init and the drivers write there too) and recovery's
 * own file, into which everything goes that recovery and the installer say. Android itself does not run here; its log joins in
 * the boot animation.
 *
 * How the update looks is chosen in Settings and travels with the order, "--loxy_sahne=nokta:0091ff"; recovery.cpp puts it into
 * the environment.
 */
class LoxyKurtarmaUI : public ScreenRecoveryUI {
 public:
  ~LoxyKurtarmaUI() override {
    dur_ = true;
    if (cizen_.joinable()) cizen_.join();
  }

  bool Init(const std::string& locale) override {
    basladi_ = simdi();
    turkce_ = locale.empty() || StartsWith(locale, "tr");
    setenv("LOXY_DIL", turkce_ ? "tr" : "en", 1);  // the installer writes its log in the same language
    if (!ScreenRecoveryUI::Init(locale)) return false;
    yuzey_ = GRSurface::Create(static_cast<size_t>(ScreenWidth()), static_cast<size_t>(ScreenHeight()), static_cast<size_t>(ScreenWidth()) * 4, 4);
    if (yuzey_ == nullptr) return false;
    cizen_ = std::thread(&LoxyKurtarmaUI::surekliCiz, this);
    return true;
  }

  void SetBackground(Icon icon) override {
    {
      std::lock_guard<std::mutex> k(kilit_);
      if (icon == INSTALLING_UPDATE && sahne_ == nullptr) kur();
      if (icon == ERROR && sahne_ != nullptr) sahne_->son(yarim_ ? loxy::Son::YARIM : loxy::Son::OLMADI);
    }
    ScreenRecoveryUI::SetBackground(icon);
  }

  /** The base class measures its own bar's picture to skip what would not be seen; there is no such picture. */
  void SetProgress(float fraction) override {
    {
      std::lock_guard<std::mutex> lg(updateMutex);
      if (progressBarType == DETERMINATE) progress = std::max(progress, loxy::sinirla(fraction));
    }
    std::lock_guard<std::mutex> k(kilit_);
    // before the installer begins it is recovery itself that checks the signature of the whole package
    if (sahne_ == nullptr || kurucu_) return;
    imza_ = std::max(imza_, loxy::sinirla(fraction));
    sahne_->oran(IMZA * imza_);
    sahne_->is(StringPrintf(turkce_ ? "Paketin imzası denetleniyor · %%%d" : "Checking the package's signature · %d%%", static_cast<int>(imza_ * 100.f)));
  }

 protected:
  /** The base class goes through frames of its own and must find one. */
  void LoadAnimation() override {
    loop_frames_.clear();
    loop_frames_.push_back(GRSurface::Create(1, 1, 4, 4));
    intro_done_ = true;
  }

  // While the scene is on screen it has a thread of its own, at the speed of the display; the base class only draws its text.
  void update_progress_locked() override {
    if (show_text) ScreenRecoveryUI::update_progress_locked();
  }

  void update_screen_locked() override {
    if (show_text || !kurulumda()) ScreenRecoveryUI::update_screen_locked();
  }

  void draw_background_locked() override {
    pagesIdentical = false;
    gr_color(0, 0, 0, 255);
    gr_clear();
    if (current_icon_ != ERASING && current_icon_ != NO_COMMAND) return;
    const GRSurface* soz = GetCurrentText();
    if (soz == nullptr) return;
    gr_color(255, 255, 255, 255);
    DrawTextIcon((ScreenWidth() - static_cast<int>(gr_get_width(soz))) / 2, ScreenHeight() / 2, soz);
  }

  void draw_foreground_locked() override {}

  void PrintV(const char* fmt, bool copy_to_stdout, va_list ap) override {
    va_list ap2;
    va_copy(ap2, ap);
    std::string s;
    android::base::StringAppendV(&s, fmt, ap2);
    va_end(ap2);
    char ne;
    size_t no, biten, kac, bayt;
    float hiz;
    if (sscanf(s.c_str(), "loxy_parca:%c %zu %zu %zu %zu %f", &ne, &no, &biten, &kac, &bayt, &hiz) == 6 && kac > 0) {
      std::lock_guard<std::mutex> k(kilit_);
      if (sahne_ != nullptr) parca(ne, biten, kac, bayt, hiz);
      return;
    }
    ScreenRecoveryUI::PrintV(fmt, copy_to_stdout, ap);
    if (!StartsWith(s, SONUC)) return;
    const std::string sonuc = s.substr(sizeof(SONUC) - 1);
    bool kuruldu = StartsWith(sonuc, "kuruldu");
    {
      std::lock_guard<std::mutex> k(kilit_);
      if (sahne_ == nullptr) return;
      if (StartsWith(sonuc, "yarim")) {
        yarim_ = true;
        return;
      }
      if (kuruldu) {
        // the last stage and the sign come when the new system has started
        sahne_->oran(1.f);
        sahne_->is(turkce_ ? "Yeniden başlatılıyor, sırada uygulamalar var" : "Restarting, the apps are next");
      } else {
        sahne_->son(loxy::Son::OLMADI);
      }
    }
    // recovery restarts the phone at once after this; it has to be seen first
    sleep(kuruldu ? 2 : 5);
  }

 private:
  static constexpr char SONUC[] = "loxy_sonuc:";
  static constexpr float IMZA = 0.06f, ACMA = 0.14f;  // of the first stage: the signature, and trying the whole package

  static double simdi() {
    timespec t;
    clock_gettime(CLOCK_BOOTTIME, &t);
    return static_cast<double>(t.tv_sec) + static_cast<double>(t.tv_nsec) / 1e9;
  }

  bool kurulumda() const { return current_icon_ == INSTALLING_UPDATE || current_icon_ == ERROR; }

  void kur() {
    sahne_ = std::make_unique<Sahne>(ScreenWidth(), ScreenHeight(), sira(), Sahne::Ayar::oku(getenv("LOXY_SAHNE"), turkce_));
    dokunus_ = std::make_unique<loxy::Dokunus>(ScreenWidth(), ScreenHeight());
    kayit_ = std::make_unique<loxy::DosyaKuyrugu>("/tmp/recovery.log");
    cekirdek_ = std::make_unique<loxy::CekirdekKaydi>();
    sahne_->is(turkce_ ? "Paket açılıyor" : "Opening the package");
  }

  void parca(char ne, size_t biten, size_t kac, size_t bayt, float hiz) {
    if (!kurucu_) kurulum_ = simdi();
    kurucu_ = true;
    const float o = static_cast<float>(biten) / static_cast<float>(kac);
    const int b = static_cast<int>(biten), k = static_cast<int>(kac), h = static_cast<int>(hiz);
    if (hiz > 0.f) hiz_ = hiz_ <= 0.f ? hiz : hiz_ + (hiz - hiz_) * 0.12f;
    if (ne == 'k') {
      sahne_->asama(1);
      sahne_->oran(o);
      sahne_->is(StringPrintf(turkce_ ? "Parça %d / %d geri okunuyor · %d MB/sn" : "Piece %d of %d is read back · %d MB/s", b, k, h));
      okunan_ += bayt;
    } else if (ne == 'a') {
      sahne_->oran(IMZA + ACMA * o);
      sahne_->is(StringPrintf(turkce_ ? "Paket açılıp deneniyor · parça %d / %d" : "Trying the package · piece %d of %d", b, k));
      return;  // nothing has been written yet: nothing falls into the round
    } else {
      sahne_->oran(IMZA + ACMA + (1.f - IMZA - ACMA) * o);
      sahne_->is(ne == 'd' ? StringPrintf(turkce_ ? "Parça %d / %d zaten yerinde" : "Piece %d of %d is there already", b, k)
                           : StringPrintf(turkce_ ? "Parça %d / %d yazılıyor · %d MB/sn" : "Writing piece %d of %d · %d MB/s", b, k, h));
      if (ne == 'y') yazilan_ += bayt;
    }
    sahne_->vur();
  }

  /** Recovery's own log: "[   12.345678] words"; the lines of the installer begin with "loxy_<importance> ". */
  void satir(const std::string& s) {
    double sn = 0.;
    size_t bas = 0;
    if (sscanf(s.c_str(), "[%lf]", &sn) == 1) bas = std::min(s.size(), s.find(']') + 2);
    std::string soz = s.substr(std::min(bas, s.size()));
    Sahne::Onem o = Sahne::Onem::AZ;
    if (StartsWith(soz, "loxy_") && soz.size() > 7 && soz[6] == ' ') {
      o = soz[5] == 'h' ? Sahne::Onem::HATA : soz[5] == 'u' ? Sahne::Onem::UYARI : soz[5] == 'a' ? Sahne::Onem::AZ : Sahne::Onem::DUZ;
      soz.erase(0, 7);
    } else if (StartsWith(soz, "E:") || StartsWith(soz, "W:") || StartsWith(soz, "I:")) {
      o = soz[0] == 'E' ? Sahne::Onem::HATA : soz[0] == 'W' ? Sahne::Onem::UYARI : Sahne::Onem::AZ;
      soz.erase(0, 2);
    }
    if (!soz.empty()) yeni_.push_back({basladi_ + sn, o, soz});
  }

  /** What both logs have to say since the last frame, in the order in which it happened. */
  void gunlukler() {
    yeni_.clear();
    const int enCok = ilkOkuma_ ? 1 << 20 : 120;
    ilkOkuma_ = false;
    cekirdek_->oku(enCok, [this](Sahne::Onem o, double t, const std::string& s) { yeni_.push_back({t, o, s}); });
    kayit_->oku(enCok, [this](const std::string& s) { satir(s); });
    std::stable_sort(yeni_.begin(), yeni_.end(), [](const Satir& a, const Satir& b) { return a.sn < b.sn; });
    for (const Satir& s : yeni_) sahne_->gunluk(s.onem, loxy::zamanYaz(s.sn, turkce_), s.soz);
  }

  void olculer() {
    const double t = simdi();
    if (t - olculdu_ < 0.5) return;
    olculdu_ = t;
    const auto yaz = [&](const char* bicim, double v) {
      std::string s = StringPrintf(bicim, v);
      if (turkce_) std::replace(s.begin(), s.end(), '.', ',');
      return s;
    };
    const bool okuma = okunan_ > 0;
    sahne_->olcu(0, turkce_ ? (okuma ? "Okunan" : "Yazılan") : okuma ? "Read" : "Written", yaz("%.2f GB", static_cast<double>(okuma ? okunan_ : yazilan_) / 1e9));
    sahne_->olcu(1, turkce_ ? "Hız" : "Speed", hiz_ > 0.f ? yaz(turkce_ ? "%.0f MB/sn" : "%.0f MB/s", hiz_) : "–");
    const float c = sicaklik_.oku();
    sahne_->olcu(2, turkce_ ? "İşlemci" : "Processor", c > 0.f ? yaz("%.0f °C", c) : "–");
    const int gecen = kurulum_ > 0. ? static_cast<int>(t - kurulum_) : 0;
    sahne_->olcu(3, turkce_ ? "Geçen" : "Elapsed", StringPrintf("%02d:%02d", gecen / 60, gecen % 60));
  }

  static loxy::Tuval::Sira sira() {
    switch (gr_pixel_format()) {
      case PixelFormat::ARGB:
      case PixelFormat::BGRA:
        return loxy::Tuval::Sira::BGRX;
      case PixelFormat::RGBA:
        return loxy::Tuval::Sira::XRGB;
      default:
        return loxy::Tuval::Sira::RGBX;
    }
  }

  void surekliCiz() {
    auto son = std::chrono::steady_clock::now();
    while (!dur_) {
      const auto bas = std::chrono::steady_clock::now();
      const float sn = std::chrono::duration<float>(bas - son).count();
      bool gorunur;
      {
        std::lock_guard<std::mutex> lg(updateMutex);
        gorunur = kurulumda() && !show_text;
      }
      {
        std::lock_guard<std::mutex> k(kilit_);
        gorunur = gorunur && sahne_ != nullptr;
        if (gorunur) {
          gunlukler();
          olculer();
          dokunus_->oku(sahne_.get());
          sahne_->adim(sn);
          sahne_->ciz(yuzey_->data(), yuzey_->row_bytes);
        }
      }
      if (gorunur) {
        std::lock_guard<std::mutex> lg(updateMutex);
        if (kurulumda() && !show_text) {
          gr_color(0, 0, 0, 255);
          DrawSurface(yuzey_.get(), 0, 0, ScreenWidth(), ScreenHeight(), 0, 0);
          gr_flip();
        }
      }
      son = bas;
      // gr_flip waits for the display; the rest of the time belongs to those who wait for the locks
      std::this_thread::sleep_until(std::max(bas + std::chrono::microseconds(15600), std::chrono::steady_clock::now() + std::chrono::milliseconds(1)));
    }
  }

  std::mutex kilit_;  // the scene and everything that feeds it; never taken together with updateMutex
  std::unique_ptr<Sahne> sahne_;
  std::unique_ptr<loxy::Dokunus> dokunus_;
  std::unique_ptr<loxy::DosyaKuyrugu> kayit_;
  std::unique_ptr<loxy::CekirdekKaydi> cekirdek_;
  struct Satir {
    double sn;
    Sahne::Onem onem;
    std::string soz;
  };
  std::vector<Satir> yeni_;
  bool ilkOkuma_ = true;
  loxy::Sicaklik sicaklik_;
  std::unique_ptr<GRSurface> yuzey_;
  std::thread cizen_;
  std::atomic<bool> dur_{false};
  bool turkce_ = true, yarim_ = false, kurucu_ = false;
  double basladi_ = 0., kurulum_ = 0., olculdu_ = 0.;
  float imza_ = 0.f, hiz_ = 0.f;
  uint64_t yazilan_ = 0, okunan_ = 0;
};

Device* make_device() {
  return new Device(new LoxyKurtarmaUI);
}
