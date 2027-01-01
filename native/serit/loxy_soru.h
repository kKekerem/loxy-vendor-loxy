/*
 * Copyright (C) 2027 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
#pragma once

#include <cstdint>
#include <string>
#include <vector>

#include "loxy_tuval.h"
#include "loxy_yazi.h"

namespace loxy {

enum class Dokunma { BASLADI, OYNADI, BITTI };

/** What the last stage of an update would do to the apps. Every figure is the caller's; -1 stands for "not known". */
struct DerlemeSorusu {
  struct Uygulama {
    std::string ad;
    int64_t dex = 0;     // bytes of code in the app
    int64_t sonra = -1;  // bytes of code once it is compiled: the app's own and the processor's
    bool secili = true;
  };
  bool secimli = false;  // the profile "custom": each app is chosen here
  bool kayitli = false;  // the choice comes from the last time
  std::string profil;    // what the profile does, in one sentence
  int64_t bos = -1;      // bytes that are free
  std::vector<Uygulama> uygulama;
};

enum class Cevap { YOK, BASLA, GEC };

/** A size as the phone's Settings write it: "84 MB", "1,24 GB". */
std::string boyutYaz(int64_t bayt, bool turkce);

/**
 * Item 406.9g: before the apps are compiled the phone says what it is about to do: which apps, how much code they hold now and
 * about how much it will be. It begins only after a yes. Whoever does not touch the screen for a minute finds the phone started
 * without it.
 */
class Soru {
 public:
  Soru(const DerlemeSorusu& d, bool turkce, const Renk& ana, float en);

  void dokun(Dokunma d, float x, float y);
  void adim(float sn);
  /** [guc]: how visible; [in]: how far below its place it still is. */
  void ciz(Tuval* t, const Yazi& yazi, float guc, float in) const;

  Cevap cevap() const { return cevap_; }
  const std::string& profil() const { return d_.profil; }
  bool secili(size_t i) const { return d_.uygulama[i].secili; }
  size_t sayi() const { return d_.uygulama.size(); }
  /** True when this choice is to be there again the next time. */
  bool kaydet() const { return kaydet_; }

 private:
  enum Yer { HICBIR, LISTE, HEPSI, KAYDET, GEC, BASLA };

  const char* dil(const char* tr, const char* en) const { return turkce_ ? tr : en; }
  Kutu kart() const;
  Kutu liste() const;
  Kutu kaydetKutusu() const;
  Kutu dugme(bool sag) const;
  Yer nerede(float x, float y) const;
  int satir(float y) const;
  float boy() const;
  void topla();

  DerlemeSorusu d_;
  const bool turkce_;
  const Renk ana_;
  const float en_, sol_;
  std::vector<Yay> isaret_;  // the mark of each app, 0..1
  Yay dexYay_{170.f, 1.f}, sonraYay_{170.f, 1.f};  // in megabytes
  bool sonraBelli_ = true;
  size_t secilen_ = 0;
  bool kaydet_;
  Yay kaydetYayi_{800.f, 0.78f};
  Yay basla_{700.f, 0.56f, 1.f}, gec_{700.f, 0.56f, 1.f}, basilabilir_{170.f, 1.f, 1.f};

  float kay_ = 0.f, hiz_ = 0.f;  // how far the list is scrolled down
  Yer basili_ = HICBIR;
  float bx_ = 0.f, by_ = 0.f, sonY_ = 0.f;
  bool suruklendi_ = false;
  float kalan_ = 60.f;
  Cevap cevap_ = Cevap::YOK;
};

}  // namespace loxy
