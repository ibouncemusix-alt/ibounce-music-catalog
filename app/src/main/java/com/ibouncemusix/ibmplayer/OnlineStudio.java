package com.ibouncemusix.ibmplayer;

import android.Manifest;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Native discovery and download surfaces. The V95 audio/video UIs remain the playback host. */
final class OnlineStudio {
    static final int STORAGE_REQUEST=9601;
    private static final int WHITE=0xfff9edf1, MUTED=0xffbcaab3, PINK=0xffef397a, CARD=0xff1c111d;
    private final MainActivity a;
    private final SharedPreferences prefs;
    private final DownloadManager dm;
    private final YouTubeFeed youtubeFeed;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newFixedThreadPool(3);
    private String query="", filter="all";
    private boolean downloadable=false;
    private int generation;
    private LinearLayout results, downloadResults;
    private TextView status;
    private Runnable pending;
    private boolean registered, destroyed;
    private final ArrayList<Item> shown=new ArrayList<>();
    static final class Format {
        String label,extension,mime; Uri url; long bytes;
    }
    static final class Item {
        String id,title,artist,category,license,streamQuality; boolean video; long duration;
        Uri stream,cover; Bitmap art;
        ArrayList<Format> formats=new ArrayList<>();
    }
    OnlineStudio(MainActivity activity){
        a=activity; prefs=a.getSharedPreferences("ibounce_online_v96",Context.MODE_PRIVATE);
        dm=(DownloadManager)a.getSystemService(Context.DOWNLOAD_SERVICE);
        youtubeFeed=new YouTubeFeed(a);
    }
    private String base(){return ServiceConfig.BASE_URL;}
    private int d(int n){return a.dp(n);}
    private TextView label(String t,int size,int color,boolean bold){return a.text(t,size,color,bold);}
    private void add(LinearLayout p,View v,int h){a.add(p,v,h);}
    private TextView button(String t,Runnable r){return a.button(t,r);}
    private void margin(LinearLayout p,View v,int top,int bottom){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=d(top);lp.bottomMargin=d(bottom);p.addView(v,lp);
    }
    private TextView section(String t){TextView view=label(t,20,WHITE,true);a.pad(view,0,16,0,10);return view;}
    void discover(LinearLayout body){
        downloadResults=null; generation++; youtubeFeed.cancel();
        LinearLayout top=a.horizontal();
        TextView title=label("Discover",28,WHITE,true);
        top.addView(title,new LinearLayout.LayoutParams(0,d(52),1));
        TextView downloads=button("↓",()->a.build("Downloads"));downloads.setContentDescription("My downloads");top.addView(downloads);
        add(body,top,-2);
        LinearLayout sources=a.horizontal();
        TextView music=button("Discover music",()->{if(downloadable){downloadable=false;a.build("Discover");}});
        TextView catalog=button("Downloadable",()->{if(!downloadable){downloadable=true;a.build("Discover");}});
        music.setBackground(a.shape(!downloadable?0xff9f2454:CARD,18));catalog.setBackground(a.shape(downloadable?0xff9f2454:CARD,18));
        sources.addView(music,new LinearLayout.LayoutParams(0,d(44),1));LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,d(44),1);right.leftMargin=d(8);sources.addView(catalog,right);margin(body,sources,3,12);
        if(!downloadable){results=null;youtubeFeed.show(body,base());return;}
        TextView intro=label("Music and videos available for permitted downloads.",13,MUTED,false);margin(body,intro,0,10);
        LinearLayout search=a.horizontal();search.setBackground(a.shape(CARD,18));a.pad(search,12,4,4,4);
        EditText input=new EditText(a);input.setSingleLine(true);input.setTextColor(WHITE);input.setHintTextColor(MUTED);input.setTextSize(14);input.setHint("Search downloadable music");input.setText(query);input.setBackgroundColor(0x00000000);input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(150)});
        search.addView(input,new LinearLayout.LayoutParams(0,d(48),1));
        Runnable go=()->{query=input.getText().toString().trim();((InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(),0);input.clearFocus();load();};
        TextView searchBtn=button("Search",go);searchBtn.setBackground(a.shape(0xff802044,14));search.addView(searchBtn);
        input.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEARCH){go.run();return true;}return false;});
        add(body,search,-2);
        HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips=a.horizontal(); String[] values={"all","audio","video","Kali za Wana"};String[] titles={"All","Music","Videos","Kali za Wana"};
        for(int i=0;i<values.length;i++){
            final String value=values[i];TextView chip=button(titles[i],()->{query=input.getText().toString().trim();filter=value;a.build("Discover");});
            chip.setTextSize(12);chip.setBackground(a.shape(filter.equals(value)?0xff9f2454:CARD,22));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,d(40));lp.rightMargin=d(8);chips.addView(chip,lp);
        }
        scroll.addView(chips);margin(body,scroll,12,12);
        status=label("",13,MUTED,false);margin(body,status,4,8);
        results=a.vertical();add(body,results,-2);load();
    }
    void leaveDiscover(){generation++;results=null;youtubeFeed.cancel();}
    private void load(){
        int ticket=++generation;String server=base();String q=query,f=filter;
        results.removeAllViews();shown.clear();
        status.setText("Loading music…");
        final LinearLayout target=results;
        network.execute(()->{
            ArrayList<Item> items=new ArrayList<>();String error=null;
            try{
                String url=server+"/v1/catalog?q="+URLEncoder.encode(q,"UTF-8")+"&filter="+URLEncoder.encode(f,"UTF-8");
                JSONObject data=new JSONObject(new String(fetch(url,1024*1024),"UTF-8"));
                JSONArray rows=data.getJSONArray("items");
                for(int i=0;i<Math.min(100,rows.length());i++){
                    JSONObject row=rows.getJSONObject(i);Item item=new Item();
                    item.id=row.getString("id");item.title=row.getString("title");item.artist=row.optString("artist","Unknown artist");
                    item.video="video".equals(row.optString("kind"));item.category=row.optString("category","");item.license=row.optString("license","");
                    item.duration=row.optLong("duration_ms");item.streamQuality=row.optString("stream_quality","Source quality");
                    item.stream=resolve(server,row.optString("stream_path"));item.cover=resolve(server,row.optString("cover_path"));
                    JSONArray formats=row.optJSONArray("formats");
                    if(formats!=null)for(int j=0;j<Math.min(12,formats.length());j++){
                        JSONObject fmt=formats.getJSONObject(j);Format opt=new Format();
                        opt.label=fmt.getString("label");opt.extension=fmt.getString("extension");opt.url=resolve(server,fmt.getString("path"));opt.bytes=fmt.optLong("bytes");
                        if("mp3".equals(opt.extension))opt.mime="audio/mpeg";else if("m4a".equals(opt.extension))opt.mime="audio/mp4";else if("mp4".equals(opt.extension))opt.mime="video/mp4";else continue;
                        if(opt.url!=null)item.formats.add(opt);
                    }
                    items.add(item);
                }
            }catch(Exception e){error="Music is temporarily unavailable. Check your internet connection and try again.";}
            final String failure=error;
            ui.post(()->{
                if(destroyed||ticket!=generation||target!=results||!target.isAttachedToWindow())return;
                if(failure!=null){status.setText(failure);margin(results,button("Retry",this::load),8,10);return;}
                shown.addAll(items);status.setText(items.size()+" "+(items.size()==1?"result":"results")+" • Catalog");
                render(items,q.isEmpty());
            });
        });
    }
    private static Uri resolve(String server,String path){
        // Only same-origin media paths from the catalog; no arbitrary URL resolver or proxy.
        if(path.isEmpty()||!path.startsWith("/media/")||path.contains("..")||path.contains("\\")||path.contains("?")||path.contains("#"))return null;
        return Uri.parse(server+path);
    }
    private static byte[] fetch(String address,int limit)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(15000);
        try{
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("Response too large");out.write(buf,0,n);}
                return out.toByteArray();
            }
        }finally{c.disconnect();}
    }
    private void render(ArrayList<Item> items,boolean featured){
        if(items.isEmpty()){add(results,label("No matching music or videos.",15,MUTED,false),60);return;}
        if(featured){
            Item item=items.get(0);FrameLayout hero=new FrameLayout(a);hero.setBackground(a.shape(0xff2e1028,22));hero.setClipToOutline(true);
            ImageView background=new ImageView(a);background.setScaleType(ImageView.ScaleType.CENTER_CROP);background.setAlpha(.55f);hero.addView(background,new FrameLayout.LayoutParams(-1,-1));
            View shade=new View(a);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xf0180718,0x30180718}));hero.addView(shade,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout content=a.vertical();a.pad(content,18,18,18,12);content.setGravity(Gravity.BOTTOM);
            add(content,label("FEATURED RELEASE",11,0xffffa2c7,true),26);TextView h=label(item.title,25,WHITE,true);h.setMaxLines(2);add(content,h,-2);add(content,label(item.artist,13,WHITE,false),28);
            if(item.stream!=null){TextView play=button("▶   Play now",()->a.openOnline(item,items));play.setBackground(a.shape(0xffad2257,21));content.addView(play,new LinearLayout.LayoutParams(d(135),d(44)));}
            hero.addView(content,new FrameLayout.LayoutParams(-1,-1));add(results,hero,195);loadImage(item,background);
        }
        add(results,section(featured?"Discover more":"Search results"),-2);
        for(Item item:items){
            LinearLayout row=a.horizontal();a.pad(row,10,10,8,10);row.setBackground(a.shape(CARD,16));
            ImageView img=new ImageView(a);img.setImageResource(R.drawable.ibounce_logo);img.setScaleType(ImageView.ScaleType.CENTER_CROP);img.setBackground(a.shape(0xff34152a,12));img.setClipToOutline(true);
            row.addView(img,new LinearLayout.LayoutParams(d(56),d(56)));loadImage(item,img);
            LinearLayout info=a.vertical();a.pad(info,12,0,3,0);TextView title=label(item.title,15,WHITE,true);title.setMaxLines(2);add(info,title,-2);
            TextView details=label(item.artist+" • "+(item.video?"Video":"Song"),12,MUTED,false);details.setMaxLines(2);add(info,details,-2);
            row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
            if(item.stream!=null){TextView play=button("▶",()->a.openOnline(item,items));play.setContentDescription("Stream "+item.title);row.addView(play,new LinearLayout.LayoutParams(d(44),d(46)));info.setOnClickListener(v->a.openOnline(item,items));}
            if(!item.formats.isEmpty()){TextView download=button("↓",()->chooseDownload(item));download.setTextColor(PINK);download.setContentDescription("Download "+item.title);row.addView(download,new LinearLayout.LayoutParams(d(44),d(46)));}
            margin(results,row,0,8);
        }
    }
    private void loadImage(Item item,ImageView view){
        if(item.art!=null){view.setImageBitmap(item.art);return;}if(item.cover==null)return;
        network.execute(()->{try{byte[] raw=fetch(item.cover.toString(),2*1024*1024);
            BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(raw,0,raw.length,bounds);
            BitmapFactory.Options opt=new BitmapFactory.Options();opt.inSampleSize=Math.max(1,Math.max(bounds.outWidth,bounds.outHeight)/750);
            Bitmap bitmap=BitmapFactory.decodeByteArray(raw,0,raw.length,opt);
            ui.post(()->{if(!destroyed&&bitmap!=null){item.art=bitmap;if(view.isAttachedToWindow())view.setImageBitmap(bitmap);}});
        }catch(Exception ignored){}});
    }
    void chooseDownload(Item item){
        if(item.formats.isEmpty()){a.toast("Download not available for this release");return;}
        String[] labels=new String[item.formats.size()];
        for(int i=0;i<labels.length;i++){Format f=item.formats.get(i);labels[i]=f.label+(f.bytes>0?"   •   "+size(f.bytes):"");}
        a.premiumSheet(item.title,"Choose format & quality • "+item.license,labels,i->requestDownload(item,item.formats.get(i)));
    }
    private static String size(long b){return String.format(Locale.US,"%.1f MB",b/1048576.0);}
    private void requestDownload(Item item,Format f){
        if(Build.VERSION.SDK_INT<=28&&a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED){
            pending=()->enqueue(item,f);a.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},STORAGE_REQUEST);return;
        }
        enqueue(item,f);
    }
    void permissionResult(int[] grants){Runnable action=pending;pending=null;if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED&&action!=null)action.run();else a.toast("Storage permission needed to save the file");}
    private void enqueue(Item item,Format f){
        try{
            String name=(item.artist+" - "+item.title).replaceAll("[^\\p{L}\\p{N} ._-]","_").trim();
            if(name.length()>110)name=name.substring(0,110);
            name=name+"-"+System.currentTimeMillis()+"."+f.extension;
            String folder="mp4".equals(f.extension)?Environment.DIRECTORY_MOVIES:Environment.DIRECTORY_MUSIC;
            DownloadManager.Request req=new DownloadManager.Request(f.url).setTitle(item.title).setDescription("iBOUNCE MUSIX • "+f.label).setMimeType(f.mime)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true).setAllowedOverRoaming(false).setDestinationInExternalPublicDir(folder,"iBOUNCE MUSIX/"+name);
            if(Build.VERSION.SDK_INT<=28)req.allowScanningByMediaScanner();
            long id=dm.enqueue(req);prefs.edit().putString("download_"+id,item.title+" • "+f.label).apply();
            a.toast("Download started");if(a.onDownloadsPage())refreshDownloads();
        }catch(Exception e){a.toast("Could not start download. Check storage and internet connection.");}
    }
    void downloads(LinearLayout body){
        generation++; results=null; youtubeFeed.cancel();
        LinearLayout header=a.horizontal();header.addView(label("Downloads",26,WHITE,true),new LinearLayout.LayoutParams(0,d(54),1));header.addView(button("Discover",()->a.build("Discover")));add(body,header,-2);
        add(body,label("Saved audio and video appear in your original offline library.",13,MUTED,false),48);
        LinearLayout actions=a.horizontal();actions.addView(button("Music library",()->{a.refreshDownloadedMedia();a.build("Music");}),new LinearLayout.LayoutParams(0,d(48),1));
        actions.addView(button("Videos",()->{a.refreshDownloadedMedia();a.build("Videos");}),new LinearLayout.LayoutParams(0,d(48),1));add(body,actions,-2);
        downloadResults=a.vertical();margin(body,downloadResults,14,0);refreshDownloads();
    }
    private void refreshDownloads(){
        if(downloadResults==null||!a.onDownloadsPage())return;
        downloadResults.removeAllViews();TreeSet<Long> ids=new TreeSet<>(Collections.reverseOrder());
        for(String key:prefs.getAll().keySet())if(key.startsWith("download_"))try{ids.add(Long.parseLong(key.substring(9)));}catch(Exception ignored){}
        if(ids.isEmpty()){add(downloadResults,label("No downloads yet. Discover music and tap ↓.",14,MUTED,false),60);return;}
        for(long id:ids){
            LinearLayout card=a.vertical();a.pad(card,14,12,14,12);card.setBackground(a.shape(CARD,16));
            String title=prefs.getString("download_"+id,"Download");add(card,label(title,14,WHITE,true),-2);
            String state="Unavailable";int progress=-1;int code=-1;
            try(Cursor c=dm.query(new DownloadManager.Query().setFilterById(id))){
                if(c!=null&&c.moveToFirst()){
                    code=c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));long sofar=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),total=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    if(code==DownloadManager.STATUS_SUCCESSFUL)state="Completed • "+size(sofar);
                    else if(code==DownloadManager.STATUS_FAILED)state="Failed • Try again from Discover";
                    else if(code==DownloadManager.STATUS_PAUSED)state="Waiting for connection";
                    else state="Downloading...";
                    if(total>0)progress=(int)Math.min(100,100.0*sofar/total);
                }
            }catch(Exception ignored){}
            TextView sub=label(state,12,MUTED,false);a.pad(sub,0,8,0,8);add(card,sub,-2);
            if(progress>=0&&code!=DownloadManager.STATUS_SUCCESSFUL&&code!=DownloadManager.STATUS_FAILED){ProgressBar bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgress(progress);add(card,bar,8);}
            if(code==DownloadManager.STATUS_PENDING||code==DownloadManager.STATUS_RUNNING||code==DownloadManager.STATUS_PAUSED)margin(card,button("Cancel download",()->{dm.remove(id);prefs.edit().remove("download_"+id).apply();refreshDownloads();}),10,0);
            if(code==DownloadManager.STATUS_FAILED||code==-1)margin(card,button("Clear entry",()->{prefs.edit().remove("download_"+id).apply();refreshDownloads();}),6,0);
            margin(downloadResults,card,0,8);
        }
    }
    private final Runnable poll=new Runnable(){public void run(){if(!registered)return;refreshDownloads();ui.postDelayed(this,1800);}};
    private final BroadcastReceiver completion=new BroadcastReceiver(){@Override public void onReceive(Context context,Intent intent){
        long id=intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID,-1);
        if(!prefs.contains("download_"+id))return;
        try(Cursor c=dm.query(new DownloadManager.Query().setFilterById(id))){
            if(c!=null&&c.moveToFirst()&&c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))==DownloadManager.STATUS_SUCCESSFUL){
                String local=c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
                if(local!=null&&"file".equals(Uri.parse(local).getScheme()))android.media.MediaScannerConnection.scanFile(a,new String[]{Uri.parse(local).getPath()},null,(path,uri)->ui.post(()->{if(!destroyed)a.refreshDownloadedMedia();}));
                else a.refreshDownloadedMedia();
            }
        }catch(Exception ignored){}
        refreshDownloads();
    }};
    void start(){if(registered)return;IntentFilter f=new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if(Build.VERSION.SDK_INT>=33)a.registerReceiver(completion,f,Context.RECEIVER_EXPORTED);else a.registerReceiver(completion,f);
        registered=true;ui.post(poll);a.refreshDownloadedMedia();}
    void stop(){if(registered){registered=false;a.unregisterReceiver(completion);}ui.removeCallbacks(poll);}
    void destroy(){destroyed=true;stop();youtubeFeed.destroy();network.shutdownNow();ui.removeCallbacksAndMessages(null);}
}
