package com.ibouncemusix.ibmplayer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Offline, branded launch experience. No network calls or credentials. */
public final class SplashActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean launched = false;
    private final Runnable openHome = this::goHome;
    private int dp(float v){return (int)(getResources().getDisplayMetrics().density*v+0.5f);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(8,5,9));
        getWindow().setNavigationBarColor(Color.rgb(8,5,9));
        FrameLayout root=new FrameLayout(this);
        GradientDrawable background=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff070508,0xff1b0812,0xff09060b});
        root.setBackground(background);
        LinearLayout content=new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(22),dp(35),dp(22),dp(35));
        FrameLayout.LayoutParams center=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER);
        root.addView(content,center);
        ImageView logo=new ImageView(this);
        logo.setImageResource(R.drawable.ibounce_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        content.addView(logo,new LinearLayout.LayoutParams(dp(235),dp(235)));
        TextView name=new TextView(this);
        name.setText("iBOUNCE MUSIX");
        name.setTextColor(Color.WHITE);
        name.setTextSize(28);
        name.setGravity(Gravity.CENTER);
        name.setLetterSpacing(0.04f);
        name.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(-1,-2);
        titleLp.topMargin=dp(17);
        content.addView(name,titleLp);
        TextView slogan=new TextView(this);
        slogan.setText("AFRICAN SOUND. GLOBAL ENERGY.");
        slogan.setTextColor(0xffefadc4);
        slogan.setTextSize(10);
        slogan.setLetterSpacing(0.16f);
        slogan.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sloganLp=new LinearLayout.LayoutParams(-1,-2);
        sloganLp.topMargin=dp(13);
        content.addView(slogan,sloganLp);
        TextView bottom=new TextView(this);
        bottom.setText("DISCOVER  •  LISTEN  •  BOUNCE");
        bottom.setTextColor(0xff987a88);
        bottom.setTextSize(10);
        bottom.setLetterSpacing(0.13f);
        bottom.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams bottomLp=new FrameLayout.LayoutParams(-1,dp(60),Gravity.BOTTOM);
        bottomLp.bottomMargin=dp(24);
        root.addView(bottom,bottomLp);
        setContentView(root);
        logo.setAlpha(0f);logo.setScaleX(.86f);logo.setScaleY(.86f);
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(850)
                .setInterpolator(new AccelerateDecelerateInterpolator()).start();
        name.setAlpha(0f);name.setTranslationY(dp(14));
        name.animate().alpha(1f).translationY(0).setStartDelay(300).setDuration(650).start();
        slogan.setAlpha(0f);slogan.animate().alpha(1f).setStartDelay(550).setDuration(600).start();
        bottom.setAlpha(0f);bottom.animate().alpha(1f).setStartDelay(850).setDuration(600).start();
        // Keep launch short and never depend on internet connectivity.
        handler.postDelayed(openHome,2100);
        root.setOnClickListener(v->goHome()); // Optional tap to skip
    }
    private void goHome(){
        if(launched || isFinishing())return;
        launched=true;
        handler.removeCallbacks(openHome);
        if(AccountActivity.hasAccount(this)||AccountActivity.guestChosen(this)) startActivity(new Intent(this,MainActivity.class));
        else startActivity(new Intent(this,AccountActivity.class).putExtra("welcome",true));
        overridePendingTransition(android.R.anim.fade_in,android.R.anim.fade_out);
        finish();
    }
    @Override protected void onDestroy(){handler.removeCallbacks(openHome);super.onDestroy();}
}
