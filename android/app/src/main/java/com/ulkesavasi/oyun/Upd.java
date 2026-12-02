package com.ulkesavasi.oyun;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Oyun dosyası (APK içindeki veya sonradan indirilen) ve güncelleme yardımcıları. */
final class Upd {
    static final String BASE = "https://raw.githubusercontent.com/FermuxSzahak/ulke-savasi/main/";
    static final String CH = "ulke_guncelleme";
    private static int bundled = -1;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("upd", Context.MODE_PRIVATE); }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(1 << 16);
        byte[] b = new byte[1 << 16];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
        return o.toByteArray();
    }

    static int bundledVer(Context c) {
        if (bundled >= 0) return bundled;
        try {
            JSONObject o = new JSONObject(new String(readAll(c.getAssets().open("surum.json")), "UTF-8"));
            bundled = o.optInt("surum", 0);
        } catch (Exception e) { bundled = 0; }
        return bundled;
    }

    static File dl(Context c) { return new File(c.getFilesDir(), "ulke.html"); }

    /** Şu an açılacak oyun sürümü: indirilen dosya APK'dakinden yeniyse o. */
    static int activeVer(Context c) {
        int v = sp(c).getInt("ver", 0);
        return (v > bundledVer(c) && dl(c).exists()) ? v : bundledVer(c);
    }

    static InputStream openGame(Context c) throws IOException {
        if (activeVer(c) > bundledVer(c)) {
            try { return new FileInputStream(dl(c)); } catch (IOException e) { /* APK'dakine dön */ }
        }
        return c.getAssets().open("ulke-savasi.html");
    }

    static byte[] get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(60000);
        h.setUseCaches(false);
        h.setRequestProperty("Cache-Control", "no-cache");
        try {
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            return readAll(h.getInputStream());
        } finally { h.disconnect(); }
    }

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CH) != null) return;
        NotificationChannel ch = new NotificationChannel(CH, "Güncellemeler", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Yeni oyun sürümü gelince dınnn sesiyle haber verir");
        ch.setSound(Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.ding),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 250, 120, 250});
        nm.createNotificationChannel(ch);
    }

    @SuppressWarnings("deprecation")
    static void notifyUpdate(Context c, int v, String note) {
        channel(c);
        Intent i = new Intent(c, MainActivity.class).putExtra("apply", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("🔔 Ülke Savaşı güncellendi: v" + v)
                .setContentText(note == null || note.isEmpty() ? "Yeni sürüm indirildi · dokun" : note)
                .setStyle(new Notification.BigTextStyle().bigText((note == null || note.isEmpty() ? "Yeni sürüm indirildi" : note) + "\n\nDokun: oyun yeni sürümle açılır."))
                .setContentIntent(pi).setAutoCancel(true);
        if (Build.VERSION.SDK_INT < 26) {
            b.setSound(Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.ding))
                    .setVibrate(new long[]{0, 250, 120, 250}).setPriority(Notification.PRIORITY_HIGH);
        }
        try {
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(1109, b.build());
        } catch (SecurityException e) { /* bildirim izni yok */ }
    }

    /** Yeni sürüm varsa indirir, bildirim atar. Yeni sürüm bulunup indirildiyse true döner. */
    static boolean check(Context c) { return check(c, false); }

    /** quiet=true: uygulama açılırken sessizce indirir (bildirim/diyalog yok). */
    static synchronized boolean check(Context c, boolean quiet) {
        try {
            long t = System.currentTimeMillis();
            JSONObject o = new JSONObject(new String(get(BASE + "surum.json?t=" + t), "UTF-8"));
            int rv = o.optInt("surum", 0);
            if (rv <= activeVer(c)) return false;
            byte[] b = get(BASE + "ulke-savasi.html?t=" + t);
            String head = new String(b, 0, Math.min(b.length, 8000), "UTF-8");
            if (b.length < 1000000 || !head.contains("name=\"ulke-surum\" content=\"" + rv + "\"")) return false;
            File tmp = new File(c.getFilesDir(), "ulke.tmp"), f = dl(c);
            try (FileOutputStream os = new FileOutputStream(tmp)) { os.write(b); }
            if (f.exists()) f.delete();
            if (!tmp.renameTo(f)) return false;
            sp(c).edit().putInt("ver", rv).apply();
            if (sp(c).getInt("notified", 0) < rv) {
                sp(c).edit().putInt("notified", rv).apply();
                if (!quiet) {
                    JSONArray n = o.optJSONArray("notlar");
                    notifyUpdate(c, rv, n != null && n.length() > 0 ? n.optString(0, "") : "");
                    MainActivity.updateReady(rv);
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
