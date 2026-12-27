package com.pixelnest.monolauncher;
import android.app.Notification;
import android.content.ComponentName;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.Set;
/** Stores latest notifications (only after user grants Notification Access)
 * so Home + Lock can show them Nothing-style. Local prefs only. */
public class LockNotificationListener extends NotificationListenerService {
    @Override public void onNotificationPosted(StatusBarNotification sbn){ save(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn){ save(); }
    @Override public void onListenerConnected(){ save(); }
    @Override public void onListenerDisconnected(){
        try{ requestRebind(new ComponentName(this, LockNotificationListener.class)); }catch(Exception ignored){}
    }
    static String clean(Object v){
        if(v==null) return "";
        String s=String.valueOf(v).trim();
        return "null".equalsIgnoreCase(s)?"":s;
    }
    static String first(Bundle ex, String... keys){
        if(ex==null) return "";
        for(String k:keys){
            try{ String s=clean(ex.getCharSequence(k)); if(!s.isEmpty()) return s; }catch(Exception ignored){}
            try{ String s=clean(ex.getString(k)); if(!s.isEmpty()) return s; }catch(Exception ignored){}
        }
        return "";
    }
    static String extractText(Bundle ex){
        String s=first(ex, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TEXT,
                Notification.EXTRA_SUB_TEXT, Notification.EXTRA_SUMMARY_TEXT, Notification.EXTRA_INFO_TEXT);
        if(!s.isEmpty()) return s;
        try{
            CharSequence[] lines=ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if(lines!=null && lines.length>0){
                StringBuilder b=new StringBuilder();
                for(CharSequence line:lines){ String t=clean(line); if(!t.isEmpty()){ if(b.length()>0)b.append(" · "); b.append(t); } }
                if(b.length()>0) return b.toString();
            }
        }catch(Exception ignored){}
        try{
            Parcelable[] msgs=ex.getParcelableArray(Notification.EXTRA_MESSAGES);
            if(msgs!=null && msgs.length>0){
                StringBuilder b=new StringBuilder();
                for(Parcelable p:msgs){
                    if(p instanceof Bundle){
                        Bundle m=(Bundle)p;
                        String sender=clean(m.getCharSequence("sender"));
                        String text=clean(m.getCharSequence("text"));
                        if(!text.isEmpty()){
                            if(b.length()>0)b.append(" · ");
                            if(!sender.isEmpty())b.append(sender).append(": ");
                            b.append(text);
                        }
                    }
                }
                if(b.length()>0) return b.toString();
            }
        }catch(Exception ignored){}
        return "";
    }
    void save(){
        try{
            JSONArray arr=new JSONArray();
            Set<String> seen=new HashSet<>();
            StatusBarNotification[] all=getActiveNotifications();
            if(all!=null){
                java.util.Arrays.sort(all,(a,b)->Long.compare(b.getPostTime(),a.getPostTime()));
                for(StatusBarNotification s:all){
                    if(arr.length()>=8)break;
                    if(s.getPackageName().equals(getPackageName()))continue;
                    Notification n=s.getNotification(); if(n==null)continue;
                    // Skip pure group summaries when they carry no useful text;
                    // child notifications will represent the group.
                    Bundle ex=n.extras;
                    String title=first(ex, Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TITLE,
                            Notification.EXTRA_CONVERSATION_TITLE);
                    String text=extractText(ex);
                    boolean summary=(n.flags & Notification.FLAG_GROUP_SUMMARY)!=0;
                    if(summary && title.isEmpty() && text.isEmpty()) continue;
                    String app=s.getPackageName();
                    try{app=getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app,0)).toString();}catch(Exception ignored){}
                    if(title.isEmpty()) title=app;
                    if(text.isEmpty()) text="New notification";
                    String dedupe=s.getPackageName()+"|"+title+"|"+text;
                    if(!seen.add(dedupe)) continue;
                    JSONObject o=new JSONObject();
                    o.put("app",app); o.put("pkg",s.getPackageName());
                    o.put("title",title); o.put("text",text); o.put("time",s.getPostTime());
                    arr.put(o);
                }
            }
            getSharedPreferences("mono",MODE_PRIVATE).edit()
                    .putString("lockNotifs",arr.toString())
                    .putLong("lockNotifsUpdated",System.currentTimeMillis())
                    .commit();
        }catch(Exception ignored){}
    }
}
