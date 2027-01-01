/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.parca;

import android.app.NotificationManager;
import android.app.KeyguardManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.location.LocationManager;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.text.format.Formatter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.loxy.common.LoxyColors;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The live tiles of the settings board: connections, Loxy UI, battery, Loxy Secure, brightness, storage, sound, and
 * the ones the user can add. Everything shown is read from the phone and follows it while the board is on screen
 * ({@link #basla}/{@link #dur}); what the phone does not tell is not offered.
 *
 * <p>The host does what an ordinary app may not: {@link #degistir} switches a radio (false = it cannot, the setting's
 * page opens instead), {@link #ac} opens a page, {@link #parlaklikYaz} sets the brightness.
 */
public abstract class ParcaAyarKutulari implements ParcaPano.Kaynak {

    public static final String BAGLANTI = "baglanti";
    public static final String LOXY_UI = "loxyui";
    public static final String PIL = "pil";
    public static final String GUVENLIK = "secure";
    public static final String PARLAKLIK = "parlaklik";
    public static final String DEPOLAMA = "depolama";
    public static final String SES = "ses";
    public static final String COVE = "cove";
    public static final String BILDIRIM = "bildirim";
    public static final String UYGULAMA = "uygulama";
    public static final String KONUM = "konum";
    public static final String TELEFON = "telefon";
    public static final String GOZ = "goz";
    public static final String KOYU_TEMA = "tema";

    public static final String WIFI = "wifi";
    public static final String MOBIL = "mobil";
    public static final String BLUETOOTH = "bluetooth";
    public static final String UCAK = "ucak";

    /** The arrangement before the user changes anything. */
    public static final String ILK_DUZEN =
            "baglanti:4x1 loxyui:2x2 pil:2x1 secure:2x1 parlaklik:4x1 depolama:2x1 ses:2x1";

    private static final String[] RADYOLAR = {WIFI, MOBIL, BLUETOOTH, UCAK};
    private static final String[] RADYO_AD = {"Wi-Fi", "Mobil veri", "Bluetooth", "Uçak modu"};
    private static final int[] RADYO_SEMBOL = {ParcaSembol.WIFI, ParcaSembol.ANTEN, ParcaSembol.BLUETOOTH,
            ParcaSembol.UCAK};
    private static final int[][] RADYO_RENK = {LoxyColors.BLUE, LoxyColors.GREEN, LoxyColors.BLUE,
            LoxyColors.ORANGE};

    protected final Context mContext;
    private final Handler mUi = new Handler(Looper.getMainLooper());
    private ParcaPano mPano;
    private boolean mCalisiyor;

    protected ParcaAyarKutulari(Context c) {
        mContext = c;
    }

    // ------------------------------------------------------------------ what the host does

    /** Opens the page of [ne] (a tile, or one of the four connections). */
    protected abstract void ac(String ne);

    /** Switches [ne]; false = this app may not, its page opens instead. */
    protected boolean degistir(String ne, boolean acik) {
        return false;
    }

    /** Sets the brightness, [k] 0..1 along the slider; false = this app may not. */
    protected boolean parlaklikYaz(float k) {
        return false;
    }

    /** The finger left the brightness slider at [k] (or a key or a screen reader set it there). */
    protected void parlaklikBitti(float k) {
    }

    /** The wallpaper was read later than the page was built: puts {@link #duvar} on the little phone. */
    public final void duvarGeldi() {
        ParcaKutu k = mEkran == null ? null : mEkran.pano().kutu(LOXY_UI);
        if (k != null && k.icerik() instanceof ParcaMiniTelefon) ((ParcaMiniTelefon) k.icerik()).duvar(duvar());
    }

    /** The wallpaper for the little phone, small; null = the little phone shows none. */
    protected Bitmap duvar() {
        return null;
    }

    /** The big picture of the large security tile; null = that tile has only its small size. */
    protected View guvenlikGorseli(Context c) {
        return null;
    }

    /**
     * What a connection that is on is doing ("Ev ağı", "Turkcell", "Kulaklık"); null = this app may not know, the
     * control says only that it is on.
     */
    protected String baglantiOku(String ne) {
        return null;
    }

    /** One line about a tile only the host can read (Cove, eye comfort, ...); null = the tile is not offered. */
    protected String durumOku(String ne) {
        return null;
    }

    /** Whether a switch tile only the host can read is on. */
    protected boolean acikMi(String ne) {
        return false;
    }

    // ------------------------------------------------------------------ the board

    private ParcaPanoEkrani mEkran;

    /** The page these tiles stand on: it opens and closes the "add a tile" sheet with the arranging. */
    void ekran(ParcaPanoEkrani e) {
        mEkran = e;
    }

    @Override
    public void duzenlemeDegisti(ParcaPano p, boolean acik) {
        if (mEkran != null) mEkran.duzenleme(acik);
    }

    /** Follows the phone for [p] from now on (the page came to the front). */
    public void basla(ParcaPano p) {
        mPano = p;
        if (mCalisiyor) return;
        mCalisiyor = true;
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(LocationManager.MODE_CHANGED_ACTION);
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        mContext.registerReceiver(mAlici, f, Context.RECEIVER_EXPORTED);
        mContext.getContentResolver().registerContentObserver(Settings.System.CONTENT_URI, true, mGozlemci);
        mContext.getContentResolver().registerContentObserver(Settings.Global.getUriFor("mobile_data"), true,
                mGozlemci);
        yenile();
    }

    /** The page left the front. */
    public void dur() {
        if (!mCalisiyor) return;
        mCalisiyor = false;
        mContext.unregisterReceiver(mAlici);
        mContext.getContentResolver().unregisterContentObserver(mGozlemci);
        mUi.removeCallbacks(mYenile);
    }

    private final Runnable mYenile = this::yenile;

    private final BroadcastReceiver mAlici = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            sonraYenile();
        }
    };

    private final ContentObserver mGozlemci = new ContentObserver(mUi) {
        @Override
        public void onChange(boolean kendi) {
            sonraYenile();
        }
    };

    /** Several changes at once are one refresh. */
    protected final void sonraYenile() {
        mUi.removeCallbacks(mYenile);
        mUi.postDelayed(mYenile, 40);
    }

    /** Reads the phone again and puts it on the tiles. */
    public void yenile() {
        if (mPano == null) return;
        for (ParcaPano.Tur t : turler()) {
            ParcaKutu k = mPano.kutu(t.kimlik);
            if (k != null) doldur(t.kimlik, k);
        }
    }

    @Override
    public List<ParcaPano.Tur> turler() {
        List<ParcaPano.Tur> l = new ArrayList<>();
        l.add(new ParcaPano.Tur(BAGLANTI, "Bağlantılar", "Wi-Fi, veri, Bluetooth", ParcaSembol.WIFI,
                LoxyColors.BLUE, new int[] {4, 1}, new int[] {2, 2}));
        l.add(new ParcaPano.Tur(LOXY_UI, "Loxy UI", "Görünüm", ParcaSembol.FIRCA, LoxyColors.INDIGO,
                new int[] {2, 2}, new int[] {2, 1}));
        l.add(new ParcaPano.Tur(PIL, "Pil", "Doluluk, şarj", ParcaSembol.PIL, LoxyColors.GREEN, new int[] {2, 1},
                new int[] {2, 2}, new int[] {4, 1}));
        l.add(new ParcaPano.Tur(GUVENLIK, "Loxy Secure", "Kilit, korumalar", ParcaSembol.KILIT, LoxyColors.GREEN,
                gorselVar() ? new int[][] {{2, 1}, {2, 2}} : new int[][] {{2, 1}}));
        l.add(new ParcaPano.Tur(PARLAKLIK, "Parlaklık", "Ekran ışığı", ParcaSembol.GUNES, LoxyColors.ORANGE,
                new int[] {4, 1}, new int[] {2, 1}));
        l.add(new ParcaPano.Tur(DEPOLAMA, "Depolama", "Boş yer", ParcaSembol.DEPOLAMA, LoxyColors.TEAL,
                new int[] {2, 1}, new int[] {2, 2}, new int[] {4, 1}));
        l.add(new ParcaPano.Tur(SES, "Ses", "Medya sesi", ParcaSembol.HOPARLOR_2, LoxyColors.PINK, new int[] {2, 1},
                new int[] {4, 1}));
        if (durumOku(COVE) != null) {
            l.add(new ParcaPano.Tur(COVE, "Cove", "Bağlı cihazlar", ParcaSembol.BAGLI_CIHAZLAR, LoxyColors.CYAN,
                    new int[] {2, 1}));
        }
        l.add(new ParcaPano.Tur(BILDIRIM, "Bildirimler", "Rahatsız etme", ParcaSembol.ZIL, LoxyColors.RED,
                new int[] {2, 1}));
        l.add(new ParcaPano.Tur(UYGULAMA, "Uygulamalar", "Yüklü olanlar", ParcaSembol.IZGARA, LoxyColors.BLUE,
                new int[] {2, 1}));
        l.add(new ParcaPano.Tur(KONUM, "Konum", "Aç, kapat", ParcaSembol.KONUM, LoxyColors.BLUE, new int[] {2, 1}));
        if (durumOku(GOZ) != null) {
            l.add(new ParcaPano.Tur(GOZ, "Göz koruması", "Aç, kapat", ParcaSembol.GOZ, LoxyColors.ORANGE,
                    new int[] {2, 1}));
        }
        l.add(new ParcaPano.Tur(KOYU_TEMA, "Koyu tema", "Aç, kapat", ParcaSembol.AY, LoxyColors.INDIGO,
                new int[] {2, 1}));
        l.add(new ParcaPano.Tur(TELEFON, "Telefon", "Model, güncelleme", ParcaSembol.AKILLI_TELEFON,
                LoxyColors.GRAY, new int[] {2, 1}));
        return l;
    }

    private Boolean mGorselVar;

    private boolean gorselVar() {
        if (mGorselVar == null) mGorselVar = guvenlikGorseli(mContext) != null;
        return mGorselVar;
    }

    @Override
    public String ilkDuzen() {
        return ILK_DUZEN;
    }

    @Override
    public ParcaKutu kur(Context c, String ne, int en, int boy, boolean koyu) {
        ParcaKutu k = new ParcaKutu(c).koyu(koyu);
        int[] renk = LoxyColors.BLUE;
        for (ParcaPano.Tur t : turler()) {
            if (!t.kimlik.equals(ne)) continue;
            renk = t.renk;
            if (!BAGLANTI.equals(ne)) k.baslik(t.sembol, t.renk, t.ad);
        }
        k.setOnClickListener(v -> ac(ne));
        switch (ne) {
            case BAGLANTI:
                k.ad("Bağlantılar");
                k.icerik(new Baglantilar(c, boy > 1, koyu), false).tam(boy == 1);
                k.setClickable(false);
                break;
            case LOXY_UI:
                if (boy > 1) {
                    k.icerik(new ParcaMiniTelefon(c).koyu(koyu).en(104f).duvar(duvar()).uygulamalar(simgeler(c, 8)),
                            true);
                }
                break;
            case PIL:
            case DEPOLAMA: {
                ParcaOlcer o = new ParcaOlcer(c).koyu(koyu).aralik(0f, 100f);
                if (boy > 1) o.bicim(ParcaOlcer.Bicim.DAIRE);
                k.icerik(o, false);
                break;
            }
            case GUVENLIK:
                if (boy > 1) k.icerik(guvenlikGorseli(c), false);
                break;
            case PARLAKLIK: {
                // the tile already has its symbol: no second and third sun beside the track
                ParcaKaydirici s = kaydirici(c, koyu, renk);
                s.setDinleyici(new ParcaKaydirici.Dinleyici() {
                    private float mSon;

                    @Override
                    public void degisti(ParcaKaydirici p, float v, boolean kullanici) {
                        if (!kullanici) return;
                        mSon = v;
                        if (!parlaklikYaz(v)) sonraYenile();
                        else if (!p.surukleniyor()) parlaklikBitti(v);
                    }

                    @Override
                    public void bitti(ParcaKaydirici p) {
                        parlaklikBitti(mSon);
                    }
                });
                k.icerik(s, false).genis(true);
                break;
            }
            case SES: {
                ParcaKaydirici s = kaydirici(c, koyu, renk);
                s.setDinleyici((p, v, kullanici) -> {
                    if (kullanici) sesYaz(v);
                });
                k.icerik(s, false).genis(true);
                break;
            }
            case GOZ:
            case KOYU_TEMA: {
                ParcaAnahtar a = new ParcaAnahtar(c);
                a.setKoyu(koyu);
                a.setDinleyici((b, acik) -> {
                    if (degistir(ne, acik)) return;
                    ac(ne);
                    sonraYenile();
                });
                FrameLayout f = new FrameLayout(c);
                f.setClipChildren(false);
                f.addView(a, new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.END
                        | android.view.Gravity.CENTER_VERTICAL));
                k.icerik(f, false);
                break;
            }
            default:
                break;
        }
        doldur(ne, k);
        return k;
    }

    /** A slider in the tile's own colour: one tile, one colour. */
    private static ParcaKaydirici kaydirici(Context c, boolean koyu, int[] renk) {
        ParcaKaydirici s = new ParcaKaydirici(c);
        s.setKoyu(koyu);
        s.setAralik(0f, 1f);
        s.setVurgu(LoxyColors.pick(renk, koyu));
        return s;
    }

    /** The phone's present state on a tile. */
    private void doldur(String ne, ParcaKutu k) {
        View ic = k.icerik();
        switch (ne) {
            case BAGLANTI:
                if (ic instanceof Baglantilar) ((Baglantilar) ic).yenile();
                break;
            case LOXY_UI:
                k.durum(durumOku(LOXY_UI) != null ? durumOku(LOXY_UI) : "Görünüm");
                if (ic != null) ic.invalidate();
                break;
            case PIL:
                pil(k, ic);
                break;
            case GUVENLIK: {
                String s = durumOku(GUVENLIK);
                k.durum(s != null ? s : kilitli() ? "Korunuyor" : "Ekran kilidi yok");
                break;
            }
            case PARLAKLIK: {
                float v = parlaklik();
                if (ic instanceof ParcaKaydirici && !((ParcaKaydirici) ic).surukleniyor()) {
                    ((ParcaKaydirici) ic).setDeger(v, ic.isLaidOut());
                }
                k.durum(parlaklikKendi() ? "Kendiliğinden" : "%" + Math.round(v * 100));
                break;
            }
            case DEPOLAMA:
                depolama(k, ic);
                break;
            case SES: {
                int[] a = ses();
                float v = a[0] / (float) Math.max(1, a[1]);
                if (ic instanceof ParcaKaydirici && !((ParcaKaydirici) ic).surukleniyor()) {
                    ((ParcaKaydirici) ic).setDeger(v, ic.isLaidOut());
                }
                int m = a[2];
                // the slider is the media volume; the ringer is named only when it is not simply on
                String yuzde = "%" + Math.round(100f * v);
                k.durum(m == AudioManager.RINGER_MODE_NORMAL ? yuzde
                        : yuzde + (m == AudioManager.RINGER_MODE_VIBRATE ? ", titreşim" : ", zil sessiz"));
                break;
            }
            case BILDIRIM: {
                int f = mContext.getSystemService(NotificationManager.class).getCurrentInterruptionFilter();
                k.durum(f == NotificationManager.INTERRUPTION_FILTER_ALL ? "Sesli" : "Rahatsız etme açık");
                break;
            }
            case UYGULAMA: {
                Set<String> s = new HashSet<>();
                for (ResolveInfo r : acilanlar(mContext.getPackageManager())) s.add(r.activityInfo.packageName);
                k.durum(s.size() + " uygulama");
                break;
            }
            case KONUM:
                k.durum(mContext.getSystemService(LocationManager.class).isLocationEnabled() ? "Açık" : "Kapalı");
                break;
            case TELEFON: {
                String s = durumOku(TELEFON);
                k.durum(s != null ? s : Build.MODEL);
                break;
            }
            case KOYU_TEMA: {
                boolean a = (mContext.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES;
                k.durum(a ? "Açık" : "Kapalı");
                anahtar(ic, a);
                break;
            }
            case GOZ:
                k.durum(durumOku(GOZ));
                anahtar(ic, acikMi(GOZ));
                break;
            default:
                k.durum(durumOku(ne));
                break;
        }
    }

    private static void anahtar(View ic, boolean acik) {
        if (!(ic instanceof ViewGroup)) return;
        ParcaAnahtar a = (ParcaAnahtar) ((ViewGroup) ic).getChildAt(0);
        if (a.isChecked() != acik) a.setChecked(acik, a.isLaidOut());
    }

    // ------------------------------------------------------------------ reading the phone

    private void pil(ParcaKutu k, View ic) {
        Intent i = mContext.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return;
        int y = Math.round(100f * i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
                / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)));
        int s = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        boolean dolu = s == BatteryManager.BATTERY_STATUS_FULL;
        boolean sarj = s == BatteryManager.BATTERY_STATUS_CHARGING;
        boolean tasarruf = mContext.getSystemService(PowerManager.class).isPowerSaveMode();
        k.durum("%" + y + (dolu ? ", doldu" : sarj ? ", şarj oluyor" : tasarruf ? ", tasarruf açık" : ""));
        if (!(ic instanceof ParcaOlcer)) return;
        ((ParcaOlcer) ic).renk(sarj || dolu ? LoxyColors.GREEN : tasarruf ? LoxyColors.YELLOW
                : y <= 20 ? LoxyColors.RED : LoxyColors.GREEN).deger(y, "%" + y);
    }

    private void depolama(ParcaKutu k, View ic) {
        long[] yer = yer();
        long bos = yer[0];
        long hepsi = Math.max(1, yer[1]);
        int dolu = Math.round(100f * (hepsi - bos) / hepsi);
        k.durum(Formatter.formatShortFileSize(mContext, bos) + " boş");
        if (!(ic instanceof ParcaOlcer)) return;
        ((ParcaOlcer) ic).renk(dolu >= 95 ? LoxyColors.RED : dolu >= 85 ? LoxyColors.ORANGE : LoxyColors.TEAL)
                .deger(dolu, "%" + dolu);
    }

    /** The storage's free and whole size in bytes. */
    protected long[] yer() {
        StatFs f = new StatFs(Environment.getDataDirectory().getPath());
        return new long[] {f.getAvailableBytes(), f.getTotalBytes()};
    }

    /** The media volume, its largest step and the ringer mode. */
    protected int[] ses() {
        AudioManager a = mContext.getSystemService(AudioManager.class);
        return new int[] {a.getStreamVolume(AudioManager.STREAM_MUSIC),
                a.getStreamMaxVolume(AudioManager.STREAM_MUSIC), a.getRingerMode()};
    }

    /** Whether the phone has a screen lock. */
    protected boolean kilitli() {
        return mContext.getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    /** Whether the phone sets the brightness itself. */
    protected boolean parlaklikKendi() {
        return Settings.System.getInt(mContext.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1;
    }

    /** The brightness where the system's own slider has it (its curve is the eye's, not the panel's). */
    protected float parlaklik() {
        int ham = Settings.System.getInt(mContext.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        return egriden((Math.max(1, Math.min(255, ham)) - 1) / 254f);
    }

    /** Panel light 0..1 to slider 0..1 (hybrid log-gamma, as the system's). */
    protected static float egriden(float isik) {
        float v = isik * 12f;
        return v <= 1f ? (float) Math.sqrt(v) * 0.5f : 0.17883277f * (float) Math.log(v - 0.28466892f) + 0.55991073f;
    }

    /** Slider 0..1 to panel light 0..1. */
    protected static float egriye(float k) {
        float v = k <= 0.5f ? (k / 0.5f) * (k / 0.5f)
                : (float) Math.exp((k - 0.55991073f) / 0.17883277f) + 0.28466892f;
        return Math.max(0f, Math.min(1f, v / 12f));
    }

    private void sesYaz(float k) {
        AudioManager a = mContext.getSystemService(AudioManager.class);
        int cok = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int yeni = Math.round(k * cok);
        if (yeni != a.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            a.setStreamVolume(AudioManager.STREAM_MUSIC, yeni, 0);
        }
    }

    /** Whether the connection [ne] is on. */
    protected boolean radyo(String ne) {
        try {
            switch (ne) {
                // on its way to being on is on: the button does not jump back while the radio starts
                case WIFI: {
                    int w = mContext.getSystemService(WifiManager.class).getWifiState();
                    return w == WifiManager.WIFI_STATE_ENABLED || w == WifiManager.WIFI_STATE_ENABLING;
                }
                case MOBIL:
                    return mContext.getSystemService(TelephonyManager.class).isDataEnabled();
                case BLUETOOTH: {
                    BluetoothManager m = mContext.getSystemService(BluetoothManager.class);
                    if (m == null || m.getAdapter() == null) return false;
                    int b = m.getAdapter().getState();
                    return b == BluetoothAdapter.STATE_ON || b == BluetoothAdapter.STATE_TURNING_ON;
                }
                default:
                    return Settings.Global.getInt(mContext.getContentResolver(),
                            Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
            }
        } catch (SecurityException e) {
            return false;
        }
    }

    private static List<ResolveInfo> acilanlar(PackageManager pm) {
        return pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
    }

    /** The user's own apps for the little phone, at most {@code en}: the everyday ones first, then the rest by name. */
    public static List<Drawable> simgeler(Context c, int en) {
        PackageManager pm = c.getPackageManager();
        Set<String> gorulen = new HashSet<>();
        List<Drawable> l = new ArrayList<>();
        Intent[] ilk = {new Intent(Intent.ACTION_DIAL), new Intent(Intent.ACTION_MAIN).addCategory(
                Intent.CATEGORY_APP_MESSAGING), new Intent(Intent.ACTION_MAIN).addCategory(
                Intent.CATEGORY_APP_BROWSER), new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_EMAIL),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MAPS)};
        for (Intent i : ilk) {
            ResolveInfo r = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            if (r != null && !"android".equals(r.activityInfo.packageName)
                    && pm.getLaunchIntentForPackage(r.activityInfo.packageName) != null
                    && gorulen.add(r.activityInfo.packageName)) {
                l.add(r.loadIcon(pm));
            }
        }
        List<ResolveInfo> hepsi = acilanlar(pm);
        hepsi.sort(new ResolveInfo.DisplayNameComparator(pm));
        for (ResolveInfo r : hepsi) {
            if (l.size() >= en) break;
            if (gorulen.add(r.activityInfo.packageName)) l.add(r.loadIcon(pm));
        }
        return l;
    }

    // ------------------------------------------------------------------ the four connections

    /**
     * The phone's four connections. On the wide tile two by two, each with its name and what it is doing, on the same
     * lines as every other tile's header; on the square tile round controls with their names.
     */
    private final class Baglantilar extends LinearLayout {
        private final ParcaDenetimKontrolu[] mK = new ParcaDenetimKontrolu[RADYOLAR.length];
        private final TextView[] mAd = new TextView[RADYOLAR.length];
        private final boolean mKoyuTema;
        private final boolean mKare;

        Baglantilar(Context c, boolean kare, boolean koyu) {
            super(c);
            mKoyuTema = koyu;
            mKare = kare;
            final int yanyana = 2;
            float d = getResources().getDisplayMetrics().density;
            setOrientation(VERTICAL);
            setClipChildren(false);
            if (!kare) setPadding(0, Math.round(5 * d), 0, Math.round(5 * d));
            LinearLayout satir = null;
            for (int i = 0; i < RADYOLAR.length; i++) {
                if (i % yanyana == 0) {
                    satir = new LinearLayout(c);
                    satir.setClipChildren(false);
                    LayoutParams sp = new LayoutParams(-1, -2);
                    if (i > 0) sp.topMargin = Math.round((kare ? 8 : 2) * d);
                    addView(satir, sp);
                }
                final String ne = RADYOLAR[i];
                mK[i] = new ParcaDenetimKontrolu(c).kartta(true).koyu(koyu).baglanti(true).sembol(RADYO_SEMBOL[i])
                        .ad(RADYO_AD[i]).renk(LoxyColors.pick(RADYO_RENK[i], koyu)).uzunBasinca(() -> ac(ne));
                mK[i].dinleyici((k, istenen) -> {
                    if (degistir(ne, istenen)) {
                        k.acik(istenen);
                        return;
                    }
                    ac(ne);
                    sonraYenile();
                });
                if (!kare) {
                    mK[i].bicim(ParcaDenetimKontrolu.Bicim.ORTA).govdesiz(true);
                    LayoutParams kp = new LayoutParams(0, Math.round(44 * d), 1f);
                    // the second column starts where the right one of two tiles does
                    if (i % yanyana > 0) kp.setMarginStart(Math.round(ParcaPano.ARA * d));
                    satir.addView(mK[i], kp);
                    continue;
                }
                LinearLayout h = new LinearLayout(c);
                h.setOrientation(VERTICAL);
                h.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
                h.setClipChildren(false);
                int boy = Math.round(68 * d);
                h.addView(mK[i], new LayoutParams(boy, boy));
                mAd[i] = ParcaYazi.uygula(new TextView(c), ParcaYazi.Stil.DIPNOT);
                mAd[i].setText(RADYO_AD[i]);
                mAd[i].setSingleLine(true);
                mAd[i].setIncludeFontPadding(false);
                // the control says the name itself
                mAd[i].setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                h.addView(mAd[i], new LayoutParams(-2, -2));
                satir.addView(h, new LayoutParams(0, -2, 1f));
            }
        }

        void yenile() {
            LoxyColors.Ramp ramp = LoxyColors.ramp(mKoyuTema);
            for (int i = 0; i < RADYOLAR.length; i++) {
                boolean a = radyo(RADYOLAR[i]);
                mK[i].acik(a);
                String ne = a ? baglantiOku(RADYOLAR[i]) : null;
                mK[i].ayrinti(ne != null ? ne : a ? "Açık" : "Kapalı");
                if (mKare) mAd[i].setTextColor(a ? ramp.labelPrimary : ramp.labelSecondary);
            }
        }
    }
}
