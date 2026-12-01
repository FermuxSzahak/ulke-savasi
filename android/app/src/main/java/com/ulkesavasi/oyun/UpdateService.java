package com.ulkesavasi.oyun;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Uygulama kapalıyken bile açık kalan küçük dinleme servisi.
 * GitHub'a yeni sürüm yüklenince ntfy.sh bir mesaj yollar; bu servis onu anında alır,
 * oyunu indirir ve "dınnn" bildirimini atar.
 */
public class UpdateService extends Service {
    static final String TOPIC = "https://ntfy.sh/ulke-savasi-guncelleme-w3p8v5n1/json";
    static final String CH = "ulke_dinleme";
    private volatile boolean run = false;
    private Thread th;
    private volatile HttpURLConnection conn;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        startFg();
        if (th == null || !th.isAlive()) {
            run = true;
            th = new Thread(new Runnable() { public void run() { loop(); } }, "ulkeDinle");
            th.start();
        }
        return START_STICKY;
    }

    private void startFg() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, "Güncelleme dinleme", NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("Yeni sürümü anında almak için arka planda açık kalır. İstersen bu bildirimi gizleyebilirsin.");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 1,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat).setContentTitle("Ülke Savaşı")
                .setContentText("Güncellemeler anında dinleniyor").setContentIntent(pi).setOngoing(true);
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1110, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1110, n);
    }

    /** Yeni sürümü bulana kadar (GitHub'ın yenilenmesi birkaç sn sürebilir) birkaç kez dener. */
    private void checkSoon() {
        for (int k = 0; k < 5 && run; k++) {
            if (Upd.check(this)) return;
            try { Thread.sleep(12000); } catch (InterruptedException e) { return; }
        }
    }

    private void loop() {
        long lastCheck = 0;
        int wait = 3000;
        Upd.check(this); // açılışta bir kez yakala
        lastCheck = System.currentTimeMillis();
        while (run) {
            HttpURLConnection h = null;
            try {
                long since = Upd.sp(this).getLong("ntfySince", 0);
                String url = TOPIC + "?since=" + (since > 0 ? String.valueOf(since) : "latest");
                h = (HttpURLConnection) new URL(url).openConnection();
                conn = h;
                h.setConnectTimeout(15000);
                h.setReadTimeout(130000); // ntfy ~45 sn'de bir "keepalive" yollar
                h.setUseCaches(false);
                if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
                wait = 3000;
                BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"));
                String ln;
                while (run && (ln = r.readLine()) != null) {
                    if (ln.isEmpty()) continue;
                    try {
                        JSONObject j = new JSONObject(ln);
                        if ("message".equals(j.optString("event"))) {
                            long tm = j.optLong("time", 0);
                            if (tm > 0) Upd.sp(this).edit().putLong("ntfySince", tm + 1).apply();
                            checkSoon();
                            lastCheck = System.currentTimeMillis();
                        }
                    } catch (Exception e) { /* bozuk satırı atla */ }
                    if (System.currentTimeMillis() - lastCheck > 5 * 60 * 1000) {
                        Upd.check(this);
                        lastCheck = System.currentTimeMillis();
                    }
                }
            } catch (Exception e) {
                // bağlantı koptu / ağ yok: bekleyip tekrar bağlan
            } finally {
                if (h != null) h.disconnect();
                conn = null;
            }
            if (!run) break;
            if (System.currentTimeMillis() - lastCheck > 5 * 60 * 1000) {
                Upd.check(this);
                lastCheck = System.currentTimeMillis();
            }
            try { Thread.sleep(wait); } catch (InterruptedException e) { break; }
            wait = Math.min(wait * 2, 60000);
        }
    }

    @Override
    public void onDestroy() {
        run = false;
        try { if (conn != null) conn.disconnect(); } catch (Exception e) { }
        if (th != null) th.interrupt();
        super.onDestroy();
    }
}
