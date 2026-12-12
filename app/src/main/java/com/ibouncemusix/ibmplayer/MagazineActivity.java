package com.ibouncemusix.ibmplayer;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.view.View;
import android.view.Gravity;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.SslErrorHandler;
import android.net.http.SslError;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ProgressBar;

/** Full magazine homepage inside the app. The existing PHP site remains the source of truth. */
public class MagazineActivity extends Activity {
    private static final String HOME="https://ibouncemusix.com/";
    private WebView web;
    private ProgressBar loading;
    private TextView status;
    private int px(int dp){return (int)(dp*getResources().getDisplayMetrics().density+.5f);}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(9,6,9));
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(9,6,9));setContentView(root);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(12),px(5),px(12),px(5));bar.setBackgroundColor(Color.rgb(25,13,22));
        TextView back=new TextView(this);back.setText("‹");back.setTextColor(Color.WHITE);back.setTextSize(32);
        back.setGravity(Gravity.CENTER);bar.addView(back,new LinearLayout.LayoutParams(px(48),px(48)));
        back.setOnClickListener(v->{if(web!=null&&web.canGoBack())web.goBack();else finish();});
        TextView title=new TextView(this);title.setText("iBOUNCE MUSIX  •  DISCOVER");
        title.setTextColor(Color.WHITE);title.setTextSize(14);title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",0));title.setLetterSpacing(0.015f);
        bar.addView(title,new LinearLayout.LayoutParams(0,px(48),1));
        TextView reload=new TextView(this);reload.setText("↻");reload.setTextColor(0xffff86aa);
        reload.setTextSize(25);reload.setGravity(Gravity.CENTER);
        bar.addView(reload,new LinearLayout.LayoutParams(px(48),px(48)));
        reload.setOnClickListener(v->{if(web!=null)web.reload();});
        root.addView(bar);
        loading=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        loading.setMax(100);root.addView(loading,new LinearLayout.LayoutParams(-1,px(3)));
        status=new TextView(this);status.setTextColor(0xffd5b5c2);status.setTextSize(12);
        status.setGravity(Gravity.CENTER);status.setVisibility(View.GONE);
        root.addView(status,new LinearLayout.LayoutParams(-1,px(40)));
        web=new WebView(this);web.setBackgroundColor(Color.rgb(9,6,9));
        root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        WebSettings settings=web.getSettings();settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onProgressChanged(WebView view,int progress){
                loading.setProgress(progress);loading.setVisibility(progress==100?View.GONE:View.VISIBLE);
            }
        });
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                Uri uri=request.getUrl();String host=uri.getHost();
                if("https".equalsIgnoreCase(uri.getScheme())&&host!=null&&
                    (host.equalsIgnoreCase("ibouncemusix.com")||host.equalsIgnoreCase("www.ibouncemusix.com")))return false;
                if(request.isForMainFrame()&&(uri.getScheme().equals("https")||uri.getScheme().equals("http"))){
                    try{startActivity(new Intent(Intent.ACTION_VIEW,uri));}catch(Exception ignored){}
                    return true;
                }
                return true;
            }
            @Override public void onReceivedError(WebView view,WebResourceRequest req,android.webkit.WebResourceError error){
                if(req.isForMainFrame()){
                    status.setText("Magazine unavailable. Check internet or website deployment, then tap refresh.");
                    status.setVisibility(View.VISIBLE);
                }
            }
            @Override public void onPageFinished(WebView view,String url){
                // Present clean, user-facing labels while keeping the real PHP URLs untouched.
                // This is cosmetic only; website templates should also use friendly names.
                String cleanLabels = "(function(){" +
                    "function tidy(){document.querySelectorAll('a,button,[role=tab]').forEach(function(el){" +
                    "if(el.children.length>0)return;" +
                    "var t=(el.textContent||'').trim();" +
                    "if(!/\\.(php|html?)$/i.test(t))return;" +
                    "var f=t.split('/').pop().replace(/\\.(php|html?)$/i,'').toLowerCase();" +
                    "var names={activity:'Top Charts',index:'Home',home:'Home',about:'About',contact:'Contact',privacy:'Privacy',terms:'Terms',career:'Careers',documentary:'Documentary',premium:'Premium',gallery:'Gallery'};" +
                    "el.textContent=names[f]||f.replace(/[-_]+/g,' ').replace(/\\b\\w/g,function(c){return c.toUpperCase()});" +
                    "});}" +
                    "tidy();" +
                    "var obs=new MutationObserver(function(){obs.disconnect();tidy();obs.observe(document.body,{childList:true,subtree:true});});" +
                    "if(document.body)obs.observe(document.body,{childList:true,subtree:true});" +
                    "})();";
                view.evaluateJavascript(cleanLabels,null);
            }
            @Override public void onReceivedSslError(WebView view,SslErrorHandler handler,SslError error){
                handler.cancel();status.setText("Secure website connection failed.");status.setVisibility(View.VISIBLE);
            }
        });
        web.loadUrl(HOME);
    }
    @Override public void onBackPressed(){if(web!=null&&web.canGoBack())web.goBack();else super.onBackPressed();}
    @Override protected void onDestroy(){if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
