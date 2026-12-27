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
import android.widget.FrameLayout;
import android.widget.ScrollView;
import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** v21 black Nothing lock: dot clock + notifications. Drag the red dot along the dot track to the side -> original system password. */
public class LockActivity extends Activity {
    public static boolean showing = false;
    SharedPreferences prefs;
    Handler handler = new Handler(Looper.getMainLooper());
    DotClock clock; TextView ampm; View rootView; LinearLayout notifBox; String lastNotifJson="";
    SharedPreferences.OnSharedPreferenceChangeListener notifListener;
    boolean preview = false; boolean dismissing = false; boolean swipeDone = false; View frameView; TextView dragLabelView;
    Runnable tick;

    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    float dp(float v){return v*getResources().getDisplayMetrics().density;}
    int accent(){int a=prefs.getInt("accent",0);return a!=0?a:Color.rgb(255,45,32);}
    boolean nothingText(){return prefs.getBoolean("nothingLanguage",true)&&prefs.getBoolean("lockNothingText",true);}
    GradientDrawable box(int fill,int stroke,int r){GradientDrawable g=new GradientDrawable();g.setColor(fill);g.setCornerRadius(dp(r));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    TextView tv(String s,float size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(nothingText()?s.toUpperCase(Locale.ENGLISH):s);
        t.setTextSize(size);t.setTextColor(color);t.setTypeface(bold?Typeface.create(Typeface.MONOSPACE, Typeface.BOLD):Typeface.MONOSPACE);
        if(nothingText())t.setLetterSpacing(0.22f);return t;
    }

    @Override protected void onCreate(Bundle b){
        // v22u: black from the very first frame, no window animation flash
        try{ getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.BLACK));
             getWindow().setWindowAnimations(0); }catch(Exception ignored){}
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
            // v22u: keyguard state can read unlocked for a moment while the
            // system lock is still coming up -> that finished Mono and the
            // old system lock flashed. Only finish after a short grace
            // re-check, and never while a dismiss is in progress.
            if(km!=null&&!km.isKeyguardLocked()&&!km.isDeviceLocked()&&!dismissing){
                handler.postDelayed(()->{
                    KeyguardManager k2=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
                    if(!preview&&!dismissing&&k2!=null&&!k2.isKeyguardLocked()&&!k2.isDeviceLocked()) finish();
                },450);
            }
        }
        if(rootView!=null && !dismissing){ rootView.animate().cancel(); rootView.setTranslationX(0); rootView.setAlpha(1f); rootView.setScaleX(1f); rootView.setScaleY(1f); }
        if(notifListener==null) notifListener=(sp,k)->{ if("lockNotifs".equals(k)||"lockNotifsOn".equals(k)) handler.post(()->{lastNotifJson="";renderNotifications();}); };
        try{prefs.registerOnSharedPreferenceChangeListener(notifListener);}catch(Exception ignored){}
        try{android.service.notification.NotificationListenerService.requestRebind(new android.content.ComponentName(this,LockNotificationListener.class));}catch(Exception ignored){}
        lastNotifJson=""; renderNotifications();
        startTick();
    }
    @Override protected void onPause(){super.onPause();if(tick!=null)handler.removeCallbacks(tick);} // showing stays true until destroy: system password pauses us, clearing it allowed duplicate/flash
    @Override protected void onDestroy(){showing=false;if(tick!=null)handler.removeCallbacks(tick);
        try{if(notifListener!=null)prefs.unregisterOnSharedPreferenceChangeListener(notifListener);}catch(Exception ignored){}
        super.onDestroy();}
    @Override public void onBackPressed(){ if(preview)finish(); }

    void startTick(){
        if(tick!=null)handler.removeCallbacks(tick);
        tick=new Runnable(){public void run(){update();handler.postDelayed(this,20000);}}; // battery: minute clock
        handler.post(tick);
    }
    void update(){
        renderNotifications();
        Date now=new Date();
        if(clock!=null)clock.setTime(new SimpleDateFormat("h:mm",Locale.ENGLISH).format(now));
        if(ampm!=null)ampm.setText(new SimpleDateFormat("a",Locale.ENGLISH).format(now).toUpperCase(Locale.ENGLISH)+"  ●");
    }
    void showLockUi(){
        FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(Color.BLACK);frameView=frame;
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);root.setPadding(dp(24),dp(56),dp(24),dp(32));
        root.setBackgroundColor(Color.BLACK); // v21 pure black Nothing
        FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT);
        rp.setMargins(dp(14),dp(14),dp(14),dp(14));frame.addView(root,rp);rootView=root;
        clock=new DotClock();LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin=dp(30);clp.leftMargin=dp(4);clp.rightMargin=dp(4);clock.setLayoutParams(clp);root.addView(clock);
        ampm=tv("",14,accent(),true);ampm.setGravity(Gravity.CENTER);root.addView(ampm);
        try{android.content.Intent bi=registerReceiver(null,new IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
        int lv=bi==null?-1:bi.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);int sc=bi==null?100:bi.getIntExtra(BatteryManager.EXTRA_SCALE,100);
        TextView meta=tv(new SimpleDateFormat("EEE dd MMM",Locale.ENGLISH).format(new Date())+(lv>=0?"  ·  BAT "+Math.round(lv*100f/Math.max(1,sc))+"%":""),10,Color.rgb(150,150,150),true);
        meta.setGravity(Gravity.CENTER);meta.setPadding(0,dp(6),0,0);root.addView(meta);}catch(Exception ignored){}
        // Nothing-style notifications (glass cards), live-updated
        ScrollView nsv=new ScrollView(this);nsv.setVerticalScrollBarEnabled(false);
        notifBox=new LinearLayout(this);notifBox.setOrientation(LinearLayout.VERTICAL);nsv.addView(notifBox);
        LinearLayout.LayoutParams nlp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1);
        nlp.topMargin=dp(14);nsv.setLayoutParams(nlp);root.addView(nsv);
        lastNotifJson=""; renderNotifications();
        TextView dragLabel=tv("DRAG DOT TO UNLOCK  →",10,Color.rgb(170,170,170),true);dragLabelView=dragLabel;
        dragLabel.setGravity(Gravity.CENTER);dragLabel.setLetterSpacing(0.3f);root.addView(dragLabel);
        DragDots drag=new DragDots();drag.onUnlock=this::unlockStep;
        LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(64));
        dlp.topMargin=dp(6);drag.setLayoutParams(dlp);root.addView(drag);
        TextView unlock=dragLabel;
        // left -> right swipe with glass slide animation
        final float[] sx={-1};final long[] st={0};final float[] lastX={0};final float[] vel={0};
        frame.setOnTouchListener((v,e)->{
            switch(e.getAction()){
                case android.view.MotionEvent.ACTION_DOWN: sx[0]=e.getRawX(); lastX[0]=e.getRawX(); st[0]=System.currentTimeMillis(); vel[0]=0; root.animate().cancel(); return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    if(sx[0]<0||swipeDone)return true;
                    float dx=Math.max(0,e.getRawX()-sx[0]);
                    long nowMs=System.currentTimeMillis();
                    if(nowMs>st[0]) vel[0]=(e.getRawX()-lastX[0])/Math.max(1f,(nowMs-st[0]))*1000f;
                    lastX[0]=e.getRawX(); st[0]=nowMs;
                    float k=dx/Math.max(1f,frame.getWidth());
                    root.setTranslationX(dx*0.92f);
                    root.setScaleX(1f-k*0.06f); root.setScaleY(1f-k*0.06f);
                    root.setAlpha(Math.max(0.15f,1f-k*0.95f));
                    unlock.setTranslationX(dx*0.35f);
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    float dx=sx[0]<0?0:e.getRawX()-sx[0];sx[0]=-1;
                    if((dx>frame.getWidth()*0.20f||vel[0]>650f)&&!swipeDone){
                        swipeDone=true;
                        root.animate().translationX(frame.getWidth()).alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(300)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f))
                            .withEndAction(this::unlockStep).start();
                    }else{
                        root.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(340)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
                        unlock.animate().translationX(0).setDuration(340).start();
                    }
                    return true;
                }
            }
            return false;
        });
        setContentView(frame);update();
    }
    boolean notificationAccessEnabled(){
        try{
            String flat=android.provider.Settings.Secure.getString(getContentResolver(),"enabled_notification_listeners");
            return flat!=null && flat.contains(getPackageName());
        }catch(Exception e){return false;}
    }
    void renderNotifications(){ if(notifBox!=null){notifBox.removeAllViews();notifBox.setVisibility(android.view.View.GONE);} if(prefs!=null&&prefs.getBoolean("lockNotifsOn",true))prefs.edit().putBoolean("lockNotifsOn",false).remove("lockNotifs").apply(); return; /* disabled

        if(notifBox==null||prefs==null)return;
        String json=prefs.getString("lockNotifs","[]");
        boolean access=notificationAccessEnabled();
        String key=access+"|"+prefs.getBoolean("lockNotifsOn",true)+"|"+json;
        if(key.equals(lastNotifJson))return;
        lastNotifJson=key;
        notifBox.removeAllViews();
        boolean any=false;
        if(prefs.getBoolean("lockNotifsOn",true)){
            try{
                JSONArray arr=new JSONArray(json);
                for(int i=0;i<Math.min(5,arr.length());i++){
                    JSONObject o=arr.getJSONObject(i);any=true;
                    LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(dp(16),dp(12),dp(16),dp(12));
                    GradientDrawable cg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{Color.argb(52,255,255,255),Color.argb(18,255,255,255)});
                    cg.setCornerRadius(dp(22));cg.setStroke(dp(1),Color.argb(120,255,45,32));card.setBackground(cg);
                    TextView app=tv("● "+o.optString("app"),10,accent(),true);card.addView(app);
                    String title=o.optString("title");String text=o.optString("text");
                    if(!title.isEmpty()){TextView tt=tv(title,13,Color.WHITE,true);tt.setMaxLines(1);tt.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(tt);}
                    if(!text.isEmpty()){TextView tx=tv(text,12,Color.rgb(205,205,205),false);tx.setMaxLines(2);tx.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(tx);}
                    LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT);
                    cp.topMargin=dp(10);card.setLayoutParams(cp);notifBox.addView(card);
                }
            }catch(Exception ignored){}
        }
        if(!any){
            String msg=!prefs.getBoolean("lockNotifsOn",true)?"NOTIFICATIONS OFF"
                :(!access?"NOTIFICATION ACCESS OFF · CUSTOMIZE থেকে Mono ON করুন":"NO NOTIFICATIONS");
            TextView none=tv(msg,10,Color.rgb(170,170,170),true);none.setGravity(Gravity.CENTER);
            none.setPadding(dp(12),dp(18),dp(12),dp(18));notifBox.addView(none);
        }
    }
    */
    void unlockStep(){ dismissToSystem(); } // v15: original password directly
    void dismissToSystem(){
        if(dismissing) return; dismissing=true;
        if(preview){finish();return;}
        try{
            KeyguardManager km=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
            if(km!=null)km.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback(){
                @Override public void onDismissSucceeded(){finish();}
                @Override public void onDismissCancelled(){
                    // password cancelled: restore Mono lock fully (was left
                    // translated/faded -> old screen showed through)
                    dismissing=false; swipeDone=false;
                    if(rootView!=null){ rootView.animate().cancel();
                        rootView.setTranslationX(0); rootView.setAlpha(1f); rootView.setScaleX(1f); rootView.setScaleY(1f); }
                }
                @Override public void onDismissError(){finish();}
            }); else finish();
        }catch(Exception e){finish();}
    }
    // Slide works starting anywhere (children like notification ScrollView
    // used to swallow the touch, so slide sometimes did nothing). Bottom
    // drag-dot area keeps its own touch.
    float dSx=-1,dSy=-1; boolean dSliding=false;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e){
        try{
            int h=getWindow().getDecorView().getHeight();
            switch(e.getAction()){
                case android.view.MotionEvent.ACTION_DOWN:
                    dSx=e.getRawX(); dSy=e.getRawY(); dSliding=false; break;
                case android.view.MotionEvent.ACTION_MOVE:
                    if(dSx>=0 && !swipeDone && e.getRawY()<h-dp(130)){
                        float dx=e.getRawX()-dSx, dy=Math.abs(e.getRawY()-dSy);
                        if(dx>dp(22) && dx>dy*1.4f) dSliding=true;
                        if(dSliding && rootView!=null){
                            float k=Math.max(0f,dx)/Math.max(1f,getWindow().getDecorView().getWidth());
                            rootView.setTranslationX(Math.max(0f,dx)*0.92f);
                            rootView.setScaleX(1f-k*0.05f); rootView.setScaleY(1f-k*0.05f);
                            rootView.setAlpha(Math.max(0.2f,1f-k*0.9f));
                            if(dragLabelView!=null)dragLabelView.setTranslationX(Math.max(0f,dx)*0.3f);
                            return true;
                        }
                    }
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if(dSliding && rootView!=null){
                        float dx=e.getRawX()-dSx; dSliding=false; dSx=-1;
                        if(dx>getWindow().getDecorView().getWidth()*0.20f && !swipeDone){
                            swipeDone=true;
                            rootView.animate().translationX(getWindow().getDecorView().getWidth()).alpha(0f)
                                .setDuration(280).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f))
                                .withEndAction(this::unlockStep).start();
                        }else{
                            rootView.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(340)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
                            if(dragLabelView!=null)dragLabelView.animate().translationX(0).setDuration(340).start();
                        }
                        return true;
                    }
                    dSx=-1; break;
            }
        }catch(Exception ignored){}
        return super.dispatchTouchEvent(e);
    }
    class DragDots extends View{
        float progress=0f; boolean dragging=false; Runnable onUnlock; Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        DragDots(){super(LockActivity.this);}
        protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),pad=dp(26),y=h/2f;
            int dots=25;
            for(int i=0;i<dots;i++){
                float t=i/(float)(dots-1);float x=pad+t*(w-2*pad);
                boolean lit=t<=progress+0.001f;
                p.setColor(lit?accent():Color.rgb(48,48,48));
                c.drawCircle(x,y,lit?dp(4):dp(2.6f),p);
            }
            float tx=pad+progress*(w-2*pad);
            p.setColor(Color.argb(55+Math.round(80*progress),255,45,32));c.drawCircle(tx,y,dp(20+8*progress),p);
            p.setColor(accent());c.drawCircle(tx,y,dp(11+3*progress),p);
            p.setColor(Color.WHITE);c.drawCircle(tx,y,dp(4),p);
        }
        public boolean onTouchEvent(android.view.MotionEvent e){
            float pad=dp(26);
            switch(e.getAction()){
                case android.view.MotionEvent.ACTION_DOWN:
                    dragging=true;getParent().requestDisallowInterceptTouchEvent(true);
                case android.view.MotionEvent.ACTION_MOVE:
                    if(dragging){progress=Math.max(0f,Math.min(1f,(e.getX()-pad)/Math.max(1f,getWidth()-2*pad)));invalidate();}
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    dragging=false;
                    if(progress>0.42f){
                        final float from=progress;final long t0=System.currentTimeMillis();
                        Runnable anim=new Runnable(){public void run(){
                            float k=Math.min(1f,(System.currentTimeMillis()-t0)/220f);
                            float e=1f-(float)Math.pow(1f-k,3);
                            progress=from+(1f-from)*e;invalidate();
                            if(k<1f)postDelayed(this,16);
                            else if(onUnlock!=null)onUnlock.run();}};
                        post(anim);
                    }
                    else{ // spring back
                        final float from=progress;final long t0=System.currentTimeMillis();
                        Runnable anim=new Runnable(){public void run(){
                            float k=Math.min(1f,(System.currentTimeMillis()-t0)/320f); float e=1f-(float)Math.pow(1f-k,3);
                            progress=from*(1f-e);invalidate();
                            if(k<1f)postDelayed(this,16);}};
                        post(anim);
                    }
                    return true;
            }
            return super.onTouchEvent(e);
        }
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
