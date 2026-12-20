package local.onechime.wx;

import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import java.text.SimpleDateFormat;
import java.util.*;

// Only app-defined status strings and times may enter this temporary log.
final class Trace {
    private static final long WINDOW=15*60*1000L;
    private static final int LIMIT=45;
    private static final Map<String,Long> unresolved=new LinkedHashMap<>();
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("timing",Context.MODE_PRIVATE);
    }
    static String stamp(long t) {
        return new SimpleDateFormat("HH:mm:ss.SSS",Locale.CHINA).format(new Date(t));
    }
    static boolean active(Context c) {
        long remaining=prefs(c).getLong("until",0)-System.currentTimeMillis();
        return remaining>0 && remaining<=WINDOW;
    }
    static void begin(Context c) {
        unresolved.clear();
        prefs(c).edit().clear().putLong("until",System.currentTimeMillis()+WINDOW).apply();
        event(c,"开始诊断，"+(Listener.connected?"监听已连接":"等待监听连接")
                +"，"+(Keeper.instance==null?"常开服务未运行":"常开服务运行中")
                +"，"+power(c)+"，省电增强"+(new Options(c).saverWatch()?"已开":"未开"));
    }
    static void end(Context c) {
        unresolved.clear();
        event(c,"停止诊断");
        prefs(c).edit().remove("until").apply();
    }
    static void clear(Context c) { unresolved.clear(); prefs(c).edit().clear().apply(); }
    static String log(Context c) { return prefs(c).getString("rows",""); }
    static String screen(Context c) {
        PowerManager pm=c.getSystemService(PowerManager.class);
        boolean locked=c.getSystemService(KeyguardManager.class).isKeyguardLocked();
        return (pm.isInteractive()?"亮屏":"熄屏")+(locked?"锁定":"未锁")
                +(pm.isDeviceIdleMode()?" 休眠":"")+(pm.isPowerSaveMode()?" 省电":"");
    }
    static void event(Context c,String message) {
        if (!active(c)) return;
        String line=stamp(System.currentTimeMillis())+" "+screen(c)+"  "+message;
        String rows=log(c);
        String[] lines=rows.split("\n");
        if (lines.length>=LIMIT) rows=rows.substring(rows.indexOf('\n')+1);
        prefs(c).edit().putString("rows",rows.isEmpty()?line:rows+"\n"+line).apply();
    }
    static void received(Context c,long posted,long received) {
        if (!active(c)) return;
        long lag=received-posted;
        String note=posted<=0 || lag<0 ? "发布时间不可比较" :
            "系统发布 "+stamp(posted)+"，到监听相隔 "+lag+" 毫秒"+(lag>=3000?"，通知到达较晚":"");
        event(c,"收到微信通知，"+note);
    }
    static void track(Context c,String key,boolean generic,boolean match) {
        if (!active(c)) { unresolved.clear(); return; }
        boolean locked=c.getSystemService(KeyguardManager.class).isKeyguardLocked()
            || !c.getSystemService(PowerManager.class).isInteractive();
        if (!match && generic && locked) {
            if (unresolved.size()>=LIMIT) unresolved.remove(unresolved.keySet().iterator().next());
            unresolved.put(key,SystemClock.elapsedRealtime());
            event(c,"锁屏时标题通用，未识别到关注的人");
        } else if (match || !generic) {
            Long before=unresolved.remove(key);
            if (before!=null && match && !locked)
                event(c,"同一通知位置锁屏时未识别，解锁后匹配，间隔 "
                    +(SystemClock.elapsedRealtime()-before)+" 毫秒。也可能是新消息替换了旧通知");
        }
    }
    static void removed(String key) { unresolved.remove(key); }
    static String power(Context c) {
        PowerManager pm=c.getSystemService(PowerManager.class);
        return (pm.isIgnoringBatteryOptimizations(c.getPackageName())?"一声已豁免电池优化":"一声受电池优化管理")
            +(c.getSystemService(android.app.ActivityManager.class).isBackgroundRestricted()?"，后台受限":"")
            +(pm.isPowerSaveMode()?"，省电模式已开启":"");
    }
}
