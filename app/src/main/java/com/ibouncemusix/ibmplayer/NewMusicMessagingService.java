package com.ibouncemusix.ibmplayer;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** New music announcements only; separate from playback notifications. */
public final class NewMusicMessagingService extends FirebaseMessagingService {
    private static final String CHANNEL = "ibounce_new_music";
    @Override public void onMessageReceived(RemoteMessage message) {
        String title = message.getData().get("title");
        String artist = message.getData().get("artist");
        if ((title == null || title.trim().isEmpty()) && message.getNotification() != null)
            title = message.getNotification().getTitle();
        if (title == null || title.trim().isEmpty()) title = "New music on iBOUNCE MUSIX";
        if (artist == null || artist.trim().isEmpty()) artist = "Discover what's new";
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(new NotificationChannel(CHANNEL,"New music alerts",NotificationManager.IMPORTANCE_DEFAULT));
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.notification_small).setLargeIcon(BitmapFactory.decodeResource(getResources(),R.drawable.notification_brand)).setColor(0xFF800020).setContentTitle(title).setContentText(artist)
            .setAutoCancel(true).setContentIntent(pending).setPriority(NotificationCompat.PRIORITY_DEFAULT);
        manager.notify((int)(System.currentTimeMillis() & 0x7fffffff),builder.build());
    }
}
