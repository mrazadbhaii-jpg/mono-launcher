package com.pixelnest.monolauncher;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** v15 Nothing lock screen: ONLY the dot clock. No Mono PIN/login.
 * Swipe up -> phone original system password/PIN/fingerprint. */
public class LockActivity extends Activity {
    public static boolean showing = false;
    SharedPreferences prefs;
    Handler handler = new Handler(Looper.getMainLooper());
    DotClock clock; TextView ampm;
    boolean preview = false;
    Runnable tick;

    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    int accent(){int a=prefs.getInt("accent",0);return a!=0?a:Color.rgb(255,45,32);}
    boolean nothingText(){return prefs.getBoolean("nothingLanguage",true)&&prefs.getBoolean("lockNothingText",true);}
    GradientDrawable box(int fill,int stroke,int r){GradientDrawable g=new GradientDrawable();g.setColor(fill);g.setCornerRadius(dp(r));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    TextView tv(String s,float size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(nothingText()?s.toUpperCase(Locale.ENGLISH):s);
        t.setTextSize(size);t.setTextColor(color);t.setTypeface(bold?Typeface.create(Typeface.MONOSPACE, Typeface.BOLD):Typeface.MONOSPACE);
        if(nothingText())t.setLetterSpacing(0.22f);return t;
    }

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("mono",MODE_PRIVATE);
        preview=getIntent()!=null&&getIntent().getBooleanExtra("preview",false);
        try{setShowWhenLocked(true);setTurnScreenOn(true);}catch(Exception ignored){}
        getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        showLockUi();
    }
    @Override protected void onResume(){
        super.onResume();showing=true;
        if(!preview){
            KeyguardManager km=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
            if(km!=null&&!km.isKeyguardLocked()&&!km.isDeviceLocked()){finish();return;}
        }
        startTick();
    }
    @Override protected void onPause(){super.onPause();showing=false;if(tick!=null)handler.removeCallbacks(tick);}
    @Override protected void onDestroy(){showing=false;if(tick!=null)handler.removeCallbacks(tick);super.onDestroy();}
    @Override public void onBackPressed(){ if(preview)finish(); }

    void startTick(){
        if(tick!=null)handler.removeCallbacks(tick);
        tick=new Runnable(){public void run(){update();handler.postDelayed(this,20000);}}; // battery: minute clock
        handler.post(tick);
    }
    void update(){
        Date now=new Date();
        if(clock!=null)clock.setTime(new SimpleDateFormat("h:mm",Locale.ENGLISH).format(now));
        if(ampm!=null)ampm.setText(new SimpleDateFormat("a",Locale.ENGLISH).format(now).toUpperCase(Locale.ENGLISH)+"  ●");
    }
    void showLockUi(){
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);root.setPadding(dp(24),dp(64),dp(24),dp(36));
        root.setBackgroundColor(Color.BLACK);
        clock=new DotClock();LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin=dp(52);clp.leftMargin=dp(4);clp.rightMargin=dp(4);clock.setLayoutParams(clp);root.addView(clock);
        ampm=tv("",16,accent(),true);ampm.setGravity(Gravity.CENTER);root.addView(ampm);
        root.addView(new View(this),new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));
        TextView unlock=tv("↑  Swipe up",15,Color.WHITE,true);unlock.setGravity(Gravity.CENTER);
        unlock.setPadding(dp(28),dp(16),dp(28),dp(16));unlock.setBackground(box(Color.rgb(22,22,22),Color.rgb(52,52,52),30));
        unlock.setOnClickListener(v->unlockStep());root.addView(unlock);
        final float[] sy={-1};
        root.setOnTouchListener((v,e)->{
            if(e.getAction()==android.view.MotionEvent.ACTION_DOWN)sy[0]=e.getRawY();
            else if(e.getAction()==android.view.MotionEvent.ACTION_MOVE&&sy[0]>=0&&sy[0]-e.getRawY()>dp(80)){unlockStep();return true;}
            return false;
        });
        setContentView(root);update();
    }
    void unlockStep(){ dismissToSystem(); } // v15: original password directly
    void dismissToSystem(){
        if(preview){finish();return;}
        try{
            KeyguardManager km=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
            if(km!=null)km.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback(){
                @Override public void onDismissSucceeded(){finish();}
                @Override public void onDismissCancelled(){}
                @Override public void onDismissError(){finish();}
            }); else finish();
        }catch(Exception e){finish();}
    }
    class DotClock extends View{
        String text="12:00";Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        DotClock(){super(LockActivity.this);}
        void setTime(String t){if(!t.equals(text)){text=t;requestLayout();invalidate();}}
        String[] pattern(char ch){
            switch(ch){
                case '0':return new String[]{"01110","10001","10011","10101","11001","10001","01110"};
                case '1':return new String[]{"00100","01100","00100","00100","00100","00100","01110"};
                case '2':return new String[]{"01110","10001","00001","00010","00100","01000","11111"};
                case '3':return new String[]{"01110","10001","00001","00110","00001","10001","01110"};
                case '4':return new String[]{"00010","00110","01010","10010","11111","00010","00010"};
                case '5':return new String[]{"11111","10000","11110","00001","00001","10001","01110"};
                case '6':return new String[]{"00110","01000","10000","11110","10001","10001","01110"};
                case '7':return new String[]{"11111","00001","00010","00100","01000","01000","01000"};
                case '8':return new String[]{"01110","10001","10001","01110","10001","10001","01110"};
                case '9':return new String[]{"01110","10001","10001","01111","00001","00010","01100"};
                case ':':return new String[]{"00000","00100","00100","00000","00100","00100","00000"};
                default:return new String[]{"00000","00000","00000","00000","00000","00000","00000"};
            }
        }
        protected void onMeasure(int wSpec,int hSpec){
            int w=MeasureSpec.getSize(wSpec);int cols=text.length()*6-1;
            setMeasuredDimension(w,Math.round(w/Math.max(1,cols)*7));
        }
        protected void onDraw(Canvas c){
            int cols=text.length()*6-1;float sp=getWidth()/Math.max(1f,cols);
            for(int i=0;i<text.length();i++){String[] pat=pattern(text.charAt(i));
                for(int row=0;row<7;row++)for(int col=0;col<5;col++){
                    boolean lit=pat[row].charAt(col)=='1';
                    p.setColor(lit?(text.charAt(i)==':'?accent():Color.WHITE):Color.rgb(34,34,34));
                    c.drawCircle((i*6+col)*sp+sp/2f,row*sp+sp/2f,lit?sp*0.38f:sp*0.13f,p);
                }}
        }
    }
}
