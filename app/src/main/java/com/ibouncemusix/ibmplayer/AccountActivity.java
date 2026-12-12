package com.ibouncemusix.ibmplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import androidx.credentials.*;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.*;

/** Central app identity; no passwords collected, no custom token storage. */
public final class AccountActivity extends Activity {
    static final String PREF="ibounce_account_v107";
    private final int dark=0xff100b12,pink=0xfff31670,white=0xfffaf4f8,muted=0xffbfaeba;
    private FirebaseAuth auth;
    private CredentialManager credentials;
    private CancellationSignal signal;
    private boolean busy,welcome,artist,dead;
    private String message="";
    private LinearLayout content;
    static boolean hasAccount(Context c){try{return FirebaseAuth.getInstance().getCurrentUser()!=null;}catch(Exception e){return false;}}
    static boolean guestChosen(Context c){return c.getSharedPreferences(PREF,MODE_PRIVATE).getBoolean("guest",false);}
    private void chooseGuest(boolean value){getSharedPreferences(PREF,MODE_PRIVATE).edit().putBoolean("guest",value).apply();}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int rad){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(rad));return g;}
    private TextView txt(String text,int sp,int color,boolean bold){TextView t=new TextView(this);t.setText(text);t.setTextSize(sp);t.setTextColor(color);t.setGravity(Gravity.CENTER);if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));return t;}
    private void gap(int h){content.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
    private void button(String label,int background,int color,Runnable action){
        TextView t=txt(label,16,color,true);t.setMinHeight(dp(54));t.setPadding(dp(16),dp(12),dp(16),dp(12));t.setBackground(bg(background,16));t.setFocusable(true);t.setClickable(true);t.setEnabled(!busy);t.setAlpha(busy?.55f:1f);t.setOnClickListener(v->{if(!busy)action.run();});content.addView(t,new LinearLayout.LayoutParams(-1,-2));gap(12);
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);
        welcome=getIntent().getBooleanExtra("welcome",false);artist=getIntent().getBooleanExtra("artist",false);
        getWindow().setStatusBarColor(dark);getWindow().setNavigationBarColor(dark);
        try{auth=FirebaseAuth.getInstance();credentials=CredentialManager.create(this);}catch(Exception e){message="Google sign-in is temporarily unavailable.";}
        if(auth!=null&&auth.getCurrentUser()!=null&&(welcome||artist)){continueAfterSignIn();return;}
        render();
    }
    private void render(){if(dead||isFinishing())return;
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff090609,0xff220d1a,0xff0d0910}));scroll.setFitsSystemWindows(true);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setGravity(Gravity.CENTER_HORIZONTAL|Gravity.CENTER_VERTICAL);content.setPadding(dp(26),dp(32),dp(26),dp(32));scroll.addView(content,new ScrollView.LayoutParams(-1,-2));setContentView(scroll);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ibounce_logo);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);content.addView(logo,new LinearLayout.LayoutParams(dp(126),dp(126)));gap(10);
        content.addView(txt("iBOUNCE MUSIX",26,white,true));gap(10);FirebaseUser user=auth==null?null:auth.getCurrentUser();
        if(user==null){
            content.addView(txt(artist?"Sign in to Artist Studio":"Your music. Your account.",23,white,true));gap(12);
            content.addView(txt(artist?"Use your Google account to enter Studio. You will then authorize your own channel.":"One account for your iBOUNCE experience. Sign in securely with Google, or keep listening without an account.",14,muted,false));gap(28);
            button(busy?"Signing in…":"Sign in with Google",0xfffafafa,0xff252525,this::signIn);
            if(!artist)button(welcome?"Continue as guest":"Continue without signing in",0xff342131,white,this::guest);
            else button("Back",0xff342131,white,this::finish);
        }else{
            content.addView(txt("My Account",23,white,true));gap(16);
            String name=user.getDisplayName();content.addView(txt(name==null||name.isEmpty()?"Google account":name,20,white,true));
            if(user.getEmail()!=null){gap(6);content.addView(txt(user.getEmail(),14,muted,false));}
            gap(10);content.addView(txt("Signed in with Google",13,pink,true));gap(24);
            button("Continue to iBOUNCE MUSIX",pink,white,this::continueHome);
            button("Sign out",0xff342131,white,this::signOut);
            button("Delete iBOUNCE account",0xff342131,white,this::askDelete);
            content.addView(txt("Signing out does not remove your device's music. Cloud backup and artist channel permissions are managed separately.",13,muted,false));
        }
        if(!message.isEmpty()){gap(12);content.addView(txt(message,14,pink,false));}
    }
    private void signIn(){
        if(busy||auth==null||credentials==null){message="Google sign-in is not available right now.";render();return;}
        int clientId=getResources().getIdentifier("default_web_client_id","string",getPackageName());
        if(clientId==0||getString(clientId).isEmpty()){message="Google sign-in is not available right now. Please try again later.";render();return;}
        busy=true;message="";render();
        try{
            GetGoogleIdOption option=new GetGoogleIdOption.Builder().setServerClientId(getString(clientId)).setFilterByAuthorizedAccounts(false).setAutoSelectEnabled(false).build();
            GetCredentialRequest request=new GetCredentialRequest.Builder().addCredentialOption(option).build();
            signal=new CancellationSignal();
            credentials.getCredentialAsync(this,request,signal,androidx.core.content.ContextCompat.getMainExecutor(this),new CredentialManagerCallback<GetCredentialResponse,GetCredentialException>(){
                @Override public void onResult(GetCredentialResponse response){if(dead)return;handleCredential(response.getCredential());}
                @Override public void onError(GetCredentialException e){if(dead)return;busy=false;message=e instanceof GetCredentialCancellationException?"Sign-in cancelled.":"Google sign-in couldn't complete. Check your connection and try again.";render();}
            });
        }catch(Exception e){busy=false;message="Google sign-in couldn't start. Please try again.";render();}
    }
    private void handleCredential(Credential credential){
        try{
            if(!(credential instanceof CustomCredential)||!GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType()))throw new IllegalArgumentException();
            GoogleIdTokenCredential google=GoogleIdTokenCredential.createFrom(credential.getData());
            AuthCredential firebase=GoogleAuthProvider.getCredential(google.getIdToken(),null);
            auth.signInWithCredential(firebase).addOnCompleteListener(androidx.core.content.ContextCompat.getMainExecutor(this),task->{if(dead)return;busy=false;if(task.isSuccessful()&&auth.getCurrentUser()!=null){chooseGuest(false);message="";continueAfterSignIn();}else{message="Could not sign in. Please check your connection and try again.";render();}});
        }catch(Exception e){busy=false;message="Google sign-in couldn't complete. Please try again.";render();}
    }
    private void continueAfterSignIn(){
        if(artist){startActivity(new Intent(this,ArtistStudioActivity.class));finish();}
        else if(welcome)continueHome();
        else render();
    }
    private void guest(){chooseGuest(true);continueHome();}
    private void continueHome(){if(welcome)startActivity(new Intent(this,MainActivity.class));finish();}
    private void signOut(){if(auth!=null)auth.signOut();chooseGuest(true);message="Signed out. Your local library is still available.";clearCredentialState();render();}
    private void clearCredentialState(){
        if(credentials==null)return;
        try{credentials.clearCredentialStateAsync(new ClearCredentialStateRequest(),null,androidx.core.content.ContextCompat.getMainExecutor(this),new CredentialManagerCallback<Void,ClearCredentialException>(){
            @Override public void onResult(Void unused){}
            @Override public void onError(ClearCredentialException e){}
        });}catch(Exception ignored){}
    }
    private void askDelete(){
        new AlertDialog.Builder(this).setTitle("Delete your iBOUNCE account?")
          .setMessage("This removes your Firebase sign-in account. It does not delete your Google account or music files on this device. Artist channel access and Drive files are managed separately.")
          .setNegativeButton("Cancel",null).setPositiveButton("Delete account",(d,w)->deleteAccount()).show();
    }
    private void deleteAccount(){
        FirebaseUser user=auth==null?null:auth.getCurrentUser();if(user==null)return;
        busy=true;message="";render();user.delete().addOnCompleteListener(androidx.core.content.ContextCompat.getMainExecutor(this),task->{if(dead)return;busy=false;if(task.isSuccessful()){auth.signOut();chooseGuest(true);clearCredentialState();message="iBOUNCE sign-in account deleted.";}else{message="Account deletion couldn't complete. Sign out, sign in again, then retry.";}render();});
    }
    @Override public void onBackPressed(){if(busy)return;super.onBackPressed();}
    @Override protected void onDestroy(){dead=true;if(signal!=null)signal.cancel();super.onDestroy();}
}
