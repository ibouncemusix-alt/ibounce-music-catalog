package com.ibouncemusix.ibmplayer;

import android.app.*;
import android.content.*;
import android.media.session.MediaSession;
import android.os.*;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;

/** Persistent playback notification with Android lock-screen media controls.
 * MediaSession transport commands are forwarded to MainActivity's existing session.
 * Note: a future architecture should move MediaPlayer itself into this Service
 * for process-independent playback; this update addresses missing lock-screen UI.
 */
public class PlaybackNotificationService extends Service {
    static final String ACTION_SHOW="com.ibouncemusix.ibmplayer.SHOW_MEDIA";
    static final String ACTION_HIDE="com.ibouncemusix.ibmplayer.HIDE_MEDIA";
    private static final String CHANNEL="ibounce_playback";
    private static final int ID=209;
    @Override public void onCreate(){
        super.onCreate();
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Music playback",
            NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("iBOUNCE MUSIX background music controls");
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null)return START_NOT_STICKY;
        if(ACTION_HIDE.equals(intent.getAction())){
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        if(!ACTION_SHOW.equals(intent.getAction()))return START_NOT_STICKY;
        MediaSession.Token token;
        if(Build.VERSION.SDK_INT>=33)
            token=intent.getParcelableExtra("token",MediaSession.Token.class);
        else token=(MediaSession.Token)intent.getParcelableExtra("token");
        if(token==null){stopSelf();return START_NOT_STICKY;}
        boolean playing=intent.getBooleanExtra("playing",true);
        String title=intent.getStringExtra("title");
        String artist=intent.getStringExtra("artist");
        PendingIntent open=PendingIntent.getActivity(this,0,
            new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        android.media.session.MediaController controller=new android.media.session.MediaController(this,token);
        // Read cover art from the active MediaSession, or show our brand logo.
        MediaMetadata metadata = controller.getMetadata();
        Bitmap artwork = metadata == null ? null : metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (artwork == null && metadata != null) artwork = metadata.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (artwork == null) artwork = BitmapFactory.decodeResource(getResources(), R.drawable.ibounce_logo);
        // Actions are routed to the MediaSession, including from a locked device.
        PendingIntent previous=action("previous",1);
        PendingIntent pause=action(playing?"pause":"play",2);
        PendingIntent next=action("next",3);
        Notification.Action prev=new Notification.Action.Builder(
            android.R.drawable.ic_media_previous,"Previous",previous).build();
        Notification.Action playPause=new Notification.Action.Builder(
            playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",pause).build();
        Notification.Action nxt=new Notification.Action.Builder(
            android.R.drawable.ic_media_next,"Next",next).build();
        Notification.Builder notificationBuilder=new Notification.Builder(this,CHANNEL)
            .setLargeIcon(artwork)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title==null?"iBOUNCE MUSIX":title)
            .setContentText(artist==null?"Music Player":artist)
            .setColor(Color.rgb(128,0,32))
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(playing)
            .addAction(prev).addAction(playPause).addAction(nxt)
            .setStyle(new Notification.MediaStyle().setMediaSession(token).setShowActionsInCompactView(0,1,2));
        startForeground(ID,notificationBuilder.build());
        return START_NOT_STICKY;
    }
    private PendingIntent action(String name,int request){
        Intent i=new Intent(this,PlaybackCommandReceiver.class).setAction(name);
        return PendingIntent.getBroadcast(this,request,i,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
