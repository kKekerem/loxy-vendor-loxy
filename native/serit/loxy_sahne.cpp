/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include "loxy_sahne.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <ctime>

namespace loxy {
namespace {

// Places on a screen of 1080 x 2340. One dp is 2.475 pixels on this phone's panel.
constexpr float GUNLUK_ARA = 39.f;       // from line to line in the log
constexpr size_t GUNLUK_COK = 12000;     // the whole log of a start fits in; what is older leaves at the top
constexpr Renk KART{13.f, 13.f, 15.f};   // LoxyColors.CELL_DARK
constexpr Renk MAVI{0.f, 145.f, 255.f}, ACIK_MAVI{60.f, 211.f, 254.f};  // LoxyColors.BLUE and CYAN, dark
constexpr Renk TURUNCU{255.f, 146.f, 48.f}, KIRMIZI{255.f, 66.f, 69.f};

/** The angle of a colour on the circle, in degrees; -1 for a grey. */
float ton(const Renk& c) {
  const float b = std::max({c.r, c.g, c.b}), k = std::min({c.r, c.g, c.b}), f = b - k;
  if (f < 24.f) return -1.f;
  const float h = b == c.r ? (c.g - c.b) / f : b == c.g ? 2.f + (c.b - c.r) / f : 4.f + (c.r - c.g) / f;
  return h < 0.f ? h * 60.f + 360.f : h * 60.f;
}

/** White, blue, the main colour. When the main colour is a blue itself, the blue before it is the light one. */
std::array<Renk, 3> renkler(const Renk& ana) {
  const float h = ton(ana);
  return {BEYAZ, h > 185.f && h < 250.f ? ACIK_MAVI : MAVI, ana};
}

Kutu buyut(const Kutu& k, float o) {
  const float x = k.ortaX(), y = k.ortaY();
  return {x + (k.x0 - x) * o, y + (k.y0 - y) * o, x + (k.x1 - x) * o, y + (k.y1 - y) * o};
}

}  // namespace

Sahne::Ayar Sahne::Ayar::oku(const char* s, bool turkce) {
  Ayar a;
  a.turkce = turkce;
  a.tohum = static_cast<uint32_t>(time(nullptr));
  if (s == nullptr) return a;
  if (strncmp(s, "damla", 5) == 0) a.mod = Mod::DAMLA;
  unsigned renk;
  const char* iki = strchr(s, ':');
  if (iki != nullptr && sscanf(iki + 1, "%6x", &renk) == 1) {
    a.ana = {static_cast<float>(renk >> 16 & 255), static_cast<float>(renk >> 8 & 255), static_cast<float>(renk & 255)};
  }
  return a;
}

Sahne::Sahne(int en, int boy, Tuval::Sira sira, const Ayar& ayar)
    : t_(en, boy, sira),
      turkce_(ayar.turkce),
      en_(static_cast<float>(en)),
      boy_(static_cast<float>(boy)),
      sol_((static_cast<float>(en) - 1080.f) / 2.f),
      mod_(ayar.mod),
      bicim_(ayar.mod == Mod::NOKTA ? noktaBicimi(en, boy, ayar.tohum) : damlaBicimi(en, boy, ayar.tohum)),
      yilan_(ayar.tohum) {
  d_.renk = renkler(ayar.ana);
  baslikGorunen_ = baslik();
  altGorunen_ = altSoz();
  baslikVar_.hedef(1.f);
}

const char* Sahne::baslik() const {
  switch (son_) {
    case Son::OLDU: return dil("Güncelleme tamamlandı", "Update complete");
    case Son::OLMADI: return dil("Güncelleme kurulamadı", "The update was not installed");
    case Son::YARIM: return dil("Kurulum yarıda kaldı", "The installation stopped halfway");
    case Son::YOK: break;
  }
  if (soruda_) return dil("Uygulamalar optimize edilsin mi?", "Optimize your apps?");
  return d_.asama == 0   ? dil("Yeni sistem kuruluyor", "Installing the new system")
         : d_.asama == 1 ? dil("Kurulum doğrulanıyor", "Checking the installation")
                         : dil("Uygulamalar optimize ediliyor", "Optimizing your apps");
}

const char* Sahne::altSoz() const {
  switch (son_) {
    case Son::OLDU: return dil("Telefon açılıyor", "Starting your phone");
    case Son::OLMADI: return dil("Telefon önceki sistemiyle açılıyor", "Starting with the previous system");
    case Son::YARIM: return dil("Telefonu kapatıp açınca kaldığı yerden sürer", "It goes on when you restart the phone");
    case Son::YOK: break;
  }
  return soruda_ ? soru_->profil().c_str() : "";
}

void Sahne::sor(const DerlemeSorusu& d) {
  if (son_ != Son::YOK) return;
  soru_ = std::make_unique<Soru>(d, turkce_, d_.renk[2], en_);
  soruda_ = true;
  acik_ = false;
}

void Sahne::asama(int a) {
  if (a <= asamaIstenen_ || son_ != Son::YOK) return;
  asamaIstenen_ = std::min(a, 2);
  oranIstenen_ = 0.f;
  // the first thing that is ever heard may be the last stage: after a restart there is nothing to fill up before
  if (gunlukNo_ == 0 && oran_.deger() < 0.01f) {
    d_.asama = asamaIstenen_;
    baslikGorunen_ = baslik();
  }
}

void Sahne::oran(float o) { oranIstenen_ = std::max(oranIstenen_, sinirla(o)); }

void Sahne::olcu(int i, const std::string& ad, const std::string& deger) { olcu_[static_cast<size_t>(i)] = {ad, deger}; }

void Sahne::gunluk(Onem o, const std::string& zaman, const std::string& soz) {
  const Kutu k = kart();
  const float zamanEn = 118.f;
  bool ilk = true;
  for (const std::string& s : yazi_.bol(Yazi::GUNLUK, soz, k.x1 - k.x0 - 72.f - zamanEn, 24.f)) {
    gunluk_.push_back({o, ilk ? zaman : "", ilk ? s : "   " + s});
    ilk = false;
    gunlukNo_++;
    // who reads something further up keeps it where it is
    if (kay_ > 1.f) {
      kay_ += GUNLUK_ARA;
    } else {
      yeniSatir_.koy(std::min(3.f, yeniSatir_.deger() + 1.f));
      yeniSatir_.hedef(0.f);
    }
  }
  while (gunluk_.size() > GUNLUK_COK) gunluk_.pop_front();
}

void Sahne::son(Son s) {
  if (s == Son::YOK || son_ != Son::YOK) return;
  son_ = s;
  acik_ = false;
  soruda_ = false;
}

Kutu Sahne::dugme() const {
  const float x = en_ / 2.f, yy = y(2096.f, 2160.f), g = y(204.f, 132.f);
  return buyut({x - g, yy - 55.f, x + g, yy + 55.f}, dugmeBas_.y.deger());
}

Kutu Sahne::secici() const {
  const float x = en_ / 2.f;
  return {x - 292.f, 716.f, x + 292.f, 812.f};
}

Kutu Sahne::kart() const { return {sol_ + 48.f, 848.f, sol_ + 1032.f, 2068.f}; }

Kutu Sahne::alan() const {
  constexpr float H = 62.f;
  const float g = H * Yilan::EN, b = H * Yilan::BOY, x = en_ / 2.f, yy = 1504.f;
  return {x - g / 2.f, yy - b / 2.f, x + g / 2.f, yy + b / 2.f};
}

Sahne::Yer Sahne::nerede(float x, float yy) const {
  if (son_ != Son::YOK) return HICBIR;
  const Kutu d = dugme();
  if (Kutu{d.x0 - 24.f, d.y0 - 24.f, d.x1 + 24.f, d.y1 + 60.f}.icinde(x, yy)) return DUGME;
  if (!acik_) return HICBIR;
  const Kutu s = secici();
  if (Kutu{s.x0, s.y0 - 16.f, s.x1, s.y1 + 16.f}.icinde(x, yy)) return x < s.ortaX() ? SOL : SAG;
  if (oyun_) return OYUN;  // a finger steers from wherever it is
  return kart().icinde(x, yy) ? GUNLUK : HICBIR;
}

void Sahne::secim(bool oyun) {
  if (oyun && !oyun_ && yilan_.bitti()) yilan_.basla();
  if (!oyun) sona_ = true;  // to the log, and to what is written there right now
  oyun_ = oyun;
}

void Sahne::dokun(Dokunma d, float x, float yy) {
  if (soruda_) {
    soru_->dokun(d, x, yy);
    return;
  }
  switch (d) {
    case Dokunma::BASLADI:
      basili_ = nerede(x, yy);
      bx_ = x;
      by_ = sonY_ = yy;
      suruklendi_ = false;
      if (basili_ == DUGME) dugmeBas_.y.hedef(0.95f);
      if (basili_ == SOL || basili_ == SAG) seciciBas_.y.hedef(0.965f);
      if (basili_ == GUNLUK) {
        kayHiz_ = 0.f;
        sona_ = false;
      }
      break;
    case Dokunma::OYNADI: {
      const float dx = x - bx_, dy = yy - by_;
      if (basili_ == GUNLUK) {
        kay_ += yy - sonY_;
        kayHiz_ = (yy - sonY_) * 60.f;
      }
      if (basili_ == OYUN && std::max(std::fabs(dx), std::fabs(dy)) > 38.f) {
        yilan_.don(std::fabs(dx) > std::fabs(dy) ? (dx > 0.f ? Yilan::Yon::SAG : Yilan::Yon::SOL) : dy > 0.f ? Yilan::Yon::ALT : Yilan::Yon::UST);
        // from here on the next turn is measured: one stroke of the finger can steer more than once
        bx_ = x;
        by_ = yy;
        suruklendi_ = true;
      }
      if (std::hypot(dx, dy) > 30.f) suruklendi_ = true;
      sonY_ = yy;
      break;
    }
    case Dokunma::BITTI: {
      const Yer yer = nerede(x, yy);
      dugmeBas_.y.hedef(1.f);
      seciciBas_.y.hedef(1.f);
      if (basili_ == DUGME && yer == DUGME) {
        acik_ = !acik_;
        sona_ = true;
      }
      if ((basili_ == SOL || basili_ == SAG) && (yer == SOL || yer == SAG)) secim(yer == SAG);
      if (basili_ == OYUN && !suruklendi_ && yilan_.bitti()) yilan_.basla();
      basili_ = HICBIR;
      break;
    }
  }
}

void Sahne::tus(bool yukari) {
  if (son_ != Son::YOK || soruda_) return;
  if (!acik_) {
    acik_ = true;
    oyun_ = !yukari;
  } else if (!oyun_) {
    kayHiz_ = yukari ? 2400.f : -2400.f;
  } else if (yilan_.bitti()) {
    yilan_.basla();
  } else {
    yilan_.cevir(!yukari);
  }
}

float Sahne::gunlukBoyu() const {
  const Kutu k = kart();
  return std::max(0.f, static_cast<float>(gunluk_.size()) * GUNLUK_ARA - (k.y1 - k.y0 - 196.f));
}

void Sahne::adim(float sn) {
  sn = std::min(sn, 0.05f);
  // a stage is seen to fill up before the next one begins
  const bool sonra = asamaIstenen_ > d_.asama;
  oran_.hedef(son_ == Son::OLDU || sonra ? 1.f : oranIstenen_);
  oran_.adim(sn);
  if (sonra && oran_.deger() > 0.992f) {
    d_.asama++;
    oran_.koy(0.f);
  }

  acilis_.hedef(acik_ ? 1.f : 0.f);
  oyunYayi_.hedef(oyunda() ? 1.f : 0.f);
  seciciYayi_.hedef(oyun_ ? 1.f : 0.f);
  if (soru_ != nullptr) soru_->adim(sn);
  if (soruda_ && soru_->cevap() != Cevap::YOK) soruda_ = false;
  soruYayi_.hedef(soruda_ ? 1.f : 0.f);
  for (Yay* q : {&acilis_, &oyunYayi_, &seciciYayi_, &dugmeBas_.y, &seciciBas_.y, &yeniSatir_, &soruYayi_}) q->adim(sn);
  if (oyunda() && oyunYayi_.deger() > 0.8f && son_ == Son::YOK) yilan_.adim(sn);

  // the log glides on and comes back from beyond its ends like everything else on the phone
  if (sona_) {
    kayHiz_ = 0.f;
    kay_ *= std::exp(-11.f * sn);
    if (kay_ < 0.5f) {
      kay_ = 0.f;
      sona_ = false;
    }
  } else if (basili_ != GUNLUK) {
    kay_ += kayHiz_ * sn;
    kayHiz_ *= std::exp(-2.6f * sn);
    const float dis = kay_ < 0.f ? kay_ : kay_ > gunlukBoyu() ? kay_ - gunlukBoyu() : 0.f;
    if (dis != 0.f) {
      kayHiz_ *= std::exp(-14.f * sn);
      kay_ -= dis * (1.f - std::exp(-12.f * sn));
      if (std::fabs(dis) < 0.5f) {
        kay_ -= dis;
        kayHiz_ = 0.f;
      }
    }
  }

  const bool nokta = mod_ == Mod::NOKTA;
  d_.oran = sinirla(oran_.deger());
  d_.son = son_;
  d_.acik = yukarida();
  d_.oyun = oyunYayi_.deger();
  d_.cx = en_ / 2.f;
  d_.cy = nokta ? y(760.f, 292.f) : y(820.f, 318.f);
  d_.r = nokta ? y(290.f, 128.f) : y(270.f, 132.f);
  const float x = en_ / 2.f;
  d_.yazi = {Kutu{x - 170.f, y(1100.f, 450.f), x + 170.f, y(1230.f, 510.f)}, Kutu{x - 340.f, y(1262.f, 540.f), x + 340.f, y(1448.f, 690.f)},
             Kutu{x - 300.f, y(2044.f, 2110.f), x + 300.f, y(2240.f, 2220.f)}};
  d_.alan = alan();
  d_.yilan = &yilan_;
  for (; vurus_ > 0; vurus_--) bicim_->vur();
  bicim_->adim(sn, d_);
  if (son_ != Son::YOK && bicim_->bitti()) durus_ += sn;

  // what stands there goes before what is new comes: two lines are never read through each other
  const std::string b = baslik(), a = altSoz();
  baslikVar_.hedef(b == baslikGorunen_ ? 1.f : 0.f);
  baslikVar_.adim(sn);
  if (b != baslikGorunen_ && baslikVar_.deger() < 0.06f) {
    baslikGorunen_ = b;
    altGorunen_ = a;
  }
  sayiVar_.hedef(son_ == Son::YOK && !soruda_ ? 1.f : 0.f);
  sayiVar_.adim(sn);
  kapsulVar_.hedef(son_ == Son::YOK ? 1.f : 0.f);
  kapsulVar_.adim(sn);
  isArasi_ += sn;
  if (is_ != isGorunen_ && isArasi_ > 0.1f) {
    isGorunen_ = is_;
    isArasi_ = 0.f;
  }
}

void Sahne::yazilar() {
  const float x = en_ / 2.f, var = sinirla(baslikVar_.deger()), kay = baslikVar_.hedefi() > 0.5f ? (1.f - var) * 14.f : 0.f;
  const float by = y(1310.f, 578.f), iy = y(1372.f, 632.f);
  yazi_.ortala(&t_, Yazi::BASLIK, baslikGorunen_, x, by + kay, BEYAZ, var);
  const bool bitis = !altGorunen_.empty();
  const std::string& alt = bitis ? altGorunen_ : isGorunen_;
  yazi_.ortala(&t_, Yazi::SATIR, yazi_.sigdir(Yazi::SATIR, alt, 920.f), x, iy + (bitis ? kay : 0.f), GRI, bitis ? var : son_ == Son::YOK ? 1.f : var);

  // the percentage: inside the round of the drops, under the globe of the points
  const float sayi = sinirla(sayiVar_.deger());
  if (sayi > 0.004f) {
    const int yuz = static_cast<int>(sinirla(oran_.deger()) * 100.f + 0.5f);
    const std::string s = turkce_ ? "%" + std::to_string(yuz) : std::to_string(yuz) + "%";
    if (mod_ == Mod::NOKTA) {
      const float o = sinirla(oyunYayi_.deger());
      yazi_.sayi(&t_, s, x, ara(y(1168.f, 484.f), 330.f, o), ara(y(0.86f, 0.44f), 1.1f, o), sayi);
    } else {
      yazi_.sayi(&t_, s, d_.cx, d_.cy, y(1.f, 0.5f), sayi);
    }
  }

  // the three stages, each in its colour
  const float g = 150.f, aralik = 16.f, ky = y(1436.f, 674.f), bas = x - (3.f * g + 2.f * aralik) / 2.f, kapsul = sinirla(kapsulVar_.deger());
  for (int i = 0; i < 3 && kapsul > 0.004f; i++) {
    const float kx = bas + static_cast<float>(i) * (g + aralik), dolu = i < d_.asama ? 1.f : i == d_.asama ? sinirla(oran_.deger()) : 0.f;
    t_.parca({kx, ky - 6.f, kx + g, ky + 6.f}, 6.f, BEYAZ, 0.10f, kapsul);
    if (dolu > 0.001f) t_.dolu({kx, ky - 6.f, kx + 12.f + (g - 12.f) * dolu, ky + 6.f}, 6.f, d_.renk[static_cast<size_t>(i)], kapsul * sinirla(dolu * 40.f));
  }
}

void Sahne::gunlukCiz() {
  const float acik = sinirla(acilis_.deger() * 1.6f - 0.6f), oyun = sinirla(oyunYayi_.deger());
  if (acik <= 0.004f) return;
  const float in = (1.f - acilis_.deger()) * 220.f;
  const auto kaydir = [&](Kutu k) { return Kutu{k.x0, k.y0 + in, k.x1, k.y1 + in}; };

  // log or snake
  const Kutu s = buyut(kaydir(secici()), seciciBas_.y.deger());
  const float yari = (s.x1 - s.x0 - 16.f) / 2.f, sec = seciciYayi_.deger();
  t_.parca(s, 48.f, BEYAZ, 0.08f, acik);
  const float bx = s.x0 + 8.f + yari * sinirla(sec, -0.02f, 1.02f);
  t_.parca({bx, s.y0 + 8.f, bx + yari, s.y1 - 8.f}, 40.f, BEYAZ, 0.16f, acik);
  yazi_.ortasina(&t_, Yazi::DUGME, dil("Günlük", "Log"), s.x0 + 8.f + yari * 0.5f, s.ortaY(), karis(BEYAZ, GRI, sinirla(sec)), acik);
  yazi_.ortasina(&t_, Yazi::DUGME, dil("Yılan", "Snake"), s.x0 + 8.f + yari * 1.5f, s.ortaY(), karis(GRI, BEYAZ, sinirla(sec)), acik);

  if (oyun > 0.004f) {
    const float guc = acik * oyun, ust = alan().y0 - 52.f;
    yazi_.yaz(&t_, Yazi::DUGME, dil("Puan ", "Score ") + std::to_string(yilan_.skor()), alan().x0, ust, BEYAZ, guc);
    if (yilan_.enIyi() > 0) {
      const std::string e = dil("En iyi ", "Best ") + std::to_string(yilan_.enIyi());
      yazi_.yaz(&t_, Yazi::DUGME, e, alan().x1 - yazi_.en(Yazi::DUGME, e), ust, GRI, guc);
    }
  }

  const float guc = acik * (1.f - oyun);
  if (guc <= 0.004f) return;
  const Kutu k = kaydir(kart());
  t_.parca(k, 84.f, KART, 1.f, guc);
  const float g = (k.x1 - k.x0 - 72.f) / 4.f;
  for (size_t i = 0; i < 4; i++) {
    const float x = k.x0 + 36.f + g * (static_cast<float>(i) + 0.5f);
    yazi_.ortala(&t_, Yazi::DUGME, olcu_[i].second, x, k.y0 + 78.f, BEYAZ, guc);
    yazi_.ortala(&t_, Yazi::GUNLUK, olcu_[i].first, x, k.y0 + 118.f, GRI, guc);
  }

  const float ust = k.y0 + 152.f, alt = k.y1 - 44.f;
  t_.kes(static_cast<int>(ust), static_cast<int>(alt));
  const float taban = alt - 10.f + std::max(-120.f, kay_) + yeniSatir_.deger() * GUNLUK_ARA;
  const int n = static_cast<int>(gunluk_.size());
  const int son = std::max(0, static_cast<int>((taban - alt) / GUNLUK_ARA) - 1);
  for (int i = son; i < n; i++) {
    const float yy = taban - static_cast<float>(i) * GUNLUK_ARA;
    if (yy < ust - 8.f) break;
    const Satir& l = gunluk_[static_cast<size_t>(n - 1 - i)];
    // lines leave at the top without being cut through
    const float g2 = guc * sinirla((yy - ust) / 60.f) * sinirla((alt + 30.f - yy) / 30.f);
    yazi_.yaz(&t_, Yazi::GUNLUK, l.zaman, k.x0 + 36.f, yy, Renk{110.f, 110.f, 116.f}, g2);
    yazi_.yaz(&t_, Yazi::GUNLUK, l.soz, k.x0 + 36.f + 118.f, yy,
              l.onem == Onem::HATA    ? KIRMIZI
              : l.onem == Onem::UYARI ? TURUNCU
              : l.onem == Onem::AZ    ? GRI
                                      : Renk{230.f, 230.f, 235.f},
              g2);
  }
  t_.kes(0, t_.boy());
}

void Sahne::ciz(uint8_t* piksel, size_t satirBayt) {
  t_.basla(piksel, satirBayt);
  bicim_->ciz(&t_, d_);
  yazilar();
  gunlukCiz();
  if (const float s = sinirla(soruYayi_.deger() * 1.6f - 0.6f); s > 0.004f) soru_->ciz(&t_, yazi_, s, (1.f - soruYayi_.deger()) * 220.f);

  // the button is gone before those of the question stand in its place, and comes back after them
  const float var = sinirla(sayiVar_.deger()) * sinirla(1.f - 3.f * soruYayi_.deger());
  if (var > 0.004f) {
    const Kutu d = dugme();
    const float a = sinirla(acilis_.deger());
    t_.parca(d, 55.f, BEYAZ, 0.10f, var);
    yazi_.ortasina(&t_, Yazi::DUGME, dil("Meraklılar için", "For the curious"), d.ortaX(), d.ortaY(), BEYAZ, var * sinirla(1.f - 2.5f * a));
    yazi_.ortasina(&t_, Yazi::DUGME, dil("Kapat", "Close"), d.ortaX(), d.ortaY(), BEYAZ, var * sinirla(2.5f * a - 1.5f));
    yazi_.ortala(&t_, Yazi::GUNLUK, dil("Telefonu kapatma, bitince kendiliğinden açılır", "Keep it on, it starts by itself when it is done"), en_ / 2.f, 2226.f,
                 GRI, var * sinirla(1.f - 3.f * a));
  }
  if (oyunYayi_.deger() > 0.5f && yilan_.bitti() && son_ == Son::YOK) {
    const Kutu a = alan();
    const float x = a.ortaX(), yy = a.ortaY();
    t_.parca({x - 250.f, yy - 92.f, x + 250.f, yy + 92.f}, 92.f, Renk{36.f, 36.f, 39.f}, 1.f, sinirla(oyunYayi_.deger()));
    yazi_.ortala(&t_, Yazi::DUGME, dil("Bir daha", "Play again"), x, yy + 2.f, BEYAZ, 1.f);
    yazi_.ortala(&t_, Yazi::GUNLUK, dil("Dokun ve başla", "Tap to start"), x, yy + 44.f, GRI, 1.f);
  }
}

}  // namespace loxy
