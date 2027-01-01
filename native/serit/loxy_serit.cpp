/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#include "loxy_serit.h"

#include <zlib.h>

#include <algorithm>
#include <cmath>
#include <cstring>

namespace loxy {
namespace {

#include "serit_veri.inc"

// the order of YAZILAR in serit_uret.py
enum { Y_GUNCELLENIYOR, Y_GUNCELLENIYOR_ALT, Y_HAZIRLANIYOR, Y_ACILIYOR, Y_KURULAMADI, Y_KURULAMADI_ALT, Y_YARIM, Y_YARIM_ALT };
static_assert(YAZI_SAYISI == Y_YARIM_ALT + 1);
constexpr int RAKAM_ILK = YAZI_SAYISI * 2, YUZDE = 10;

// Places inside the piece. One dp is 2.475 pixels on this phone's panel.
constexpr float KAPSUL_EN = 520.f, KAPSUL_BOY = 14.f, KAPSUL_ORTA = 26.f;
constexpr float BASLIK_TABAN = 112.f, ALT_TABAN = 168.f;
constexpr float KENAR = 1.25f;  // half a dp: the razor-thin line of every Loxy part
constexpr float BEYAZ[3] = {255.f, 255.f, 255.f}, GRI[3] = {152.f, 152.f, 159.f};

float sinirla(float v, float a, float b) { return std::min(b, std::max(a, v)); }

/** Signed distance to a capsule lying on the x axis between x0 and x1 (outer ends) around cy. */
float uzaklik(float x, float y, float x0, float x1, float cy, float r) {
  float px = sinirla(x, x0 + r, x1 - r);
  return std::hypot(x - px, y - cy) - r;
}

/** Where the words of a state are: {title, line under it or -1}. */
struct Soz {
  int baslik, alt;
};

Soz soz(Serit::Hal h) {
  switch (h) {
    case Serit::Hal::GUNCELLENIYOR: return {Y_GUNCELLENIYOR, Y_GUNCELLENIYOR_ALT};
    case Serit::Hal::HAZIRLANIYOR: return {Y_HAZIRLANIYOR, -1};
    case Serit::Hal::ACILIYOR: return {Y_ACILIYOR, -1};
    case Serit::Hal::KURULAMADI: return {Y_KURULAMADI, Y_KURULAMADI_ALT};
    case Serit::Hal::YARIM: return {Y_YARIM, Y_YARIM_ALT};
    case Serit::Hal::YOK: break;
  }
  return {-1, -1};
}

}  // namespace

void Yay::adim(float sn) {
  // small equal steps: a late frame makes the spring neither jump nor blow up
  sn = std::min(sn, 0.1f);
  const int n = std::max(1, static_cast<int>(std::ceil(sn * 480.f)));
  const float dt = sn / n, c = 2.f * z_ * std::sqrt(k_);
  for (int i = 0; i < n; i++) {
    v_ += (k_ * (hedef_ - x_) - c * v_) * dt;
    x_ += v_ * dt;
  }
}

bool Yay::durdu() const { return std::fabs(hedef_ - x_) < 0.001f && std::fabs(v_) < 0.002f; }

struct Serit::Hedef {
  uint8_t* p;
  size_t satir;
  Sira sira;

