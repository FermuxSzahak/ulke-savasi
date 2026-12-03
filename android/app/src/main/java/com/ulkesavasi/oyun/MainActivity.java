package com.ulkesavasi.oyun;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.io.InputStream;
import java.util.concurrent.TimeUnit;

public class MainActivity extends Activity {
    static final String URL = "https://appassets.androidplatform.net/app/ulke.html";
    private static MainActivity cur;
    private static boolean fg = false;
    private WebView wv;
    private androidx.webkit.WebViewAssetLoader loader;
    private int loadedVer;
    private boolean asking = false;

    /** Worker yeni sürümü indirince çağırır: oyun açıksa yeniden başlatma sorar. */
    static void updateReady(final int v) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            public void run() { if (cur != null && fg) cur.askRestart(v); }
        });
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cur = this;
        Upd.channel(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        loadedVer = Upd.activeVer(this);

        loader = new androidx.webkit.WebViewAssetLoader.Builder()
                .addPathHandler("/app/", new androidx.webkit.WebViewAssetLoader.PathHandler() {
                    @Override
                    public WebResourceResponse handle(String path) {
                        if (!"ulke.html".equals(path)) return null;
                        try {
                            InputStream in = Upd.openGame(MainActivity.this);
                            return new WebResourceResponse("text/html", "utf-8", in);
                        } catch (Exception e) { return null; }
                    }
                }).build();

        wv = new WebView(this);
        wv.setBackgroundColor(0xFF0B0E14);
        setContentView(wv);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        wv.addJavascriptInterface(new Object() {
            @JavascriptInterface public void exit() { runOnUiThread(new Runnable() { public void run() { finish(); } }); }
            /** Oyun arkadaş kutusunun adını ve arkadaş numaralarını verir; servis uygulama kapalıyken dinler. */
            @JavascriptInterface public void friendSync(String topic, String uids) {
                try {
                    String t = topic == null ? "" : topic.replaceAll("[^A-Za-z0-9_-]", "");
                    String u = uids == null ? "" : uids.replaceAll("[^a-z0-9,]", "");
                    android.content.SharedPreferences sp = Upd.sp(MainActivity.this);
                    boolean changed = !t.equals(sp.getString("frTopic", ""));
                    android.content.SharedPreferences.Editor ed = sp.edit().putString("frTopic", t).putString("frUids", u);
                    if (changed) ed.putLong("frSince", System.currentTimeMillis() / 1000);
                    ed.apply();
                    if (changed) startListener();
                } catch (Exception e) { }
            }
        }, "UlkeApp");
        wv.setWebChromeClient(new WebChromeClient() {
            @Override public void onCloseWindow(WebView w) { finish(); }
        });
        wv.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }
            @Override public void onPageStarted(WebView v, String u, Bitmap f) {
                // oyunun "Çıkmak istediğinizde emin misiniz?" onayı bunu çağırır
                v.evaluateJavascript("navigator.app={exitApp:function(){UlkeApp.exit()}};", null);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if ("appassets.androidplatform.net".equals(r.getUrl().getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception e) { }
                return true;
            }
        });
        startPage();

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        Constraints c = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        PeriodicWorkRequest w = new PeriodicWorkRequest.Builder(UpdateWorker.class, 15, TimeUnit.MINUTES).setConstraints(c).build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("ulkeGuncelleme", ExistingPeriodicWorkPolicy.KEEP, w);
        startListener();
        subscribePush();
        getWindow().getDecorView().postDelayed(new Runnable() { public void run() { askBattery(); } }, 5000);
        immersive();
    }

    private boolean pageLoaded = false;

    /** Açılışta önce yeni sürüme hızlıca bakar (en fazla 3 sn), sonra oyunu en güncel haliyle açar. */
    private void loadPageOnce() {
        if (pageLoaded) return;
        pageLoaded = true;
        loadedVer = Upd.activeVer(this);
        wv.loadUrl(URL);
    }

    private void startPage() {
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() { public void run() { loadPageOnce(); } }, 3000);
        new Thread(new Runnable() {
            public void run() {
                try { Upd.check(getApplicationContext(), true); } catch (Throwable e) { }
                runOnUiThread(new Runnable() { public void run() { loadPageOnce(); } });
            }
        }).start();
    }

    private void subscribePush() {
        try {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().subscribeToTopic("guncelleme");
        } catch (Throwable e) { /* Firebase dosyası yoksa sessizce geç */ }
    }

    private void startListener() {
        try {
            Intent s = new Intent(this, UpdateService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(s); else startService(s);
        } catch (Exception e) { /* izin yoksa WorkManager yedeği çalışır */ }
    }

    /** Anında bildirim için pil kısıtlamasını kaldırmayı bir kez ister. */
    private void askBattery() {
        try {
            if (Build.VERSION.SDK_INT < 23 || isFinishing()) return;
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm.isIgnoringBatteryOptimizations(getPackageName()) || Upd.sp(this).getBoolean("batAsked", false)) return;
            Upd.sp(this).edit().putBoolean("batAsked", true).apply();
            new AlertDialog.Builder(this)
                    .setTitle("Anında güncelleme bildirimi")
                    .setMessage("Telefon uyurken bile güncellemeyi hemen almak için pil kısıtlamasını kaldır. Sonraki ekranda \"İzin ver\"e bas.")
                    .setPositiveButton("Tamam", (d, i) -> {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    android.net.Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) { }
                    })
                    .setNegativeButton("Şimdi değil", null)
                    .show();
        } catch (Exception e) { }
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void askRestart(int v) {
        if (asking || isFinishing()) return;
        asking = true;
        new AlertDialog.Builder(this)
                .setTitle("🔔 Güncelleme geldi: v" + v)
                .setMessage("Yeni sürüm indirildi. Şimdi yeniden başlatılsın mı? (Devam eden oyun kaybolur)")
                .setPositiveButton("Yeniden başlat", (d, i) -> { asking = false; loadedVer = Upd.activeVer(this); wv.loadUrl(URL); })
                .setNegativeButton("Sonra", (d, i) -> asking = false)
                .setOnCancelListener(d -> asking = false)
                .show();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (i.getBooleanExtra("apply", false)) {
            int v = Upd.activeVer(this);
            if (v > loadedVer) askRestart(v);
        }
    }

    @Override public void onBackPressed() {
        // oyun geri tuşunu kendi "çıkmak istiyor musun" penceresiyle karşılar
        if (wv != null && wv.canGoBack()) wv.goBack(); else finish();
    }

    static boolean isFg() { return fg; }

    @Override protected void onResume() { super.onResume(); fg = true; wv.onResume(); immersive(); }
    @Override protected void onPause() { fg = false; wv.onPause(); super.onPause(); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) immersive(); }
    @Override protected void onDestroy() { if (cur == this) cur = null; super.onDestroy(); }
}
