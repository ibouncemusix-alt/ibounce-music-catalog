package com.ibouncemusix.ibmplayer;

import android.content.*;
import android.media.session.MediaController;
import android.media.session.MediaSession;

/** Notification button commands use the active Android MediaSession. */
public class PlaybackCommandReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){
        // The active session is registered by MainActivity.
        MediaSession.Token token=MainActivity.activeSessionToken;
        if(token==null || intent==null)return;
        MediaController.TransportControls controls=
            new MediaController(context,token).getTransportControls();
        String action=intent.getAction();
        if("pause".equals(action))controls.pause();
        else if("play".equals(action))controls.play();
        else if("previous".equals(action))controls.skipToPrevious();
        else if("next".equals(action))controls.skipToNext();
    }
}
