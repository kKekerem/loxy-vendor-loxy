/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.X509EncodedKeySpec;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * Where updates come from (one place for system, feature and app updates). Loxy's own server is the default: its address,
 * its TLS certificate (the ONLY trust anchor for that address: a self-signed certificate pinned here, no certificate
 * authority involved) and the public half of the update signing key. The user can choose another server (item 373). It is
 * only another place the same files lie in: whatever a server hands out is taken only with Loxy's signature, and the
 * signing key never leaves the build machine. So a foreign or a compromised server cannot install anything. Another
 * server is asked over https with the certificates the system trusts; only one in the user's own network may be plain http.
 */
final class GuncellemeSunucusu {

    private GuncellemeSunucusu() {}

    static final String VARSAYILAN_ADRES = "https://sunucu.invalid";
    static final String KANAL = "kararli";

    /** The server's TLS certificate (EC P-256, valid until 2046). */
    private static final String TLS_SERTIFIKA = "-----BEGIN CERTIFICATE-----\n"
            + "MIIBmjCCAUCgAwIBAgIUBX6aFhaqQALEbNkLU4f2yaaIpcwwCgYIKoZIzj0EAwIw\n"
            + "GjEYMBYGA1UEAwwPbG94eS1ndW5jZWxsZW1lMB4XDTI2MTIxNTE5MjQ0MFoXDTQ2\n"
            + "MTIxMDE5MjQ0MFowGjEYMBYGA1UEAwwPbG94eS1ndW5jZWxsZW1lMFkwEwYHKoZI\n"
            + "zj0CAQYIKoZIzj0DAQcDQgAETz42mpIBVfYB2/Fr9QM/fSjylZI2/I5T2hMERFtX\n"
            + "X+TmHLX7Dflb6oSDXkMuMG8rcKkKhznx61Q6zmKrqZlbsKNkMGIwHQYDVR0OBBYE\n"
            + "FEoSh9hCGLNPFl7ssdCrvCZSeH55MB8GA1UdIwQYMBaAFEoSh9hCGLNPFl7ssdCr\n"
            + "vCZSeH55MA8GA1UdEwEB/wQFMAMBAf8wDwYDVR0RBAgwBocEXAYTfTAKBggqhkjO\n"
            + "PQQDAgNIADBFAiEAyN9p8vB/Iq4F/c7JBY+q01La9jUhp/QyyZNIkpNwvqUCIDF2\n"
            + "yRg7aEl8DEYOarSGZrs5uAEtITJ2B6DCdxsQ59LK\n"
            + "-----END CERTIFICATE-----\n";

    /** ECDSA P-256 public key of the update signing key (X.509 DER, base64). */
    private static final String IMZA_ANAHTARI =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE0aVL6TusF0T7NoDqkBLjdXKkwL1yuHD1ohlB/BEYwhc3mQR4oJBcOTIUvv/sXRLsD4qdDJAVypb/w5xGPo0CIg==";

    /** [yazilan] as an address that can be asked ("https://ad[:kapi]"), null when it is none. */
    static String duzelt(String yazilan) {
        String a = yazilan.trim();
        if (a.isEmpty()) return null;
        if (!a.contains("://")) a = (evAgi(a.split("[:/]", 2)[0]) ? "http://" : "https://") + a;
        while (a.endsWith("/")) a = a.substring(0, a.length() - 1);
        URI u;
        try {
            u = new URI(a);
        } catch (URISyntaxException e) {
            return null;
        }
        String ad = u.getHost();
        if (ad == null || ad.isEmpty() || u.getUserInfo() != null || u.getQuery() != null || u.getFragment() != null) return null;
        if ("https".equals(u.getScheme()) || ("http".equals(u.getScheme()) && evAgi(ad))) return a;
        return null;
    }

    /** Whether [ad] is an address inside a home network (RFC 1918): a computer of the user's own, never the open internet. */
    private static boolean evAgi(String ad) {
        if (!ad.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return false;
        String[] p = ad.split("\\.");
        int a = Integer.parseInt(p[0]);
        int b = Integer.parseInt(p[1]);
        return a == 10 || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168);
    }

    private static SSLSocketFactory sFabrika;

    private static synchronized SSLSocketFactory fabrika() throws GeneralSecurityException, IOException {
        if (sFabrika == null) {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            Certificate c = cf.generateCertificate(
                    new ByteArrayInputStream(TLS_SERTIFIKA.getBytes(StandardCharsets.US_ASCII)));
            KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
            ks.load(null, null);
            ks.setCertificateEntry("loxy-guncelleme", c);
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(ks);
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, tmf.getTrustManagers(), null);
            sFabrika = ctx.getSocketFactory();
        }
        return sFabrika;
    }

    /**
     * A connection to [yol] under [sunucu] (from byte [baslangic] on, to resume a download). No device identifier
     * of any kind is sent: the request says only which file it wants.
     */
    static HttpURLConnection ac(String sunucu, String yol, long baslangic) throws IOException, GeneralSecurityException {
        if (yol.contains("..") || yol.startsWith("/")) throw new IOException("geçersiz yol");
        String adres = duzelt(sunucu);
        if (adres == null) throw new IOException("geçersiz adres");
        HttpURLConnection h = (HttpURLConnection) new URL(adres + "/" + yol).openConnection();
        if (adres.equals(VARSAYILAN_ADRES)) ((HttpsURLConnection) h).setSSLSocketFactory(fabrika());
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setInstanceFollowRedirects(false);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "LoxyGuncelleme/1");
        if (baslangic > 0) h.setRequestProperty("Range", "bytes=" + baslangic + "-");
        return h;
    }

    /** A small file in full (the channel's list and its signature), at most [enFazla] bytes. */
    static byte[] oku(String sunucu, String yol, int enFazla) throws IOException, GeneralSecurityException {
        HttpURLConnection h = ac(sunucu, yol, 0);
        try {
            int kod = h.getResponseCode();
            if (kod != 200) throw new IOException("sunucu " + kod);
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) {
                    o.write(b, 0, n);
                    if (o.size() > enFazla) throw new IOException("çok büyük");
                }
                return o.toByteArray();
            }
        } finally {
            h.disconnect();
        }
    }

    /** Whether [imza] (DER ECDSA over SHA-256) was made by the Loxy update signing key over exactly [veri]. */
    static boolean imzaDogru(byte[] veri, byte[] imza) {
        try {
            PublicKey k = KeyFactory.getInstance("EC").generatePublic(
                    new X509EncodedKeySpec(Base64.decode(IMZA_ANAHTARI, Base64.DEFAULT)));
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initVerify(k);
            s.update(veri);
            return s.verify(imza);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }
}
