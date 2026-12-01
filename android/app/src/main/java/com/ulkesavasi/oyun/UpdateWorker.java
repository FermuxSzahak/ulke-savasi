package com.ulkesavasi.oyun;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** Yedek: ön plan servisi öldürülse bile ~15 dakikada bir yeni sürüme bakar. */
public class UpdateWorker extends Worker {
    public UpdateWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    @NonNull @Override
    public Result doWork() {
        Upd.check(getApplicationContext());
        return Result.success();
    }
}
