package com.ulkesavasi.oyun;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/** Uygulama kapalıyken bile ~15 dakikada bir çalışır: yeni sürüm varsa indirir ve bildirim atar. */
public class UpdateWorker extends Worker {
    public UpdateWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    @NonNull @Override
    public Result doWork() {
        Context c = getApplicationContext();
        try {
            long t = System.currentTimeMillis();
            JSONObject o = new JSONObject(new String(Upd.get(Upd.BASE + "surum.json?t=" + t), "UTF-8"));
            int rv = o.optInt("surum", 0);
            if (rv <= Upd.activeVer(c)) return Result.success();

            byte[] b = Upd.get(Upd.BASE + "ulke-savasi.html?t=" + t);
            String head = new String(b, 0, Math.min(b.length, 8000), "UTF-8");
            if (b.length < 1000000 || !head.contains("name=\"ulke-surum\" content=\"" + rv + "\"")) return Result.retry();

            File tmp = new File(c.getFilesDir(), "ulke.tmp"), f = Upd.dl(c);
            try (FileOutputStream os = new FileOutputStream(tmp)) { os.write(b); }
            if (f.exists()) f.delete();
            if (!tmp.renameTo(f)) return Result.retry();
            Upd.sp(c).edit().putInt("ver", rv).apply();

            if (Upd.sp(c).getInt("notified", 0) < rv) {
                Upd.sp(c).edit().putInt("notified", rv).apply();
                JSONArray n = o.optJSONArray("notlar");
                String note = n != null && n.length() > 0 ? n.optString(0, "") : "";
                Upd.notifyUpdate(c, rv, note);
                MainActivity.updateReady(rv);
            }
            return Result.success();
        } catch (Exception e) {
            return Result.success(); // ağ yok vb. — bir sonraki turda tekrar dener
        }
    }
}
