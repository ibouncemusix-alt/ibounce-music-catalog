package com.ibouncemusix.ibmplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.*;
import java.util.ArrayList;

/** Premium, user-directed Storage Access Framework backup. No Drive passwords or cloud API keys. */
public class CloudBackupActivity extends Activity {
    private static final int PICK_SONGS=571, PICK_DEST=572, PICK_RESTORE=573, SAVE_ARCHIVE=574, OPEN_ARCHIVE=575;
    private boolean folderMode=false;
    private final ArrayList<Uri> selected=new ArrayList<>();
    private LinearLayout root, content;
    private TextView status, percent, current, heroIcon, backupButton, restoreButton;
    private ProgressBar progress;
    private boolean busy=false;
    private int pink=Color.rgb(241,75,132), white=Color.WHITE;
    private int dp(float x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    private GradientDrawable gradient(){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff320d25,0xff130b17,0xff08090f});g.setCornerRadius(dp(28));return g;}
    private TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    private void add(LinearLayout p,View v,int height,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,height<0?height:dp(height));lp.topMargin=dp(top);p.addView(v,lp);}
    private TextView action(String title,boolean primary,Runnable run){TextView b=text(title,16,white,true);b.setGravity(Gravity.CENTER);b.setBackground(shape(primary?0xff940b43:0xff28202d,18));b.setOnClickListener(v->{if(!busy){b.animate().scaleX(.96f).scaleY(.96f).setDuration(90).withEndAction(()->{b.animate().scaleX(1f).scaleY(1f).setDuration(180).start();run.run();}).start();}});return b;}
    @Override public void onCreate(Bundle b){super.onCreate(b);if(b!=null){folderMode=b.getBoolean("folderMode");ArrayList<Uri> saved=b.getParcelableArrayList("selected");if(saved!=null)selected.addAll(saved);}getWindow().setStatusBarColor(0xff0c0910);getWindow().setNavigationBarColor(0xff0c0910);draw();}
    private void draw(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(0xff0b0910);setContentView(scroll);
        root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(22),dp(20),dp(22),dp(28));scroll.addView(root);
        TextView back=text("‹   CLOUD BACKUP STUDIO",14,0xffe5c4d3,true);add(root,back,42,0);back.setOnClickListener(v->onBackPressed());
        LinearLayout hero=new LinearLayout(this);hero.setGravity(Gravity.CENTER);hero.setOrientation(1);hero.setPadding(dp(22),dp(25),dp(22),dp(25));hero.setBackground(gradient());add(root,hero,-2,15);
        heroIcon=text("☁",74,pink,true);heroIcon.setGravity(Gravity.CENTER);add(hero,heroIcon,94,0);
        TextView title=text("YOUR MUSIC. ALWAYS.",24,white,true);title.setGravity(Gravity.CENTER);add(hero,title,-2,10);
        TextView sub=text("Your songs, in your own cloud storage",13,0xffd7b9c8,false);sub.setGravity(Gravity.CENTER);add(hero,sub,-2,9);
        heroIcon.animate().translationY(-dp(8)).alpha(.76f).setDuration(1700).setInterpolator(new AccelerateDecelerateInterpolator()).withEndAction(()->floatCloud()).start();
        content=new LinearLayout(this);content.setOrientation(1);add(root,content,-2,18);
        TextView info=text("PRIVATE • YOUR STORAGE • YOUR CONTROL",11,0xffe89dbb,true);add(content,info,30,0);
        backupButton=action("↑   Back up my songs",true,()->pickSongs(false));add(content,backupButton,62,12);
        restoreButton=action("↓   Restore my songs",false,this::pickArchive);add(content,restoreButton,62,12);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(18),dp(18),dp(18),dp(18));panel.setBackground(shape(0xff1a1420,22));add(content,panel,-2,24);
        status=text("READY TO PROTECT YOUR MUSIC",13,0xfff6b5d0,true);add(panel,status,26,0);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(pink));progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff473241));add(panel,progress,9,14);
        percent=text("0%",27,white,true);add(panel,percent,40,10);
        current=text("Choose songs, then select where to save your backup file.",13,0xffc7b6c1,false);add(panel,current,-2,4);
        TextView note=text("Save a ZIP archive to your own Google Drive, another compatible cloud provider, or local storage. Nothing is sent to iBOUNCE servers. Cloud availability and sync depend on your provider. Up to 1,000 songs, 1 GB per song and 10 GB per archive. Keep this screen open during transfer.",12,0xffaaa0ad,false);add(content,note,-2,23);
        TextView legacy=text("Individual file transfers",14,0xffe5c4d3,true);add(content,legacy,36,16);
        add(content,action("Copy songs to a folder",false,()->pickSongs(true)),52,6);
        add(content,action("Restore from a folder",false,this::pickRestore),52,10);
        content.setAlpha(0);content.setTranslationY(dp(25));content.animate().alpha(1).translationY(0).setDuration(650).setInterpolator(new AccelerateDecelerateInterpolator()).start();
    }
    private void floatCloud(){if(isFinishing()||isDestroyed())return;heroIcon.animate().translationY(dp(6)).alpha(1f).setDuration(1800).setInterpolator(new AccelerateDecelerateInterpolator()).withEndAction(()->{if(!isFinishing()&&!isDestroyed())heroIcon.animate().translationY(-dp(8)).alpha(.76f).setDuration(1800).setInterpolator(new AccelerateDecelerateInterpolator()).withEndAction(this::floatCloud).start();}).start();}
    private void pickSongs(boolean folder){folderMode=folder;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("audio/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,PICK_SONGS);}
    private void pickArchive(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,OPEN_ARCHIVE);}
    private void saveArchive(){Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("application/zip");i.addCategory(Intent.CATEGORY_OPENABLE);String stamp=new java.text.SimpleDateFormat("yyyyMMdd-HHmm",java.util.Locale.US).format(new java.util.Date());i.putExtra(Intent.EXTRA_TITLE,"iBOUNCE-Music-"+stamp+".zip");startActivityForResult(i,SAVE_ARCHIVE);}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putParcelableArrayList("selected",selected);out.putBoolean("folderMode",folderMode);}
    private void pickRestore(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);startActivityForResult(i,PICK_RESTORE);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null)return;
        if(request==PICK_SONGS){selected.clear();if(data.getClipData()!=null){for(int n=0;n<data.getClipData().getItemCount();n++)selected.add(data.getClipData().getItemAt(n).getUri());}else if(data.getData()!=null)selected.add(data.getData());if(!selected.isEmpty()){if(folderMode){current.setText(selected.size()+" songs selected. Choose your destination folder.");startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),PICK_DEST);}else if(selected.size()>PersonalCloudArchive.MAX_TRACKS){current.setText("Select up to 1,000 songs per backup.");}else{current.setText(selected.size()+" songs selected. Choose where to save your archive.");saveArchive();}}}
        else if(request==PICK_DEST&&data.getData()!=null){Uri tree=data.getData();startTransfer("BACKING UP",()->DriveMusicBackup.backup(this,new ArrayList<>(selected),tree,this::complete,this::update));}
        else if(request==SAVE_ARCHIVE&&data.getData()!=null&&!selected.isEmpty()){Uri uri=data.getData();startTransfer("SAVING BACKUP",()->PersonalCloudArchive.save(this,new ArrayList<>(selected),uri,this::complete,this::update));}
        else if(request==OPEN_ARCHIVE&&data.getData()!=null){Uri uri=data.getData();startTransfer("RESTORING BACKUP",()->PersonalCloudArchive.restore(this,uri,this::complete,this::update));}
        else if(request==PICK_RESTORE&&data.getData()!=null){Uri tree=data.getData();startTransfer("RESTORING",()->DriveMusicBackup.restore(this,tree,this::complete,this::update));}
    }
    private void startTransfer(String label,Runnable run){busy=true;status.setText(label+" YOUR MUSIC");percent.setText("0%");progress.setProgress(0);current.setText("Preparing transfer…");backupButton.setAlpha(.5f);restoreButton.setAlpha(.5f);run.run();}
    private void update(int completed,int total,String filename){if(isDestroyed()||isFinishing())return;int p=total==0?100:(int)(100L*completed/total);progress.setProgress(p);percent.setText(p+"%");current.setText(completed+" of "+total+" files • "+filename);}
    private void complete(String result){if(isDestroyed()||isFinishing())return;busy=false;backupButton.setAlpha(1);restoreButton.setAlpha(1);status.setText((result.contains("could not")||result.toLowerCase(java.util.Locale.ROOT).contains("incomplete"))?"TRANSFER INTERRUPTED":"TRANSFER FINISHED");current.setText(result);new AlertDialog.Builder(this).setTitle("iBOUNCE Cloud Backup").setMessage(result).setPositiveButton("OK",(d,w)->{}).show();}
    @Override public void onBackPressed(){if(busy){new AlertDialog.Builder(this).setTitle("Transfer in progress").setMessage("Please keep this screen open until the transfer finishes.").setPositiveButton("OK",null).show();}else super.onBackPressed();}
}
