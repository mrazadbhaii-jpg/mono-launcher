package com.pixelnest.monolauncher;
import android.app.Notification;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.json.JSONArray;
import org.json.JSONObject;
/** Stores latest notifications (only after user grants Notification Access)
 * so LockActivity can show them Nothing-style. Local prefs only. */
public class LockNotificationListener extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification sbn){ save(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn){ save(); }
    @Override public void onListenerConnected(){ save(); }
    void save(){
        try{
            JSONArray arr=new JSONArray();
            StatusBarNotification[] all=getActiveNotifications();
            if(all!=null){
                java.util.Arrays.sort(all,(a,b)->Long.compare(b.getPostTime(),a.getPostTime()));
                for(StatusBarNotification s:all){
                    if(arr.length()>=5)break;
                    if(s.getPackageName().equals(getPackageName()))continue;
                    Notification n=s.getNotification(); if(n==null)continue;
                    Bundle ex=n.extras;
                    String title=ex==null?"":String.valueOf(ex.getCharSequence(Notification.EXTRA_TITLE,""));
                    String text=ex==null?"":String.valueOf(ex.getCharSequence(Notification.EXTRA_TEXT,""));
                    if(title.isEmpty()&&text.isEmpty())continue;
                    String app=s.getPackageName();
                    try{app=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app,0)).toString();}catch(Exception ignored){}
                    JSONObject o=new JSONObject();o.put("app",app);o.put("title",title);o.put("text",text);o.put("time",s.getPostTime());
                    arr.put(o);
                }
            }
            getSharedPreferences("mono",MODE_PRIVATE).edit().putString("lockNotifs",arr.toString()).apply();
        }catch(Exception ignored){}
    }
}
