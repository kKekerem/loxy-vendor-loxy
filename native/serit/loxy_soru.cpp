/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include "loxy_soru.h"

#include <algorithm>
#include <cmath>
#include <cstdio>

namespace loxy {
namespace {

constexpr float SATIR = 148.f;           // 60 dp
constexpr Renk KART{13.f, 13.f, 15.f};   // LoxyColors.CELL_DARK
constexpr float SURE = 60.f;             // without a touch for so many seconds the phone starts as it is

/** A stroke with round ends. */
void cizgi(Tuval* t, float x0, float y0, float x1, float y1, float w, const Renk& c, float a) {
  const float dx = x1 - x0, dy = y1 - y0, l2 = std::max(0.0001f, dx * dx + dy * dy), r = w / 2.f;
  for (int y = static_cast<int>(std::floor(std::min(y0, y1) - r)) - 1; y <= static_cast<int>(std::max(y0, y1) + r) + 1; y++) {
    for (int x = static_cast<int>(std::floor(std::min(x0, x1) - r)) - 1; x <= static_cast<int>(std::max(x0, x1) + r) + 1; x++) {
      const float px = static_cast<float>(x) + 0.5f - x0, py = static_cast<float>(y) + 0.5f - y0;
      const float k = sinirla((px * dx + py * dy) / l2);
      t->ustune(x, y, c, a * sinirla(r + 0.5f - std::hypot(px - dx * k, py - dy * k)));
    }
  }
}

Kutu buyut(const Kutu& k, float o) {
  const float x = k.ortaX(), y = k.ortaY();
  return {x + (k.x0 - x) * o, y + (k.y0 - y) * o, x + (k.x1 - x) * o, y + (k.y1 - y) * o};
}

/** White on a strong colour, black on a light one. */
Renk ustYazi(const Renk& c) { return c.parlak() > 0.66f ? SIYAH : BEYAZ; }

}  // namespace

std::string boyutYaz(int64_t bayt, bool turkce) {
  if (bayt < 0) return "–";
  if (bayt < 500) return "0 MB";
  const double b = static_cast<double>(bayt);
  char s[32];
  if (b >= 999.5e6) {
    snprintf(s, sizeof(s), b >= 99.95e9 ? "%.0f GB" : b >= 9.995e9 ? "%.1f GB" : "%.2f GB", b / 1e9);
  } else if (b >= 999.5e3) {
    snprintf(s, sizeof(s), b >= 9.95e6 ? "%.0f MB" : "%.1f MB", b / 1e6);
  } else {
    snprintf(s, sizeof(s), "%.0f KB", std::max(1., b / 1e3));
  }
  std::string z = s;
  if (turkce) std::replace(z.begin(), z.end(), '.', ',');
  return z;
}

Soru::Soru(const DerlemeSorusu& d, bool turkce, const Renk& ana, float en)
    : d_(d), turkce_(turkce), ana_(ana), en_(en), sol_((en - 1080.f) / 2.f), kaydet_(d.kayitli) {
  for (const auto& u : d_.uygulama) isaret_.emplace_back(520.f, 0.62f, u.secili ? 1.f : 0.f);
  kaydetYayi_.koy(kaydet_ ? 1.f : 0.f);
  topla();
  dexYay_.koy(dexYay_.hedefi());
  sonraYay_.koy(sonraYay_.hedefi());
}

Kutu Soru::kart() const { return {sol_ + 48.f, 728.f, sol_ + 1032.f, d_.secimli ? 1884.f : 2024.f}; }
Kutu Soru::liste() const {
  const Kutu k = kart();
  return {k.x0, k.y0 + 240.f, k.x1, k.y1};
}
Kutu Soru::kaydetKutusu() const { return {sol_ + 48.f, 1904.f, sol_ + 1032.f, 2024.f}; }
Kutu Soru::dugme(bool sag) const { return sag ? Kutu{sol_ + 548.f, 2050.f, sol_ + 1032.f, 2160.f} : Kutu{sol_ + 48.f, 2050.f, sol_ + 532.f, 2160.f}; }

float Soru::boy() const {
  const Kutu l = liste();
  return std::max(0.f, static_cast<float>(d_.uygulama.size()) * SATIR + 24.f - (l.y1 - l.y0));
}

int Soru::satir(float y) const {
  const int i = static_cast<int>(std::floor((y - liste().y0 + kay_) / SATIR));
  return i >= 0 && i < static_cast<int>(d_.uygulama.size()) ? i : -1;
}

void Soru::topla() {
  double dex = 0., sonra = 0.;
  secilen_ = 0;
  sonraBelli_ = true;
  for (const auto& u : d_.uygulama) {
    if (!u.secili) continue;
    secilen_++;
    dex += static_cast<double>(u.dex);
    sonra += static_cast<double>(std::max<int64_t>(u.sonra, 0));
    if (u.sonra < 0) sonraBelli_ = false;
  }
  dexYay_.hedef(static_cast<float>(dex / 1e6));
  sonraYay_.hedef(static_cast<float>(sonra / 1e6));
  basilabilir_.hedef(secilen_ > 0 ? 1.f : 0.f);
}

Soru::Yer Soru::nerede(float x, float y) const {
  for (const bool sag : {false, true}) {
    const Kutu k = dugme(sag);
    if (Kutu{k.x0, k.y0 - 12.f, k.x1, k.y1 + 40.f}.icinde(x, y)) return sag ? BASLA : GEC;
  }
  if (d_.secimli) {
    if (kaydetKutusu().icinde(x, y)) return KAYDET;
    const Kutu k = kart();
    if (Kutu{k.x1 - 420.f, k.y0 + 150.f, k.x1, k.y0 + 240.f}.icinde(x, y)) return HEPSI;
  }
  return liste().icinde(x, y) ? LISTE : HICBIR;
}

void Soru::dokun(Dokunma d, float x, float y) {
  if (cevap_ != Cevap::YOK) return;
  kalan_ = SURE;
  switch (d) {
    case Dokunma::BASLADI:
      basili_ = nerede(x, y);
      bx_ = x;
      by_ = sonY_ = y;
      suruklendi_ = basili_ == LISTE && std::fabs(hiz_) > 120.f;  // a finger that stops the list chooses nothing
      if (basili_ == LISTE) hiz_ = 0.f;
      if (basili_ == BASLA && secilen_ > 0) basla_.hedef(0.95f);
      if (basili_ == GEC) gec_.hedef(0.95f);
      break;
    case Dokunma::OYNADI:
      if (std::hypot(x - bx_, y - by_) > 26.f) suruklendi_ = true;
      if (basili_ == LISTE && suruklendi_) {
        // beyond its ends the list follows only half
        const bool dis = kay_ < 0.f || kay_ > boy();
        kay_ -= (y - sonY_) * (dis ? 0.45f : 1.f);
        hiz_ = (sonY_ - y) * 60.f;
      }
      sonY_ = y;
      break;
    case Dokunma::BITTI: {
      const Yer yer = nerede(x, y);
      basla_.hedef(1.f);
      gec_.hedef(1.f);
      if (yer == basili_ && !suruklendi_) {
        if (yer == LISTE && d_.secimli) {
          if (const int i = satir(y); i >= 0) {
            auto& u = d_.uygulama[static_cast<size_t>(i)];
            u.secili = !u.secili;
            topla();
          }
        } else if (yer == HEPSI) {
          const bool hepsi = secilen_ < d_.uygulama.size();
          for (auto& u : d_.uygulama) u.secili = hepsi;
          topla();
        } else if (yer == KAYDET) {
          kaydet_ = !kaydet_;
        } else if (yer == GEC) {
          cevap_ = Cevap::GEC;
        } else if (yer == BASLA && secilen_ > 0) {
          cevap_ = Cevap::BASLA;
        }
      }
      basili_ = HICBIR;
      break;
    }
  }
}

void Soru::adim(float sn) {
  for (size_t i = 0; i < isaret_.size(); i++) {
    isaret_[i].hedef(d_.uygulama[i].secili ? 1.f : 0.f);
    isaret_[i].adim(sn);
  }
  kaydetYayi_.hedef(kaydet_ ? 1.f : 0.f);
  for (Yay* q : {&dexYay_, &sonraYay_, &kaydetYayi_, &basla_, &gec_, &basilabilir_}) q->adim(sn);

  if (basili_ != LISTE) {
    kay_ += hiz_ * sn;
    hiz_ *= std::exp(-2.6f * sn);
    const float dis = kay_ < 0.f ? kay_ : kay_ > boy() ? kay_ - boy() : 0.f;
    if (dis != 0.f) {
      hiz_ *= std::exp(-14.f * sn);
      kay_ -= dis * (1.f - std::exp(-12.f * sn));
      if (std::fabs(dis) < 0.5f) {
        kay_ -= dis;
        hiz_ = 0.f;
      }
    }
  }
  if (cevap_ == Cevap::YOK && basili_ == HICBIR) {
    kalan_ -= sn;
    if (kalan_ <= 0.f) cevap_ = Cevap::GEC;
  }
}

void Soru::ciz(Tuval* t, const Yazi& yazi, float guc, float in) const {
  const auto kaydir = [&](const Kutu& k) { return Kutu{k.x0, k.y0 + in, k.x1, k.y1 + in}; };
  const Kutu k = kaydir(kart()), l = kaydir(liste());
  const auto boyut = [&](float mb) { return boyutYaz(static_cast<int64_t>(static_cast<double>(std::max(0.f, mb)) * 1e6), turkce_); };

  t->parca(k, 84.f, KART, 1.f, guc);
  const float g = (k.x1 - k.x0 - 48.f) / 3.f;
  const std::pair<std::string, const char*> sayilar[] = {
      {boyut(dexYay_.deger()), dil("Dex kodu", "Dex code")},
      {sonraBelli_ ? boyut(sonraYay_.deger()) : "–", dil("Derlenince, tahmini", "Once compiled, about")},
      {boyutYaz(d_.bos, turkce_), dil("Boş yer", "Free space")},
  };
  for (size_t i = 0; i < 3; i++) {
    const float x = k.x0 + 24.f + g * (static_cast<float>(i) + 0.5f);
    yazi.ortala(t, Yazi::BASLIK, sayilar[i].first, x, k.y0 + 88.f, BEYAZ, guc);
    yazi.ortala(t, Yazi::GUNLUK, sayilar[i].second, x, k.y0 + 128.f, GRI, guc);
  }

  const std::string kac = std::to_string(d_.uygulama.size());
  const std::string soz = d_.secimli ? std::to_string(secilen_) + " / " + kac + dil(" uygulama seçili", " apps chosen") : kac + dil(" uygulama derlenecek", " apps to compile");
  yazi.yaz(t, Yazi::SATIR, soz, k.x0 + 48.f, k.y0 + 206.f, GRI, guc);
  if (d_.secimli) {
    const std::string h = secilen_ < d_.uygulama.size() ? dil("Hepsini seç", "Choose all") : dil("Seçimi kaldır", "Choose none");
    yazi.yaz(t, Yazi::DUGME, h, k.x1 - 48.f - yazi.en(Yazi::DUGME, h), k.y0 + 206.f, ana_, guc);
  }

  // the list; rows come and go at its edges without being cut through
  t->kes(static_cast<int>(l.y0), static_cast<int>(l.y1) - 2);
  const int ilk = std::max(0, static_cast<int>(kay_ / SATIR));
  for (int i = ilk; i < static_cast<int>(d_.uygulama.size()); i++) {
    const float y = l.y0 + static_cast<float>(i) * SATIR - kay_;
    if (y > l.y1) break;
    const auto& u = d_.uygulama[static_cast<size_t>(i)];
    const float a = guc * sinirla((y + SATIR - 40.f - l.y0) / 60.f) * sinirla((l.y1 - y - 30.f) / 70.f);
    if (a <= 0.004f) continue;
    const float sag = d_.secimli ? 150.f : 48.f;
    yazi.yaz(t, Yazi::DUGME, yazi.sigdir(Yazi::DUGME, u.ad, l.x1 - l.x0 - 48.f - sag), l.x0 + 48.f, y + 66.f, BEYAZ, a);
    yazi.yaz(t, Yazi::GUNLUK, boyutYaz(u.dex, turkce_) + (u.sonra >= 0 ? dil(" · derlenince ", " · once compiled ") + boyutYaz(u.sonra, turkce_) : ""), l.x0 + 48.f, y + 106.f,
             GRI, a);
    if (!d_.secimli) continue;
    const float cx = l.x1 - 48.f - 31.f, cy = y + SATIR / 2.f, s = isaret_[static_cast<size_t>(i)].deger();
    t->parca({cx - 31.f, cy - 31.f, cx + 31.f, cy + 31.f}, 31.f, BEYAZ, 0.07f, a);
    if (s > 0.02f) {
      t->nokta(cx, cy, 31.f * std::min(s, 1.08f), ana_, a * sinirla(s * 3.f));
      const float w = sinirla(s * 1.6f - 0.6f), bir = sinirla(w / 0.36f), iki = sinirla((w - 0.36f) / 0.64f);
      if (bir > 0.f) cizgi(t, cx - 13.f, cy + 1.f, cx - 13.f + 9.f * bir, cy + 1.f + 9.f * bir, 5.4f, ustYazi(ana_), a);
      if (iki > 0.f) cizgi(t, cx - 4.f, cy + 10.f, cx - 4.f + 18.f * iki, cy + 10.f - 20.f * iki, 5.4f, ustYazi(ana_), a);
    }
  }
  t->kes(0, t->boy());

  if (d_.secimli) {
    const Kutu q = kaydir(kaydetKutusu());
    t->parca(q, 60.f, KART, 1.f, guc);
    yazi.ortasina(t, Yazi::DUGME, dil("Seçimi kaydet", "Remember the choice"), q.x0 + 48.f + yazi.en(Yazi::DUGME, dil("Seçimi kaydet", "Remember the choice")) / 2.f, q.ortaY(), BEYAZ, guc);
    const float s = kaydetYayi_.deger(), x1 = q.x1 - 36.f, x0 = x1 - 129.f, yy = q.ortaY();
    t->parca({x0, yy - 38.f, x1, yy + 38.f}, 38.f, karis(Renk{58.f, 58.f, 62.f}, ana_, sinirla(s)), 1.f, guc);
    const float cx = x0 + 38.f + (x1 - x0 - 76.f) * s;
    t->nokta(cx, yy, 31.f, BEYAZ, guc);
  }

  const Kutu sol = buyut(kaydir(dugme(false)), gec_.deger()), sag = buyut(kaydir(dugme(true)), basla_.deger());
  t->parca(sol, 55.f, BEYAZ, 0.10f, guc);
  yazi.ortasina(t, Yazi::DUGME, dil("Şimdi değil", "Not now"), sol.ortaX(), sol.ortaY(), BEYAZ, guc);
  const float var = ara(0.35f, 1.f, sinirla(basilabilir_.deger()));
  t->parca(sag, 55.f, ana_, 1.f, guc * var);
  yazi.ortasina(t, Yazi::DUGME, dil("Başlat", "Start"), sag.ortaX(), sag.ortaY(), ustYazi(ana_), guc * var);

  const std::string sn = std::to_string(static_cast<int>(std::ceil(std::max(0.f, kalan_))));
  yazi.ortala(t, Yazi::GUNLUK, turkce_ ? "Dokunmazsan " + sn + " saniye sonra derlemeden açılır" : "Starts without it in " + sn + " seconds unless you touch the screen", en_ / 2.f, 2226.f, GRI,
              guc);
}

}  // namespace loxy
