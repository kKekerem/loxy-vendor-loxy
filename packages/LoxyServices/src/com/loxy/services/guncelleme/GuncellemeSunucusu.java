/*
 * Copyright (C) 2026 Loxy OS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.loxy.services.guncelleme;

import android.os.SystemProperties;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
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
 * The Loxy update server (one place for system, feature and app updates): its address, its TLS certificate (the ONLY
 * trust anchor for these connections: a self-signed certificate pinned here, no certificate authority involved) and
 * the public half of the update signing key. The signing key itself never leaves the build machine; the server only
 * holds files, so a compromised server cannot hand out anything a device would accept.
 */
final class GuncellemeSunucusu {

    private GuncellemeSunucusu() {}

    static final String VARSAYILAN_ADRES = "https://92.6.19.125";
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

    /** The address; persist.loxy.guncelleme.adres overrides it (a test server), https only. */
    static String adres() {
        String a = SystemProperties.get("persist.loxy.guncelleme.adres", "");
        if (a.isEmpty() || !a.startsWith("https://")) a = VARSAYILAN_ADRES;
        return a.endsWith("/") ? a.substring(0, a.length() - 1) : a;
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
     * A connection to [yol] under the server (from byte [baslangic] on, to resume a download). No device identifier
     * of any kind is sent: the request says only which file it wants.
     */
    static HttpsURLConnection ac(String yol, long baslangic) throws IOException, GeneralSecurityException {
        if (yol.contains("..") || yol.startsWith("/")) throw new IOException("geçersiz yol");
        URLConnection uc = new URL(adres() + "/" + yol).openConnection();
        if (!(uc instanceof HttpsURLConnection)) throw new IOException("yalnız https");
        HttpsURLConnection h = (HttpsURLConnection) uc;
        h.setSSLSocketFactory(fabrika());
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setInstanceFollowRedirects(false);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "LoxyGuncelleme/1");
        if (baslangic > 0) h.setRequestProperty("Range", "bytes=" + baslangic + "-");
        return h;
    }

    /** A small file in full (the channel's list and its signature), at most [enFazla] bytes. */
    static byte[] oku(String yol, int enFazla) throws IOException, GeneralSecurityException {
        HttpsURLConnection h = ac(yol, 0);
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
