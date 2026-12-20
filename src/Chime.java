package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.*;

final class Chime {
    static final String QUIET="visual02";
    private static MediaPlayer player;
    private static final AudioAttributes ALARM = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();

    static boolean quietPhone(Context c) {
        return c.getSystemService(AudioManager.class).getRingerMode()!=AudioManager.RINGER_MODE_NORMAL;
    }
    static boolean interrupted(Context c) {
        return c.getSystemService(NotificationManager.class).getCurrentInterruptionFilter()
            !=NotificationManager.INTERRUPTION_FILTER_ALL;
    }
    static String channel(Context c, int wave) {
        int mode=new Options(c).mode();
        boolean visual=mode==Rule.CLASS || (mode==Rule.RING && quietPhone(c));
        String id=visual ? QUIET : wave==0 ? "personal01" : "wave02_"+wave;
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(id)==null) {
            NotificationChannel ch=new NotificationChannel(id,
                visual?"无声卡片":"专属提醒 · "+Rule.rhythms[wave],NotificationManager.IMPORTANCE_HIGH);
            if (visual) {
                ch.setSound(null,null);
                ch.enableVibration(false);
            } else {
                ch.setSound(Uri.parse("android.resource://"+c.getPackageName()+"/raw/chime"),
                    new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                ch.setVibrationPattern(Rule.waves[wave]);
                ch.enableVibration(true);
            }
            ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
            nm.createNotificationChannel(ch);
        }
        return id;
    }
    static boolean ready(Context c,String id) {
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=nm.getNotificationChannel(id);
        return nm.areNotificationsEnabled() && ch!=null && ch.getImportance()>0;
    }
    static boolean safeCard(Context c) {
        NotificationChannel ch=c.getSystemService(NotificationManager.class).getNotificationChannel(QUIET);
        return ch!=null && ch.getSound()==null && !ch.shouldVibrate();
    }
    static boolean pulse(Context c,int wave) {
        if (interrupted(c)) return false;
        try {
            Vibrator v=c.getSystemService(Vibrator.class);
            if (v==null || !v.hasVibrator()) return false;
            v.vibrate(VibrationEffect.createWaveform(Rule.waves[Rule.safe(wave)],-1),ALARM);
            return true;
        } catch (RuntimeException e) { return false; }
    }
    static void stop() {
        if (player!=null) { player.release(); player=null; }
    }
    private static boolean sound(Context c) {
        if (interrupted(c) || c.getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM)==0)
            return false;
        stop();
        try {
            player=MediaPlayer.create(c,R.raw.chime,ALARM,AudioManager.AUDIO_SESSION_ID_GENERATE);
            if (player==null) return false;
            Context app=c.getApplicationContext();
            try { player.setWakeMode(app,PowerManager.PARTIAL_WAKE_LOCK); }
            catch (RuntimeException e) { Trace.event(app,"播放期间无法单独唤醒处理器"); }
            player.setVolume(.25f,.25f);
            player.setOnCompletionListener(p->{
                if (p==player) { stop(); Trace.event(app,"轻铃播放结束"); }
            });
            player.setOnErrorListener((p,a,b)->{
                if (p==player) { stop(); Trace.event(app,"轻铃播放出错 "+a+"/"+b); }
                return true;
            });
            player.start();
            MediaPlayer started=player;
            new Handler(Looper.getMainLooper()).postDelayed(()->{
                if (player==started) { stop(); Trace.event(app,"轻铃播放超时，已停止"); }
            },4000);
            return true;
        } catch (RuntimeException e) { stop(); return false; }
    }
    static PendingIntent main(Context c) {
        return PendingIntent.getActivity(c,0,new Intent(c,Main.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private static void finishWhileAsleep(Context c) {
        PowerManager pm=c.getSystemService(PowerManager.class);
        if (pm.isInteractive()) return;
        try {
            PowerManager.WakeLock brief=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"OneChime:dispatch");
            brief.acquire(3500);
            new Handler(Looper.getMainLooper()).postDelayed(()->{
                if (brief.isHeld()) brief.release();
            },2300);
        } catch (RuntimeException e) { Trace.event(c,"无法申请短时唤醒"); }
    }
    // A partial lock protects delivery but cannot illuminate a display. On the
    // target HarmonyOS 4.x phone, use a separate, bounded screen lock without
    // opening an activity or dismissing the keyguard.
    private static PowerManager.WakeLock screen;
    static void releaseScreen() {
        PowerManager.WakeLock current=screen;
        screen=null;
        if (current!=null && current.isHeld()) current.release();
    }
    @SuppressWarnings("deprecation")
    private static void lightScreen(Context c,Options options) {
        if (!options.light()) return;
        try {
            PowerManager pm=c.getSystemService(PowerManager.class);
            if (pm.isInteractive() || !c.getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
            if (interrupted(c) || c.getSystemService(AudioManager.class).getMode()!=AudioManager.MODE_NORMAL) {
                Trace.event(c,"免打扰或通话中，跳过亮屏");
                return;
            }
            if (screen!=null && screen.isHeld()) return;
            PowerManager.WakeLock wake=pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "OneChime:screen");
            wake.setReferenceCounted(false);
            wake.acquire(5500);
            screen=wake;
            Handler main=new Handler(Looper.getMainLooper());
            main.postDelayed(()->{ if (screen==wake) releaseScreen(); },5000);
            Trace.event(c,"已请求锁屏亮屏");
            Context app=c.getApplicationContext();
            if (Trace.active(app)) main.postDelayed(()->{
                if (screen==wake) Trace.event(app,pm.isInteractive()?"已检测到亮屏":"亮屏请求后仍为熄屏");
            },1000);
        } catch (RuntimeException e) {
            Trace.event(c,"系统未接受亮屏请求");
        }
    }
    static String send(Context c,String name,boolean test,PendingIntent open) {
        finishWhileAsleep(c);
        Options o=new Options(c);
        int wave=o.rhythm(name);
        String id=channel(c,wave);
        if (!ready(c,id)) return "请打开一声和对应类别的通知";
        boolean direct=QUIET.equals(id);
        if (direct && !safeCard(c)) return "请将“无声卡片”的铃声和振动都关闭";
        Notification.Builder n=new Notification.Builder(c,id)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setSmallIcon(R.drawable.mark).setColor(0xff07584f)
            .setContentTitle(test?"一声测试":"有新的微信消息")
            .setContentText(test?"请核对提示音和振动节奏":"你关注的人发来了消息")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true)
            .setContentIntent(open==null?main(c):open).setTimeoutAfter(test?15000:300000);
        int index=o.people().indexOf(name);
        Cover.Request request=Cover.prepare(c,n,id,index,test);
        boolean full=request!=null && request.attached;
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        int noticeId=test?2:100+Math.max(0,index);
        // Updating the same notification can suppress a new full-screen launch.
        // Retire only our previous card, never the original WeChat notification.
        if (full) manager.cancel(noticeId);
        try { manager.notify(noticeId,n.build()); }
        catch (SecurityException denied) {
            if (!full) throw denied;
            full=false;
            request=null;
            Cover.cancelPending();
            manager.notify(noticeId,n.setFullScreenIntent(null,false).build());
        }
        Trace.event(c,(test?"测试":"关注匹配")+"，已提交"+(direct?"无声卡片":"系统通知"));
        if (request!=null) request.monitor();
        if (full) {
            Trace.event(c,"已提交全屏请求");
            // Give System UI first chance to open the full-screen notification
            // while the display is still asleep. Only wake it ourselves if needed.
            Context app=c.getApplicationContext();
            Cover.Request pending=request;
            new Handler(Looper.getMainLooper()).postDelayed(()->{
                if (pending.waiting()) lightScreen(app,o);
            },700);
        } else lightScreen(c,o);
        if (!direct) return "已发出系统通知";
        if (interrupted(c)) return "免打扰期间只发送卡片";
        boolean vibrated=pulse(c,wave);
        String result=vibrated?"已请求振动":"设备未提供振动";
        if (Rule.ring(o.mode(),interrupted(c),quietPhone(c)))
            result+=sound(c)?"，已请求响铃":"，请检查闹钟音量";
        return result;
    }
}
