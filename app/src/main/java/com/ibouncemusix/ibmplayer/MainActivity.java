package com.ibouncemusix.ibmplayer;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.app.PendingIntent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.provider.Settings;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.media.MediaMetadata;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.ThumbnailUtils;
import android.content.res.ColorStateList;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;

/** iBOUNCE MUSIX V25: premium polish with V24 single-player safety preserved. */
public class MainActivity extends Activity {
    // Same GET endpoint used by the uploaded magazine home(10).php.
    private static final String CHARTS_API_URL = "https://ibouncemusix.com/activity.php";
    private static final String[] CHART_REGIONS = {"Global","Whole Africa","Tanzania","Kenya","Uganda","Rwanda","Burundi","Ghana","Nigeria","DR Congo","United Kingdom","USA"};
    private static final String[] CHART_CODES = {"global","africa","tz","ke","ug","rw","bi","gh","ng","cd","gb","us"};
    private int selectedChartRegion=0;
    private static final int RED=0xffef397a, BG=0xff09070c, CARD=0xff1c111d, WHITE=0xfff9edf1, MUTED=0xffbcaab3;
    private final ArrayList<Track> songs=new ArrayList<>(), videos=new ArrayList<>();
    private final ArrayList<Track> queue=new ArrayList<>();
    private static final int DELETE_MEDIA_REQUEST=61;
    // SAF cloud backup: the Google Drive provider appears in Android's system picker.
    private static final int BACKUP_PICK_SONGS=5601, BACKUP_PICK_FOLDER=5602, RESTORE_PICK_FOLDER=5603;
    private final ArrayList<Uri> backupSelection=new ArrayList<>();

