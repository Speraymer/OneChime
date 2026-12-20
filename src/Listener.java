package local.onechime.wx;

import android.app.Notification;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Listener extends NotificationListenerService {
    static boolean connected;
    static Listener live;
    static String last = "", hit = "";
    private final Rule.Gate gate = new Rule.Gate();
    // Metadata only. A delayed callback for a rescued notification can arrive
    // well after the ordinary per-contact cooldown, even after the display wakes.
    private final java.util.LinkedHashMap<String,Boolean> checked=new java.util.LinkedHashMap<>();
    @Override public void onListenerConnected() {
        live=this;
        connected = true;
        Trace.event(this,"通知监听已连接");
        Keeper.sync(this);
    }
    @Override public void onListenerDisconnected() {
        if (live!=null && live!=this) return;
        live=null;
        connected = false;
        Trace.event(this,"通知监听断开");
        Keeper.reconnect(this);
    }
    @Override public void onDestroy() {
        if (live==this) { live=null; connected=false; }
        checked.clear();
        Trace.event(this,"通知监听已停止");
        super.onDestroy();
    }
    static String field(Bundle extras, String key) {
        CharSequence value = extras.getCharSequence(key);
        return value == null ? "" : value.toString();
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn!=null && Rule.WX.equals(sbn.getPackageName())) Trace.removed(sbn.getKey());
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        handle(sbn,false);
    }
    void checkRecent(long since) {
        if (live!=this || !new Options(this).saverWatch() || !Keeper.wanted(this)) return;
        StatusBarNotification[] active=getActiveNotifications();
        if (active==null) return;
        long now=System.currentTimeMillis();
        for (StatusBarNotification item:active) {
            if (item==null || !Rule.WX.equals(item.getPackageName())) continue;
            long posted=item.getPostTime();
            if (posted<=since || posted>now || now-posted>15_000L) continue;
            handle(item,true);
        }
    }
    private void remember(String id,boolean rescued) {
        checked.put(id,rescued);
        if (checked.size()>128) checked.remove(checked.keySet().iterator().next());
    }
    private void handle(StatusBarNotification sbn,boolean scan) {
        if (sbn == null || !Rule.WX.equals(sbn.getPackageName())) return;
        long received=System.currentTimeMillis();
        Options options = new Options(this);
        if (!options.active()) return;
        String id=sbn.getKey()+"@"+sbn.getPostTime();
        Boolean rescued=checked.get(id);
        if (scan && rescued!=null) return;
        if (Boolean.TRUE.equals(rescued)) {
            Trace.event(this,"省电检查已提醒，跳过迟到的重复通知");
            return;
        }
        if (scan || options.saverWatch()) remember(id,false);
        if (scan) Trace.event(this,"省电检查发现新微信通知，发布后 "+(received-sbn.getPostTime())+" 毫秒");
        else Trace.received(this,sbn.getPostTime(),received);
        String time = new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(new Date(received));
        try {
            Notification n = sbn.getNotification();
            Bundle b = n.extras;
            if (b == null) { last = time + "  缺少通知详情"; return; }
            boolean skip = (n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_ONGOING_EVENT
                    | Notification.FLAG_FOREGROUND_SERVICE)) != 0
                    || Notification.CATEGORY_CALL.equals(n.category)
                    || b.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
                    || !TextUtils.isEmpty(b.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
            if (skip) { last = time + "  已跳过群聊、汇总或通话类通知"; return; }
            String title = field(b, Notification.EXTRA_TITLE);
            boolean generic=Rule.generic(Rule.clean(title));
            String text = generic ? field(b, Notification.EXTRA_TEXT) : "";
            String target=Rule.find(options.people(),title,text);
            Trace.track(this,sbn.getKey(),generic,target!=null);
            if (target==null) {
                last = time + (generic ? "  没找到指定发件人" : "  通知标题与备注不符");
                return;
            }
            long now = SystemClock.elapsedRealtime();
            if (gate.recent(target,now)) {
                if (scan) remember(id,true);
                last = time + "  已合并同一人的连续提醒"; return;
            }
            String result=Chime.send(this,target,false,n.contentIntent);
            last = time + "  " + result;
            if (result.startsWith("请")) return;
            if (scan) remember(id,true);
            gate.record(target,now);
            hit = time;
        } catch (RuntimeException e) {
            last = time + "  无法处理这条通知";
        } finally {
            Trace.event(this,"处理结束  "+last.substring(Math.min(last.length(),time.length())).trim());
        }
    }
}
