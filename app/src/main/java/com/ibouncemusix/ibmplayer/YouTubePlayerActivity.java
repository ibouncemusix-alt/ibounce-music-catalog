package com.ibouncemusix.ibmplayer;

import android.app.Activity;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.Collections;

/** Unmodified official YouTube embedded player. No media extraction, background playback or download. */
public final class YouTubePlayerActivity extends Activity {
    private String videoId,title,channel;
    private WebView web;
    private LinearLayout content;
    private FrameLayout root, playerFrame;
    private View fullScreen;
    private WebChromeClient.CustomViewCallback customCallback;
    private boolean active,autoplayPending;
    private TextView fallback;
    private int dp(int n){return (int)(getResources().getDisplayMetrics().density*n+.5f);}
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        autoplayPending=saved==null&&getIntent().getBooleanExtra("play_on_open",false);
        videoId=getIntent().getStringExtra("video_id");title=getIntent().getStringExtra("title");channel=getIntent().getStringExtra("channel");
        if(videoId==null||!videoId.matches("[A-Za-z0-9_-]{11}")){finish();return;}
        getWindow().setStatusBarColor(0xff09070c);getWindow().setNavigationBarColor(0xff09070c);
        root=new FrameLayout(this);root.setBackgroundColor(0xff09070c);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);root.addView(content,new FrameLayout.LayoutParams(-1,-1));setContentView(root);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(12),0,dp(12),0);
        TextView back=label("‹",28);back.setGravity(Gravity.CENTER);back.setContentDescription("Back to search");header.addView(back,new LinearLayout.LayoutParams(dp(44),dp(52)));back.setOnClickListener(v->finish());
        TextView brand=label("YouTube • Official video",16);header.addView(brand,new LinearLayout.LayoutParams(0,dp(52),1));content.addView(header);
        playerFrame=new FrameLayout(this);playerFrame.setBackgroundColor(Color.BLACK);content.addView(playerFrame,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout info=new LinearLayout(this);info.setOrientation(LinearLayout.VERTICAL);info.setPadding(dp(16),dp(10),dp(16),dp(10));
        TextView name=label(title==null?"YouTube video":title,17);name.setMaxLines(3);info.addView(name);TextView source=label(channel==null?"YouTube":channel,13);source.setTextColor(0xffc3b2bf);info.addView(source);
        fallback=label("Playback unavailable • Open official video ↗",14);fallback.setGravity(Gravity.CENTER);fallback.setTextColor(0xffef397a);fallback.setVisibility(View.GONE);info.addView(fallback,new LinearLayout.LayoutParams(-1,dp(48)));fallback.setOnClickListener(v->openOfficial(Uri.parse("https://www.youtube.com/watch?v="+videoId)));
        content.addView(info);
    }
    private TextView label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(Color.WHITE);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    @Override protected void onResume(){super.onResume();if(!isFinishing()&&playerFrame!=null){active=true;createPlayer();}}
    private void createPlayer(){
        if(web!=null||!active)return;
        // A deliberate Discover card tap starts playback once, never carousel rotation or app resume.
        final boolean autoplay=autoplayPending;autoplayPending=false;
        if(fallback!=null)fallback.setVisibility(View.GONE);
        web=new WebView(this);web.setBackgroundColor(Color.BLACK);playerFrame.addView(web,new FrameLayout.LayoutParams(-1,-1));
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setMediaPlaybackRequiresUserGesture(!autoplay);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setJavaScriptCanOpenWindowsAutomatically(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req){
                if(!req.isForMainFrame())return false;
                Uri uri=req.getUrl();String host=uri.getHost(),path=uri.getPath();
                if("https".equals(uri.getScheme())&&"www.youtube.com".equals(host)&&path!=null&&path.startsWith("/embed/"))return false;
                if(req.hasGesture()&&"https".equals(uri.getScheme()))openOfficial(uri);
                return true;
            }
            @Override public void onReceivedError(WebView view,WebResourceRequest req,WebResourceError err){
                if(req.isForMainFrame()&&active){if(fallback!=null)fallback.setVisibility(View.VISIBLE);Toast.makeText(YouTubePlayerActivity.this,"Embedded playback unavailable.",Toast.LENGTH_LONG).show();}
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onShowCustomView(View view,CustomViewCallback callback){
                if(!active||fullScreen!=null){callback.onCustomViewHidden();return;}
                fullScreen=view;customCallback=callback;content.setVisibility(View.GONE);root.addView(view,new FrameLayout.LayoutParams(-1,-1));getWindow().getDecorView().setSystemUiVisibility(5894);
            }
            @Override public void onHideCustomView(){exitFullscreen();}
        });
        // Google requires the installed application's identity as HTTP Referer for direct WebView embeds.
        String origin="https://"+getPackageName();
        web.loadUrl("https://www.youtube.com/embed/"+videoId+"?playsinline=1&autoplay="+(autoplay?"1":"0")+"&controls=1",Collections.singletonMap("Referer",origin));
    }
    private void exitFullscreen(){
        if(fullScreen==null)return;View view=fullScreen;fullScreen=null;root.removeView(view);content.setVisibility(View.VISIBLE);
        getWindow().getDecorView().setSystemUiVisibility(0);WebChromeClient.CustomViewCallback cb=customCallback;customCallback=null;if(cb!=null)cb.onCustomViewHidden();
    }
    private void openOfficial(Uri uri){
        if(!"https".equals(uri.getScheme()))return;
        String h=uri.getHost();boolean yt="www.youtube.com".equals(h)||"youtube.com".equals(h)||"youtu.be".equals(h)||"m.youtube.com".equals(h);
        try{if(yt){Intent app=new Intent(Intent.ACTION_VIEW,uri);app.setPackage("com.google.android.youtube");try{startActivity(app);return;}catch(ActivityNotFoundException ignored){}}
            startActivity(new Intent(Intent.ACTION_VIEW,uri));
        }catch(ActivityNotFoundException ignored){}
    }
    private void stopPlayer(){
        exitFullscreen();if(web!=null){WebView old=web;web=null;old.stopLoading();old.onPause();old.loadUrl("about:blank");playerFrame.removeView(old);old.destroy();}
    }
    @Override protected void onPause(){active=false;stopPlayer();super.onPause();}
    @Override protected void onDestroy(){active=false;stopPlayer();super.onDestroy();}
    @Override public void onBackPressed(){if(fullScreen!=null)exitFullscreen();else finish();}
}
