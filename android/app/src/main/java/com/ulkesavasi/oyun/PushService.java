package com.ulkesavasi.oyun;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Google push (FCM): uygulama kapalı/arka planda olsa bile yeni sürüm haberi gelince indirir ve bildirim atar. */
public class PushService extends FirebaseMessagingService {
    @Override
    public void onMessageReceived(RemoteMessage m) {
        // GitHub'ın dosyayı yenilemesi birkaç sn sürebilir: üç kez dene
        for (int k = 0; k < 4; k++) {
            if (Upd.check(getApplicationContext())) return;
            try { Thread.sleep(4000); } catch (InterruptedException e) { return; }
        }
    }
}