  /** Lays a colour over a pixel with the given strength. */
  void ustune(int x, int y, const float renk[3], float a) const {
    if (x < 0 || y < 0 || x >= EN || y >= BOY || a <= 0.f) return;
    uint8_t* q = p + y * satir + x * 4 + (sira == Sira::XRGB ? 1 : 0);
    a = std::min(a, 1.f);
    for (int i = 0; i < 3; i++) {
      uint8_t& h = q[sira == Sira::BGRX ? 2 - i : i];
      h = static_cast<uint8_t>(h + (renk[i] - h) * a + 0.5f);
    }
  }
};

Serit::Serit(bool turkce) : turkce_(turkce), var_(static_cast<size_t>(Hal::YARIM) + 1, Yay(180.f, 1.f)) {
  for (int i = 0; i < YAZI_SAYISI; i++) yazi_.push_back(ac(i * 2 + (turkce ? 0 : 1)));
  for (int i = 0; i <= YUZDE; i++) rakam_.push_back(ac(RAKAM_ILK + i));
}

Serit::Yazi Serit::ac(int no) {
  const Ortu& o = ORTU[no];
  Yazi y;
  y.ortu.resize(static_cast<size_t>(o.en) * o.boy);
  uLongf boy = y.ortu.size();
  if (uncompress(y.ortu.data(), &boy, VERI + o.yer, o.uzun) != Z_OK || boy != y.ortu.size()) return {};
  y.en = o.en;
  y.boy = o.boy;
  y.ust = o.ust;
  return y;
}

void Serit::hal(Hal h) {
  if (h == hal_) return;
  const bool sayan = h == Hal::GUNCELLENIYOR || h == Hal::HAZIRLANIYOR;
  if (sayan && !gorunur()) oran_.koy(0.f);
  hal_ = h;
  serit_.hedef(sayan ? 1.f : 0.f);
  for (size_t i = 0; i < var_.size(); i++) var_[i].hedef(i == static_cast<size_t>(h) && h != Hal::YOK ? 1.f : 0.f);
}

void Serit::oran(float o) { oran_.hedef(std::max(oran_.hedefi(), sinirla(o, 0.f, 1.f))); }

void Serit::adim(float sn) {
  oran_.adim(sn);
  serit_.adim(sn);
  for (Yay& y : var_) y.adim(sn);
}

bool Serit::durdu() const {
  if (!oran_.durdu() || !serit_.durdu()) return false;
  return std::all_of(var_.begin(), var_.end(), [](const Yay& y) { return y.durdu(); });
}

bool Serit::gorunur() const {
  if (hal_ != Hal::YOK || serit_.deger() > 0.004f) return true;
  return std::any_of(var_.begin(), var_.end(), [](const Yay& y) { return y.deger() > 0.004f; });
}

void Serit::yaz(const Hedef& h, const Yazi& y, float x, float taban, const float renk[3], float guc) const {
  // moved by whole pixels sideways, by parts of a pixel up and down: the words rise without stepping
  const int xi = static_cast<int>(std::lround(x));
  const float ustf = taban + static_cast<float>(y.ust);
  const int yi = static_cast<int>(std::floor(ustf));
  const float kay = ustf - static_cast<float>(yi);
  for (int s = 0; s <= y.boy; s++) {
    for (int c = 0; c < y.en; c++) {
      const float a = s < y.boy ? y.ortu[s * y.en + c] : 0.f, b = s > 0 ? y.ortu[(s - 1) * y.en + c] : 0.f;
      h.ustune(xi + c, yi + s, renk, (a + (b - a) * kay) / 255.f * guc);
    }
  }
}

void Serit::kapsul(const Hedef& h, const float isik[3], float guc) const {
  const float r = KAPSUL_BOY / 2.f, x0 = (EN - KAPSUL_EN) / 2.f, x1 = x0 + KAPSUL_EN;
  // the full part is a capsule too: from the first percent on it is a round drop, never a slice
  const float o = sinirla(oran_.deger(), 0.f, 1.f), d1 = x0 + KAPSUL_BOY + (KAPSUL_EN - KAPSUL_BOY) * o;
  const float dolu = sinirla(o * 60.f, 0.f, 1.f);
  for (int y = static_cast<int>(KAPSUL_ORTA - r) - 2; y <= static_cast<int>(KAPSUL_ORTA + r) + 2; y++) {
    for (int x = static_cast<int>(x0) - 2; x <= static_cast<int>(x1) + 2; x++) {
      const float px = x + 0.5f, py = y + 0.5f, dis = uzaklik(px, py, x0, x1, KAPSUL_ORTA, r);
      const float ic = sinirla(0.5f - dis, 0.f, 1.f);
      if (ic <= 0.f) continue;
      h.ustune(x, y, BEYAZ, ic * 0.10f * guc);
      const float f = uzaklik(px, py, x0, d1, KAPSUL_ORTA, r);
      h.ustune(x, y, isik, sinirla(0.5f - f, 0.f, 1.f) * dolu * guc);
      // the edge line: lit from the top left, all but gone at the bottom right
      const float cizgi = ic * sinirla(dis + KENAR + 0.5f, 0.f, 1.f);
      const float yon = sinirla(0.5f - (py - KAPSUL_ORTA) / KAPSUL_BOY - (px - (x0 + x1) / 2.f) / KAPSUL_EN * 0.35f, 0.f, 1.f);
      h.ustune(x, y, BEYAZ, cizgi * (0.10f + 0.50f * yon) * guc);
    }
  }
}

void Serit::yuzde(const Hedef& h, float guc) const {
  const int n = static_cast<int>(sinirla(oran_.deger(), 0.f, 1.f) * 100.f + 0.5f);
  const Yazi* dizi[4];
  int s = 0;
  const char ham[] = {static_cast<char>(n / 100), static_cast<char>(n / 10 % 10), static_cast<char>(n % 10)};
  if (turkce_) dizi[s++] = &rakam_[YUZDE];
  for (int i = n >= 100 ? 0 : n >= 10 ? 1 : 2; i < 3; i++) dizi[s++] = &rakam_[static_cast<size_t>(ham[i])];
  if (!turkce_) dizi[s++] = &rakam_[YUZDE];
  float en = 0.f;
  for (int i = 0; i < s; i++) en += dizi[i]->en + (i ? 3.f : 0.f);
  float x = (EN - en) / 2.f;
  for (int i = 0; i < s; i++) {
    yaz(h, *dizi[i], x, ALT_TABAN, GRI, guc);
    x += dizi[i]->en + 3.f;
  }
}

void Serit::ciz(uint8_t* piksel, size_t satirBayt, Sira sira) const {
  const Hedef h{piksel, satirBayt, sira};
  for (int y = 0; y < BOY; y++) {
    uint8_t* q = piksel + y * satirBayt;
    for (int x = 0; x < EN; x++, q += 4) {
      q[0] = q[1] = q[2] = q[3] = 0;
      q[sira == Sira::XRGB ? 0 : 3] = 255;
    }
  }
  const float yer = (isik_ - std::floor(isik_)) * KARE;
  const int a = static_cast<int>(yer) % KARE, b = (a + 1) % KARE;
  float isik[3];
  for (int i = 0; i < 3; i++) isik[i] = ISIK[a][i] + (ISIK[b][i] - ISIK[a][i]) * (yer - std::floor(yer));

  if (serit_.deger() > 0.004f) kapsul(h, isik, sinirla(serit_.deger(), 0.f, 1.f));
  for (size_t i = 1; i < var_.size(); i++) {
    const float v = sinirla(var_[i].deger(), 0.f, 1.f);
    if (v <= 0.004f) continue;
    const Hal hal = static_cast<Hal>(i);
    const Soz s = soz(hal);
    // what comes rises into its place, what goes fades where it stands
    const float kay = var_[i].hedefi() > 0.5f ? (1.f - v) * 14.f : 0.f;
    const Yazi& y = yazi(s.baslik);
    yaz(h, y, (EN - y.en) / 2.f, BASLIK_TABAN + kay, BEYAZ, v);
    if (hal == Hal::GUNCELLENIYOR || hal == Hal::HAZIRLANIYOR) yuzde(h, v);
    if (s.alt >= 0) {
      const Yazi& z = yazi(s.alt);
      yaz(h, z, (EN - z.en) / 2.f, (hal == Hal::GUNCELLENIYOR ? ALT_TABAN + 52.f : ALT_TABAN) + kay, GRI, v);
    }
  }
}

}  // namespace loxy
