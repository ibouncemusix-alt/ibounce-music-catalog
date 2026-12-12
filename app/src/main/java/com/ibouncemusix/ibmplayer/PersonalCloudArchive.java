package com.ibouncemusix.ibmplayer;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** User-owned document provider archive. No storage server, cloud tokens or Drive API. */
final class PersonalCloudArchive {
    private PersonalCloudArchive(){}
    static final int MAX_TRACKS=1000;
    static final long MAX_TRACK=1024L*1024*1024, MAX_TOTAL=10L*1024*1024*1024;
    private static final String HEADER="ibounce-backup-v1.txt", COMPLETE="ibounce-complete-v1.txt", MAGIC="iBOUNCE MUSIX AUDIO BACKUP 1";
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static void report(DriveMusicBackup.Progress p,int n,int total,String name){MAIN.post(()->p.update(n,total,name));}
    private static void finish(Consumer<String> cb,String msg){MAIN.post(()->cb.accept(msg));}
    private static String name(ContentResolver cr,Uri uri)throws IOException{
        try(Cursor c=cr.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()&&!c.isNull(0)){String s=clean(c.getString(0));if(!s.isEmpty()&&mime(s)!=null)return s;}
        }catch(Exception ignored){}
        throw new IOException("Unsupported audio filename. Select a song with a supported audio extension.");
    }
    private static String clean(String s){
        if(s==null)return "";StringBuilder b=new StringBuilder();
        for(int i=0;i<s.length();i++){char ch=s.charAt(i);b.append(ch=='/'||ch=='\\'||ch==':'||Character.isISOControl(ch)?'_':ch);}
        String v=b.toString().trim();if(v.equals(".")||v.equals(".."))return "";
        if(v.length()>180){int dot=v.lastIndexOf('.');v=v.substring(0,Math.min(150,v.length()))+(dot>=0&&v.length()-dot<=12?v.substring(dot):"");}
        return v;
    }
    private static String mime(String s){
        int dot=s.lastIndexOf('.');if(dot<0)return null;
        String ext=s.substring(dot+1).toLowerCase(Locale.ROOT);
        if(!Arrays.asList("mp3","m4a","aac","wav","flac","ogg","opus","wma","amr","aiff","aif","mka","alac","mid","midi","3gp","caf","mp4","webm","oga","mp2","ape").contains(ext))return null;
        String m=MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if(m!=null&&m.startsWith("audio/"))return m;
        switch(ext){case "m4a":case "mp4":case "alac":return "audio/mp4";case "flac":return "audio/flac";case "wav":return "audio/wav";case "ogg":case "oga":return "audio/ogg";case "opus":return "audio/opus";case "aac":return "audio/aac";case "mp3":return "audio/mpeg";case "webm":return "audio/webm";case "3gp":return "audio/3gpp";case "mka":return "audio/x-matroska";case "wma":return "audio/x-ms-wma";case "amr":return "audio/amr";case "aiff":case "aif":return "audio/x-aiff";case "mid":case "midi":return "audio/midi";case "caf":return "audio/x-caf";case "ape":return "audio/x-ape";case "mp2":return "audio/mpeg";default:return null;}
    }
    private static InputStream required(InputStream in)throws IOException{if(in==null)throw new IOException("Cannot read selected file.");return in;}
    private static OutputStream required(OutputStream out)throws IOException{if(out==null)throw new IOException("Cannot write selected file.");return out;}
    private static void marker(ZipOutputStream zip,String key,String value)throws IOException{
        zip.putNextEntry(new ZipEntry(key));zip.write(value.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
    }
    private static String marker(ZipInputStream zip)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[64];int n;
        while((n=zip.read(b))!=-1){if(bytes.size()+n>128)throw new IOException("Invalid backup marker.");bytes.write(b,0,n);}
        zip.closeEntry();return bytes.toString("UTF-8");
    }
    private static long copy(InputStream in,OutputStream out,long limit)throws IOException{
        byte[] bytes=new byte[65536];long count=0;int n;
        while((n=in.read(bytes))!=-1){if(n>limit-count)throw new IOException("Backup size limit reached.");out.write(bytes,0,n);count+=n;}
        return count;
    }
    static void save(Context c,List<Uri> selected,Uri destination,Consumer<String> cb,DriveMusicBackup.Progress progress){
        Context app=c.getApplicationContext();List<Uri> songs=new ArrayList<>(new LinkedHashSet<>(selected));
        WORK.execute(()->{
            int completed=0;long bytes=0;
            try{
                if(songs.isEmpty()||songs.size()>MAX_TRACKS)throw new IOException("Select 1 to 1000 songs.");
                ContentResolver cr=app.getContentResolver();List<String> names=new ArrayList<>();
                for(Uri song:songs)names.add(name(cr,song));
                report(progress,0,songs.size(),"Creating backup");
                try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(required(cr.openOutputStream(destination,"w"))))){
                    // Audio is usually already compressed; stream without recompressing in memory.
                    zip.setLevel(Deflater.NO_COMPRESSION);
                    marker(zip,HEADER,MAGIC+"\n"+songs.size());
                    for(int i=0;i<songs.size();i++){
                        String n=names.get(i);zip.putNextEntry(new ZipEntry(String.format(Locale.ROOT,"tracks/%06d-%s",i+1,n)));
                        try(InputStream in=new BufferedInputStream(required(cr.openInputStream(songs.get(i))))){
                            long written=copy(in,zip,Math.min(MAX_TRACK,MAX_TOTAL-bytes));if(written==0)throw new IOException("Selected audio file is empty.");bytes+=written;
                        }
                        zip.closeEntry();completed++;report(progress,completed,songs.size(),n);
                    }
                    marker(zip,COMPLETE,MAGIC+"\n"+completed);
                }
                finish(cb,"Backup file saved: "+completed+" song(s). If you selected cloud storage, check your provider for completed sync.");
            }catch(Exception ex){finish(cb,"Backup incomplete: "+completed+" song(s) written. The selected archive may be incomplete. Retry with fewer songs or check storage and internet. No original music was removed.");}
        });
    }
    static void restore(Context c,Uri source,Consumer<String> cb,DriveMusicBackup.Progress progress){
        Context app=c.getApplicationContext();
        WORK.execute(()->{
            int completed=0,total=0;long bytes=0;ContentResolver cr=app.getContentResolver();
            try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(required(cr.openInputStream(source))))){
                ZipEntry e=zip.getNextEntry();if(e==null||!HEADER.equals(e.getName()))throw new IOException("Not an iBOUNCE backup.");
                String hdr=marker(zip);if(!hdr.startsWith(MAGIC+"\n"))throw new IOException("Not an iBOUNCE backup.");
                total=Integer.parseInt(hdr.substring(MAGIC.length()+1));if(total<1||total>MAX_TRACKS)throw new IOException("Unsupported number of songs.");
                report(progress,0,total,"Opening backup");
                for(int i=1;i<=total;i++){
                    e=zip.getNextEntry();String prefix=String.format(Locale.ROOT,"tracks/%06d-",i);
                    if(e==null||e.isDirectory()||!e.getName().startsWith(prefix))throw new IOException("Backup is incomplete or invalid.");
                    String n=e.getName().substring(prefix.length());String m=mime(n);
                    // Never use an archive path as a filesystem path; require a flat safe filename.
                    if(n.isEmpty()||!n.equals(clean(n))||m==null||e.getSize()>MAX_TRACK||e.getSize()>MAX_TOTAL-bytes)throw new IOException("Invalid song in backup.");
                    Uri dest=null;
                    try{
                        ContentValues values=new ContentValues();values.put(MediaStore.Audio.Media.DISPLAY_NAME,n);values.put(MediaStore.Audio.Media.MIME_TYPE,m);
                        if(Build.VERSION.SDK_INT>=29){values.put(MediaStore.Audio.Media.RELATIVE_PATH,"Music/iBOUNCE Restored/");values.put(MediaStore.Audio.Media.IS_PENDING,1);}
                        dest=cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,values);if(dest==null)throw new IOException("Cannot create restored song.");
                        try(OutputStream out=new BufferedOutputStream(required(cr.openOutputStream(dest)))){long count=copy(zip,out,Math.min(MAX_TRACK,MAX_TOTAL-bytes));if(count==0)throw new IOException("Empty track.");bytes+=count;out.flush();}
                        zip.closeEntry(); // CRC and entry termination checked before publishing.
                        if(Build.VERSION.SDK_INT>=29){ContentValues ready=new ContentValues();ready.put(MediaStore.Audio.Media.IS_PENDING,0);if(cr.update(dest,ready,null,null)<1)throw new IOException("Cannot publish restored song.");}
                    }catch(Exception ex){if(dest!=null)try{cr.delete(dest,null,null);}catch(Exception ignored){}throw ex;}
                    completed++;report(progress,completed,total,n);
                }
                e=zip.getNextEntry();if(e==null||!COMPLETE.equals(e.getName())||!(MAGIC+"\n"+total).equals(marker(zip))||zip.getNextEntry()!=null)throw new IOException("Missing completion marker.");
                finish(cb,"Restore complete: "+completed+" song(s) copied into your device music library. Original backup unchanged.");
            }catch(Exception ex){finish(cb,"Restore incomplete: "+completed+" of "+total+" song(s) restored. Select a complete iBOUNCE backup, check your connection and available device storage. Any successfully restored songs remain on your device.");}
        });
    }
}
