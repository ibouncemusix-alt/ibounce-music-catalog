package com.ibouncemusix.ibmplayer;

import android.content.Context;
import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.DecelerateInterpolator;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Main Discover surface; uses the existing V1.3 metadata-only YouTube API. */
final class YouTubeFeed {
    private static final int WHITE=0xfff9edf1, MUTED=0xffbcaab3, PINK=0xffff83b0, CARD=0xff1c111d, ACCENT=0xff9f2454;
    private static final String[] CHIPS={"Featured","Latest","Bongo Flava","Afrobeats","Amapiano","Kali za Wana"};
    private static final String[] QUERIES={"African music official music video","African music official music video","Bongo Flava official music video","Afrobeats official music video","Amapiano official music video","Tanzania Bongo Flava official music video"};
    private final MainActivity a;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService api=Executors.newSingleThreadExecutor(), images=Executors.newFixedThreadPool(3);
    private final LruCache<String,Bitmap> art=new LruCache<String,Bitmap>(10*1024*1024){
        @Override protected int sizeOf(String key,Bitmap b){return b.getByteCount();}
    };
    private final LruCache<String,Page> pages=new LruCache<>(6);
    private Future<?> pending;
    private String query="",base="";
    private int category=0;
    private volatile int generation;
    private volatile boolean destroyed;
    private EditText search;
    private LinearLayout feed,chipRow;
    private TextView status;
    private HeroCarousel carousel;
    private static final class Video {
        String id,title,channel,thumb;
    }
    private static final class Page {
        final ArrayList<Video> videos;
        final long time=SystemClock.elapsedRealtime();
        Page(ArrayList<Video> videos){this.videos=videos;}
    }
    YouTubeFeed(MainActivity a){this.a=a;}
    private int d(int v){return a.dp(v);}
    private TextView label(String s,int size,int color,boolean bold){return a.text(s,size,color,bold);}
    private void add(LinearLayout parent,View v,int height){a.add(parent,v,height);}
    private void margin(LinearLayout parent,View v,int top,int bottom){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=d(top);p.bottomMargin=d(bottom);parent.addView(v,p);
    }
    void show(LinearLayout parent,String server){
        base=server;
        LinearLayout bar=a.horizontal();bar.setBackground(a.shape(CARD,18));a.pad(bar,12,2,4,2);
        search=new EditText(a);search.setSingleLine(true);search.setText(query);search.setTextColor(WHITE);search.setTextSize(14);search.setHintTextColor(MUTED);search.setHint("Search songs, artists, videos");search.setBackgroundColor(0);
        search.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(150)});search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        bar.addView(search,new LinearLayout.LayoutParams(0,d(48),1));
        TextView clear=a.button("×",()->{search.setText("");query="";category=0;refreshChips();load(false);});clear.setContentDescription("Clear search");bar.addView(clear,new LinearLayout.LayoutParams(d(42),d(44)));
        Runnable submit=()->{query=search.getText().toString().trim();category=0;hideKeyboard();refreshChips();load(false);};
        TextView go=a.button("Search",submit);go.setBackground(a.shape(ACCENT,14));bar.addView(go);
        search.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEARCH){submit.run();return true;}return false;});
        add(parent,bar,-2);
        HorizontalScrollView chips=new HorizontalScrollView(a);chips.setHorizontalScrollBarEnabled(false);chipRow=a.horizontal();chips.addView(chipRow);margin(parent,chips,12,8);refreshChips();
        LinearLayout meta=a.horizontal();
        status=label("Featured music",19,WHITE,true);status.setMaxLines(1);status.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(status,new LinearLayout.LayoutParams(0,d(48),1));
        // Use one unmodified, official source logo instead of repeated source text.
        ImageView attribution=new ImageView(a);attribution.setImageResource(R.drawable.youtube_source_logo);
        attribution.setScaleType(ImageView.ScaleType.FIT_CENTER);attribution.setContentDescription("YouTube — open the official source");
        attribution.setOnClickListener(v->{
            try{a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://www.youtube.com/")));}
            catch(android.content.ActivityNotFoundException e){Toast.makeText(a,"Source website unavailable",Toast.LENGTH_SHORT).show();}
        });attribution.setFocusable(true);
        LinearLayout.LayoutParams brandParams=new LinearLayout.LayoutParams(d(98),d(48));brandParams.leftMargin=d(4);brandParams.rightMargin=d(4);meta.addView(attribution,brandParams);
        TextView refresh=a.button("↻",()->{hideKeyboard();load(true);});refresh.setContentDescription("Refresh music feed");meta.addView(refresh,new LinearLayout.LayoutParams(d(42),d(42)));add(parent,meta,-2);
        feed=a.vertical();margin(parent,feed,6,0);
        if(base.isEmpty()){status.setText("Music is temporarily unavailable.");return;}
        load(false);
    }
    private void hideKeyboard(){
        if(search==null)return;
        InputMethodManager keyboard=(InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(search.getWindowToken(),0);search.clearFocus();
    }
    private void refreshChips(){
        chipRow.removeAllViews();
        for(int i=0;i<CHIPS.length;i++){
            final int index=i;TextView chip=a.button(CHIPS[i],()->{category=index;query="";search.setText("");hideKeyboard();refreshChips();load(false);});
            chip.setTextSize(12);chip.setBackground(a.shape(i==category?ACCENT:CARD,20));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,d(40));p.rightMargin=d(7);chipRow.addView(chip,p);
        }
    }
    void cancel(){generation++;if(carousel!=null){carousel.dispose();carousel=null;}if(pending!=null){pending.cancel(true);pending=null;}}
    private void load(boolean force){
        if(destroyed||feed==null||base.isEmpty())return;
        cancel();final int token=generation;final LinearLayout target=feed;final String origin=base;
        final String term=query.isEmpty()?QUERIES[category]:query;
        final String order=category==1?"latest":"relevance";
        final boolean searching=!query.isEmpty();final String key=origin+"\n"+term+"\n"+order;
        Page cached=pages.get(key);target.removeAllViews();
        if(!force&&cached!=null&&SystemClock.elapsedRealtime()-cached.time<120000){render(cached.videos,searching,token);return;}
        status.setText("Loading music…");
        ProgressBar spinner=new ProgressBar(a);LinearLayout.LayoutParams indicator=new LinearLayout.LayoutParams(d(32),d(32));indicator.gravity=Gravity.CENTER_HORIZONTAL;indicator.topMargin=d(24);target.addView(spinner,indicator);
        pending=api.submit(()->{
            ArrayList<Video> data=null;
            try{
                String address=origin+"/v1/youtube/search?q="+URLEncoder.encode(term,"UTF-8")+"&order="+order;
                JSONArray rows=new JSONObject(new String(fetch(address,1024*1024),"UTF-8")).getJSONArray("items");
                data=parse(rows);
            }catch(Exception ignored){}
            final ArrayList<Video> found=data;
            ui.post(()->{
                if(destroyed||token!=generation||feed!=target||!target.isAttachedToWindow())return;
                target.removeAllViews();
                if(found==null){status.setText("Unavailable");margin(target,label("Check your connection or online service availability.",14,MUTED,false),12,8);margin(target,a.button("Try again",()->load(true)),0,8);return;}
                pages.put(key,new Page(found));render(found,searching,token);
            });
        });
    }
    private static ArrayList<Video> parse(JSONArray rows){
        ArrayList<Video> data=new ArrayList<>();HashSet<String> seen=new HashSet<>();
        for(int i=0;i<Math.min(20,rows.length());i++){
            JSONObject o=rows.optJSONObject(i);if(o==null)continue;
            Video v=new Video();v.id=o.optString("video_id");v.title=o.optString("title").trim();v.channel=o.optString("channel").trim();v.thumb=o.optString("thumbnail");
            if(!v.id.matches("[A-Za-z0-9_-]{11}")||v.title.isEmpty()||!seen.add(v.id))continue;
            data.add(v);
        }return data;
    }
    private TextView heading(String title){TextView t=label(title,20,WHITE,true);a.pad(t,0,10,0,9);return t;}
    private void render(ArrayList<Video> items,boolean searching,int token){
        status.setText(searching?items.size()+" results":(category==1?"Latest uploads":"Featured music"));
        if(items.isEmpty()){margin(feed,label("No results found. Try another search.",15,MUTED,false),12,8);return;}
        int start=0;
        if(!searching){
            start=Math.min(3,items.size());
            carousel=new HeroCarousel(new ArrayList<>(items.subList(0,start)),token);
            add(feed,carousel,-2);
        }
        if(start<items.size()){
            if(!searching)add(feed,heading("Discover more"),-2);
            for(int i=start;i<items.size();i+=2){
                LinearLayout row=a.horizontal();row.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);left.rightMargin=d(5);row.addView(tile(items.get(i),token),left);
                LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);right.leftMargin=d(5);
                if(i+1<items.size())row.addView(tile(items.get(i+1),token),right);else row.addView(new View(a),right);
                margin(feed,row,0,12);
            }
        }
    }
    private ImageView thumbnail(Video v,int token){
        ImageView image=new ImageView(a);image.setBackgroundColor(0xff180f19);image.setImageResource(R.drawable.ibounce_logo);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("Thumbnail: "+v.title);
        if(!validThumbnail(v.thumb))return image;
        Bitmap saved=art.get(v.thumb);if(saved!=null){image.setImageBitmap(saved);return image;}
        images.execute(()->{
            if(destroyed||token!=generation)return;
            try{
                byte[] bytes=fetch(v.thumb,750*1024);BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                if(bounds.outWidth<=0||bounds.outHeight<=0)return;
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=Math.max(1,Math.max(bounds.outWidth,bounds.outHeight)/640);
                Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);if(bitmap==null)return;
                art.put(v.thumb,bitmap);ui.post(()->{if(!destroyed&&token==generation&&image.isAttachedToWindow())image.setImageBitmap(bitmap);});
            }catch(Exception ignored){}
        });
        return image;
    }
    /** Lifecycle-aware, full-width featured carousel. Only metadata artwork rotates, never video. */
    private final class HeroCarousel extends LinearLayout {
        private static final long SLIDE_MS=6000;
        private final FrameLayout stage;
        private final ArrayList<View> cards=new ArrayList<>();
        private final ArrayList<FrameLayout> dots=new ArrayList<>();
        private final ArrayList<View> dotMarks=new ArrayList<>();
        private final TextView toggle;
        private final int token;
        private int selected=0;
        private boolean paused,interacting,disposed;
        private float downX,downY;
        private final Runnable advance=new Runnable(){
            @Override public void run(){
                if(!canRun())return;
                Rect visible=new Rect();
                if(stage.getGlobalVisibleRect(visible)&&visible.height()>=stage.getHeight()*0.65f){
                    select((selected+1)%cards.size(),1);
                }
                schedule();
            }
        };
        HeroCarousel(ArrayList<Video> featured,int token){
            super(YouTubeFeed.this.a);this.token=token;setOrientation(VERTICAL);
            // The magazine's editorial composition, scaled to a phone: dark left, wine-red glow right.
            GradientDrawable backdrop=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xff100c10,0xff27101e,0xff59152f,0xff30101e});
            backdrop.setCornerRadius(d(20));backdrop.setStroke(d(1),0xff63233f);
            setBackground(backdrop);setClipToOutline(true);a.pad(this,14,14,14,4);
            AccessibilityManager am=(AccessibilityManager)a.getSystemService(Context.ACCESSIBILITY_SERVICE);
            paused=!ValueAnimator.areAnimatorsEnabled()||(am!=null&&am.isTouchExplorationEnabled());
            stage=new FrameLayout(a){
                private final int slop=ViewConfiguration.get(a).getScaledTouchSlop();
                @Override public boolean onInterceptTouchEvent(MotionEvent e){
                    if(cards.size()<2)return false;
                    switch(e.getActionMasked()){
                        case MotionEvent.ACTION_DOWN:downX=e.getX();downY=e.getY();interacting=true;removeCallbacksFromHero();return false;
                        case MotionEvent.ACTION_MOVE:
                            float dx=e.getX()-downX,dy=e.getY()-downY;
                            if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.25f){
                                getParent().requestDisallowInterceptTouchEvent(true);return true;
                            }
                            return false;
                        case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:
                            interacting=false;schedule();return false;
                        default:return false;
                    }
                }
                @Override public boolean onTouchEvent(MotionEvent e){
                    switch(e.getActionMasked()){
                        case MotionEvent.ACTION_DOWN:downX=e.getX();downY=e.getY();interacting=true;removeCallbacksFromHero();return true;
                        case MotionEvent.ACTION_MOVE:return true;
                        case MotionEvent.ACTION_UP:
                            float dx=e.getX()-downX;
                            if(Math.abs(dx)>d(32)&&Math.abs(dx)>Math.abs(e.getY()-downY)){
                                int direction=dx<0?1:-1;select((selected+direction+cards.size())%cards.size(),direction);
                            }else performClick();
                            interacting=false;getParent().requestDisallowInterceptTouchEvent(false);schedule();return true;
                        case MotionEvent.ACTION_CANCEL:interacting=false;getParent().requestDisallowInterceptTouchEvent(false);schedule();return true;
                        default:return true;
                    }
                }
                @Override public boolean performClick(){return super.performClick();}
            };
            stage.setBackgroundColor(0x00000000);stage.setClipChildren(true);
            addView(stage,new LinearLayout.LayoutParams(-1,-2));
            for(int i=0;i<featured.size();i++){
                View card=hero(featured.get(i),token);card.setVisibility(i==0?VISIBLE:GONE);
                stage.addView(card,new FrameLayout.LayoutParams(-1,-2));cards.add(card);
            }
            // Minimal pagination: small visual marks with full 48dp touch targets.
            LinearLayout controls=a.horizontal();controls.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout centered=new FrameLayout(a);
            LinearLayout indicators=a.horizontal();indicators.setGravity(Gravity.CENTER);
            for(int i=0;i<featured.size();i++){
                final int index=i;
                FrameLayout dot=new FrameLayout(a);dot.setContentDescription("Featured banner "+(i+1)+" of "+featured.size());
                dot.setFocusable(true);
                View mark=new View(a);mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                dot.addView(mark,new FrameLayout.LayoutParams(d(7),d(4),Gravity.CENTER));
                dot.setOnClickListener(v->{if(index!=selected){select(index,index>selected?1:-1);schedule();}});
                indicators.addView(dot,new LinearLayout.LayoutParams(d(48),d(48)));dots.add(dot);dotMarks.add(mark);
            }
            centered.addView(indicators,new FrameLayout.LayoutParams(-2,-1,Gravity.CENTER));
            // Symmetric spacers keep the indicator group centered, rather than offset toward a corner.
            controls.addView(new View(a),new LinearLayout.LayoutParams(d(48),d(48)));
            controls.addView(centered,new LinearLayout.LayoutParams(0,d(48),1));
            toggle=label("",17,MUTED,true);toggle.setGravity(Gravity.CENTER);toggle.setFocusable(true);
            toggle.setOnClickListener(v->{paused=!paused;updateControls();schedule();});
            controls.addView(toggle,new LinearLayout.LayoutParams(d(48),d(48)));
            if(featured.size()>1)addView(controls,new LinearLayout.LayoutParams(-1,-2));
            updateControls();
        }
        private void updateControls(){
            for(int i=0;i<dots.size();i++){
                FrameLayout dot=dots.get(i);View mark=dotMarks.get(i);
                FrameLayout.LayoutParams size=(FrameLayout.LayoutParams)mark.getLayoutParams();size.width=d(i==selected?22:6);mark.setLayoutParams(size);
                mark.setBackground(a.shape(i==selected?PINK:0xff655b62,4));dot.setSelected(i==selected);
            }
            toggle.setText(paused?"▶":"Ⅱ");
            toggle.setContentDescription(paused?"Resume automatic banner rotation":"Pause automatic banner rotation");
        }
        private boolean canRun(){return !disposed&&!destroyed&&token==generation&&!paused&&!interacting&&cards.size()>1&&isAttachedToWindow()&&hasWindowFocus()&&isShown();}
        private void removeCallbacksFromHero(){ui.removeCallbacks(advance);}
        private void schedule(){removeCallbacksFromHero();if(canRun())ui.postDelayed(advance,SLIDE_MS);}
        private void select(int index,int direction){
            if(disposed||index==selected||index<0||index>=cards.size())return;
            View previous=cards.get(selected),next=cards.get(index);selected=index;
            for(View card:cards){card.animate().cancel();card.setAlpha(1f);card.setTranslationX(0);card.setVisibility(GONE);}
            if(ValueAnimator.areAnimatorsEnabled()){
                previous.setVisibility(VISIBLE);next.setVisibility(VISIBLE);next.bringToFront();
                next.setTranslationX(d(28)*direction);next.setAlpha(0f);
                previous.animate().alpha(0f).translationX(-d(16)*direction).setDuration(420).setInterpolator(new DecelerateInterpolator()).withEndAction(()->{
                    if(cards.get(selected)!=previous){previous.setVisibility(GONE);previous.setAlpha(1f);previous.setTranslationX(0);}
                }).start();
                next.animate().alpha(1f).translationX(0f).setDuration(420).setInterpolator(new DecelerateInterpolator()).start();
            }else next.setVisibility(VISIBLE);
            updateControls();
        }
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();schedule();}
        @Override protected void onDetachedFromWindow(){removeCallbacksFromHero();interacting=false;super.onDetachedFromWindow();}
        @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);interacting=false;schedule();}
        @Override public void onVisibilityAggregated(boolean visible){super.onVisibilityAggregated(visible);if(visible)schedule();else removeCallbacksFromHero();}
        void dispose(){disposed=true;removeCallbacksFromHero();for(View card:cards)card.animate().cancel();}
    }
    private LinearLayout hero(Video v,int token){
        LinearLayout card=a.horizontal();card.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout editorial=a.vertical();editorial.setGravity(Gravity.CENTER_VERTICAL);a.pad(editorial,0,0,10,0);
        TextView featured=label("FEATURED VIDEO",9,WHITE,true);featured.setLetterSpacing(.08f);
        featured.setBackground(a.shape(0xffb92156,5));a.pad(featured,7,4,7,4);
        editorial.addView(featured,new LinearLayout.LayoutParams(-2,-2));
        TextView name=label(v.title,22,WHITE,true);name.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD));
        name.setLetterSpacing(-.035f);name.setMaxLines(3);name.setMinLines(3);name.setEllipsize(TextUtils.TruncateAt.END);
        a.pad(name,0,8,0,4);add(editorial,name,-2);
        TextView artist=label(v.channel,12,MUTED,false);artist.setSingleLine(true);artist.setEllipsize(TextUtils.TruncateAt.END);add(editorial,artist,22);
        card.addView(editorial,new LinearLayout.LayoutParams(0,-2,1.08f));
        FrameLayout cinema=new FrameLayout(a){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int width=View.MeasureSpec.getSize(widthSpec);
                int height=Math.max(d(1),Math.min(d(200),Math.round(width*9f/16f)));
                super.onMeasure(widthSpec,View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
            }
        };
        cinema.setBackground(a.shape(0xff0a090b,14));cinema.setClipToOutline(true);
        ImageView poster=thumbnail(v,token);poster.setBackgroundColor(0xff0a090b);poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cinema.addView(poster,new FrameLayout.LayoutParams(-1,-1));
        card.addView(cinema,new LinearLayout.LayoutParams(0,-2,1f));
        // The complete editorial card remains a single touch target. No watch/play button.
        card.setContentDescription("Play "+v.title+" by "+v.channel+" • YouTube");
        card.setOnClickListener(x->play(v));card.setFocusable(true);return card;
    }
    private LinearLayout tile(Video v,int token){
        LinearLayout card=a.vertical();card.setBackground(a.shape(CARD,15));card.setClipToOutline(true);
        ImageView poster=thumbnail(v,token);add(card,poster,100);
        LinearLayout info=a.vertical();a.pad(info,10,9,10,10);
        TextView name=label(v.title,14,WHITE,true);name.setMinLines(2);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);add(info,name,-2);
        TextView channel=label(v.channel,11,MUTED,false);channel.setSingleLine(true);channel.setEllipsize(TextUtils.TruncateAt.END);add(info,channel,21);
        card.addView(info);
        card.setContentDescription("Play "+v.title+" by "+v.channel+" • YouTube");card.setOnClickListener(x->play(v));card.setFocusable(true);return card;
    }
    private void play(Video v){a.openYouTubeVideo(v.id,v.title,v.channel);}
    private static boolean validThumbnail(String address){
        try{URL u=new URL(address);return "https".equals(u.getProtocol())&&("i.ytimg.com".equals(u.getHost())||"img.youtube.com".equals(u.getHost()))&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443);}catch(Exception e){return false;}
    }
    private static byte[] fetch(String address,int limit)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(15000);
        try{if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted()||out.size()+n>limit)throw new IOException("Interrupted or oversized");out.write(buf,0,n);}return out.toByteArray();}}finally{c.disconnect();}
    }
    void destroy(){destroyed=true;cancel();api.shutdownNow();images.shutdownNow();ui.removeCallbacksAndMessages(null);pages.evictAll();art.evictAll();}
}