    private Track pendingRingtone;
    private Uri pendingTrimmedRingtone;
    private static final int RINGTONE_SETTINGS_REQUEST=942;
    private Track pendingDelete; private final ArrayList<Track> pendingBulkDelete=new ArrayList<>(); private final LinkedHashSet<String> selectedSongIds=new LinkedHashSet<>(); private boolean selectionMode=false; private String libraryView="Songs", librarySort="Title"; private boolean videoLocked=false; private boolean videoZoom=false; private float gestureStartX,gestureStartY,gestureStartBrightness; private int gestureStartVolume; private boolean gestureAdjusting=false;
    // A pending sleep-timer callback is cancelled when a new timer is selected.
    private Runnable sleepTimerTask;
    private final HashSet<String> favorites=new HashSet<>();
    private final LinkedHashMap<String,LinkedHashSet<String>> playlists=new LinkedHashMap<>();
    static MediaSession.Token activeSessionToken;
    private MediaSession mediaSession; private AudioManager audioManager;
    // Audio focus prevents iBOUNCE from competing with other music applications.
    private android.media.AudioFocusRequest audioFocusRequest;
    private boolean hasAudioFocus=false;
    // Initialize before the audio-focus callback to avoid illegal forward references.
    private final Handler handler=new Handler(Looper.getMainLooper());
    // Declare the player before the audio focus lambda to prevent Java illegal forward references.
    private MediaPlayer player;
    private OnlineStudio online;
    private boolean preparingAudio=false;
    private boolean youtubeDiscoveryOpen=false;
    private static final int YOUTUBE_DISCOVERY_REQUEST=9701;
    private final AudioManager.OnAudioFocusChangeListener audioFocusListener=change->{
        if(change==AudioManager.AUDIOFOCUS_LOSS || change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT){
            handler.post(()->setAudioPlaying(false));
        } else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){
            handler.post(()->{if(player!=null)try{player.setVolume(.25f,.25f);}catch(Exception ignored){}});
        } else if(change==AudioManager.AUDIOFOCUS_GAIN){
            handler.post(()->{if(player!=null)try{player.setVolume(1f,1f);}catch(Exception ignored){}});
        }
    };
    private boolean acquireAudioFocus(){
        if(audioManager==null)return false;
        if(hasAudioFocus)return true;
        if(audioFocusRequest==null)audioFocusRequest=new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener(audioFocusListener).build();
        hasAudioFocus=audioManager.requestAudioFocus(audioFocusRequest)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return hasAudioFocus;
    }
    private void abandonAudioFocus(){
        if(audioManager!=null && hasAudioFocus && audioFocusRequest!=null)
            audioManager.abandonAudioFocusRequest(audioFocusRequest);
        hasAudioFocus=false;
    }
    private Equalizer eq; private Track current; private int queueIndex=-1;
    private boolean shuffle=false,repeat=false; private LinearLayout root,body,nav; private String page="Home";
    private android.widget.FrameLayout cinematicCoverFrame; private boolean playerTransitionRunning=false;
    private TextView playPauseControl, miniPlayPause; private PulseBars pulseBars; private VideoView videoView; private MediaPlayer videoMediaPlayer; private android.widget.FrameLayout videoFrame; private LinearLayout videoOverlay; private Runnable hideVideoControls; private boolean videoControlsVisible=true; private SeekBar progress; private TextView time;
    private final Runnable tick=new Runnable(){ public void run(){if(player!=null&&progress!=null){try{progress.setMax(Math.max(1,player.getDuration()));progress.setProgress(player.getCurrentPosition());if(time!=null)time.setText(fmt(player.getCurrentPosition())+" / "+fmt(player.getDuration()));if(playPauseControl!=null)playPauseControl.setText(player.isPlaying()?"Ⅱ":"▶");if(pulseBars!=null)pulseBars.invalidate();}catch(Exception ignored){}}updateMediaState();handler.postDelayed(this,500);}};
    static class Track {String id,title,artist; Uri uri; long duration; OnlineStudio.Item onlineItem; Track(String i,String t,String a,Uri u,long d){id=i;title=t;artist=a;uri=u;duration=d;}}
    // Near-immediate detection while the player is visible. Background checks remain OS scheduled.
    private final android.database.ContentObserver newMusicObserver = new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { LocalMusicWorker.checkAsync(MainActivity.this); }
    };
    @Override protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,true,newMusicObserver);
        LocalMusicWorker.checkAsync(this);
        if(online!=null)online.start();
    }
    @Override protected void onStop() {
        if(online!=null)online.stop();
        getContentResolver().unregisterContentObserver(newMusicObserver);
        super.onStop();
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);online=new OnlineStudio(this);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);loadSaved();initMediaControls();build("Home");askPermissions();setupNewMusicAlerts();LocalMusicWorker.schedule(this);handler.post(tick);}
    // Android platform MediaSession receives Bluetooth / wired headset media commands.
    // No AndroidX dependency is needed for this compatibility implementation.
    private void initMediaControls(){
        audioManager=(AudioManager)getSystemService(AUDIO_SERVICE);
        mediaSession=new MediaSession(this,"iBOUNCE MUSIX");
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                |MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){setAudioPlaying(true);}
            @Override public void onPause(){setAudioPlaying(false);}
            @Override public void onSkipToNext(){skip(1);}
            @Override public void onSkipToPrevious(){skip(-1);}
            @Override public void onStop(){setAudioPlaying(false);}
            @Override public void onSeekTo(long pos){
                if(player!=null)try{player.seekTo((int)Math.min(Integer.MAX_VALUE,pos));}
                catch(IllegalStateException ignored){}
                updateMediaState();
            }
            @Override public boolean onMediaButtonEvent(Intent intent){
                android.view.KeyEvent key=intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                if(key!=null&&key.getAction()==android.view.KeyEvent.ACTION_DOWN){
                    int code=key.getKeyCode();
                    if(code==android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                        ||code==android.view.KeyEvent.KEYCODE_HEADSETHOOK){
                        setAudioPlaying(!isAudioPlaying());return true;
                    }
                    if(code==android.view.KeyEvent.KEYCODE_MEDIA_NEXT){skip(1);return true;}
                    if(code==android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS){skip(-1);return true;}
                }
                return super.onMediaButtonEvent(intent);
            }
        });
        mediaSession.setSessionActivity(PendingIntent.getActivity(this,0,
            new Intent(this,MainActivity.class),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        mediaSession.setActive(true);
        activeSessionToken=mediaSession.getSessionToken();
        updateMediaState();
    }
    private void setAudioPlaying(boolean shouldPlay){
        if(shouldPlay&&youtubeDiscoveryOpen)return;
        if(player==null||preparingAudio)return;
        try{
            if(shouldPlay&&!player.isPlaying()){if(!acquireAudioFocus())return;player.start();}
            else if(!shouldPlay&&player.isPlaying()){player.pause();abandonAudioFocus();}
            updateMediaState();
            if(playPauseControl!=null)playPauseControl.setText(player.isPlaying()?"Ⅱ":"▶");
        }catch(IllegalStateException ignored){}
    }
    private void updateMediaState(){
        if(mediaSession==null)return;
        boolean playing=false;long position=0;
        try{if(player!=null){playing=player.isPlaying();position=player.getCurrentPosition();}}
        catch(IllegalStateException ignored){}
        long actions=PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE
            |PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SKIP_TO_NEXT
            |PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_SEEK_TO
            |PlaybackState.ACTION_STOP;
        mediaSession.setPlaybackState(new PlaybackState.Builder().setActions(actions)
            .setState(player==null?PlaybackState.STATE_STOPPED:preparingAudio?PlaybackState.STATE_BUFFERING:
                playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,
                position,playing?1f:0f).build());
        // Android reads artwork from MediaSession metadata for the lock screen.
        // Refresh only when the song changes, not on every progress tick.
        String trackId = current == null ? "" : current.id;
        if (!trackId.equals(lastMetadataTrack)) {
            lastMetadataTrack = trackId;
            if (current != null) {
                Bitmap art = brandedLockArtwork(current);
                MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, current.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, current.artist)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, current.duration);
                if (art != null) {
                    Bitmap scaled = Bitmap.createScaledBitmap(art, 512, 512, true);
                    metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, scaled);
                    metadata.putBitmap(MediaMetadata.METADATA_KEY_ART, scaled);
                    metadata.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, scaled);
                }
                mediaSession.setMetadata(metadata.build());
            } else {
                mediaSession.setMetadata(null);
            }
        }
        syncLockScreen(playing);
    }
    private String lastMetadataTrack="";
    private boolean lastNotificationPlaying=false;
    private String lastNotificationTrack="";
    private void syncLockScreen(boolean playing){
        String id=current==null?"":current.id;
        if(playing==lastNotificationPlaying && id.equals(lastNotificationTrack))return;
        lastNotificationPlaying=playing;lastNotificationTrack=id;
        Intent i=new Intent(this,PlaybackNotificationService.class);
        i.setAction(current!=null?PlaybackNotificationService.ACTION_SHOW:PlaybackNotificationService.ACTION_HIDE);
        if(current!=null){
            i.putExtra("playing",playing);
            i.putExtra("title",current.title);
            i.putExtra("artist",current.artist);
            i.putExtra("token",mediaSession.getSessionToken());
            if(android.os.Build.VERSION.SDK_INT>=26)startForegroundService(i);
            else startService(i);
        }else startService(i);
    }
    int dp(int v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    // V77: restrained translucent surfaces, consistent borders and corner radii.
    GradientDrawable glass(int radius, boolean active){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            active?new int[]{0xee8f244a,0xdd41132e,0xdd171124}:new int[]{0xd93b263b,0xc51b1729,0xdb0a101e});
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1),active?0xfffc7caa:0x887b648b);
        return d;
    }
    TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);
        t.setText(s);t.setTextColor(color);t.setTextSize(size);
        t.setFontFeatureSettings("kern");
        // V53: consistent premium Android type system (no external font dependency).
        // Rounded geometric headings; clean, readable UI labels.
        String family=bold?(size>=19?"sans-serif-black":"sans-serif-medium"):"sans-serif";
        t.setTypeface(Typeface.create(family,Typeface.NORMAL));
        // V52: typography hierarchy remains legible with Android font scaling.
        t.setElegantTextHeight(true);
        t.setLetterSpacing(size>=20?-0.025f:(size<=11?0.055f:0.005f));
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void pad(View v,int a,int b,int c,int d){v.setPadding(dp(a),dp(b),dp(c),dp(d));}
    void add(LinearLayout p,View v,int height){p.addView(v,new LinearLayout.LayoutParams(-1,height<0?height:dp(height)));}
    TextView button(String title,Runnable action){TextView b=text(title,14,WHITE,true);b.setGravity(Gravity.CENTER);pad(b,14,12,14,12);b.setBackground(shape(CARD,14));b.setOnClickListener(v->{b.animate().scaleX(.90f).scaleY(.90f).setDuration(90).withEndAction(()->b.animate().scaleX(1f).scaleY(1f).setDuration(160).start()).start();action.run();});return b;}
    private void heading(String s){TextView t=text(s,21,WHITE,true);pad(t,2,20,0,10);add(body,t,-2);}
    void build(String next){if(online!=null&&!"Discover".equals(next))online.leaveDiscover();miniPlayPause=null;if(videoView!=null){exitVideo();}page=next;progress=null;time=null;playPauseControl=null;pulseBars=null;root=vertical();root.setBackgroundColor(BG);setContentView(root);
        LinearLayout header=horizontal();pad(header,18,14,18,12);ImageView brandIcon=new ImageView(this);
        brandIcon.setImageResource(R.drawable.ibounce_logo);
        brandIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams brandIconLp=new LinearLayout.LayoutParams(dp(40),dp(40));
        brandIconLp.rightMargin=dp(10);header.addView(brandIcon,brandIconLp);
        LinearLayout brandStack=vertical();
        TextView brand=text("iBOUNCE MUSIX",19,WHITE,true);
        brand.setLetterSpacing(-0.025f);add(brandStack,brand,-2);
        TextView descriptor=text("AFRICAN SOUND. GLOBAL CONNECTION.",9,MUTED,true);
        descriptor.setLetterSpacing(0.12f);pad(descriptor,0,5,0,0);
        add(brandStack,descriptor,-2);
        header.addView(brandStack,new LinearLayout.LayoutParams(0,dp(44),1));
        add(root,header,-2);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);body=vertical();pad(body,16,2,16,24);scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        switch(page){case "Discover":online.discover(body);break;case "Downloads":online.downloads(body);break;case "Charts":charts();break;case "Music":music();break;case "Videos":videos();break;case "Playlists":playlists();break;case "Sound":sound();break;case "Settings":settings();break;case "Now Playing":nowPlaying();break;case "Video Player":videoPlayer();break;default:home();}
        if(current!=null&&!page.equals("Now Playing")&&!page.equals("Video Player")){
            LinearLayout mini=horizontal();pad(mini,10,8,10,8);mini.setBackground(glass(22,false));
            ImageView miniArtwork=artwork(current,42);mini.addView(miniArtwork,new LinearLayout.LayoutParams(dp(42),dp(42)));
            LinearLayout info=vertical();pad(info,12,0,4,0);TextView name=text(current.title,14,WHITE,true);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);add(info,name,-2);add(info,text(current.artist,11,MUTED,false),-2);mini.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView toggle=text(isAudioPlaying()?"Ⅱ":"▶",25,WHITE,true);miniPlayPause=toggle;toggle.setGravity(Gravity.CENTER);toggle.setBackground(shape(RED,30));mini.addView(toggle,new LinearLayout.LayoutParams(dp(48),dp(48)));toggle.setOnClickListener(v->{if(player!=null&&!preparingAudio){setAudioPlaying(!isAudioPlaying());toggle.setText(player.isPlaying()?"Ⅱ":"▶");}});
            mini.setOnClickListener(v->expandMiniPlayer(miniArtwork));mini.setElevation(dp(12));LinearLayout.LayoutParams mlp=new LinearLayout.LayoutParams(-1,dp(64));mlp.setMargins(dp(12),dp(3),dp(12),dp(6));root.addView(mini,mlp);
        }
        nav=horizontal();pad(nav,8,4,8,5);nav.setBackground(glass(24,false));
        String[] tabs={"Home","Music","Videos","Playlists"};
        String[] symbols={"⌂","♫","▷","▤"};
        for(int i=0;i<tabs.length;i++){
            final String tab=tabs[i];
            boolean selected=page.equals(tab);
            LinearLayout item=vertical();item.setGravity(Gravity.CENTER);
            TextView symbol=text(symbols[i],22,selected?0xffff83a8:MUTED,true);
            symbol.setGravity(Gravity.CENTER);
            add(item,symbol,29);
            TextView caption=text(tab,10,selected?WHITE:MUTED,selected);
            caption.setGravity(Gravity.CENTER);caption.setLetterSpacing(0.025f);
            add(item,caption,19);
            item.setOnClickListener(v->{if(!page.equals(tab))build(tab);});
            nav.addView(item,new LinearLayout.LayoutParams(0,dp(66),1));
        }
        LinearLayout.LayoutParams navLp=new LinearLayout.LayoutParams(-1,dp(70));navLp.setMargins(dp(12),dp(2),dp(12),dp(9));root.addView(nav,navLp);
        // V52: short, consistent page entrance; never delay playback or block touches.
        if(!"Video Player".equals(page)){
            root.setAlpha(.92f);
            root.animate().alpha(1f).setDuration(210)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        // Coordinated entrance: content slides into position without restarting playback.
        body.setAlpha(0f);body.setTranslationY(dp(14));
        body.animate().alpha(1f).translationY(0f).setDuration(270).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    // Extract real embedded cover artwork; fallback to the official iBM logo.
    private Bitmap cover(Track t){
        if(t==null)return null;
        if(t.onlineItem!=null)return t.onlineItem.art;
        MediaMetadataRetriever r=new MediaMetadataRetriever();
        try {r.setDataSource(this,t.uri);byte[] bytes=r.getEmbeddedPicture();
            if(bytes!=null){BitmapFactory.Options opt=new BitmapFactory.Options();opt.inSampleSize=2;return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);}
        }catch(Exception ignored){}finally{try{r.release();}catch(Exception ignored){}}
        return null;
    }
    // Build one bitmap for Android's system-owned lock-screen media card.
    // A translucent maroon footer and branded logo remain visible over real cover art.
    private Bitmap brandedLockArtwork(Track track){
        Bitmap base=cover(track);
        if(base==null)base=BitmapFactory.decodeResource(getResources(),R.drawable.ibounce_logo);
        Bitmap output=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas=new android.graphics.Canvas(output);
        android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG|android.graphics.Paint.FILTER_BITMAP_FLAG);
        canvas.drawColor(0xff160911);
        if(base!=null){
            float scale=Math.max(512f/base.getWidth(),512f/base.getHeight());
            float w=base.getWidth()*scale,h=base.getHeight()*scale;
            canvas.drawBitmap(base,null,new android.graphics.RectF((512-w)/2,(512-h)/2,(512+w)/2,(512+h)/2),paint);
        }
        paint.setShader(new android.graphics.LinearGradient(0,365,0,512,0x00100008,0xee270817,android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRect(0,360,512,512,paint);paint.setShader(null);
        Bitmap logo=BitmapFactory.decodeResource(getResources(),R.drawable.ibounce_logo);
        if(logo!=null){
            float ratio=Math.min(94f/logo.getWidth(),94f/logo.getHeight());
            float w=logo.getWidth()*ratio,h=logo.getHeight()*ratio;
            canvas.drawBitmap(logo,null,new android.graphics.RectF(22,395,22+w,395+h),paint);
        }
        paint.setColor(android.graphics.Color.WHITE);paint.setTextSize(26);paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        canvas.drawText("iBOUNCE MUSIX",126,450,paint);
        paint.setColor(0xffffa5bd);paint.setTextSize(15);paint.setTypeface(Typeface.DEFAULT);
        canvas.drawText("AFRICAN SOUND  •  GLOBAL ENERGY",126,475,paint);
        return output;
    }
    // V87: direct-manipulation cover gestures, tuned for short, light flicks.
    // Keep the existing single circular disc and signature waveform unchanged.
    private void enableCoverSwipe(android.widget.FrameLayout frame, ImageView art){
        final float[] down={0f,0f};
        final android.view.VelocityTracker[] velocity={null};
        final boolean[] committed={false};
        final float touchSlop=android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        final float density=getResources().getDisplayMetrics().density;
        art.setCameraDistance(dp(1400));
        frame.setOnTouchListener((v,event)->{
            int action=event.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_DOWN){
                art.animate().cancel();
                committed[0]=false;
                down[0]=event.getX();down[1]=event.getY();
                if(velocity[0]!=null)velocity[0].recycle();
                velocity[0]=android.view.VelocityTracker.obtain();
                velocity[0].addMovement(event);
                return true;
            }
            if(velocity[0]!=null)velocity[0].addMovement(event);
            float dx=event.getX()-down[0];
            float dy=event.getY()-down[1];
            if(action==android.view.MotionEvent.ACTION_MOVE){
                // Follow the finger immediately; limit only extreme dragging.
                float travel=Math.max(-dp(175),Math.min(dp(175),dx*.90f));
                art.setTranslationX(travel);
                art.setRotationY(Math.max(-13f,Math.min(13f,-dx*.055f)));
                art.setRotation(Math.max(-4f,Math.min(4f,dx*.018f)));
                float progress=Math.min(1f,Math.abs(dx)/dp(180));
                art.setScaleX(1f-.045f*progress);
                art.setScaleY(1f-.045f*progress);
                art.setAlpha(1f-.10f*progress);
                return true;
            }
            if(action==android.view.MotionEvent.ACTION_UP || action==android.view.MotionEvent.ACTION_CANCEL){
                float vx=0f,vy=0f;
                if(velocity[0]!=null){
                    velocity[0].computeCurrentVelocity(1000);
                    vx=velocity[0].getXVelocity();vy=velocity[0].getYVelocity();
                    velocity[0].recycle();velocity[0]=null;
                }
                boolean horizontal=Math.abs(dx)>Math.abs(dy)*1.15f;
                boolean quickFlick=Math.abs(vx)>650f*density && Math.abs(vx)>Math.abs(vy)*1.2f && Math.abs(dx)>touchSlop;
                boolean distanceSwipe=Math.abs(dx)>dp(30) && horizontal;
                if(action==android.view.MotionEvent.ACTION_UP && !committed[0] && !queue.isEmpty() && (distanceSwipe||quickFlick)){
                    committed[0]=true;
                    int direction=(quickFlick?vx:dx)<0?1:-1;
                    float exit=direction>0?-dp(205):dp(205);
                    // Fast finish: playback changes within ~120ms, not after a long fade.
                    art.animate().translationX(exit).rotationY(direction>0?20f:-20f)
                        .rotation(direction>0?-4f:4f).alpha(.25f).scaleX(.94f).scaleY(.94f)
                        .setDuration(motionTime(115))
                        .setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f))
                        .withEndAction(()->skip(direction)).start();
                }else{
                    art.animate().translationX(0f).rotationY(0f).rotation(0f)
                        .scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(motionTime(175))
                        .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
                }
                return true;
            }
            return true;
        });
    }
    private GradientDrawable ovalDisc(int color){
        GradientDrawable shape=new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        return shape;
    }
    private ImageView artwork(Track t,int size){
        ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap b=cover(t);if(b!=null)image.setImageBitmap(b);else image.setImageResource(R.drawable.ibounce_logo);
        image.setBackground(shape(0xff250c18,16));image.setClipToOutline(true);
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));
        return image;
    }
    private void reveal(View v){v.setAlpha(0f);v.setTranslationY(dp(18));v.animate().alpha(1f).translationY(0).setDuration(320).start();}
    // V55: Keep the overlay mounted while animating. Cancelling a previous hide must
    // never let its completion callback hide newly displayed controls.
    private void videoOverlayVisible(boolean show){
        if(videoOverlay==null)return;
        final LinearLayout overlay=videoOverlay;
        if(hideVideoControls!=null)handler.removeCallbacks(hideVideoControls);
        overlay.animate().cancel();
        if(show){
            overlay.setVisibility(View.VISIBLE);
            overlay.setClickable(true);
            if(!videoControlsVisible){
                overlay.setAlpha(0f);
                overlay.setTranslationY(dp(14));
            }
            overlay.animate().alpha(1f).translationY(0f)
                .setDuration(motionTime(340)).setInterpolator(flagshipEase()).start();
        }else{
            overlay.setClickable(false);
            overlay.animate().alpha(0f).translationY(dp(10))
                .setDuration(motionTime(270)).setInterpolator(flagshipEase())
                .withEndAction(()->{if(videoOverlay==overlay&&!videoControlsVisible)
                    overlay.setVisibility(View.GONE);}).start();
        }
        videoControlsVisible=show;
        if(show&&!videoLocked){
            hideVideoControls=()->videoOverlayVisible(false);
            handler.postDelayed(hideVideoControls,3500);
        }
    }
    private void home(){
        heading("YOUR MUSIC. YOUR MOMENT.");
        TextView intro=text("A personal listening space, beautifully yours.",13,MUTED,false);
        pad(intro,2,0,2,18);add(body,intro,-2);
        tile("◉  My Account","Google sign-in and account settings",()->startActivity(new Intent(this,AccountActivity.class)));
        tile("✦  Discover music & videos","Stream online and download directly",()->build("Discover"));
        tile("↓  Downloads","Track downloads and open your offline library",()->build("Downloads"));
        tile("♫  Music Library",songs.size()+" songs on your device",()->build("Music"));
        tile("▷  Video Library",videos.size()+" videos on your device",()->build("Videos"));
        tile("▤  Your Playlists",playlists.size()+" collections",()->build("Playlists"));
        tile("♥  Favorites",favorites.size()+" saved tracks",this::showFavorites);
        tile("▶  Now Playing",current==null?"Select a track to begin":current.title,()->build("Now Playing"));
        heading("PERSONALIZE YOUR SOUND");
        tile("≋  Sound Studio","Equalizer and audio presets",()->build("Sound"));
        tile("↗  Artist Studio","Connect your channel and explore performance",()->{if(AccountActivity.hasAccount(this))startActivity(new Intent(this,ArtistStudioActivity.class));else startActivity(new Intent(this,AccountActivity.class).putExtra("artist",true));});
        tile("⚙  Settings","Playback and library preferences",()->build("Settings"));
    }
    private void tile(String title,String subtitle,Runnable action){LinearLayout card=vertical();pad(card,16,13,16,13);card.setBackground(shape(CARD,18));card.setElevation(dp(2));add(card,text(title,16,WHITE,true),-2);TextView sub=text(subtitle,12,MUTED,false);pad(sub,0,4,0,0);add(card,sub,-2);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(9);body.addView(card,lp);card.setOnClickListener(v->action.run());}
    // Online rankings: independent of the offline library, backed by magazine JSON.
    // The PHP endpoint must be deployed separately; never invent chart entries.
    private void charts(){
        heading("iBOUNCE TOP 50");
        add(body,text("MOST DISCOVERED  •  GLOBAL MUSIC DISCOVERY",12,0xffff91b2,true),34);
        add(body,text("Official iBOUNCE discovery rankings • Based on magazine activity, not Spotify streams",13,MUTED,false),42);
        Spinner picker=new Spinner(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_dropdown_item,CHART_REGIONS);
        picker.setAdapter(adapter);picker.setSelection(selectedChartRegion);
        add(body,picker,52);
        TextView status=text("Loading charts…",13,MUTED,false);
        pad(status,0,15,0,12);add(body,status,-2);
        LinearLayout results=vertical();add(body,results,-2);
        TextView refresh=button("↻  Refresh charts",()->fetchCharts(results,status,false));
        add(body,refresh,52);
        picker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> parent){}
            public void onItemSelected(android.widget.AdapterView<?> parent,View v,int pos,long id){
                selectedChartRegion=pos;fetchCharts(results,status,true);
            }
        });
    }
    private String chartCacheKey(){return "magazine_activity_global";}
    private void fetchCharts(LinearLayout results,TextView status,boolean useCache){
        final int region=selectedChartRegion;
        if(region!=0){
            results.removeAllViews();
            status.setText(CHART_REGIONS[region]+" rankings are not yet available.\n"
                +"Global rankings are currently the only supported chart data. "
                +"Geographic tracking must be implemented on the server first.");
            return;
        }
        final String key=chartCacheKey();
        final android.content.SharedPreferences prefs=getSharedPreferences("ibm_charts_cache",0);
        if(useCache){
            String cached=prefs.getString(key,null);
            if(cached!=null){
                try{renderCharts(results,new JSONObject(cached));
                    status.setText("Saved rankings • checking for updates…");
                }catch(Exception ignored){}
            }else{results.removeAllViews();status.setText("Loading "+CHART_REGIONS[region]+"…");}
        }else{results.removeAllViews();status.setText("Refreshing "+CHART_REGIONS[region]+"…");}
        new Thread(()->{
            String response=null;String error=null;
            HttpURLConnection conn=null;
            try{
                String endpoint=CHARTS_API_URL;
                conn=(HttpURLConnection)new URL(endpoint).openConnection();
                conn.setRequestMethod("GET");conn.setConnectTimeout(9000);conn.setReadTimeout(9000);
                conn.setRequestProperty("Accept","application/json");
                if(conn.getResponseCode()!=200)throw new Exception("HTTP "+conn.getResponseCode());
                try(InputStream in=conn.getInputStream();
                    ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buf=new byte[4096];int n;
                    while((n=in.read(buf))!=-1){
                        out.write(buf,0,n);
                        if(out.size()>1024*1024)throw new Exception("Response too large");
                    }
                    response=out.toString("UTF-8");
                }
                JSONObject parsed=new JSONObject(response);
                if(!parsed.has("charts")&&!parsed.has("tracks"))
                    throw new Exception("Unsupported chart JSON format");
            }catch(Exception e){error=e.getMessage();}
            finally{if(conn!=null)conn.disconnect();}
            final String payload=response,issue=error;
            runOnUiThread(()->{
                if(!page.equals("Charts")||region!=selectedChartRegion)return;
                if(issue!=null){
                    status.setText("Unable to update charts: "+issue+
                        "\\nSaved rankings appear above if available.");
                    return;
                }
                try{
                    JSONObject json=new JSONObject(payload);
                    renderCharts(results,json);
                    prefs.edit().putString(key,payload).apply();
                    status.setText("Latest available rankings • "+CHART_REGIONS[region]);
                }catch(Exception e){status.setText("Chart data could not be displayed.");}
            });
        }).start();
    }
    private void renderCharts(LinearLayout dest,JSONObject data)throws Exception{
        JSONArray entries=data.optJSONArray("charts");
        if(entries==null)entries=data.optJSONArray("tracks");
        if(entries==null)throw new Exception("Missing charts array");
        dest.removeAllViews();
        if(entries.length()==0){
            add(dest,text("No verified rankings available for this region yet.",14,MUTED,false),65);
            return;
        }
        for(int i=0;i<Math.min(50,entries.length());i++){
            JSONObject item=entries.optJSONObject(i);if(item==null)continue;
            int rank=item.optInt("rank",i+1);
            String song=item.optString("title",item.optString("name","Unknown song"));
            String artist=item.optString("artist","Unknown artist");
            LinearLayout row=horizontal();row.setGravity(Gravity.CENTER_VERTICAL);
            pad(row,12,12,12,12);row.setBackground(shape(CARD,14));
            TextView number=text(String.valueOf(rank),19,RED,true);
            number.setGravity(Gravity.CENTER);row.addView(number,new LinearLayout.LayoutParams(dp(43),dp(56)));
            LinearLayout labels=vertical();pad(labels,10,0,0,0);
            TextView title=text(song,15,WHITE,true);title.setMaxLines(2);
            add(labels,title,-2);add(labels,text(artist,12,MUTED,false),-2);
            row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            int score=item.optInt("score",-1);
            TextView badge=text(score>=0?score+" pts":"DISCOVERY",11,RED,true);
            row.addView(badge);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.bottomMargin=dp(9);dest.addView(row,lp);
            final String titleForSearch=song,artistForSearch=artist;
            row.setOnClickListener(v->new AlertDialog.Builder(this)
                .setTitle(titleForSearch)
                .setMessage(artistForSearch+"\\n\\nCharts show discovery rankings. Playback is available only for matching local or authorized audio.")
                .setPositiveButton("Find local song",(dialog,which)->{
                    for(Track track:songs){
                        if(track.title.equalsIgnoreCase(titleForSearch)
                            &&track.artist.equalsIgnoreCase(artistForSearch)){
                            queue.clear();queue.add(track);queueIndex=0;play(track);return;
                        }
                    }
                    toast("No matching local audio found");
                }).setNegativeButton("Close",null).show());
        }
    }
    private void music(){
        // V74: restrained header, without redundant offline/collection copy.
        TextView libraryHeading=text("Music Library",27,WHITE,true);
        pad(libraryHeading,3,14,0,16);add(body,libraryHeading,-2);
        EditText search=new EditText(this);search.setSingleLine(true);search.setHint("⌕  Search songs and artists");
        search.setHintTextColor(MUTED);search.setTextColor(WHITE);search.setTextSize(14);
        search.setBackground(glass(18,false));pad(search,17,8,17,8);add(body,search,54);
        // V73: one horizontally scrolling toolbar; never squeeze or wrap actions.
        android.widget.HorizontalScrollView libraryStrip=new android.widget.HorizontalScrollView(this);
        libraryStrip.setHorizontalScrollBarEnabled(false);
        libraryStrip.setFillViewport(false);
        libraryStrip.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout strip=horizontal();strip.setGravity(Gravity.CENTER_VERTICAL);
        pad(strip,0,14,4,12);
        for(String tab:new String[]{"Songs","Artists","Favorites"}){
            TextView item=text(tab,13,libraryView.equals(tab)?WHITE:MUTED,true);
            item.setGravity(Gravity.CENTER);pad(item,17,12,17,12);
            item.setBackground(glass(16,libraryView.equals(tab)));
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-2,dp(44));
            tp.rightMargin=dp(8);strip.addView(item,tp);
            item.setOnClickListener(v->{libraryView=tab;build("Music");});
        }
        TextView sort=button("⇅ "+librarySort,()->new AlertDialog.Builder(this).setTitle("Sort your music")
            .setItems(new String[]{"Title","Artist","Duration"},(d,which)->{librarySort=new String[]{"Title","Artist","Duration"}[which];build("Music");}).show());
        sort.setTextSize(12);sort.setBackground(glass(15,false));
        LinearLayout.LayoutParams sortLp=new LinearLayout.LayoutParams(-2,-2);
        sortLp.rightMargin=dp(8);strip.addView(sort,sortLp);
        TextView select=button(selectionMode?"Done":"Select",()->{selectionMode=!selectionMode;selectedSongIds.clear();build("Music");});
        select.setTextSize(12);select.setBackground(glass(15,false));strip.addView(select,new LinearLayout.LayoutParams(-2,-2));
        libraryStrip.addView(strip,new android.widget.HorizontalScrollView.LayoutParams(-2,-2));
        add(body,libraryStrip,-1);
        if(selectionMode){
            LinearLayout bar=horizontal();bar.setGravity(Gravity.CENTER_VERTICAL);pad(bar,0,0,0,12);
            TextView count=text(selectedSongIds.size()+" selected",12,WHITE,true);
            bar.addView(count,new LinearLayout.LayoutParams(0,-2,1));
            TextView all=button("Select all",()->{for(Track t:libraryTracks(""))selectedSongIds.add(t.id);build("Music");});
            all.setTextSize(12);bar.addView(all);
            add(body,bar,-2);
            LinearLayout actions=horizontal();
            for(String label:new String[]{"Share","Delete"}){
                TextView action=button(label,()->{if(label.equals("Share"))shareSelectedSongs();else deleteSelectedSongs();});
                action.setBackground(shape(label.equals("Delete")?0xff512333:0xff302033,14));
                LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(0,dp(48),1);ap.rightMargin=dp(8);actions.addView(action,ap);
            }
            add(body,actions,-2);
        }
        // V74: section title and track count share a stable, aligned row.
        LinearLayout sectionHeader=horizontal();sectionHeader.setGravity(Gravity.CENTER_VERTICAL);
        pad(sectionHeader,3,13,3,12);
        TextView sectionName=text(libraryView.equals("Songs")?"All songs":libraryView,16,WHITE,true);
        sectionHeader.addView(sectionName,new LinearLayout.LayoutParams(0,-2,1));
        int visibleCount=libraryTracks("").size();
        TextView trackCount=text(visibleCount+(visibleCount==1?" track":" tracks"),12,MUTED,false);
        sectionHeader.addView(trackCount);
        add(body,sectionHeader,-1);
        LinearLayout results=vertical();add(body,results,-2);
        renderSongs(results,libraryTracks(""));
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int before,int count){renderSongs(results,libraryTracks(s.toString()));}
            public void afterTextChanged(android.text.Editable e){}
        });
    }
    private ArrayList<Track> libraryTracks(String query){
        ArrayList<Track> filtered=new ArrayList<>();String q=query.toLowerCase(Locale.ROOT);
        for(Track t:songs){
            if(libraryView.equals("Favorites")&&!favorites.contains(t.id))continue;
            if(!(t.title+" "+t.artist).toLowerCase(Locale.ROOT).contains(q))continue;
            filtered.add(t);
        }
        if(libraryView.equals("Artists")||librarySort.equals("Artist"))
            Collections.sort(filtered,(a,b)->{int c=a.artist.compareToIgnoreCase(b.artist);return c!=0?c:a.title.compareToIgnoreCase(b.title);});
        else if(librarySort.equals("Duration"))Collections.sort(filtered,(a,b)->Long.compare(b.duration,a.duration));
        else Collections.sort(filtered,(a,b)->a.title.compareToIgnoreCase(b.title));
        return filtered;
    }
    private void renderSongs(LinearLayout dest,List<Track> list){
        dest.removeAllViews();
        if(list.isEmpty()){TextView t=text("No music found. Grant audio permission and add music files to your phone.",14,MUTED,false);pad(t,4,28,4,12);add(dest,t,-2);}
        for(Track track:list){
            LinearLayout row=horizontal();pad(row,12,11,10,11);
            if(selectionMode){CheckBox check=new CheckBox(this);check.setButtonTintList(ColorStateList.valueOf(RED));check.setChecked(selectedSongIds.contains(track.id));check.setOnCheckedChangeListener((v,checked)->{if(checked)selectedSongIds.add(track.id);else selectedSongIds.remove(track.id);});row.addView(check);}
            ImageView icon=artwork(track,48);LinearLayout.LayoutParams ilp=new LinearLayout.LayoutParams(dp(48),dp(48));ilp.rightMargin=dp(12);row.addView(icon,ilp);
            LinearLayout info=vertical();info.addView(text(track.title,14,WHITE,true));info.addView(text(track.artist+"  ·  "+fmt(track.duration),12,MUTED,false));row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            if(!selectionMode){
                TextView heart=text(favorites.contains(track.id)?"♥":"♡",27,favorites.contains(track.id)?0xfffa659e:MUTED,true);
                heart.setGravity(Gravity.CENTER);
                heart.setContentDescription(favorites.contains(track.id)?"Remove from favorites":"Add to favorites");
                heart.setMinWidth(dp(44));heart.setMinHeight(dp(48));
                heart.setOnClickListener(v->{
                    toggleFavorite(track);
                    boolean liked=favorites.contains(track.id);
                    heart.setText(liked?"♥":"♡");
                    heart.setTextColor(liked?0xfffa659e:MUTED);
                    heart.setContentDescription(liked?"Remove from favorites":"Add to favorites");
                    heart.animate().cancel();heart.setScaleX(0.72f);heart.setScaleY(0.72f);
                    heart.animate().scaleX(1.18f).scaleY(1.18f).setDuration(155)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .withEndAction(()->heart.animate().scaleX(1f).scaleY(1f).setDuration(220)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.8f)).start()).start();
                    if(libraryView.equals("Favorites")){
                        row.animate().alpha(0f).setDuration(230).withEndAction(()->renderSongs(dest,libraryTracks(""))).start();
                    }
                });
                row.addView(heart);
                TextView more=text("⋮",24,MUTED,true);pad(more,10,4,8,4);more.setOnClickListener(v->trackMenu(track));row.addView(more);
            }
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(6);dest.addView(row,lp);row.setBackground(shape(selectedSongIds.contains(track.id)?0xff39202b:0xff181118,16));
            row.setOnLongClickListener(v->{if(!selectionMode){selectionMode=true;selectedSongIds.clear();selectedSongIds.add(track.id);build("Music");}return true;});
            row.setOnClickListener(v->{if(selectionMode){if(!selectedSongIds.add(track.id))selectedSongIds.remove(track.id);build("Music");}else{queue.clear();queue.addAll(list);queueIndex=queue.indexOf(track);play(track);}});
        }
    }
    private void shareTracks(List<Track> tracks){
        if(tracks.isEmpty()){toast("Select at least one song");return;}
        try{
            ArrayList<Uri> uris=new ArrayList<>();for(Track t:tracks)uris.add(t.uri);
            Intent intent=new Intent(uris.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE);
            intent.setType("audio/*");intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(uris.size()==1)intent.putExtra(Intent.EXTRA_STREAM,uris.get(0));else intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);
            android.content.ClipData clip=android.content.ClipData.newUri(getContentResolver(),"iBOUNCE MUSIX audio",uris.get(0));
            for(int i=1;i<uris.size();i++)clip.addItem(new android.content.ClipData.Item(uris.get(i)));
            intent.setClipData(clip);
            startActivity(Intent.createChooser(intent,uris.size()==1?"Share song":"Share "+uris.size()+" songs"));
        }catch(Exception e){toast("No compatible sharing app available");}
    }
    private ArrayList<Track> selectedTracks(){ArrayList<Track> result=new ArrayList<>();for(Track t:songs)if(selectedSongIds.contains(t.id))result.add(t);return result;}
    private void shareSelectedSongs(){shareTracks(selectedTracks());}
    private void deleteSelectedSongs(){
        ArrayList<Track> selected=selectedTracks();if(selected.isEmpty()){toast("Select songs to delete");return;}
        new AlertDialog.Builder(this).setTitle("Delete "+selected.size()+" songs?")
            .setMessage("These audio files will be permanently deleted from your device, not just removed from playlists. This cannot be undone.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                pendingBulkDelete.clear();pendingBulkDelete.addAll(selected);
                try{
                    if(Build.VERSION.SDK_INT>=30){ArrayList<Uri> uris=new ArrayList<>();for(Track t:selected)uris.add(t.uri);
                        PendingIntent request=MediaStore.createDeleteRequest(getContentResolver(),uris);
                        startIntentSenderForResult(request.getIntentSender(),DELETE_MEDIA_REQUEST,null,0,0,0);
                    }else{
                        ArrayList<Track> deleted=new ArrayList<>();for(Track t:selected)try{if(getContentResolver().delete(t.uri,null,null)>0)deleted.add(t);}catch(Exception ignored){}
                        finishBulkDelete(deleted);pendingBulkDelete.clear();
                    }
                }catch(Exception e){pendingBulkDelete.clear();toast("Could not request deletion: "+e.getMessage());}
            }).show();
    }
    private void finishBulkDelete(List<Track> deleted){
        for(Track t:deleted){if(current!=null&&current.id.equals(t.id)){releasePlayer();current=null;}queue.remove(t);favorites.remove(t.id);for(LinkedHashSet<String> ids:playlists.values())ids.remove(t.id);}
        queueIndex=current==null?-1:queue.indexOf(current);save();selectionMode=false;selectedSongIds.clear();scan();build("Music");toast(deleted.size()+" songs deleted");
    }

    private Track selectedVideo;
    private boolean videoSelectionMode=false;
    private final LinkedHashSet<String> selectedVideoIds=new LinkedHashSet<>();
    private TextView cinematicFeedback; private TextView cinematicPause; private android.view.GestureDetector videoGestures;
    // V11: thumbnail-led video library with restrained, cinematic cards.
    private void videos(){
        heading("YOUR CINEMA");
        LinearLayout header=horizontal();header.setGravity(Gravity.CENTER_VERTICAL);
        TextView intro=text(videoSelectionMode?selectedVideoIds.size()+" selected":videos.size()+" local videos  •  Long-press to select",12,MUTED,false);
        header.addView(intro,new LinearLayout.LayoutParams(0,-2,1));
        TextView mode=button(videoSelectionMode?"Done":"Select",()->{videoSelectionMode=!videoSelectionMode;selectedVideoIds.clear();build("Videos");});
        mode.setBackground(glass(16,false));header.addView(mode);
        add(body,header,54);
        if(videoSelectionMode){
            LinearLayout selectionBar=horizontal();selectionBar.setGravity(Gravity.CENTER_VERTICAL);
            TextView all=button(selectedVideoIds.size()==videos.size()?"Deselect all":"Select all",()->{
                if(selectedVideoIds.size()==videos.size())selectedVideoIds.clear();
                else for(Track t:videos)selectedVideoIds.add(t.id);
                build("Videos");
            });
            selectionBar.addView(all,new LinearLayout.LayoutParams(0,dp(48),1));
            TextView share=button("Share ("+selectedVideoIds.size()+")",()->shareSelectedVideos());
            share.setBackground(glass(16,false));share.setEnabled(!selectedVideoIds.isEmpty());
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(48),1);sp.leftMargin=dp(7);selectionBar.addView(share,sp);
            TextView remove=button("Delete ("+selectedVideoIds.size()+")",()->deleteSelectedVideos());
            remove.setBackground(shape(0xff70243e,16));remove.setEnabled(!selectedVideoIds.isEmpty());
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,dp(48),1);rp.leftMargin=dp(10);selectionBar.addView(remove,rp);
            add(body,selectionBar,-2);
        }
        if(videos.isEmpty())tile("No videos yet","Grant video access and add local videos",()->askPermissions());
        for(Track t:videos){
            boolean chosen=selectedVideoIds.contains(t.id);
            LinearLayout item=horizontal();item.setGravity(Gravity.CENTER_VERTICAL);
            pad(item,10,10,10,10);item.setBackground(shape(chosen?0xff392030:0xff19151b,18));
            ImageView thumbnail=new ImageView(this);
            thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbnail.setBackground(shape(0xff30202a,12));
            thumbnail.setClipToOutline(true);
            thumbnail.setImageResource(R.drawable.ibounce_logo);
            if(android.os.Build.VERSION.SDK_INT>=29){
                try{thumbnail.setImageBitmap(getContentResolver().loadThumbnail(t.uri,new android.util.Size(dp(180),dp(110)),null));}
                catch(Exception ignored){}
            }
            LinearLayout.LayoutParams imageParams=new LinearLayout.LayoutParams(dp(120),dp(76));
            imageParams.rightMargin=dp(13);item.addView(thumbnail,imageParams);
            LinearLayout info=vertical();
            TextView name=text(t.title,14,WHITE,true);name.setMaxLines(2);add(info,name,-2);
            TextView meta=text(fmt(t.duration)+"   •   "+videoQualityInfo(t),11,MUTED,false);
            pad(meta,0,7,0,0);add(info,meta,-2);
            item.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView more=text(videoSelectionMode?(chosen?"☑":"□"):"⋮",videoSelectionMode?27:26,chosen?RED:WHITE,true);
            pad(more,10,12,8,12);item.addView(more);
            Runnable toggle=()->{if(!selectedVideoIds.add(t.id))selectedVideoIds.remove(t.id);build("Videos");};
            Runnable open=()->{if(videoSelectionMode)toggle.run();else{selectedVideo=t;build("Video Player");}};
            View.OnLongClickListener longSelect=v->{if(!videoSelectionMode){videoSelectionMode=true;selectedVideoIds.clear();selectedVideoIds.add(t.id);build("Videos");}return true;};
            item.setOnClickListener(v->open.run());item.setOnLongClickListener(longSelect);
            thumbnail.setOnClickListener(v->open.run());thumbnail.setOnLongClickListener(longSelect);
            info.setOnClickListener(v->open.run());info.setOnLongClickListener(longSelect);
            more.setOnClickListener(v->{if(videoSelectionMode)toggle.run();else videoMenu(t);});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.bottomMargin=dp(10);body.addView(item,lp);
        }
    }
    private void deleteSelectedVideos(){
        ArrayList<Track> selected=new ArrayList<>();
        for(Track t:videos)if(selectedVideoIds.contains(t.id))selected.add(t);
        if(selected.isEmpty()){toast("Select videos to delete");return;}
        new AlertDialog.Builder(this).setTitle("Delete "+selected.size()+" videos?")
            .setMessage("These videos will be permanently deleted from your device. This cannot be undone.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
                pendingBulkDelete.clear();pendingBulkDelete.addAll(selected);
                try{
                    if(Build.VERSION.SDK_INT>=30){
                        ArrayList<Uri> uris=new ArrayList<>();for(Track t:selected)uris.add(t.uri);
                        PendingIntent request=MediaStore.createDeleteRequest(getContentResolver(),uris);
                        startIntentSenderForResult(request.getIntentSender(),DELETE_MEDIA_REQUEST,null,0,0,0);
                    }else{
                        ArrayList<Track> deleted=new ArrayList<>();
                        for(Track t:selected)try{if(getContentResolver().delete(t.uri,null,null)>0)deleted.add(t);}catch(Exception ignored){}
                        finishBulkVideoDelete(deleted);pendingBulkDelete.clear();
                    }
                }catch(Exception e){pendingBulkDelete.clear();toast("Could not request deletion: "+e.getMessage());}
            }).show();
    }
    private void finishBulkVideoDelete(List<Track> deleted){
        for(Track t:deleted)if(selectedVideo!=null&&selectedVideo.id.equals(t.id))selectedVideo=null;
        videoSelectionMode=false;selectedVideoIds.clear();scan();build("Videos");
        toast(deleted.size()+" videos deleted");
    }
    private void shareVideos(List<Track> selected){
        if(selected==null||selected.isEmpty()){toast("Select at least one video");return;}
        try{
            ArrayList<Uri> uris=new ArrayList<>();
            for(Track t:selected)if(t!=null&&t.uri!=null)uris.add(t.uri);
            if(uris.isEmpty()){toast("No videos to share");return;}
            Intent share=new Intent(uris.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE);
            share.setType("video/*");
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(uris.size()==1)share.putExtra(Intent.EXTRA_STREAM,uris.get(0));
            else share.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris);
            android.content.ClipData clip=android.content.ClipData.newUri(getContentResolver(),"iBOUNCE MUSIX video",uris.get(0));
            for(int i=1;i<uris.size();i++)clip.addItem(new android.content.ClipData.Item(uris.get(i)));
            share.setClipData(clip);
            startActivity(Intent.createChooser(share,uris.size()==1?"Share video":"Share "+uris.size()+" videos"));
        }catch(Exception e){toast("Unable to share video with an available app");}
    }
    private void shareSelectedVideos(){
        ArrayList<Track> selected=new ArrayList<>();
        for(Track t:videos)if(selectedVideoIds.contains(t.id))selected.add(t);
        shareVideos(selected);
    }
    private void videoMenu(Track t){
        String[] opts={"▶  Play video","↗  Share video","ℹ  Video details","🗑  Delete from device"};
        premiumSheet(t.title,"VIDEO LIBRARY",opts,i->{
            if(i==0){selectedVideo=t;build("Video Player");}
            else if(i==1)shareVideos(java.util.Collections.singletonList(t));
            else if(i==2)new AlertDialog.Builder(this).setMessage(t.title+"\n"+fmt(t.duration)).setPositiveButton("OK",null).show();
            else deleteTrack(t);
        });
    }
    // Android dispatches configuration changes here without recreating the player.
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        if(videoFrame!=null){videoFrame.requestLayout();videoFrame.invalidate();applyVideoDisplayMode();adaptVideoControls();}
    }
    // Compact translucent controls used only by the cinematic video screen.
    private TextView videoChip(String label,Runnable action){
        TextView b=text(label,14,WHITE,true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(shape(0xb529252c,17));
        b.setOnClickListener(v->{
            b.animate().cancel();
            b.animate().scaleX(.88f).scaleY(.88f).setDuration(motionTime(110))
                .withEndAction(()->b.animate().scaleX(1f).scaleY(1f)
                    .setDuration(motionTime(260)).setInterpolator(flagshipEase()).start()).start();
            action.run();
        });
        return b;
    }
    private void videoPlayer(){
        if(player!=null){current=null;releasePlayer();} // Stop music when starting video.
        if(selectedVideo==null){heading("Choose a video");return;}
        // Replace the normal page chrome with an immersive video surface.
        getWindow().getDecorView().setSystemUiVisibility(5894 | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        videoFrame=new FrameLayout(this);videoFrame.setBackgroundColor(Color.BLACK);setContentView(videoFrame);
        videoView=new VideoView(this);videoFrame.addView(videoView,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        // V11: floating glass-style controls with clean hierarchy.
        videoOverlay=vertical();videoOverlay.setGravity(Gravity.BOTTOM);
        pad(videoOverlay,16,8,16,10);
        videoOverlay.setBackground(new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xc9000000,0x08000000,0xc9000000}));
        videoFrame.addView(videoOverlay,new FrameLayout.LayoutParams(-1,-1));
        // First reveal follows the same motion language as the audio player.
        videoOverlay.setAlpha(0f);
        videoOverlay.setTranslationY(dp(24));
        videoOverlay.animate().alpha(1f).translationY(0f)
            .setDuration(motionTime(580)).setInterpolator(flagshipEase()).start();
        LinearLayout top=horizontal();top.setGravity(Gravity.CENTER_VERTICAL);
        TextView exit=videoChip("‹",()->{exitVideo();build(videoReturnPage());});
        exit.setTextSize(28);
        top.addView(exit,new LinearLayout.LayoutParams(dp(52),dp(46)));
        TextView brand=text(selectedVideo.title,14,WHITE,true);brand.setSingleLine(true);brand.setEllipsize(android.text.TextUtils.TruncateAt.END);
        pad(brand,14,0,0,0);
        top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView rotateTop=videoChip("⤢",()->{
            int o=getResources().getConfiguration().orientation;
            setRequestedOrientation(o==Configuration.ORIENTATION_LANDSCAPE?
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            videoOverlayVisible(true);
        });
        TextView soundTop=videoChip("♫",()->{AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);if(am!=null){am.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,AudioManager.FLAG_SHOW_UI);}videoOverlayVisible(true);});
        top.addView(soundTop,new LinearLayout.LayoutParams(dp(50),dp(46)));
        top.addView(rotateTop,new LinearLayout.LayoutParams(dp(52),dp(46)));
        add(videoOverlay,top,54);
        // V37: central transport controls, with timeline and metadata kept at the bottom.
        View upperSpace=new View(this);
        videoOverlay.addView(upperSpace,new LinearLayout.LayoutParams(1,0,1));
        LinearLayout controls=horizontal();controls.setGravity(Gravity.CENTER);
        TextView rewind=videoChip("↶ 10",()->{
            videoView.seekTo(Math.max(0,videoView.getCurrentPosition()-10000));
            videoOverlayVisible(true);
        });
        TextView pause=videoChip("Ⅱ",()->toggleCinematicPlayback());
        cinematicPause=pause;
        pause.setTextSize(29);
        GradientDrawable circle=new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[]{0xffb63055,0xff800020});
        circle.setShape(GradientDrawable.OVAL);
        circle.setStroke(dp(1),0x77ffffff);
        pause.setBackground(circle);
        pause.setElevation(dp(7));
        TextView forward=videoChip("10 ↷",()->{
            videoView.seekTo(videoView.getCurrentPosition()+10000);
            videoOverlayVisible(true);
        });
        LinearLayout.LayoutParams sideLeft=new LinearLayout.LayoutParams(dp(70),dp(46));
        sideLeft.setMargins(dp(5),0,dp(18),0);
        controls.addView(rewind,sideLeft);
        LinearLayout.LayoutParams centerCircle=new LinearLayout.LayoutParams(dp(72),dp(72));
        controls.addView(pause,centerCircle);
        LinearLayout.LayoutParams sideRight=new LinearLayout.LayoutParams(dp(70),dp(46));
        sideRight.setMargins(dp(18),0,dp(5),0);
        controls.addView(forward,sideRight);
        add(videoOverlay,controls,72);
        View lowerSpace=new View(this);
        videoOverlay.addView(lowerSpace,new LinearLayout.LayoutParams(1,0,1));
        // V39: one compact timeline, with all secondary actions in an overflow menu.
        LinearLayout timeline=horizontal();timeline.setGravity(Gravity.CENTER_VERTICAL);
        TextView elapsed=text("00:00",12,WHITE,false);
        TextView remaining=text("00:00",12,WHITE,false);
        SeekBar seek=new SeekBar(this);
        seek.setProgressTintList(ColorStateList.valueOf(0xffe45078));
        seek.setThumbTintList(ColorStateList.valueOf(0xffff8aa8));
        timeline.addView(elapsed,new LinearLayout.LayoutParams(dp(48),dp(34)));
        timeline.addView(seek,new LinearLayout.LayoutParams(0,dp(34),1));
        timeline.addView(remaining,new LinearLayout.LayoutParams(dp(48),dp(34)));
        add(videoOverlay,timeline,40);
        LinearLayout extras=horizontal();extras.setGravity(Gravity.CENTER_VERTICAL);
        TextView quality=text("iBOUNCE CINEMA  •  "+videoQualityInfo(selectedVideo),11,0xffe6b2c1,true);
        extras.addView(quality,new LinearLayout.LayoutParams(0,dp(42),1));
        final float[] speeds={.5f,.75f,1f,1.25f,1.5f,2f};
        final String[] speedNames={"0.5×","0.75×","1.0×","1.25×","1.5×","2.0×"};
        final TextView[] speedRef=new TextView[1];
        TextView speed=videoChip("1×",()->{
            new AlertDialog.Builder(this).setTitle("Playback speed").setItems(speedNames,(d,i)->{
                if(videoMediaPlayer==null){toast("Video is loading");return;}
                try{videoMediaPlayer.setPlaybackParams(videoMediaPlayer.getPlaybackParams().setSpeed(speeds[i]));speedRef[0].setText(speedNames[i]);}
                catch(Exception e){toast("Speed unavailable for this video");}
                videoOverlayVisible(true);
            }).show();
        });
        speedRef[0]=speed;
        TextView display=videoChip("FIT",()->{videoZoom=!videoZoom;applyVideoDisplayMode();videoOverlayVisible(true);});
        TextView lock=videoChip("LOCK",()->{});
        lock.setOnClickListener(v->{
            videoLocked=!videoLocked;
            lock.setText(videoLocked?"UNLOCK":"LOCK");
            // Hide everything except the unlock control. Never leave a blank, locked screen.
            for(int i=0;i<videoOverlay.getChildCount();i++){
                View child=videoOverlay.getChildAt(i);
                child.setVisibility(videoLocked&&child!=extras?View.INVISIBLE:View.VISIBLE);
            }
            quality.setVisibility(videoLocked?View.INVISIBLE:View.VISIBLE);
            speed.setVisibility(videoLocked?View.GONE:View.VISIBLE);
            display.setVisibility(videoLocked?View.GONE:View.VISIBLE);
            if(videoLocked){if(hideVideoControls!=null)handler.removeCallbacks(hideVideoControls);}
            else videoOverlayVisible(true);
        });
        TextView more=videoChip("⋮",()->{
            String[] actions=selectedVideo.onlineItem!=null?new String[]{"Playback speed","Fit / zoom","Rotate screen","Lock controls","Download available formats"}:new String[]{"Playback speed","Fit / zoom","Rotate screen","Lock controls"};
            premiumSheet("Video controls","CINEMA MODE",actions,i->{
                if(i==0)speed.performClick();
                else if(i==1)display.performClick();
                else if(i==2)rotateTop.performClick();
                else if(i==3)lock.performClick();
                else online.chooseDownload(selectedVideo.onlineItem);
            });
            videoOverlayVisible(true);
        });
        extras.addView(speed,new LinearLayout.LayoutParams(dp(58),dp(42)));
        extras.addView(display,new LinearLayout.LayoutParams(dp(58),dp(42)));
        extras.addView(lock,new LinearLayout.LayoutParams(dp(78),dp(42)));
        extras.addView(more,new LinearLayout.LayoutParams(dp(44),dp(42)));
        add(videoOverlay,extras,46);
        // In landscape the toolbar stays slim; Android system controls remain accessible.
        // Double-tap left/right to seek, center to play/pause; single tap toggles controls.
        cinematicFeedback=text("",26,WHITE,true);cinematicFeedback.setGravity(Gravity.CENTER);cinematicFeedback.setAlpha(0f);
        FrameLayout.LayoutParams feedbackParams=new FrameLayout.LayoutParams(-1,dp(90),Gravity.CENTER);videoFrame.addView(cinematicFeedback,feedbackParams);
        videoGestures=new android.view.GestureDetector(this,new android.view.GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onSingleTapConfirmed(MotionEvent e){if(!videoLocked)videoOverlayVisible(!videoControlsVisible);return true;}
            @Override public boolean onDoubleTap(MotionEvent e){
                if(videoLocked||videoView==null)return true;
                float x=e.getX()/Math.max(1,videoFrame.getWidth());
                if(x<.35f){videoView.seekTo(Math.max(0,videoView.getCurrentPosition()-10000));showCinematicFeedback("↶  10 SEC");}
                else if(x>.65f){videoView.seekTo(Math.min(videoView.getDuration(),videoView.getCurrentPosition()+10000));showCinematicFeedback("10 SEC  ↷");}
                else toggleCinematicPlayback();
                return true;
            }
        });
        videoFrame.setOnTouchListener((v,event)->handleCinemaGesture(event));
        videoOverlay.setOnTouchListener((v,event)->handleCinemaGesture(event));
        adaptVideoControls();
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int v,boolean user){if(user&&videoView!=null)videoView.seekTo(v);}public void onStartTrackingTouch(SeekBar b){if(hideVideoControls!=null)handler.removeCallbacks(hideVideoControls);}public void onStopTrackingTouch(SeekBar b){videoOverlayVisible(true);}});
        videoView.setOnPreparedListener(mp->{videoMediaPlayer=mp;seek.setMax(Math.max(1,videoView.getDuration()));videoView.start();if(cinematicPause!=null)cinematicPause.setText("Ⅱ");applyVideoDisplayMode();videoOverlayVisible(true);});
        videoView.setOnErrorListener((mp,a,b)->{toast(selectedVideo.onlineItem!=null?"Unable to stream video. Check connection or source.":"Video format unsupported on this device");return true;});
        videoView.setVideoURI(selectedVideo.uri);
        Runnable update=new Runnable(){public void run(){if(videoView!=null&&page.equals("Video Player")){try{seek.setProgress(videoView.getCurrentPosition());elapsed.setText(fmt(videoView.getCurrentPosition()));remaining.setText(fmt(videoView.getDuration()));}catch(Exception ignored){}handler.postDelayed(this,400);}}};handler.post(update);
    }
    // Keep overlays compact in landscape; avoid cropping important controls.
    // Left-side vertical swipe adjusts screen brightness; right-side adjusts media volume.
    // Horizontal swipes seek the video. Controls are never intercepted when locked.
    private boolean handleCinemaGesture(MotionEvent event){
        if(videoGestures==null)return false;
        if(videoLocked)return true;
        videoGestures.onTouchEvent(event);
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            gestureStartX=event.getX();gestureStartY=event.getY();gestureAdjusting=false;
            WindowManager.LayoutParams lp=getWindow().getAttributes();
            gestureStartBrightness=lp.screenBrightness<0?.5f:lp.screenBrightness;
            AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
            gestureStartVolume=am==null?0:am.getStreamVolume(AudioManager.STREAM_MUSIC);
            return true;
        }
        if(action==MotionEvent.ACTION_MOVE){
            float dx=event.getX()-gestureStartX,dy=event.getY()-gestureStartY;
            float threshold=dp(22);
            if(Math.abs(dx)>threshold||Math.abs(dy)>threshold){
                gestureAdjusting=true;
                if(Math.abs(dx)>Math.abs(dy)*1.2f){
                    if(videoView!=null&&videoView.getDuration()>0){
                        int position=Math.max(0,Math.min(videoView.getDuration(),videoView.getCurrentPosition()+(int)(dx/Math.max(1,videoFrame.getWidth())*60000)));
                        showCinematicFeedback("SEEK  "+fmt(position));
                    }
                }else if(gestureStartX<videoFrame.getWidth()/2f){
                    WindowManager.LayoutParams lp=getWindow().getAttributes();
                    lp.screenBrightness=Math.max(.02f,Math.min(1f,gestureStartBrightness-dy/Math.max(1,videoFrame.getHeight())));
                    getWindow().setAttributes(lp);
                    showCinematicFeedback("BRIGHTNESS  "+Math.round(lp.screenBrightness*100)+"%");
                }else{
                    AudioManager am=(AudioManager)getSystemService(AUDIO_SERVICE);
                    if(am!=null){int max=am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                        int value=Math.max(0,Math.min(max,gestureStartVolume-Math.round(dy/Math.max(1,videoFrame.getHeight())*max)));
                        am.setStreamVolume(AudioManager.STREAM_MUSIC,value,0);
                        showCinematicFeedback("VOLUME  "+Math.round(value*100f/Math.max(1,max))+"%");}
                }
            }
            return true;
        }
        if(action==MotionEvent.ACTION_UP&&gestureAdjusting){
            float dx=event.getX()-gestureStartX,dy=event.getY()-gestureStartY;
            if(Math.abs(dx)>Math.abs(dy)*1.2f&&videoView!=null&&videoView.getDuration()>0)
                videoView.seekTo(Math.max(0,Math.min(videoView.getDuration(),videoView.getCurrentPosition()+(int)(dx/Math.max(1,videoFrame.getWidth())*60000))));
            videoOverlayVisible(true);return true;
        }
        return true;
    }
    private void adaptVideoControls(){
        if(videoOverlay==null)return;
        boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        pad(videoOverlay,landscape?22:18,landscape?5:10,landscape?22:18,landscape?5:12);
    }
    private void toggleCinematicPlayback(){
        if(videoView==null)return;
        if(videoView.isPlaying()){videoView.pause();if(cinematicPause!=null)cinematicPause.setText("▶");showCinematicFeedback("Ⅱ  PAUSED");}
        else {videoView.start();if(cinematicPause!=null)cinematicPause.setText("Ⅱ");showCinematicFeedback("▶  PLAYING");}
        videoOverlayVisible(true);
    }
    // V55: a two-stage motion cue with cancellation-safe feedback updates.
    private void showCinematicFeedback(String message){
        if(cinematicFeedback==null)return;
        final TextView feedback=cinematicFeedback;
        feedback.animate().cancel();
        feedback.setText(message);
        feedback.setAlpha(0f);
        feedback.setScaleX(.78f);feedback.setScaleY(.78f);
        feedback.setTranslationY(dp(12));
        feedback.animate().alpha(1f).scaleX(1.04f).scaleY(1.04f)
            .translationY(0f).setDuration(motionTime(230))
            .setInterpolator(flagshipEase()).withEndAction(()->{
                if(cinematicFeedback!=feedback)return;
                feedback.animate().alpha(0f).scaleX(1.12f).scaleY(1.12f)
                    .translationY(-dp(8)).setStartDelay(motionTime(280))
                    .setDuration(motionTime(330)).setInterpolator(flagshipEase()).start();
            }).start();
    }
    // VideoView uses SurfaceView; we can change display scaling but cannot reliably
    // run AI super-resolution or per-pixel sharpening through this view.
    private void applyVideoDisplayMode(){
        if(videoView==null)return;
        // Animate the video surface itself; never recreate or seek the player.
        videoView.animate().cancel();
        videoView.animate().scaleX(videoZoom?1.18f:1f).scaleY(videoZoom?1.18f:1f)
            .setDuration(motionTime(420)).setInterpolator(flagshipEase()).start();
    }
    private void displayLabelUpdate(String label){
        if(videoOverlay!=null && videoOverlay.getChildCount()>=2){
            View v=videoOverlay.getChildAt(videoOverlay.getChildCount()-2);
            if(v instanceof TextView)((TextView)v).setText(label);
        }
    }
    // Read source dimensions from MediaStore URI without changing the file.
    private String videoQualityInfo(Track track){
        if(track.onlineItem!=null)return "ONLINE  •  "+track.onlineItem.streamQuality;
        MediaMetadataRetriever r=new MediaMetadataRetriever();
        try{
            r.setDataSource(this,track.uri);
            String w=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String h=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if(w==null||h==null)return "Resolution unavailable";
            int width=Integer.parseInt(w),height=Integer.parseInt(h);
            int shortEdge=Math.min(width,height),longEdge=Math.max(width,height);
            String tier=shortEdge>=2160?"4K UHD":shortEdge>=1440?"QHD":shortEdge>=1080?"Full HD":shortEdge>=720?"HD":"SD";
            return width+" × "+height+"  •  "+tier;
        }catch(Exception ignored){return "Resolution unavailable";}
        finally{try{r.release();}catch(Exception ignored){}}
    }
    private void speedLabelUpdate(LinearLayout extras,String label){((TextView)extras.getChildAt(0)).setText(label);}
    private void exitVideo(){if(videoOverlay!=null)videoOverlay.animate().cancel();if(videoView!=null)videoView.animate().cancel();cinematicFeedback=null;cinematicPause=null;videoGestures=null;videoZoom=false;videoLocked=false;videoMediaPlayer=null;if(hideVideoControls!=null)handler.removeCallbacks(hideVideoControls);if(videoView!=null){videoView.stopPlayback();videoView=null;}videoOverlay=null;videoFrame=null;setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);getWindow().getDecorView().setSystemUiVisibility(0);}
    // V52: reverse transition also works with the Android system Back button.
    private boolean playerCollapsing=false;
    private void collapseNowPlaying(){
        if(playerCollapsing || !"Now Playing".equals(page))return;
        playerCollapsing=true;
        final View outgoing=root;
        if(outgoing==null){playerCollapsing=false;build(audioReturnPage());return;}
        outgoing.animate().cancel();
        outgoing.animate().translationY(dp(260)).alpha(0f).scaleX(.92f).scaleY(.92f)
            .setDuration(motionTime(520))
            .setInterpolator(motionLanding())
            .withEndAction(()->{
                playerCollapsing=false;
                build(audioReturnPage());
            }).start();
    }
    @Override public void onBackPressed(){if(page.equals("Video Player")){exitVideo();build(videoReturnPage());}else if(page.equals("Now Playing"))collapseNowPlaying();else if(page.equals("Discover")||page.equals("Downloads"))build("Home");else super.onBackPressed();}
    // V5 immersive audio screen: prominent real artwork, large animated transport controls.
    // Lightweight adaptive palette extracted from embedded album art (no external libraries).
    private int artworkAccent(Track track){
        if(track==null||track.onlineItem!=null)return 0xff6d1e3a;
        MediaMetadataRetriever retriever=new MediaMetadataRetriever();
        try{retriever.setDataSource(this,track.uri);byte[] data=retriever.getEmbeddedPicture();
            if(data!=null){BitmapFactory.Options o=new BitmapFactory.Options();o.inSampleSize=8;
                Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length,o);
                if(bitmap!=null){long red=0,green=0,blue=0,n=0;
                    for(int y=0;y<bitmap.getHeight();y+=2)for(int x=0;x<bitmap.getWidth();x+=2){
                        int c=bitmap.getPixel(x,y);red+=Color.red(c);green+=Color.green(c);blue+=Color.blue(c);n++;}
                    bitmap.recycle();if(n>0)return Color.rgb((int)(red/n*.58+70),(int)(green/n*.42+12),(int)(blue/n*.55+32));
                }
            }
        }catch(Exception ignored){}finally{try{retriever.release();}catch(Exception ignored){}}
        return 0xff6d1e3a;
    }
    // V50: immersive cover atmosphere. A heavily downsampled album image becomes a
    // soft-focus background; the dark overlay keeps labels legible on bright covers.
    // This is purely visual and never changes the MediaPlayer or PulseBars lifecycle.
    private Drawable coverAtmosphere(Track track, final int accent){
        Bitmap source=cover(track);
        if(source==null)return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{accent,0xff240e1a,BG});
        try{
            final Bitmap tiny=Bitmap.createScaledBitmap(source,24,24,true);
            final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG|android.graphics.Paint.FILTER_BITMAP_FLAG);
            final android.graphics.Paint shade=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            return new Drawable(){
                @Override public void draw(android.graphics.Canvas canvas){
                    android.graphics.Rect b=getBounds();
                    if(b.width()<=0||b.height()<=0)return;
                    canvas.drawBitmap(tiny,null,new android.graphics.Rect(b.left,b.top,b.right,b.bottom),paint);
                    shade.setShader(new android.graphics.LinearGradient(0,b.top,0,b.bottom,
                        new int[]{0xbb090509,0xdd100811,0xff090609},null,android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawRect(b,shade);shade.setShader(null);
                    shade.setColor((accent&0x00ffffff)|0x29000000);
                    canvas.drawRect(b.left,b.top,b.right,b.top+b.height()*.42f,shade);
                }
                @Override public void setAlpha(int a){paint.setAlpha(a);invalidateSelf();}
                @Override public void setColorFilter(android.graphics.ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
                @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
            };
        }catch(Exception ignored){return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{accent,0xff240e1a,BG});}
    }
    // V53: expressive cubic motion with a soft landing, shared by player and sheets.
    // V54: Honor the user's Android animator scale (including animations disabled).
    private long motionTime(long base){
        try {
            float scale=android.provider.Settings.Global.getFloat(getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f);
            if(scale<=0f)return 0L;
            return Math.max(1L,Math.min(1200L,Math.round(base*scale)));
        }catch(Exception ignored){return base;}
    }
    // Damped overshoot: noticeable travel, controlled landing, no harsh bounce.
    private android.view.animation.Interpolator motionLanding(){
        return new android.view.animation.PathInterpolator(.14f,.88f,.24f,1f);
    }
    private android.view.animation.Interpolator flagshipEase(){
        return new android.view.animation.PathInterpolator(.18f,.82f,.22f,1f);
    }
    private void animateCoverDetail(View view,int delay){
        view.setAlpha(0f);view.setTranslationY(dp(38));view.setScaleX(.96f);view.setScaleY(.96f);
        view.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(motionTime(610))
            .setInterpolator(motionLanding()).start();
    }
    private void nowPlaying(){
        int accent=current==null?RED:artworkAccent(current);
        GradientDrawable ambient=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{accent,0xff240e1a,BG});ambient.setCornerRadius(dp(22));
        body.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff080e20,0xff1b0b1b,0xff080a11,0xff08192a}));pad(body,16,12,16,28);
        if(current==null){heading("NOW PLAYING");tile("Nothing playing","Open Music and select a track",()->build("Music"));return;}
        TextView label=text("⌄    NOW PLAYING  ·  iBOUNCE MUSIX",12,0xffff91ad,true);
        label.setLetterSpacing(.09f);
        label.setBackground(glass(18,false));
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelLp=new LinearLayout.LayoutParams(-1,dp(48));
        labelLp.bottomMargin=dp(12);body.addView(label,labelLp);
        // Accessible collapse action, plus a downward swipe gesture on the header.
        label.setContentDescription("Collapse player to music library");
        label.setOnClickListener(v->collapseNowPlaying());
        // V53: gesture-driven collapse. The screen follows the finger instead of
        // waiting for a swipe threshold and suddenly disappearing.
        final float[] collapseStart={0f,0f};
        label.setOnTouchListener((v,event)->{
            if(event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){
                collapseStart[0]=event.getX();collapseStart[1]=event.getY();
                if(root!=null)root.animate().cancel();
                return true;
            }
            if(event.getActionMasked()==android.view.MotionEvent.ACTION_MOVE){
                float distance=Math.max(0,event.getY()-collapseStart[1]);
                if(root!=null){
                    float fraction=Math.min(1f,distance/dp(360));
                    root.setTranslationY(Math.min(distance,dp(360)));
                    root.setScaleX(1f-.055f*fraction);
                    root.setScaleY(1f-.055f*fraction);
                    root.setAlpha(1f-.18f*fraction);
                }
                return true;
            }
            if(event.getActionMasked()==android.view.MotionEvent.ACTION_UP){
                float distance=event.getY()-collapseStart[1];
                if(distance>dp(95))collapseNowPlaying();
                else if(root!=null){root.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(motionTime(530)).setInterpolator(motionLanding()).start();
                    if(Math.abs(distance)<dp(12))v.performClick();}
                return true;
            }
            if(event.getActionMasked()==android.view.MotionEvent.ACTION_CANCEL){
                if(root!=null)root.animate().translationY(0).scaleX(1).scaleY(1).alpha(1)
                    .setDuration(motionTime(440)).setInterpolator(motionLanding()).start();
                return true;
            }
            return true;
        });
        // V81: ONE centered circular artwork. No side cards, queue discs or swipe hints.
        android.widget.FrameLayout frame=new android.widget.FrameLayout(this);
        cinematicCoverFrame=frame;
        frame.setClipChildren(false);frame.setClipToPadding(false);
        int availableWidth=getResources().getDisplayMetrics().widthPixels-dp(44);
        int coverSize=Math.min(dp(350),availableWidth);
        int discSize=Math.min(dp(270),coverSize-dp(60));
        // Circular progress halo follows real MediaPlayer position, not a simulated timer.
        View halo=new View(this){
            final android.graphics.Paint ringPaint=new android.graphics.Paint(3);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                super.onDraw(canvas);
                float cx=getWidth()/2f,cy=getHeight()/2f;
                float r=discSize/2f+dp(12);
                ringPaint.setStyle(android.graphics.Paint.Style.STROKE);
                ringPaint.setStrokeWidth(dp(4));ringPaint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                ringPaint.setColor(0x553f3b55);
                canvas.drawCircle(cx,cy,r,ringPaint);
                float fraction=0f;
                try{if(player!=null&&player.getDuration()>0)fraction=Math.max(0f,Math.min(1f,player.getCurrentPosition()/(float)player.getDuration()));}catch(Exception ignored){}
                ringPaint.setShader(new android.graphics.SweepGradient(cx,cy,new int[]{0xffe8324f,0xffff7a39,0xff9b4ffb,0xffe8324f},null));
                canvas.drawArc(cx-r,cy-r,cx+r,cy+r,-90f,360f*fraction,false,ringPaint);ringPaint.setShader(null);
                if(isAttachedToWindow())postInvalidateDelayed(150);
            }
        };
        frame.addView(halo,new android.widget.FrameLayout.LayoutParams(-1,-1));
        ImageView art=artwork(current,discSize);
        art.setBackground(ovalDisc(0xff20101d));
        art.setClipToOutline(true);
        android.widget.FrameLayout.LayoutParams artLp=new android.widget.FrameLayout.LayoutParams(discSize,discSize,Gravity.CENTER);
        frame.addView(art,artLp);art.setElevation(dp(9));
        enableCoverSwipe(frame,art);
        art.setAlpha(0f);art.setScaleX(.90f);art.setScaleY(.90f);
        art.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(motionTime(650))
            .setInterpolator(motionLanding()).start();
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,coverSize);
        fp.setMargins(dp(0),dp(6),dp(0),dp(10));body.addView(frame,fp);
        reveal(frame);
        // Decorative playback-responsive motion; not an FFT spectrum analyzer.
        // Preserve the original signature waveform implementation and playback tick.
        pulseBars=new PulseBars(this);LinearLayout.LayoutParams barsLp=new LinearLayout.LayoutParams(-1,dp(58));
        barsLp.topMargin=dp(9);barsLp.bottomMargin=dp(18);pulseBars.setBackground(glass(25,false));body.addView(pulseBars,barsLp);
        TextView title=text(current.title,25,WHITE,true);title.setLetterSpacing(-.025f);title.setGravity(Gravity.CENTER);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);add(body,title,-2);animateCoverDetail(title,110);
        TextView artist=text(current.artist,14,MUTED,false);artist.setGravity(Gravity.CENTER);pad(artist,0,7,0,14);add(body,artist,-2);animateCoverDetail(artist,175);
        progress=new SeekBar(this);progress.setProgressTintList(ColorStateList.valueOf(RED));progress.setThumbTintList(ColorStateList.valueOf(0xffff6988));add(body,progress,42);
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean user){if(user&&player!=null&&!preparingAudio)player.seekTo(p);}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
        time=text("0:00 / 0:00",12,MUTED,false);time.setGravity(Gravity.CENTER);time.setLetterSpacing(.035f);add(body,time,24);
        // V84: fixed-size, centered transport group. No weighted button stretching.
        LinearLayout transport=horizontal();transport.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
        pad(transport,0,12,0,12);
        TextView shuffleButton=transportButton("⤨",22,false,()->{shuffle=!shuffle;toast("Shuffle "+(shuffle?"on":"off"));});
        TextView prev=premiumSkipButton(false,()->skip(-1));
        playPauseControl=transportButton(isAudioPlaying()?"Ⅱ":"▶",38,true,()->{if(player!=null&&!preparingAudio){setAudioPlaying(!isAudioPlaying());playPauseControl.setText(player.isPlaying()?"Ⅱ":"▶");playPauseControl.animate().scaleX(.87f).scaleY(.87f).setDuration(110).withEndAction(()->playPauseControl.animate().scaleX(1f).scaleY(1f).setDuration(160).start()).start();}});
        TextView next=premiumSkipButton(true,()->skip(1));
        TextView repeatButton=transportButton("↻",25,false,()->{repeat=!repeat;toast("Repeat "+(repeat?"on":"off"));});
        TextView[] controls={shuffleButton,prev,playPauseControl,next,repeatButton};
        int[] widths={44,56,72,56,44};
        for(int i=0;i<controls.length;i++){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(widths[i]),dp(widths[i]));
            lp.setMargins(dp(i==0?0:3),0,dp(i==4?0:3),0);
            transport.addView(controls[i],lp);
        }
        add(body,transport,105);animateCoverDetail(transport,220);
        // Quick seek controls use the actual MediaPlayer position, not a visual-only animation.
        LinearLayout seekActions=horizontal();
        TextView rewindAudio=button("↶  10 SEC",()->seekAudio(-10000));
        TextView forwardAudio=button("10 SEC  ↷",()->seekAudio(10000));
        for(TextView b:new TextView[]{rewindAudio,forwardAudio}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(46),1);
            lp.setMargins(dp(4),0,dp(4),0);seekActions.addView(b,lp);
        }
        add(body,seekActions,52);
        LinearLayout shortcuts=horizontal();pad(shortcuts,7,7,7,7);shortcuts.setBackground(glass(20,false));
        TextView favorite=button(favorites.contains(current.id)?"♥  SAVED":"♡  FAVORITE",()->{toggleFavorite(current);build("Now Playing");});
        TextView equalizer=button("≋  EQUALIZER",()->build("Sound"));
        TextView queueButton=button("☷  QUEUE",this::showQueue);
        for(TextView b:new TextView[]{favorite,equalizer,queueButton}){
            b.setTextSize(11);b.setBackground(glass(14,false));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(50),1);
            lp.setMargins(dp(3),0,dp(3),0);shortcuts.addView(b,lp);
        }
        LinearLayout.LayoutParams shortcutsLp=new LinearLayout.LayoutParams(-1,dp(64));
        shortcutsLp.topMargin=dp(8);body.addView(shortcuts,shortcutsLp);
        if(current.onlineItem!=null){add(body,button("↓  DOWNLOAD AVAILABLE FORMATS",()->online.chooseDownload(current.onlineItem)),48);}
        TextView sleep=button("☾  SLEEP TIMER",this::showSleepTimer);
        LinearLayout.LayoutParams sleepLp=new LinearLayout.LayoutParams(-1,dp(48));sleepLp.setMargins(dp(4),dp(3),dp(4),dp(16));body.addView(sleep,sleepLp);
    }
    /** V51: Move the actual mini-player artwork into its full-player destination.
     *  Uses a temporary decor overlay so the two screens remain visually connected.
     *  Playback is never paused or recreated by this animation.
     */
    private void expandMiniPlayer(ImageView source){
        if(playerTransitionRunning || current==null)return;
        playerTransitionRunning=true;
        final android.view.ViewGroup decor=(android.view.ViewGroup)getWindow().getDecorView();
        int[] decorPos=new int[2],from=new int[2];
        decor.getLocationOnScreen(decorPos);
        source.getLocationOnScreen(from);
        final int startX=from[0]-decorPos[0],startY=from[1]-decorPos[1];
        final int startW=Math.max(1,source.getWidth()),startH=Math.max(1,source.getHeight());
        final ImageView floating=new ImageView(this);
        floating.setScaleType(ImageView.ScaleType.CENTER_CROP);
        floating.setImageDrawable(source.getDrawable());
        floating.setBackground(shape(0xff2d1220,12));
        floating.setElevation(dp(22));
        floating.layout(startX,startY,startX+startW,startY+startH);
        decor.getOverlay().add(floating);
        build("Now Playing");
        final android.widget.FrameLayout target=cinematicCoverFrame;
        if(target==null){decor.getOverlay().remove(floating);playerTransitionRunning=false;return;}
        target.setAlpha(0f);
        target.post(()->{
            if(!"Now Playing".equals(page)){
                decor.getOverlay().remove(floating);playerTransitionRunning=false;return;
            }
            int[] end=new int[2];target.getLocationOnScreen(end);
            float x=end[0]-decorPos[0]-startX;
            float y=end[1]-decorPos[1]-startY;
            float scaleX=(float)Math.max(1,target.getWidth())/startW;
            float scaleY=(float)Math.max(1,target.getHeight())/startH;
            floating.setPivotX(0f);floating.setPivotY(0f);
            floating.animate().translationX(x).translationY(y)
                .scaleX(scaleX).scaleY(scaleY).setDuration(motionTime(590))
                .setInterpolator(motionLanding())
                .withEndAction(()->{
                    decor.getOverlay().remove(floating);
                    target.setAlpha(1f);
                    target.setScaleX(.98f);target.setScaleY(.98f);
                    target.animate().scaleX(1f).scaleY(1f).setDuration(motionTime(240)).setInterpolator(motionLanding()).start();
                    playerTransitionRunning=false;
                }).start();
        });
    }

    // Never seek outside the duration of the currently loaded song.
    private void seekAudio(int deltaMs){
        if(player==null)return;
        try{int end=Math.max(0,player.getDuration());int target=Math.max(0,Math.min(end,player.getCurrentPosition()+deltaMs));player.seekTo(target);}
        catch(IllegalStateException ignored){toast("Audio is still loading");}
    }
    private void showSleepTimer(){
        String[] choices={"Off", "5 minutes", "15 minutes", "30 minutes", "45 minutes", "60 minutes"};
        int[] minutes={0,5,15,30,45,60};
        premiumSheet("Sleep timer","Stop playback automatically",choices,index->{
                if(sleepTimerTask!=null){handler.removeCallbacks(sleepTimerTask);sleepTimerTask=null;}
                int selected=minutes[index];
                if(selected==0){toast("Sleep timer disabled");return;}
                sleepTimerTask=()->{
                    if(player!=null){try{if(player.isPlaying())player.pause();}catch(IllegalStateException ignored){}}
                    if(playPauseControl!=null)playPauseControl.setText("▶");
                    sleepTimerTask=null;toast("Sleep timer finished");
                };
                handler.postDelayed(sleepTimerTask,selected*60L*1000L);
                toast("Audio will pause in "+selected+" minutes");
            });
    }
    private TextView transportButton(String symbol,int size,boolean primary,Runnable action){
        TextView b=text(symbol,size,WHITE,true);b.setGravity(Gravity.CENTER);b.setBackground(shape(primary?RED:0xff28121d,primary?40:22));b.setOnClickListener(v->{b.animate().scaleX(.90f).scaleY(.90f).setDuration(90).withEndAction(()->b.animate().scaleX(1f).scaleY(1f).setDuration(160).start()).start();action.run();});return b;
    }
    // V84: custom centered vector glyph; no compound-drawable baseline offset.
    private TextView premiumSkipButton(boolean forward,Runnable action){
        TextView b=new TextView(this){
            private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c){
                super.onDraw(c);
                float cx=getWidth()/2f,cy=getHeight()/2f;
                float dir=forward?1f:-1f;
                paint.setStyle(android.graphics.Paint.Style.FILL);
                paint.setColor(0xfff9eaf2);
                android.graphics.Path triangle=new android.graphics.Path();
                triangle.moveTo(cx-dir*10,cy-dp(11));
                triangle.lineTo(cx+dir*6,cy);
                triangle.lineTo(cx-dir*10,cy+dp(11));
                triangle.close();
                c.drawPath(triangle,paint);
                float barX=cx+dir*dp(11);
                c.drawRoundRect(barX-dp(2),cy-dp(12),barX+dp(2),cy+dp(12),dp(1),dp(1),paint);
            }
        };
        b.setGravity(Gravity.CENTER);
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff342332,0xff191822,0xff171b2a});
        surface.setCornerRadius(dp(28));
        surface.setStroke(dp(1),0x66d2a1b9);
        b.setBackground(surface);
        b.setElevation(dp(3));
        b.setContentDescription(forward?"Next track":"Previous track");
        b.setOnClickListener(v->{b.animate().scaleX(.90f).scaleY(.90f).alpha(.80f).setDuration(95)
            .withEndAction(()->b.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(190)
            .setInterpolator(motionLanding()).start()).start();action.run();});
        return b;
    }
    // V24: One active audio player. Invalidate pending prepare callbacks before switching.
    private int playbackGeneration=0;
    private void play(Track t){
        if(t==null||youtubeDiscoveryOpen)return;
        releasePlayer(); // Stops and releases the previous song before creating another.
        if(videoView!=null)exitVideo(); // Video and audio must never overlap.
        final int generation=playbackGeneration;
        final MediaPlayer next=new MediaPlayer();
        player=next;
        current=t;
        preparingAudio=true;
        try{
            next.setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());
            next.setDataSource(this,t.uri);
            next.setOnPreparedListener(mp->{
                if(generation!=playbackGeneration || mp!=player)return;
                preparingAudio=false;
                try{if(acquireAudioFocus())mp.start();updateMediaState();build("Now Playing");}
                catch(IllegalStateException ignored){}
            });
            next.setOnCompletionListener(mp->{
                if(generation!=playbackGeneration || mp!=player)return;
                if(repeat){mp.seekTo(0);if(acquireAudioFocus())mp.start();updateMediaState();}
                else if(t.onlineItem!=null && queue.size()==1){mp.seekTo(0);updateMediaState();if(playPauseControl!=null)playPauseControl.setText("▶");}
                else skip(1);
            });
            next.setOnErrorListener((mp,what,extra)->{
                if(generation==playbackGeneration && mp==player){current=null;releasePlayer();toast(t.onlineItem!=null?"Unable to stream. Check connection or source.":"Cannot play this file");if(page.equals("Now Playing"))build(t.onlineItem!=null?"Discover":"Music");}
                return true;
            });
            updateMediaState();
            next.prepareAsync();
            if(t.onlineItem!=null)handler.postDelayed(()->{
                if(generation==playbackGeneration&&player==next&&preparingAudio){
                    current=null;releasePlayer();toast("Stream timed out. Try again from Discover.");
                    if(page.equals("Now Playing")||page.equals("Discover"))build("Discover");
                }
            },30000);
        }catch(Exception e){
            if(player==next){current=null;releasePlayer();}
            toast("Playback error: "+e.getMessage());
        }
    }
    private void skip(int step){if(queue.isEmpty())return;if(shuffle)queueIndex=new Random().nextInt(queue.size());else queueIndex=(queueIndex+step+queue.size())%queue.size();play(queue.get(queueIndex));}
    private void releasePlayer(){
        preparingAudio=false;
        playbackGeneration++; // Prevent an old async callback from restarting an obsolete song.
        if(eq!=null){try{eq.release();}catch(Exception ignored){}eq=null;}
        MediaPlayer old=player;
        player=null;
        if(old!=null){
            old.setOnPreparedListener(null);
            old.setOnCompletionListener(null);
            old.setOnErrorListener(null);
            try{old.reset();}catch(Exception ignored){}
            try{old.release();}catch(Exception ignored){}
        }
        abandonAudioFocus();
        updateMediaState();
    }
    private void toggleFavorite(Track t){if(!favorites.add(t.id))favorites.remove(t.id);save();}
    private void showFavorites(){heading("Favorites");ArrayList<Track> found=new ArrayList<>();for(Track t:songs)if(favorites.contains(t.id))found.add(t);body.removeAllViews();heading("Favorites · "+found.size());renderSongs(body,found);}
    // Queue operations never delete or alter a file on the device.
    private void playNext(Track t){
        if(queue.isEmpty()){queue.add(t);queueIndex=0;play(t);return;}
        // Preserve the currently playing item and its index when moving an existing queue item.
        if(current!=null&&current.id.equals(t.id)){toast("This song is already playing");return;}
        int oldIndex=queue.indexOf(t);
        if(oldIndex>=0){queue.remove(oldIndex);if(oldIndex<queueIndex)queueIndex--;}
        int insert=Math.min(queue.size(),Math.max(0,queueIndex+1));
        queue.add(insert,t);toast("Playing next: "+t.title);
    }
    private void addToQueue(Track t){queue.add(t);toast("Added to queue");}
    private void showQueue(){
        if(queue.isEmpty()){toast("Queue is empty");return;}
        String[] labels=new String[queue.size()];
        for(int i=0;i<queue.size();i++)labels[i]=(i==queueIndex?"▶  ":"    ")+queue.get(i).title;
        new AlertDialog.Builder(this).setTitle("PLAY QUEUE · Tap to play")
          .setItems(labels,(d,i)->{queueIndex=i;play(queue.get(i));})
          .setNeutralButton("Clear upcoming",(d,w)->{
              if(queueIndex>=0&&queueIndex<queue.size()){
                  Track playing=queue.get(queueIndex);queue.clear();queue.add(playing);queueIndex=0;
              }else queue.clear();toast("Upcoming queue cleared");
          }).setNegativeButton("Close",null).show();
    }
    private void deleteTrack(Track t){
        new AlertDialog.Builder(this).setTitle("Delete from device?")
          .setMessage("Permanently delete "+t.title+"? This cannot be undone. Removing from a playlist does not delete the file.")
          .setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{
              pendingDelete=t;
              try{
                  if(Build.VERSION.SDK_INT>=30){
                      PendingIntent intent=MediaStore.createDeleteRequest(getContentResolver(),Collections.singletonList(t.uri));
                      startIntentSenderForResult(intent.getIntentSender(),DELETE_MEDIA_REQUEST,null,0,0,0);
                  }else{
                      int deleted=getContentResolver().delete(t.uri,null,null);
                      if(deleted>0)completeDelete(t);else toast("File could not be deleted");
                  }
              }catch(Exception ex){toast("Android could not request deletion: "+ex.getMessage());pendingDelete=null;}
          }).show();
    }
    private void completeDelete(Track t){
        if(current!=null&&current.id.equals(t.id)){releasePlayer();current=null;}
        queue.remove(t);queueIndex=current==null?-1:queue.indexOf(current);
        favorites.remove(t.id);
        for(LinkedHashSet<String> ids:playlists.values())ids.remove(t.id);
        save();scan();build("Music");toast("File deleted");pendingDelete=null;
    }
    // One activity-result callback handles both deletion and ringtone permission.
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==YOUTUBE_DISCOVERY_REQUEST){youtubeDiscoveryOpen=false;return;}
        if(requestCode==BACKUP_PICK_SONGS){
            backupSelection.clear();
            if(resultCode==RESULT_OK && data!=null){
                if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)backupSelection.add(data.getClipData().getItemAt(i).getUri());}
                else if(data.getData()!=null)backupSelection.add(data.getData());
                if(!backupSelection.isEmpty()){
                    Intent folder=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    folder.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    toast("Choose a folder in Google Drive");
                    startActivityForResult(folder,BACKUP_PICK_FOLDER);
                }
            }
        }else if(requestCode==BACKUP_PICK_FOLDER){
            if(resultCode==RESULT_OK && data!=null && data.getData()!=null){
                Uri folder=data.getData();
                getContentResolver().takePersistableUriPermission(folder,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                DriveMusicBackup.backup(this,new ArrayList<>(backupSelection),folder,this::showBackupResult);
            }
            backupSelection.clear();
        }else if(requestCode==RESTORE_PICK_FOLDER){
            if(resultCode==RESULT_OK && data!=null && data.getData()!=null){
                DriveMusicBackup.restore(this,data.getData(),this::showBackupResult);
            }
        }else if(requestCode==DELETE_MEDIA_REQUEST){
            Track t=pendingDelete;pendingDelete=null;
            if(!pendingBulkDelete.isEmpty()){
                ArrayList<Track> batch=new ArrayList<>(pendingBulkDelete);pendingBulkDelete.clear();
                if(resultCode==RESULT_OK){
                    boolean videoBatch=false;for(Track candidate:batch)if(selectedVideoIds.contains(candidate.id)){videoBatch=true;break;}
                    if(videoBatch)finishBulkVideoDelete(batch);else finishBulkDelete(batch);
                }else toast("Deletion cancelled");
            }else if(resultCode==RESULT_OK&&t!=null)completeDelete(t);
            else toast("Deletion cancelled");
        }else if(requestCode==RINGTONE_SETTINGS_REQUEST){
            Track track=pendingRingtone;pendingRingtone=null;
            if(pendingTrimmedRingtone!=null && Settings.System.canWrite(this)){
                Uri uri=pendingTrimmedRingtone;pendingTrimmedRingtone=null;applyRingtoneUri(uri,"Your custom clip");
            }else if(track!=null && (android.os.Build.VERSION.SDK_INT<23 || Settings.System.canWrite(this)))applyRingtone(track);
            else toast("Ringtone not changed: permission not granted.");
        }
    }
    // Shared native bottom-sheet surface: all actions retain their original callbacks.
    void premiumSheet(String title,String subtitle,String[] labels,java.util.function.IntConsumer selected){
        final Dialog dialog=new Dialog(this);
        LinearLayout panel=vertical();pad(panel,22,12,22,24);
        GradientDrawable backdrop=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff351524,0xff1b0d17,0xff100b11});
        float r=dp(28);backdrop.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});
        panel.setBackground(backdrop);
        TextView handle=text("",1,WHITE,false);handle.setBackground(shape(0xff805368,4));
        LinearLayout.LayoutParams hl=new LinearLayout.LayoutParams(dp(42),dp(4));hl.gravity=Gravity.CENTER_HORIZONTAL;hl.bottomMargin=dp(22);panel.addView(handle,hl);
        TextView header=text(title,21,WHITE,true);header.setMaxLines(2);header.setEllipsize(android.text.TextUtils.TruncateAt.END);add(panel,header,-2);
        if(subtitle!=null&&!subtitle.isEmpty()){
            TextView sub=text(subtitle,12,0xffd0aabb,false);pad(sub,0,7,0,14);add(panel,sub,-2);
        }
        View line=new View(this);line.setBackgroundColor(0xff503040);
        LinearLayout.LayoutParams div=new LinearLayout.LayoutParams(-1,dp(1));div.bottomMargin=dp(9);panel.addView(line,div);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout options=vertical();
        for(int i=0;i<labels.length;i++){
            final int index=i;String label=labels[i];boolean destructive=label.toLowerCase(java.util.Locale.ROOT).contains("delete");
            LinearLayout row=horizontal();pad(row,14,14,12,14);
            row.setBackground(shape(destructive?0xff35151c:0xff291721,16));
            TextView item=text(label,15,destructive?0xffff8c9d:WHITE,true);item.setSingleLine(false);
            row.addView(item,new LinearLayout.LayoutParams(0,-2,1));
            TextView arrow=text("›",25,destructive?0xffff8c9d:0xffd489a5,false);row.addView(arrow);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);options.addView(row,lp);
            row.setOnClickListener(v->{row.animate().scaleX(.98f).scaleY(.96f).setDuration(90).withEndAction(()->{dialog.dismiss();selected.accept(index);}).start();});
        }
        scroll.addView(options);panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        dialog.setContentView(panel);
        Window window=dialog.getWindow();if(window!=null){
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attrs=window.getAttributes();attrs.width=-1;attrs.height=-2;attrs.gravity=Gravity.BOTTOM;attrs.dimAmount=.65f;window.setAttributes(attrs);
            window.setWindowAnimations(android.R.style.Animation_Dialog);
        }
        dialog.show();window=dialog.getWindow();if(window!=null){window.setLayout(-1,-2);window.setGravity(Gravity.BOTTOM);}
        panel.setTranslationY(dp(320));panel.setAlpha(0f);panel.setScaleY(.94f);
        panel.animate().translationY(0f).alpha(1f).scaleY(1f).setDuration(motionTime(540))
            .setInterpolator(motionLanding()).start();
        // Stagger option rows so the sheet feels deliberately composed.
        for(int j=0;j<options.getChildCount();j++){
            View item=options.getChildAt(j);item.setAlpha(0f);item.setTranslationY(dp(32));
            item.animate().alpha(1f).translationY(0f).setStartDelay(motionTime(80L+j*42L))
                .setDuration(motionTime(420)).setInterpolator(motionLanding()).start();
        }
    }
    private void trackMenu(Track t){
        String[] opts={"▶  Play now","⏭  Play next","☷  Add to queue","♥  Favorite / Unfavorite","♫  Add to playlist","ℹ  Song details","♫  Set full song as ringtone","✂  Ringtone Studio (trim)","↗  Share song","🗑  Delete from device"};
        premiumSheet(t.title,t.artist+"  ·  "+fmt(t.duration),opts,i->{
            switch(i){
                case 0:queue.clear();queue.addAll(songs);queueIndex=queue.indexOf(t);play(t);break;
                case 1:playNext(t);break;
                case 2:addToQueue(t);break;
                case 3:toggleFavorite(t);build("Music");break;
                case 4:addToPlaylist(t);break;
                case 5:new AlertDialog.Builder(this).setTitle("Song details")
                    .setMessage("Title: "+t.title+"\nArtist: "+t.artist+"\nDuration: "+fmt(t.duration)+"\nURI: "+t.uri)
                    .setPositiveButton("OK",null).show();break;
                case 6:confirmSetRingtone(t);break;
                case 7:openRingtoneStudio(t);break;
                case 8:shareTracks(Collections.singletonList(t));break;
                case 9:deleteTrack(t);break;
            }
        });
    }
    // Android protects default ringtone changes behind the user's Modify system settings approval.
    // We reuse the original MediaStore audio URI: no copying, trimming, or uploading songs.
    private void confirmSetRingtone(Track track){
        new AlertDialog.Builder(this).setTitle("Set as ringtone")
            .setMessage("Use \""+track.title+"\" as your phone's default incoming-call ringtone?\n\nOnly choose audio you have permission to use.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Set ringtone",(dialog,which)->requestSetRingtone(track)).show();
    }
    private void requestSetRingtone(Track track){
        if(android.os.Build.VERSION.SDK_INT>=23 && !Settings.System.canWrite(this)){
            pendingRingtone=track;
            new AlertDialog.Builder(this).setTitle("Permission needed")
                .setMessage("Allow iBOUNCE MUSIX to modify system settings so it can set your ringtone. Return to the app after granting permission.")
                .setNegativeButton("Not now",(d,w)->pendingRingtone=null)
                .setPositiveButton("Open settings",(d,w)->{
                    try{
                        Intent intent=new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:"+getPackageName()));
                        startActivityForResult(intent,RINGTONE_SETTINGS_REQUEST);
                    }catch(Exception e){pendingRingtone=null;toast("Could not open system settings");}
                }).show();
            return;
        }
        applyRingtone(track);
    }
    private void applyRingtone(Track track){applyRingtoneUri(track.uri,track.title);}
    private void applyRingtoneUri(Uri uri,String title){
        try{
            // The system ringtone manager validates whether the device can use this audio URI.
            RingtoneManager.setActualDefaultRingtoneUri(this,RingtoneManager.TYPE_RINGTONE,uri);
            Uri applied=RingtoneManager.getActualDefaultRingtoneUri(this,RingtoneManager.TYPE_RINGTONE);
            if(applied!=null && applied.equals(uri)){
                new AlertDialog.Builder(this).setTitle("Ringtone updated")
                    .setMessage(title+" is now your default ringtone.")
                    .setPositiveButton("Done",null).show();
            }else{
                toast("Ringtone request sent. Check your phone's sound settings.");
            }
        }catch(SecurityException e){toast("Ringtone permission denied. Check system settings.");}
         catch(Exception e){toast("This audio cannot be used as a ringtone on this device.");}
    }


    // Ringtone Studio: choose start/end, preview the exact segment, export it to MediaStore.
    // Uses only local media and supports MP3 and AAC/M4A sources.
    // V49: full-height, scrollable branded Ringtone Studio. Original export and permission flow retained.
    private void openRingtoneStudio(Track track){
        long total=Math.max(1,track.duration/1000);
        if(total<2){toast("Song is too short to trim");return;}
        final int max=(int)Math.min(total,36000);
        final int[] start={0},end={Math.min(max,30)};
        final MediaPlayer[] preview={null};
        final Runnable stopPreview=()->{if(preview[0]!=null){try{preview[0].stop();preview[0].release();}catch(Exception ignored){}preview[0]=null;}};
        final Dialog dialog=new Dialog(this);
        LinearLayout panel=vertical();panel.setPadding(dp(20),dp(14),dp(20),dp(24));
        panel.setBackground(shape(0xff160b13,28));
        TextView handle=text("━━━━",20,0xffb05b7c,true);handle.setGravity(Gravity.CENTER);panel.addView(handle);
        TextView heading=text("RINGTONE STUDIO",23,WHITE,true);heading.setLetterSpacing(.035f);panel.addView(heading);
        TextView subtitle=text("TRIM  •  PREVIEW  •  SAVE",11,0xffff6d9c,true);subtitle.setLetterSpacing(.13f);panel.addView(subtitle);
        LinearLayout songCard=vertical();pad(songCard,16,16,16,16);songCard.setBackground(shape(0xff321323,18));
        TextView title=text(track.title,18,WHITE,true);title.setMaxLines(2);songCard.addView(title);
        songCard.addView(text(track.artist+"  ·  "+fmt(track.duration),13,0xffe0b9ca,false));
        LinearLayout.LayoutParams songLp=new LinearLayout.LayoutParams(-1,-2);songLp.topMargin=dp(18);panel.addView(songCard,songLp);
        TextView waveTitle=text("YOUR SELECTION",12,0xffff6d9c,true);waveTitle.setLetterSpacing(.12f);
        LinearLayout.LayoutParams waveTitleLp=new LinearLayout.LayoutParams(-1,-2);waveTitleLp.topMargin=dp(24);panel.addView(waveTitle,waveTitleLp);
        // Decorative waveform visualization; precise trimming uses the linked start/end sliders.
        View wave=new View(this){android.graphics.Paint paint=new android.graphics.Paint(3);
            @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();int bars=76;float step=w/bars;
                for(int i=0;i<bars;i++){float x=i*step+step/2;float v=(float)(.18+.78*Math.abs(Math.sin(i*.37)*Math.cos(i*.119+1.2)));
                    float amplitude=v*h*.43f;float pos=(float)i/bars;boolean selected=pos>=start[0]/(float)max&&pos<=end[0]/(float)max;
                    paint.setColor(selected?0xffff377c:0xff6d394e);paint.setStrokeWidth(Math.max(2,step*.57f));paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    c.drawLine(x,h/2-amplitude,x,h/2+amplitude,paint);
                }
            }};
        LinearLayout.LayoutParams waveLp=new LinearLayout.LayoutParams(-1,dp(108));waveLp.topMargin=dp(12);panel.addView(wave,waveLp);
        TextView selection=text("",16,WHITE,true);selection.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams selLp=new LinearLayout.LayoutParams(-1,-2);selLp.bottomMargin=dp(12);panel.addView(selection,selLp);
        TextView startLabel=text("START POSITION",12,0xffff9fbd,true);panel.addView(startLabel);
        SeekBar startBar=new SeekBar(this);startBar.setMax(max-1);startBar.setProgressTintList(ColorStateList.valueOf(0xffff367e));startBar.setThumbTintList(ColorStateList.valueOf(0xffff367e));panel.addView(startBar);
        TextView endLabel=text("END POSITION",12,0xffff9fbd,true);panel.addView(endLabel);
        SeekBar endBar=new SeekBar(this);endBar.setMax(max);endBar.setProgress(end[0]);endBar.setProgressTintList(ColorStateList.valueOf(0xffff367e));endBar.setThumbTintList(ColorStateList.valueOf(0xffff367e));panel.addView(endBar);
        final Runnable update=()->{selection.setText(fmt(start[0]*1000L)+"   —   "+fmt(end[0]*1000L)+"     •     "+(end[0]-start[0])+" sec");wave.invalidate();};update.run();
        startBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int v,boolean user){if(!user)return;start[0]=Math.min(v,end[0]-1);if(v!=start[0])b.setProgress(start[0]);update.run();}});
        endBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int v,boolean user){if(!user)return;end[0]=Math.max(v,start[0]+1);if(v!=end[0])b.setProgress(end[0]);update.run();}});
        Button previewButton=new Button(this);previewButton.setText("▶  PREVIEW SELECTION");previewButton.setTextColor(WHITE);previewButton.setAllCaps(false);previewButton.setBackground(shape(0xff6d193c,18));
        LinearLayout.LayoutParams previewLp=new LinearLayout.LayoutParams(-1,dp(52));previewLp.topMargin=dp(14);panel.addView(previewButton,previewLp);
        previewButton.setOnClickListener(v->{stopPreview.run();try{MediaPlayer mp=new MediaPlayer();preview[0]=mp;mp.setDataSource(this,track.uri);
            mp.setOnPreparedListener(m->{m.seekTo(start[0]*1000);m.start();long until=(end[0]-start[0])*1000L;handler.postDelayed(()->{if(preview[0]==m)stopPreview.run();},until);});
            mp.setOnCompletionListener(m->stopPreview.run());mp.prepareAsync();}catch(Exception e){stopPreview.run();toast("Cannot preview this file");}});
        Button save=new Button(this);save.setText("SAVE CLIP");save.setTextColor(WHITE);save.setAllCaps(false);save.setBackground(shape(0xff392331,18));
        LinearLayout.LayoutParams saveLp=new LinearLayout.LayoutParams(-1,dp(52));saveLp.topMargin=dp(12);panel.addView(save,saveLp);
        Button apply=new Button(this);apply.setText("SET AS PHONE RINGTONE");apply.setTextColor(WHITE);apply.setAllCaps(false);apply.setBackground(shape(0xffba164e,18));
        LinearLayout.LayoutParams applyLp=new LinearLayout.LayoutParams(-1,dp(54));applyLp.topMargin=dp(10);panel.addView(apply,applyLp);
        TextView cancel=text("Cancel",14,0xffc8a6b7,false);cancel.setGravity(Gravity.CENTER);cancel.setPadding(0,dp(16),0,dp(8));panel.addView(cancel);
        save.setOnClickListener(v->{stopPreview.run();exportRingtone(track,start[0],end[0],false);dialog.dismiss();});
        apply.setOnClickListener(v->{stopPreview.run();exportRingtone(track,start[0],end[0],true);dialog.dismiss();});
        cancel.setOnClickListener(v->dialog.dismiss());dialog.setOnDismissListener(d->stopPreview.run());
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);scroll.addView(panel);
        dialog.setContentView(scroll);Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams attrs=window.getAttributes();attrs.gravity=Gravity.BOTTOM;attrs.width=-1;attrs.height=-2;attrs.dimAmount=.75f;window.setAttributes(attrs);}
        dialog.show();window=dialog.getWindow();if(window!=null){window.setLayout(-1,-2);window.setGravity(Gravity.BOTTOM);}
        panel.setTranslationY(dp(80));panel.setAlpha(0f);panel.animate().translationY(0).alpha(1).setDuration(360).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }
    private void exportRingtone(Track track,int startSec,int endSec,boolean setDefault){
        toast("Preparing your ringtone clip...");
        new Thread(()->{
            java.io.File tmp=null;
            try{
                // Export to app cache first; publish only after a successful export.
                tmp=java.io.File.createTempFile("ibounce_ring_",".tmp",getCacheDir());
                String mime=RingtoneCutter.export(this,track.uri,startSec*1000L,endSec*1000L,tmp);
                String ext="audio/mpeg".equals(mime)?".mp3":".m4a";
                String name="iBOUNCE_"+System.currentTimeMillis()+ext;
                android.content.ContentValues values=new android.content.ContentValues();
                values.put(MediaStore.Audio.Media.DISPLAY_NAME,name);
                values.put(MediaStore.Audio.Media.MIME_TYPE,mime);
                values.put(MediaStore.Audio.Media.IS_RINGTONE,1);
                values.put(MediaStore.Audio.Media.RELATIVE_PATH,"Ringtones/iBOUNCE MUSIX");
                values.put(MediaStore.Audio.Media.IS_PENDING,1);
                Uri saved=getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,values);
                if(saved==null)throw new java.io.IOException("Could not create ringtone file");
                try{
                    try(java.io.InputStream in=new java.io.FileInputStream(tmp);java.io.OutputStream out=getContentResolver().openOutputStream(saved)){
                        if(out==null)throw new java.io.IOException("Cannot write ringtone");byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
                    }
                    android.content.ContentValues ready=new android.content.ContentValues();ready.put(MediaStore.Audio.Media.IS_PENDING,0);
                    getContentResolver().update(saved,ready,null,null);
                }catch(Exception e){getContentResolver().delete(saved,null,null);throw e;}
                Uri result=saved;
                handler.post(()->{
                    if(setDefault){
                        if(!Settings.System.canWrite(this)){
                            pendingTrimmedRingtone=result;pendingRingtone=null;
                            new AlertDialog.Builder(this).setTitle("Allow ringtone change")
                                .setMessage("Your clip is saved. Allow Modify system settings, then return to iBOUNCE MUSIX to apply it.")
                                .setPositiveButton("Open settings",(d,w)->startActivityForResult(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName())),RINGTONE_SETTINGS_REQUEST))
                                .setNegativeButton("Later",null).show();
                        }else applyRingtoneUri(result,"Your custom clip");
                    }else toast("Ringtone clip saved in Ringtones/iBOUNCE MUSIX");
                });
            }catch(Exception e){String error=e.getMessage();handler.post(()->new AlertDialog.Builder(this).setTitle("Could not create ringtone").setMessage(error==null?"Unsupported audio format":error).setPositiveButton("OK",null).show());}
            finally{if(tmp!=null)tmp.delete();}
        }).start();
    }

    // Playlists are separate collections of local audio, never the entire music library.
    private ArrayList<Track> playlistTracks(String name){
        ArrayList<Track> found=new ArrayList<>();
        LinkedHashSet<String> ids=playlists.get(name);
        if(ids==null)return found;
        for(String id:ids)for(Track track:songs)if(track.id.equals(id)){found.add(track);break;}
        return found;
    }
    private void playPlaylist(String name,boolean random){
        ArrayList<Track> selected=playlistTracks(name);
        if(selected.isEmpty()){toast("Add songs to this playlist first");return;}
        queue.clear();queue.addAll(selected);
        if(random)Collections.shuffle(queue);
        queueIndex=0;
        play(queue.get(0));
    }
    private void createPlaylist(Runnable after){
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Playlist name");
        new AlertDialog.Builder(this).setTitle("Create playlist").setView(input)
            .setPositiveButton("Create",(dialog,which)->{
                String name=input.getText().toString().trim().replace("=", "").replace("\n", "");
                if(name.isEmpty()){toast("Enter a playlist name");return;}
                if(playlists.containsKey(name)){toast("Playlist already exists");return;}
                playlists.put(name,new LinkedHashSet<>());save();
                if(after!=null)after.run();else build("Playlists");
            }).setNegativeButton("Cancel",null).show();
    }
    private void playlists(){
        heading("MY PLAYLISTS");
        add(body,text("Your own music collections • separate from All Music",13,MUTED,false),45);
        add(body,button("+  CREATE PLAYLIST",()->createPlaylist(null)),54);
        if(playlists.isEmpty()){
            add(body,text("No playlists yet. Create one, then add songs from All Music.",14,MUTED,false),85);
        }
        for(String name:new ArrayList<>(playlists.keySet())){
            tile("♫  "+name,playlistTracks(name).size()+" available songs  •  Open playlist",()->openPlaylist(name));
        }
        add(body,button("♫  BROWSE ALL MUSIC",()->build("Music")),52);
    }
    private void openPlaylist(String name){
        if(!playlists.containsKey(name)){build("Playlists");return;}
        body.removeAllViews();heading("♫  "+name);
        ArrayList<Track> found=playlistTracks(name);
        add(body,text(found.size()+" songs • Your playlist",13,MUTED,false),37);
        LinearLayout actions=horizontal();
        TextView all=button("▶  PLAY ALL",()->playPlaylist(name,false));
        TextView random=button("⇄  SHUFFLE",()->playPlaylist(name,true));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(54),1);
        lp.setMargins(0,0,dp(5),0);actions.addView(all,lp);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,dp(54),1);
        rp.setMargins(dp(5),0,0,0);actions.addView(random,rp);add(body,actions,60);
        add(body,button("+  ADD SONGS FROM ALL MUSIC",()->build("Music")),52);
        if(found.isEmpty())add(body,text("This playlist is empty. Open All Music, tap ⋮ on a song, then choose Add to playlist.",14,MUTED,false),95);
        else renderPlaylistSongs(body,name,found);
        add(body,button("←  ALL PLAYLISTS",()->build("Playlists")),52);
        add(body,button("Delete Playlist",()->new AlertDialog.Builder(this)
            .setMessage("Delete playlist '"+name+"'? Your music files will remain on your device.")
            .setPositiveButton("Delete",(d,w)->{playlists.remove(name);save();build("Playlists");})
            .setNegativeButton("Cancel",null).show()),52);
    }
    private void renderPlaylistSongs(LinearLayout dest,String name,ArrayList<Track> found){
        for(Track t:found){
            LinearLayout line=horizontal();pad(line,12,9,12,9);line.setBackground(shape(CARD,12));
            line.addView(artwork(t,46),new LinearLayout.LayoutParams(dp(46),dp(46)));
            LinearLayout info=vertical();pad(info,12,0,8,0);
            add(info,text(t.title,14,WHITE,true),-2);add(info,text(t.artist,12,MUTED,false),-2);
            line.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            TextView remove=text("✕",22,MUTED,true);pad(remove,10,10,10,10);
            remove.setOnClickListener(v->{LinkedHashSet<String> ids=playlists.get(name);if(ids!=null){ids.remove(t.id);save();openPlaylist(name);}});
            line.addView(remove);line.setOnClickListener(v->{
                queue.clear();queue.addAll(playlistTracks(name));queueIndex=queue.indexOf(t);
                if(queueIndex>=0)play(t);
            });
            LinearLayout.LayoutParams row=new LinearLayout.LayoutParams(-1,-2);row.topMargin=dp(7);dest.addView(line,row);
        }
    }
    private void addToPlaylist(Track t){
        ArrayList<String> options=new ArrayList<>(playlists.keySet());options.add("+  Create new playlist");
        new AlertDialog.Builder(this).setTitle("Add to playlist").setItems(options.toArray(new String[0]),(d,i)->{
            if(i==options.size()-1){
                createPlaylist(()->{
                    String newest=null;for(String name:playlists.keySet())newest=name;
                    if(newest!=null){playlists.get(newest).add(t.id);save();toast("Added to "+newest);}
                });
            }else{
                String name=options.get(i);playlists.get(name).add(t.id);save();toast("Added to "+name);
            }
        }).show();
    }
    // Sound Studio: device-native DSP with an animated, accessible dark control surface.
    private void sound(){
        heading("SOUND STUDIO");
        TextView subtitle=text("PERSONALIZE YOUR SOUND  •  iBOUNCE MUSIX",11,0xFFB7A7B1,true);
        add(body,subtitle,38);
        if(player==null){tile("Start listening", "Play a song to unlock live sound tuning",()->build("Music"));return;}
        try{
            if(eq==null){eq=new Equalizer(0,player.getAudioSessionId());eq.setEnabled(true);}
            final Equalizer fx=eq;
            final android.content.SharedPreferences prefs=getSharedPreferences("ibounce_sound_studio",MODE_PRIVATE);
            final int pink=0xFFFF4D91,muted=0xFFAA97A5;
            final LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(18),dp(18),dp(18),dp(18));
            android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{0xFF23101D,0xFF120E15,0xFF08090D});bg.setCornerRadius(dp(26));bg.setStroke(dp(1),0xFF493040);panel.setBackground(bg);
            TextView brand=text("◉  iBOUNCE AUDIO ENGINE",12,pink,true);panel.addView(brand);
            TextView title=text("Feel every frequency.",23,WHITE,true);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(10);panel.addView(title,tp);
            TextView description=text("Fine-tune your listening experience in real time.",12,muted,false);panel.addView(description);
            final android.widget.Switch power=new android.widget.Switch(this);power.setText("  Sound enhancement");power.setTextColor(WHITE);power.setTextSize(14);power.setChecked(fx.getEnabled());power.setThumbTintList(android.content.res.ColorStateList.valueOf(pink));
            LinearLayout.LayoutParams pw=new LinearLayout.LayoutParams(-1,dp(60));pw.topMargin=dp(14);panel.addView(power,pw);
            TextView mode=text("SOUND SIGNATURES",12,muted,true);LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,-2);mp.topMargin=dp(18);panel.addView(mode,mp);
            final String[] names={"FLAT","DEEP BASS","VOCAL","BRILLIANCE","WARM","V-SHAPE"};
            final int[] colors={0xFFB8AAB6,0xFFFF568A,0xFFED9BFF,0xFF8BD5FF,0xFFFFB87C,0xFFFF6EAD};
            final LinearLayout chips=new LinearLayout(this);chips.setOrientation(1);
            final java.util.ArrayList<TextView> chipViews=new java.util.ArrayList<>();
            final java.util.ArrayList<SeekBar> sliders=new java.util.ArrayList<>();
            final java.util.ArrayList<TextView> readings=new java.util.ArrayList<>();
            final short[] range=fx.getBandLevelRange();final int count=fx.getNumberOfBands();
            final Runnable refresh=()->{for(int i=0;i<sliders.size();i++){try{int level=fx.getBandLevel((short)i);sliders.get(i).setProgress(level-range[0]);readings.get(i).setText(String.format(java.util.Locale.US,"%+.1f dB",level/100f));}catch(Exception ignored){}}};
            final java.util.function.Consumer<String> select=(name)->{for(int i=0;i<chipViews.size();i++){TextView v=chipViews.get(i);boolean selected=names[i].equals(name);v.setTextColor(selected?0xFF09070B:WHITE);android.graphics.drawable.GradientDrawable shape=new android.graphics.drawable.GradientDrawable();shape.setColor(selected?colors[i]:0xFF241A26);shape.setCornerRadius(dp(16));shape.setStroke(dp(1),selected?colors[i]:0xFF493445);v.setBackground(shape);}prefs.edit().putString("preset",name).apply();};
            for(int row=0;row<2;row++){
                LinearLayout line=horizontal();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(48));lp.topMargin=dp(9);chips.addView(line,lp);
                for(int col=0;col<3;col++){
                    final String name=names[row*3+col];TextView chip=text(name,10,WHITE,true);chip.setGravity(Gravity.CENTER);chipViews.add(chip);
                    LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-1,1);cp.setMargins(dp(3),0,dp(3),0);line.addView(chip,cp);
                    chip.setOnClickListener(v->{try{
                        float[] profile;
                        switch(name){case "DEEP BASS":profile=new float[]{.75f,.55f,.25f,0f,-.1f,-.12f};break;case "VOCAL":profile=new float[]{-.15f,-.05f,.2f,.55f,.45f,.15f};break;case "BRILLIANCE":profile=new float[]{-.1f,-.05f,0f,.15f,.45f,.7f};break;case "WARM":profile=new float[]{.35f,.4f,.25f,.05f,-.1f,-.2f};break;case "V-SHAPE":profile=new float[]{.6f,.4f,-.2f,-.3f,.35f,.65f};break;default:profile=new float[]{0,0,0,0,0,0};}
                        for(short b=0;b<count;b++){float pos=count==1?0f:(float)b/(count-1)*5f;int low=(int)pos,high=Math.min(5,low+1);float gain=profile[low]+(profile[high]-profile[low])*(pos-low);int value=Math.round(gain*(gain>=0?range[1]:-range[0]));fx.setBandLevel(b,(short)Math.max(range[0],Math.min(range[1],value)));}
                        fx.setEnabled(true);power.setChecked(true);select.accept(name);refresh.run();
                    }catch(Exception e){toast("Sound preset unavailable on this device");}});
                }
            }
            panel.addView(chips);
            TextView freq=text("FREQUENCY SCULPTOR",12,muted,true);LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=dp(23);panel.addView(freq,fp);
            TextView hint=text("Drag to adjust  •  Changes are heard instantly",11,muted,false);panel.addView(hint);
            for(short band=0;band<count;band++){
                final short b=band;int hz=fx.getCenterFreq(b)/1000;
                LinearLayout line=horizontal();LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(63));lp.topMargin=dp(4);panel.addView(line,lp);
                TextView label=text(hz>=1000?String.format(java.util.Locale.US,"%.1fk",hz/1000f):hz+" Hz",12,WHITE,true);line.addView(label,new LinearLayout.LayoutParams(dp(62),-2));
                SeekBar slider=new SeekBar(this);slider.setMax(range[1]-range[0]);slider.setProgress(fx.getBandLevel(b)-range[0]);slider.setProgressTintList(android.content.res.ColorStateList.valueOf(pink));slider.setThumbTintList(android.content.res.ColorStateList.valueOf(pink));line.addView(slider,new LinearLayout.LayoutParams(0,dp(48),1));
                TextView value=text("",11,pink,true);value.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);line.addView(value,new LinearLayout.LayoutParams(dp(64),-1));sliders.add(slider);readings.add(value);
                slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar sb,int progress,boolean fromUser){if(fromUser)try{int level=progress+range[0];fx.setBandLevel(b,(short)level);value.setText(String.format(java.util.Locale.US,"%+.1f dB",level/100f));prefs.edit().putString("preset","CUSTOM").apply();}catch(Exception ignored){}}public void onStartTrackingTouch(SeekBar sb){}public void onStopTrackingTouch(SeekBar sb){}});
            }
            refresh.run();select.accept(prefs.getString("preset","FLAT"));
            power.setOnCheckedChangeListener((v,on)->{try{fx.setEnabled(on);prefs.edit().putBoolean("enabled",on).apply();}catch(Exception e){toast("Audio effect unavailable");}});
            TextView reset=button("↺   RESET TO FLAT",()->{for(short b=0;b<count;b++)try{fx.setBandLevel(b,(short)0);}catch(Exception ignored){}refresh.run();select.accept("FLAT");});
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(50));rp.topMargin=dp(18);panel.addView(reset,rp);
            TextView note=text("Audio effects vary by device and output. Keep levels moderate to avoid distortion.",11,muted,false);LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.topMargin=dp(16);panel.addView(note,np);
            add(body,panel,-2);
            panel.setAlpha(0f);panel.setTranslationY(dp(18));panel.animate().alpha(1f).translationY(0f).setDuration(380).start();
        }catch(Exception e){tile("Sound Studio unavailable","This device or audio session does not support the equalizer",()->{});}
    }
    private void showBackupResult(String message){
        new AlertDialog.Builder(this).setTitle("iBOUNCE Cloud Backup")
            .setMessage(message).setPositiveButton("OK",(d,w)->{scan();}).show();
    }
    private void chooseBackupSongs(){
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.setType("audio/*");pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        startActivityForResult(pick,BACKUP_PICK_SONGS);
    }
    private void chooseRestoreFolder(){
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        toast("Choose your music backup folder in Google Drive");
        startActivityForResult(pick,RESTORE_PICK_FOLDER);
    }
    private void settings(){heading("Settings");
        tile("◉  My Account","Sign in, manage or sign out",()->startActivity(new Intent(this,AccountActivity.class)));
        tile("☁  Cloud Backup Studio","Save songs to your own cloud storage",()->startActivity(new Intent(this,CloudBackupActivity.class)));
        
tile("Rescan Media","Refresh local songs and videos",()->{scan();build("Settings");toast("Library refreshed");});tile("Permissions","Allow music and video access",this::askPermissions);tile("Playback","Shuffle: "+shuffle+" · Repeat: "+repeat,()->{shuffle=!shuffle;repeat=!repeat;build("Settings");});tile("About iBOUNCE MUSIX","Our mission · Version 29.0",this::showAbout);}
    // Official brand introduction. Keep this consistent with the public website.
    private void showAbout(){
        String message="AFRICAN SOUND. GLOBAL CONNECTION.\\n\\n"
            +"iBOUNCE MUSIX is a Pan-African music discovery platform celebrating "
            +"African artists, sounds and culture. We help listeners explore music "
            +"from emerging talent and established artists, across Africa and beyond.\\n\\n"
            +"WHAT WE DO\\n"
            +"• Music discovery and editorial features\\n"
            +"• Regional music discovery and Top Charts\\n"
            +"• Music videos and cultural storytelling\\n"
            +"• Playback of music and videos already stored on your device\\n\\n"
            +"OUR VISION\\n"
            +"To connect African creativity with listeners around the world through "
            +"an accessible, beautifully designed music experience.\\n\\n"
            +"ONLINE & OFFLINE\\n"
            +"Local media playback works with files on your device. Online magazine "
            +"and charts require an internet connection. Content availability varies.\\n\\n"
            +"Website: https://ibouncemusix.com\\n"
            +"Version 29.0 · iBOUNCE MUSIX";
        new AlertDialog.Builder(this)
            .setTitle("About iBOUNCE MUSIX")
            .setMessage(message)
            .setNeutralButton("Visit website",(dialog,which)->{
                Intent browser=new Intent(Intent.ACTION_VIEW,Uri.parse("https://ibouncemusix.com"));
                try{startActivity(browser);}catch(Exception e){toast("No browser available");}
            })
            .setPositiveButton("Close",null).show();
    }
    // Subscribe to new-music alerts; Android 13+ asks for notification permission.
    private void setupNewMusicAlerts(){
        com.google.firebase.messaging.FirebaseMessaging.getInstance().subscribeToTopic("new_music")
            .addOnFailureListener(error -> android.util.Log.w("iBOUNCE", "New music subscription failed", error));
        if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 302);
        }
    }

    private void askPermissions(){ArrayList<String> missing=new ArrayList<>();if(Build.VERSION.SDK_INT>=33){if(checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO)!=PackageManager.PERMISSION_GRANTED)missing.add(Manifest.permission.READ_MEDIA_AUDIO);if(checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)!=PackageManager.PERMISSION_GRANTED)missing.add(Manifest.permission.READ_MEDIA_VIDEO);}else if(checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED)missing.add(Manifest.permission.READ_EXTERNAL_STORAGE);if(!missing.isEmpty())requestPermissions(missing.toArray(new String[0]),7);else{scan();build(page);}}
    @Override public void onRequestPermissionsResult(int request,String[] perms,int[] grants){super.onRequestPermissionsResult(request,perms,grants);if(request==OnlineStudio.STORAGE_REQUEST){online.permissionResult(grants);return;}scan();build(page);}
    void refreshDownloadedMedia(){scan();}
    boolean onDownloadsPage(){return "Downloads".equals(page);}
    private boolean isAudioPlaying(){try{return player!=null&&!preparingAudio&&player.isPlaying();}catch(Exception ignored){return false;}}
    private String audioReturnPage(){return current!=null&&current.onlineItem!=null?"Discover":"Music";}
    private String videoReturnPage(){return selectedVideo!=null&&selectedVideo.onlineItem!=null?"Discover":"Videos";}
    void openYouTubeVideo(String id,String title,String channel){
        if(youtubeDiscoveryOpen||id==null||!id.matches("[A-Za-z0-9_-]{11}"))return;
        setAudioPlaying(false);
        if(preparingAudio){current=null;releasePlayer();if(page.equals("Discover"))build("Discover");}
        if(miniPlayPause!=null)miniPlayPause.setText("▶");
        youtubeDiscoveryOpen=true;
        Intent i=new Intent(this,YouTubePlayerActivity.class);
        i.putExtra("video_id",id);i.putExtra("title",title);i.putExtra("channel",channel);i.putExtra("play_on_open",true);
        try{startActivityForResult(i,YOUTUBE_DISCOVERY_REQUEST);}
        catch(Exception e){youtubeDiscoveryOpen=false;toast("YouTube playback could not open");}
    }
    void openOnline(OnlineStudio.Item item, java.util.List<OnlineStudio.Item> results){
        if(item.stream==null){toast("Streaming unavailable for this item");return;}
        Track t=new Track("online:"+item.id,item.title,item.artist,item.stream,item.duration);t.onlineItem=item;
        if(item.video){selectedVideo=t;build("Video Player");return;}
        queue.clear();
        for(OnlineStudio.Item candidate:results){if(!candidate.video&&candidate.stream!=null){Track track=candidate==item?t:new Track("online:"+candidate.id,candidate.title,candidate.artist,candidate.stream,candidate.duration);track.onlineItem=candidate;queue.add(track);}}
        if(!queue.contains(t))queue.add(t);queueIndex=queue.indexOf(t);toast("Connecting to stream…");play(t);
    }
    private void scan(){songs.clear();videos.clear();scanType(false);scanType(true);LocalMusicWorker.checkAsync(this);}
    private void scanType(boolean video){Uri collection=video?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;String[] cols={MediaStore.MediaColumns._ID,MediaStore.MediaColumns.DISPLAY_NAME,MediaStore.MediaColumns.DURATION,video?MediaStore.Video.Media.TITLE:MediaStore.Audio.Media.TITLE,video?MediaStore.Video.Media.ALBUM:MediaStore.Audio.Media.ARTIST};try(Cursor c=getContentResolver().query(collection,cols,null,null,MediaStore.MediaColumns.DATE_ADDED+" DESC")){if(c==null)return;while(c.moveToNext()){long id=c.getLong(0);String file=c.getString(1),title=c.getString(3),artist=c.getString(4);long duration=c.getLong(2);Uri uri=android.content.ContentUris.withAppendedId(collection,id);Track t=new Track((video?"v":"a")+id,title==null||title.isEmpty()?file:title,artist==null?"Unknown Artist":artist,uri,duration);(video?videos:songs).add(t);}}catch(SecurityException ignored){}catch(Exception e){toast("Media scan error");}}
    private void loadSaved(){android.content.SharedPreferences p=getSharedPreferences("ibm_v2",0);favorites.addAll(p.getStringSet("favorites",new HashSet<>()));String raw=p.getString("playlists","");for(String line:raw.split("\\n")){String[] pair=line.split("=",2);if(pair.length==2){LinkedHashSet<String> ids=new LinkedHashSet<>();if(!pair[1].isEmpty())ids.addAll(Arrays.asList(pair[1].split(",")));playlists.put(pair[0],ids);}}}
    private void save(){StringBuilder s=new StringBuilder();for(Map.Entry<String,LinkedHashSet<String>> e:playlists.entrySet())s.append(e.getKey().replace("=", "").replace("\n", "")).append("=").append(android.text.TextUtils.join(",",e.getValue())).append("\n");getSharedPreferences("ibm_v2",0).edit().putStringSet("favorites",new HashSet<>(favorites)).putString("playlists",s.toString()).apply();}
    private String fmt(long ms){long sec=Math.max(0,ms)/1000;return String.format(Locale.US,"%d:%02d",sec/60,sec%60);}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override public void onDestroy(){handler.removeCallbacks(tick);if(online!=null)online.destroy();if(videoView!=null)videoView.stopPlayback();videoMediaPlayer=null;releasePlayer();if(mediaSession!=null){mediaSession.setActive(false);mediaSession.release();mediaSession=null;activeSessionToken=null;}super.onDestroy();}

    /** Lightweight animated amplitude-style decoration. No microphone permission or audio capture. */
    private final class PulseBars extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(3);
        private long start=android.os.SystemClock.uptimeMillis();
        PulseBars(Context context){super(context);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);
            boolean playing=false;
            try{playing=isAudioPlaying();}catch(Exception ignored){}
            int count=43;float inset=dp(14);float spacing=(getWidth()-inset*2)/(float)count;
            float seconds=(android.os.SystemClock.uptimeMillis()-start)/1000f;
            for(int i=0;i<count;i++){
                float wave=(float)(Math.abs(Math.sin(i*.61+seconds*3.4)*Math.cos(i*.23-seconds*1.6)));
                float height=dp(5)+(playing?wave*getHeight()*.79f:dp(3));
                float x=inset+i*spacing+spacing*.22f;
                int[] spectrum={0xff28b9ff,0xff7063ff,0xffd044e8,0xffff427d,0xffff8c40,0xffe9c447,0xff6fdc94};
                paint.setColor(spectrum[Math.min(spectrum.length-1,i*spectrum.length/count)]);
                paint.setAlpha(playing?240:135);
                canvas.drawRoundRect(x,(getHeight()-height)/2,x+spacing*.52f,(getHeight()+height)/2,dp(4),dp(4),paint);
            }
            if(playing)postInvalidateDelayed(40);
        }
    }
}
