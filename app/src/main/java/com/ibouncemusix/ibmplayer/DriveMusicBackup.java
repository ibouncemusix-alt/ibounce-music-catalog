package com.ibouncemusix.ibmplayer;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** User-directed Storage Access Framework backup; no Google password, server, or broad Drive scope. */
public final class DriveMusicBackup {
    private DriveMusicBackup() {}
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static void done(Consumer<String> callback,String msg){MAIN.post(()->callback.accept(msg));}
    private static String name(Context c,Uri uri){
        try(Cursor cur=c.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cur!=null && cur.moveToFirst())return cur.getString(0);
        }catch(Exception ignored){}
        return "song_"+System.currentTimeMillis()+".mp3";
    }
    private static void copy(InputStream in,OutputStream out)throws Exception{
        if(in==null||out==null)throw new java.io.IOException("Unable to open music file");
        try(InputStream source=in;OutputStream target=out){byte[] b=new byte[65536];int n;while((n=source.read(b))!=-1)target.write(b,0,n);target.flush();}
    }
    public interface Progress { void update(int completed,int total,String filename); }
    private static void progress(Progress callback,int completed,int total,String filename){
        if(callback!=null)MAIN.post(()->callback.update(completed,total,filename));
    }
    public static void backup(Context c,List<Uri> songs,Uri tree,Consumer<String> callback){
        backup(c,songs,tree,callback,null);
    }
    public static void backup(Context c,List<Uri> songs,Uri tree,Consumer<String> callback,Progress progressCallback){
        IO.execute(()->{
            int ok=0,fail=0;
            try{
                String parent=DocumentsContract.getTreeDocumentId(tree);
                Uri dir=DocumentsContract.buildDocumentUriUsingTree(tree,parent);
                int completed=0;progress(progressCallback,0,songs.size(),"Preparing your music");
                for(Uri song:songs){
                    try{
                        String filename=name(c,song).replace('/','_');
                        String mime=c.getContentResolver().getType(song);
                        if(mime==null||!mime.startsWith("audio/"))mime="audio/mpeg";
                        Uri destination=DocumentsContract.createDocument(c.getContentResolver(),dir,mime,filename);
                        if(destination==null)throw new java.io.IOException("Destination unavailable");
                        copy(c.getContentResolver().openInputStream(song),c.getContentResolver().openOutputStream(destination));ok++;
                    }catch(Exception e){fail++;}
                    completed++;progress(progressCallback,completed,songs.size(),name(c,song));
                }
                done(callback,"Backup complete: "+ok+" song(s) copied; "+fail+" failed. Check your selected Drive folder and sync status.");
            }catch(Exception e){done(callback,"Backup could not start: "+e.getMessage());}
        });
    }
    public static void restore(Context c,Uri tree,Consumer<String> callback){
        restore(c,tree,callback,null);
    }
    public static void restore(Context c,Uri tree,Consumer<String> callback,Progress progressCallback){
        IO.execute(()->{
            int ok=0,fail=0;
            try{
                String parent=DocumentsContract.getTreeDocumentId(tree);
                Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent);
                List<Uri> files=new ArrayList<>();
                try(Cursor cur=c.getContentResolver().query(children,new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_MIME_TYPE},null,null,null)){
                    if(cur!=null)while(cur.moveToNext()){
                        String mime=cur.getString(1);
                        if(mime!=null&&mime.startsWith("audio/"))files.add(DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0)));
                    }
                }
                int completed=0;progress(progressCallback,0,files.size(),"Preparing restore");
                for(Uri source:files){
                    Uri dest=null;
                    try{
                        String filename=name(c,source).replace('/','_');
                        ContentValues v=new ContentValues();v.put(MediaStore.Audio.Media.DISPLAY_NAME,filename);
                        v.put(MediaStore.Audio.Media.MIME_TYPE,"audio/mpeg");
                        if(Build.VERSION.SDK_INT>=29){v.put(MediaStore.Audio.Media.RELATIVE_PATH,"Music/iBOUNCE Restored/");v.put(MediaStore.Audio.Media.IS_PENDING,1);}
                        dest=c.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,v);
                        if(dest==null)throw new java.io.IOException("Cannot create local file");
                        copy(c.getContentResolver().openInputStream(source),c.getContentResolver().openOutputStream(dest));
                        if(Build.VERSION.SDK_INT>=29){ContentValues ready=new ContentValues();ready.put(MediaStore.Audio.Media.IS_PENDING,0);c.getContentResolver().update(dest,ready,null,null);}
                        ok++;
                    }catch(Exception e){fail++;if(dest!=null)c.getContentResolver().delete(dest,null,null);}
                    completed++;progress(progressCallback,completed,files.size(),name(c,source));
                }
                done(callback,"Restore complete: "+ok+" song(s) restored to Music/iBOUNCE Restored; "+fail+" failed.");
            }catch(Exception e){done(callback,"Restore could not start: "+e.getMessage());}
        });
    }
}
