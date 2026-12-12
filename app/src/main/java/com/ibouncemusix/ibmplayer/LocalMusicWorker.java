package com.ibouncemusix.ibmplayer;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import androidx.core.app.NotificationCompat;
import android.os.Build;
import android.provider.MediaStore;
import androidx.annotation.NonNull;
import androidx.work.*;
import java.util.*;
import java.util.concurrent.*;

/** Detects audio indexed by Android MediaStore, regardless of which authorized app saved it.
 *  First successful scan establishes a baseline, preventing alerts for old songs.
 *  Android may defer background checks to preserve battery; this is not an instant download callback.
 */
public class LocalMusicWorker extends Worker {
    private static final String PREF="ibounce_local_audio_alerts";
    private static final String CHANNEL="ibounce_new_local_music";
    private static final ExecutorService EXEC=Executors.newSingleThreadExecutor();
    public LocalMusicWorker(@NonNull Context context,@NonNull WorkerParameters params){super(context,params);}
    public static void schedule(Context context){
        PeriodicWorkRequest job=new PeriodicWorkRequest.Builder(LocalMusicWorker.class,15,TimeUnit.MINUTES).build();
        WorkManager.getInstance(context.getApplicationContext()).enqueueUniquePeriodicWork("ibounce_audio_library_watch",ExistingPeriodicWorkPolicy.KEEP,job);
        checkAsync(context);
    }
    public static void checkAsync(Context context){Context app=context.getApplicationContext();EXEC.execute(()->scan(app));}
    @NonNull @Override public Result doWork(){return scan(getApplicationContext())?Result.success():Result.retry();}
    private static boolean scan(Context context){
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO)!=PackageManager.PERMISSION_GRANTED)return true;
        if(Build.VERSION.SDK_INT<33 && context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED)return true;
        SharedPreferences prefs=context.getSharedPreferences(PREF,Context.MODE_PRIVATE);
        Set<String> previous=prefs.getStringSet("known",null);
        Set<String> current=new HashSet<>();
        ArrayList<Song> fresh=new ArrayList<>();
        Uri collection=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] cols={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST};
        try(Cursor cursor=context.getContentResolver().query(collection,cols,null,null,null)){
            if(cursor==null)return false;
            while(cursor.moveToNext()){
                String id=String.valueOf(cursor.getLong(0));current.add(id);
                if(previous!=null&&!previous.contains(id)){
                    String title=cursor.getString(1);String artist=cursor.getString(2);
                    fresh.add(new Song(id,title==null||title.trim().isEmpty()?"New audio":title,artist==null?"Unknown artist":artist));
                }
            }
        }catch(SecurityException ex){return true;}catch(Exception ex){return false;}
        // Persist before posting: a process restart must not notify twice.
        prefs.edit().putStringSet("known",current).apply();
        if(previous==null)return true;
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return true;
        if(fresh.isEmpty())return true;
        NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"New offline music",NotificationManager.IMPORTANCE_DEFAULT));
        // Limit alerts after a large transfer; avoid spamming the notification shade.
        if(fresh.size()>3){notifySong(context,nm,new Song("batch",fresh.size()+" songs added","Open your music library"),0);}
        else for(Song song:fresh)notifySong(context,nm,song,(int)(Long.parseLong(song.id)%100000));
        return true;
    }
    private static void notifySong(Context ctx,NotificationManager nm,Song song,int notificationId){
        Intent open=new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi=PendingIntent.getActivity(ctx,notificationId,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Bitmap logo=BitmapFactory.decodeResource(ctx.getResources(),R.drawable.notification_brand);
        NotificationCompat.Builder b=new NotificationCompat.Builder(ctx,CHANNEL)
            .setSmallIcon(R.drawable.notification_small).setLargeIcon(logo)
            .setContentTitle("New music ready • iBOUNCE MUSIX")
            .setContentText(song.title+" · "+song.artist)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(song.title+" · "+song.artist+"\nReady in your offline library"))
            .setColor(0xFF800020).setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi).setAutoCancel(true).setOnlyAlertOnce(true);
        nm.notify(notificationId,b.build());
    }
    private static class Song{final String id,title,artist;Song(String i,String t,String a){id=i;title=t;artist=a;}}
}
