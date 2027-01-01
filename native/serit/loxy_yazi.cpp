/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include "loxy_yazi.h"

#include <zlib.h>

#include <algorithm>
#include <cmath>

namespace loxy {
namespace {

#include "yazi_veri.inc"

/** The next letter of [s]; a byte that is no UTF-8 is taken as it is. */
uint32_t sonraki(std::string_view s, size_t* i) {
  const auto b = [&](size_t k) { return k < s.size() ? static_cast<uint8_t>(s[k]) : 0u; };
  const uint32_t c = b(*i);
  const int ek = c >= 0xF0 ? 3 : c >= 0xE0 ? 2 : c >= 0xC0 ? 1 : 0;
  uint32_t kod = ek == 3 ? c & 7 : ek == 2 ? c & 15 : ek == 1 ? c & 31 : c;
  for (int k = 1; k <= ek; k++) {
    if ((b(*i + static_cast<size_t>(k)) & 0xC0) != 0x80) {
      (*i)++;
      return '?';
    }
    kod = kod << 6 | (b(*i + static_cast<size_t>(k)) & 63);
  }
  *i += static_cast<size_t>(ek) + 1;
  return kod;
}

const Harf* harf(const Takim& t, uint32_t kod) {
  const Harf* bas = HARF + t.harf;
  const Harf* son = bas + t.harfSayi;
  const Harf* h = std::lower_bound(bas, son, kod, [](const Harf& a, uint32_t k) { return a.kod < k; });
  return h != son && h->kod == kod ? h : nullptr;
}

float cift(const Takim& t, uint32_t a, uint32_t b) {
  const Cift* bas = CIFT + t.cift;
  const Cift* son = bas + t.ciftSayi;
  const uint32_t ne = a << 16 | b;
  const Cift* c = std::lower_bound(bas, son, ne, [](const Cift& x, uint32_t k) { return (static_cast<uint32_t>(x.a) << 16 | x.b) < k; });
  return c != son && c->a == a && c->b == b ? static_cast<float>(c->ara) / 64.f : 0.f;
}

}  // namespace

Yazi::Yazi() : ortu_(HAM) {
  uLongf boy = HAM;
  if (uncompress(ortu_.data(), &boy, VERI, sizeof(VERI)) != Z_OK || boy != HAM) std::fill(ortu_.begin(), ortu_.end(), 0);
}

template <typename F>
float Yazi::gez(Boy b, std::string_view s, F&& her) const {
  const Takim& t = TAKIM[b];
  float x = 0.f;
  uint32_t once = 0;
  for (size_t i = 0; i < s.size();) {
    uint32_t kod = sonraki(s, &i);
    if (kod < 32 && kod != '\t') continue;  // ends of lines and other marks nobody is meant to see
    const Harf* h = harf(t, kod == '\t' ? ' ' : kod);
    if (h == nullptr) h = harf(t, kod = '?');
    if (h == nullptr) continue;
    if (once != 0) x += cift(t, once, h->kod);
    her(*h, x);
    x += static_cast<float>(h->ilerle) / 64.f;
    once = h->kod;
  }
  return x;
}

float Yazi::en(Boy b, std::string_view s) const {
  return gez(b, s, [](const Harf&, float) {});
}

float Yazi::buyuk(Boy b) const { return static_cast<float>(TAKIM[b].ust); }

void Yazi::yaz(Tuval* t, Boy b, std::string_view s, float x, float taban, const Renk& renk, float guc) const {
  if (guc <= 0.004f) return;
  gez(b, s, [&](const Harf& h, float kay) {
    // letters stand on whole pixels sideways and move by parts of a pixel up and down: words rise without stepping
    const int xi = static_cast<int>(std::lround(x + kay)) + h.sol;
    const float ust = taban + static_cast<float>(h.ust);
    const int yi = static_cast<int>(std::floor(ust));
    const float k = ust - static_cast<float>(yi);
    if (yi + h.boy < t->kesUst() || yi >= t->kesAlt()) return;
    const uint8_t* o = &ortu_[h.yer];
    for (int j = 0; j <= h.boy; j++) {
      for (int i = 0; i < h.en; i++) {
        const float a = j < h.boy ? o[j * h.en + i] : 0.f, c = j > 0 ? o[(j - 1) * h.en + i] : 0.f;
        t->ustune(xi + i, yi + j, renk, (a + (c - a) * k) / 255.f * guc);
      }
    }
  });
}

void Yazi::ortala(Tuval* t, Boy b, std::string_view s, float x, float taban, const Renk& renk, float guc) const {
  yaz(t, b, s, x - en(b, s) / 2.f, taban, renk, guc);
}

void Yazi::ortasina(Tuval* t, Boy b, std::string_view s, float x, float y, const Renk& renk, float guc) const {
  ortala(t, b, s, x, std::round(y + buyuk(b) / 2.f), renk, guc);
}

void Yazi::sayi(Tuval* t, std::string_view s, float x, float y, float olcek, float guc) const {
  if (guc <= 0.004f || olcek <= 0.02f) return;
  const float sol = x - en(SAYI, s) * olcek / 2.f, taban = y + buyuk(SAYI) * olcek / 2.f, adim = 1.f / olcek;
  // smaller than it was made: every pixel is the mean of what falls on it
  const int kac = std::max(1, static_cast<int>(std::ceil(adim - 0.01f)));
  gez(SAYI, s, [&](const Harf& h, float kay) {
    const float hx = sol + (kay + static_cast<float>(h.sol)) * olcek, hy = taban + static_cast<float>(h.ust) * olcek;
    const uint8_t* o = &ortu_[h.yer];
    const auto al = [&](float u, float v) {
      const int i = static_cast<int>(std::floor(u)), j = static_cast<int>(std::floor(v));
      const float fu = u - static_cast<float>(i), fv = v - static_cast<float>(j);
      const auto p = [&](int a, int b) { return a < 0 || b < 0 || a >= h.en || b >= h.boy ? 0.f : static_cast<float>(o[b * h.en + a]); };
      return ara(ara(p(i, j), p(i + 1, j), fu), ara(p(i, j + 1), p(i + 1, j + 1), fu), fv);
    };
    for (int py = static_cast<int>(std::floor(hy)); static_cast<float>(py) < hy + static_cast<float>(h.boy) * olcek + 1.f; py++) {
      for (int px = static_cast<int>(std::floor(hx)); static_cast<float>(px) < hx + static_cast<float>(h.en) * olcek + 1.f; px++) {
        float top = 0.f;
        for (int b = 0; b < kac; b++) {
          for (int a = 0; a < kac; a++) {
            const float ou = (static_cast<float>(a) + 0.5f) / static_cast<float>(kac), ov = (static_cast<float>(b) + 0.5f) / static_cast<float>(kac);
            top += al((static_cast<float>(px) + ou - hx) * adim - 0.5f, (static_cast<float>(py) + ov - hy) * adim - 0.5f);
          }
        }
        if (top <= 0.f) continue;
        const float murekkep = sinirla((t->parlak(px, py) - 0.50f) * 8.f);
        t->ustune(px, py, karis(BEYAZ, SIYAH, murekkep), top / static_cast<float>(kac * kac) / 255.f * guc);
      }
    }
  });
}

std::vector<std::string> Yazi::bol(Boy b, const std::string& s, float genis, float girinti) const {
  std::vector<std::string> cikti;
  size_t bas = 0;
  while (bas < s.size()) {
    const float yer = cikti.empty() ? genis : genis - girinti;
    size_t son = bas, bosluk = 0;
    float x = 0.f;
    while (son < s.size()) {
      size_t i = son;
      sonraki(s, &i);
      const float w = en(b, std::string_view(s).substr(son, i - son));
      if (x + w > yer && son > bas) break;
      x += w;
      if (s[son] == ' ') bosluk = son;
      son = i;
    }
    // at a space when there is one in the second half, else in the middle of the word
    if (son < s.size() && bosluk > bas + (son - bas) / 2) son = bosluk;
    cikti.push_back(s.substr(bas, son - bas));
    bas = son;
    while (bas < s.size() && s[bas] == ' ') bas++;
  }
  if (cikti.empty()) cikti.emplace_back();
  return cikti;
}

std::string Yazi::sigdir(Boy b, const std::string& s, float genis) const {
  if (en(b, s) <= genis) return s;
  size_t son = s.size();
  while (son > 0 && en(b, s.substr(0, son) + "…") > genis) {
    do son--;
    while (son > 0 && (static_cast<uint8_t>(s[son]) & 0xC0) == 0x80);
  }
  return s.substr(0, son) + "…";
}

}  // namespace loxy
