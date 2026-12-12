package com.ibouncemusix.ibmplayer;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import java.io.*;
import java.nio.ByteBuffer;

/** Local, offline ringtone segment exporter. No network access. */
public final class RingtoneCutter {
    private RingtoneCutter() {}
    /** MP3 frame-aligned export, or AAC-in-M4A export. Returns the file's MIME type. */
    public static String export(Context context, Uri source, long startMs, long endMs, File output) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(context,source,null);
            int audio=-1; MediaFormat format=null;
            for(int i=0;i<extractor.getTrackCount();i++) {
                MediaFormat f=extractor.getTrackFormat(i);
                String mime=f.getString(MediaFormat.KEY_MIME);
                if(mime!=null && mime.startsWith("audio/")){audio=i;format=f;break;}
            }
            if(audio<0)throw new IOException("No audio track found");
            String mime=format.getString(MediaFormat.KEY_MIME);
            if("audio/mpeg".equals(mime)) {
                // MediaExtractor gives complete MP3 frames. Reassemble them without re-encoding.
                // Some MP3 files use bit reservoirs; a short initial glitch may occur.
                extractor.selectTrack(audio);
                extractor.seekTo(startMs*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                ByteBuffer buffer=ByteBuffer.allocate(1024*1024);
                long first=-1;int count=0;
                try(OutputStream out=new BufferedOutputStream(new FileOutputStream(output))){
                    while(true){
                        buffer.clear();int n=extractor.readSampleData(buffer,0);
                        if(n<0)break;
                        long time=extractor.getSampleTime();
                        if(time>=endMs*1000)break;
                        if(time>=startMs*1000){
                            if(first<0)first=time;
                            byte[] chunk=new byte[n];buffer.position(0);buffer.get(chunk);out.write(chunk);count++;
                        }
                        if(!extractor.advance())break;
                    }
                }
                if(count==0)throw new IOException("No audio frames in selected range");
                return "audio/mpeg";
            }
            if(!"audio/mp4a-latm".equals(mime))throw new IOException("This format cannot be trimmed yet. Try MP3 or AAC/M4A.");
            extractor.selectTrack(audio);
            extractor.seekTo(startMs*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            MediaMuxer muxer=new MediaMuxer(output.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            boolean started=false;int count=0;
            try{
                int track=muxer.addTrack(format);muxer.start();started=true;
                ByteBuffer buffer=ByteBuffer.allocate(1024*1024);
                android.media.MediaCodec.BufferInfo info=new android.media.MediaCodec.BufferInfo();
                while(true){
                    buffer.clear();int n=extractor.readSampleData(buffer,0);
                    if(n<0)break;
                    long time=extractor.getSampleTime();
                    if(time>=endMs*1000)break;
                    if(time>=startMs*1000){
                        info.set(0,n,time-startMs*1000,extractor.getSampleFlags());
                        muxer.writeSampleData(track,buffer,info);count++;
                    }
                    if(!extractor.advance())break;
                }
            }finally{if(started)muxer.stop();muxer.release();}
            if(count==0)throw new IOException("No audio samples in selected range");
            return "audio/mp4";
        }catch(Exception ex){if(output.exists())output.delete();throw ex;}
        finally{extractor.release();}
    }
}
