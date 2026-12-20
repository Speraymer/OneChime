package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.os.*;
import android.service.notification.NotificationListenerService;

public final class Keeper extends Service {
    static final String ID="ongoing01";
    static final int STATUS=3;
    static Keeper instance;
    static boolean restricted;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock lock;
    private Runnable pending;
    private AlarmManager.OnAlarmListener wakeup;
    SaverWatch watch;
    private final BroadcastReceiver screenEvents=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) {
                watch.stop();
                Cover.cancelPending();
                Trace.event(c,"已解锁");
            }
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                Cover.cancelPending();
                Trace.event(c,"屏幕关闭");
                watch.sync();
            }
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                watch.stop();
                Cover.screenOn();
                Trace.event(c,"屏幕点亮");
            }
            if (PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(i.getAction())) watch.sync();
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        watch=new SaverWatch(this);
        IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT>=33) registerReceiver(screenEvents,f,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenEvents,f);
        Trace.event(this,"常开服务已创建");
    }
    @Override public void onTaskRemoved(Intent root) {
        Trace.event(this,"应用已从最近任务划掉");
        watch.sync();
        super.onTaskRemoved(root);
    }
    static boolean granted(Context c) {
        return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(
            new ComponentName(c,Listener.class));
    }
    static boolean wanted(Context c) {
        Options o=new Options(c);
        return o.active() && o.keep() && granted(c);
    }
    static void sync(Context c) {
        if (!wanted(c)) {
            restricted=false;
            if (instance!=null) instance.finishService();
            return;
        }
        if (instance!=null) { instance.show(); instance.watch.sync(); return; }
        try {
            c.startForegroundService(new Intent(c,Keeper.class));
        } catch (RuntimeException e) { restricted=true; Trace.event(c,"常开服务启动受阻"); }
    }
    static void reconnect(Context c) {
        if (!granted(c)) { sync(c); return; }
        if (instance!=null) instance.show();
        if (new Options(c).active()) {
            try { NotificationListenerService.requestRebind(new ComponentName(c,Listener.class)); }
            catch (RuntimeException ignored) { Trace.event(c,"通知监听重新连接请求失败"); }
        }
    }
    void show() {
        NotificationManager nm=getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(ID)==null) {
            NotificationChannel ch=new NotificationChannel(ID,"常开状态",NotificationManager.IMPORTANCE_LOW);
            ch.setSound(null,null);
            ch.enableVibration(false);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Notification.Builder n=new Notification.Builder(this,ID).setSmallIcon(R.drawable.mark)
            .setShowWhen(false).setOnlyAlertOnce(true).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setContentTitle("一声提醒已开启")
            .setContentText(new Options(this).saverWatch()?"已启用省电模式增强，点按管理提醒":"点按管理提醒或暂停")
            .setContentIntent(Chime.main(this));
        startForeground(STATUS,n.build());
    }
    @Override public int onStartCommand(Intent i,int flags,int startId) {
        if (!wanted(this)) { finishService(); return START_NOT_STICKY; }
        instance=this;
        try { show(); } catch (RuntimeException e) {
            restricted=true;
            finishService();
            return START_NOT_STICKY;
        }
        restricted=false;
        watch.sync();
        Trace.event(this,i==null?"系统重新启动常开服务":"常开服务已启动");
        if (!Listener.connected) reconnect(this);
        return START_STICKY;
    }
    static boolean testing() { return instance!=null && instance.pending!=null; }
    void schedule() {
        cancelTest();
        long start=SystemClock.elapsedRealtime(), uptime=SystemClock.uptimeMillis();
        long due=start+10000;
        lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"OneChime:preview");
        lock.acquire(15000);
        pending=()->{
            try {
                long elapsed=SystemClock.elapsedRealtime()-start;
                long sleep=Math.max(0,elapsed-(SystemClock.uptimeMillis()-uptime));
                Trace.event(this,"延时测试执行，晚 "+Math.max(0,elapsed-10000)+" 毫秒，期间深睡约 "+sleep+" 毫秒");
                Options o=new Options(this);
                if (elapsed>60000) Listener.last="延时测试已过期，跳过补响";
                else if (wanted(this)) {
                    Listener.last="延时测试  "+Chime.send(this,o.people().get(0),true,null);
                } else Listener.last="延时测试已停用";
            } catch (RuntimeException e) { Listener.last="延时测试未能发出"; }
            finally { Trace.event(this,Listener.last); cancelTest(); show(); }
        };
        handler.postDelayed(pending,10000);
        // Keep the handler as a fallback when the OS does not permit exact alarms.
        AlarmManager manager=getSystemService(AlarmManager.class);
        Runnable task=pending;
        try {
            if (Build.VERSION.SDK_INT<31 || Build.VERSION.SDK_INT>=34 || manager.canScheduleExactAlarms()) {
                wakeup=()->{ if (pending==task) task.run(); };
                manager.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP,due,"OneChime:preview",wakeup,handler);
            }
        } catch (RuntimeException e) { wakeup=null; }
        Trace.event(this,"延时测试预计 "+Trace.stamp(System.currentTimeMillis()+10000)
                +(wakeup==null?"，应用计时":"，系统和应用双计时"));
        show();
    }
    void cancelTest() {
        if (wakeup!=null) {
            getSystemService(AlarmManager.class).cancel(wakeup);
            wakeup=null;
        }
        if (pending!=null) handler.removeCallbacks(pending);
        pending=null;
        if (lock!=null && lock.isHeld()) lock.release();
        lock=null;
    }
    void finishService() {
        watch.stop();
        cancelTest();
        if (instance==this) instance=null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    @Override public void onDestroy() {
        watch.stop();
        Trace.event(this,"常开服务已停止");
        unregisterReceiver(screenEvents);
        cancelTest();
        if (instance==this) instance=null;
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
