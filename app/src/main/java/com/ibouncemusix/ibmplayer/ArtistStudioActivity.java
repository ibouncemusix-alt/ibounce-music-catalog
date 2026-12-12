package com.ibouncemusix.ibmplayer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Separate, read-only dashboard. OAuth credentials never enter Android storage. */
public final class ArtistStudioActivity extends Activity {
    private final int bg=0xff100d12, panel=0xff201821, pink=0xffff267a, white=0xfffaf6fb, muted=0xffbdb2c0;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout body;
    private String origin="", token="", channel="", message="";
    private boolean pending, connected, busy, foreground, destroyed;
    private int days=30, generation=0;
    private long deadline;
    private JSONObject data;
    private final Runnable pollTask=this::poll;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView txt(String s,int sp,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color);t.setFontFeatureSettings("kern");if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private void gap(LinearLayout p,int h){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
    private TextView button(String label, boolean primary,Runnable action){
        TextView t=txt(label,14,white,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(13),dp(10),dp(13));t.setMinHeight(dp(48));t.setBackground(shape(primary?pink:panel,14));t.setOnClickListener(v->action.run());t.setClickable(true);t.setFocusable(true);return t;
    }
    private void weighted(LinearLayout l,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),0,dp(3),0);l.addView(v,p);}
    @Override public void onCreate(Bundle saved){super.onCreate(saved);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        origin=ServiceConfig.BASE_URL;
        if(!AccountActivity.hasAccount(this)){finish();return;}
        render();
    }
    @Override protected void onResume(){super.onResume();foreground=true;if(pending)poll();}
    @Override protected void onPause(){foreground=false;handler.removeCallbacks(pollTask);super.onPause();}
    @Override protected void onDestroy(){destroyed=true;generation++;handler.removeCallbacksAndMessages(null);worker.shutdownNow();token="";data=null;super.onDestroy();}
    private void render(){
        if(destroyed)return;
        LinearLayout root=vertical();root.setBackgroundColor(bg);root.setPadding(dp(18),dp(12),dp(18),dp(12));root.setFitsSystemWindows(true);
        LinearLayout head=row();TextView back=button("‹",false,this::finish);head.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));TextView title=txt("Artist Studio",25,white,true);LinearLayout.LayoutParams titleP=new LinearLayout.LayoutParams(0,-2,1);titleP.leftMargin=dp(12);head.addView(title,titleP);root.addView(head);
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setClipToPadding(false);body=vertical();body.setPadding(0,dp(15),0,dp(22));sc.addView(body,new ScrollView.LayoutParams(-1,-2));root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        LinearLayout source=row();ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.youtube_source_logo);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);source.addView(logo,new LinearLayout.LayoutParams(dp(98),dp(28)));TextView sourceLabel=txt("  Analytics",13,muted,true);source.addView(sourceLabel);source.setOnClickListener(v->openExternal("https://studio.youtube.com/"));source.setContentDescription("YouTube Analytics, open YouTube Studio");body.addView(source);gap(body,14);
        if(!connected){
            LinearLayout card=section();TextView hero=txt(pending?"Connecting your channel":"Know your audience.",27,white,true);card.addView(hero);gap(card,9);
            card.addView(txt(pending?"Finish authorization in your browser, then return here.":"Connect your own channel to see real performance, audience trends and your top videos.",15,muted,false));gap(card,18);
            if(pending){card.addView(button("Check connection",true,this::poll));gap(card,8);card.addView(button("Cancel",false,this::disconnect));}
            else{card.addView(button(busy?"Connecting…":"Connect channel",true,this::connect));}
            gap(body,14);body.addView(txt("Read-only access. No uploads, deletions or permanent Google credentials stored. Sessions last up to 45 minutes; reconnect after leaving Studio.",13,muted,false));
        }else{
            body.addView(txt(channel,24,white,true));gap(body,5);body.addView(txt("Connected channel • read-only",13,pink,true));gap(body,14);
            LinearLayout periods=row();for(int n:new int[]{7,30,90})weighted(periods,button(n+" days",days==n,()->{if(!busy){days=n;data=null;load();}}));body.addView(periods);gap(body,12);
            LinearLayout actions=row();weighted(actions,button(busy?"Loading…":"Refresh",false,this::load));weighted(actions,button("Disconnect",false,this::disconnect));body.addView(actions);gap(body,15);
            if(data!=null)showData();
            else body.addView(txt(busy?"Loading channel analytics…":"No report loaded. Tap Refresh.",15,muted,false));
        }
        if(!message.isEmpty()){gap(body,12);body.addView(txt(message,14,pink,false));}
    }
    private LinearLayout section(){LinearLayout c=vertical();c.setBackground(shape(panel,18));c.setPadding(dp(16),dp(16),dp(16),dp(16));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);body.addView(c,p);return c;}
    private String format(double n){return NumberFormat.getNumberInstance().format(Math.round(n));}
    private String metric(JSONObject j,String k){return j==null||j.isNull(k)?"—":format(j.optDouble(k,0));}
    private void stat(LinearLayout target,String label,String value){LinearLayout c=vertical();c.setPadding(dp(6),dp(9),dp(6),dp(9));c.addView(txt(label,13,muted,false));c.addView(txt(value,26,white,true));weighted(target,c);}
    private void showData(){
        body.addView(txt(data.optString("start_date")+" — "+data.optString("end_date"),13,muted,true));gap(body,8);
        JSONObject j=data.optJSONObject("totals");LinearLayout c=section();
        LinearLayout a=row();stat(a,"Views",metric(j,"views"));stat(a,"Watch hours",j==null||j.isNull("estimatedMinutesWatched")?"—":String.format(Locale.getDefault(),"%.1f",j.optDouble("estimatedMinutesWatched")/60));c.addView(a);
        LinearLayout b=row();stat(b,"Likes",metric(j,"likes"));stat(b,"Comments",metric(j,"comments"));c.addView(b);
        LinearLayout d=row();stat(d,"Subscribers gained",metric(j,"subscribersGained"));stat(d,"Subscribers lost",metric(j,"subscribersLost"));c.addView(d);
        LinearLayout e=row();stat(e,"Avg. view duration",j==null||j.isNull("averageViewDuration")?"—":format(j.optDouble("averageViewDuration"))+"s");stat(e,"Shares",metric(j,"shares"));c.addView(e);
        if(j==null)c.addView(txt("No aggregate data for this period.",13,muted,false));
        LinearLayout trend=section();trend.addView(txt("Views over time",18,white,true));gap(trend,12);JSONArray daily=data.optJSONArray("daily");
        if(daily==null||daily.length()==0)trend.addView(txt(daily==null?"Report unavailable":"No data yet",14,muted,false));else{trend.addView(new Trend(daily),new LinearLayout.LayoutParams(-1,dp(135)));JSONObject first=daily.optJSONObject(0),last=daily.optJSONObject(daily.length()-1);if(first!=null&&last!=null){LinearLayout labels=row();TextView x=txt(first.optString("day"),11,muted,false);labels.addView(x,new LinearLayout.LayoutParams(0,-2,1));labels.addView(txt(last.optString("day"),11,muted,false));trend.addView(labels);}}
        listReport("Top countries",data.optJSONArray("countries"),true);listReport("Top videos",data.optJSONArray("top_videos"),false);
        body.addView(txt("Reports can be delayed by YouTube. Missing data is not treated as zero. All figures are aggregate channel analytics.",12,muted,false));
    }
    private void listReport(String heading,JSONArray array,boolean country){LinearLayout c=section();c.addView(txt(heading,18,white,true));gap(c,12);if(array==null||array.length()==0){c.addView(txt(array==null?"Report unavailable":"No data yet",14,muted,false));return;}double max=1;for(int i=0;i<array.length();i++){JSONObject line=array.optJSONObject(i);if(line!=null)max=Math.max(max,line.optDouble("views",0));}
        for(int i=0;i<array.length();i++){JSONObject line=array.optJSONObject(i);if(line==null)continue;String name=country?new Locale("",line.optString("country")).getDisplayCountry():line.optString("title",line.optString("video"));LinearLayout r=row();TextView label=txt(name,14,white,true);label.setMaxLines(2);r.addView(label,new LinearLayout.LayoutParams(0,-2,1));r.addView(txt(metric(line,"views")+" views",13,muted,false));c.addView(r);gap(c,6);LinearLayout track=row();track.setBackground(shape(0xff42323f,5));View bar=new View(this);bar.setBackground(shape(pink,5));float ratio=(float)Math.max(0,Math.min(1,line.optDouble("views",0)/max));track.addView(bar,new LinearLayout.LayoutParams(0,dp(5),ratio));track.addView(new View(this),new LinearLayout.LayoutParams(0,dp(5),1-ratio));c.addView(track,new LinearLayout.LayoutParams(-1,dp(5)));gap(c,13);}
    }
    private final class Trend extends View{final JSONArray points;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Trend(JSONArray a){super(ArtistStudioActivity.this);points=a;setContentDescription("Daily views trend");}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float w=getWidth(),h=getHeight(),pad=dp(5);double max=1;for(int i=0;i<points.length();i++){JSONObject o=points.optJSONObject(i);if(o!=null)max=Math.max(max,o.optDouble("views",0));}p.setColor(0xff443440);p.setStrokeWidth(dp(1));for(int i=0;i<4;i++){float y=pad+(h-2*pad)*i/3;canvas.drawLine(pad,y,w-pad,y,p);}Path path=new Path();boolean start=true;p.setColor(pink);p.setStrokeWidth(dp(2));p.setStyle(Paint.Style.STROKE);for(int i=0;i<points.length();i++){JSONObject o=points.optJSONObject(i);if(o==null||o.isNull("views")){start=true;continue;}float x=points.length()==1?w/2:pad+(w-2*pad)*i/(points.length()-1),y=(float)(h-pad-(h-2*pad)*o.optDouble("views")/max);if(start){path.moveTo(x,y);start=false;}else path.lineTo(x,y);if(points.length()==1)canvas.drawCircle(x,y,dp(3),p);}canvas.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
    }
    private void openExternal(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception ex){message="No browser available.";render();}}
    private interface Result{void accept(JSONObject result,int status);}
    private void request(String path,boolean post,String auth,Result result){
        if(destroyed||origin.isEmpty())return;final int stamp=generation;final String base=origin;
        worker.execute(()->{JSONObject j=null;int code=0;HttpURLConnection conn=null;
            try{conn=(HttpURLConnection)new URL(base+path).openConnection();conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(12000);conn.setReadTimeout(45000);conn.setRequestProperty("Accept","application/json");if(!auth.isEmpty())conn.setRequestProperty("Authorization","Bearer "+auth);if(post){conn.setRequestMethod("POST");conn.setDoOutput(true);conn.setFixedLengthStreamingMode(0);conn.getOutputStream().close();}code=conn.getResponseCode();if(code>=200&&code<300){try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>1024*1024)throw new IOException();out.write(buf,0,n);}j=new JSONObject(out.toString("UTF-8"));}}}catch(Exception ignored){}finally{if(conn!=null)conn.disconnect();}
            final JSONObject response=j;final int status=code;handler.post(()->{if(!destroyed&&generation==stamp)result.accept(response,status);});
        });
    }
    private void connect(){
        if(busy||pending||connected||origin.isEmpty())return;busy=true;message="";render();
        request("/v1/artist/session",true,"",(j,status)->{busy=false;if(j==null){message=status==503?"Artist Studio is temporarily unavailable. Please try again later.":"Could not reach Artist Studio. Check your internet connection and try again.";render();return;}
            String t=j.optString("session_token"),u=j.optString("authorization_url");Uri uri=Uri.parse(u);
            if(!t.matches("[A-Za-z0-9_-]{43}")||!"https".equals(uri.getScheme())||!"accounts.google.com".equals(uri.getHost())||uri.getUserInfo()!=null||uri.getPort()!=-1||!"/o/oauth2/v2/auth".equals(uri.getPath())){message="Invalid authorization response.";render();return;}
            token=t;pending=true;deadline=SystemClock.elapsedRealtime()+Math.min(j.optLong("expires_in",480),480)*1000;render();openExternal(u);schedulePoll();
        });
    }
    private void schedulePoll(){handler.removeCallbacks(pollTask);if(foreground&&pending&&!destroyed)handler.postDelayed(pollTask,3000);}
    private void reset(String msg){generation++;handler.removeCallbacks(pollTask);pending=false;connected=false;busy=false;token="";channel="";data=null;message=msg;render();}
    private void poll(){
        if(!foreground||!pending||busy||token.isEmpty())return;if(SystemClock.elapsedRealtime()>deadline){reset("Connection expired. Please reconnect.");return;}
        busy=true;request("/v1/artist/session",false,token,(j,status)->{busy=false;if(status==401){reset("Session expired. Please reconnect.");return;}if(j==null){message="Waiting for connection…";render();schedulePoll();return;}String s=j.optString("status");if("connected".equals(s)){pending=false;connected=true;JSONObject c=j.optJSONObject("channel");channel=c==null?"Your channel":c.optString("title","Your channel");message="";data=null;load();}else if("denied".equals(s)){reset("Authorization was declined or could not be completed.");}else{message="";schedulePoll();}});
    }
    private void load(){
        if(!connected||busy)return;busy=true;message="";render();request("/v1/artist/dashboard?days="+days,false,token,(j,status)->{busy=false;if(status==401){reset("Session expired. Reconnect your channel.");return;}if(j==null){message=status==403?"Google could not provide this report. Check your channel access and try again.":"Report unavailable. Tap Refresh to try again.";}else{data=j;message="";}render();});
    }
    private void disconnect(){
        if(token.isEmpty()){reset("");return;}String old=token;reset("Disconnecting…");busy=true;render();request("/v1/artist/disconnect",true,old,(j,status)->{busy=false;message=j==null||!j.optBoolean("disconnected")||(!j.isNull("google_revoked")&&!j.optBoolean("google_revoked"))?"Local session closed. To remove Google access, visit your Google Account third-party connections.":"Channel disconnected.";render();});
    }
}
