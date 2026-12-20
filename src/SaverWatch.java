package local.onechime.wx;

import android.os.*;

// Bound to the foreground service. All transitions and notification callbacks run
// on the main looper, so a screen change can cancel the next check immediately.
final class SaverWatch {
    static final long WINDOW=90*60_000L, INTERVAL=5000;
    private final Keeper service;
    private final PowerManager power;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable poll=this::check;
    private final Runnable timeout=this::expire;
    private PowerManager.WakeLock cpu;
    private long since, deadline, lastTick, lastUptime, reconnectAt;
    private boolean expired, warned;
    SaverWatch(Keeper service) {
        this.service=service;
        power=service.getSystemService(PowerManager.class);
    }
    boolean running() { return cpu!=null; }
    private boolean needed() {
        return Keeper.instance==service && !power.isInteractive() && power.isPowerSaveMode()
            && new Options(service).saverWatch() && Keeper.wanted(service)
            && service.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled();
    }
    void sync() {
        if (!needed()) { stop(); return; }
        if (running() || expired) return;
        since=System.currentTimeMillis();
        lastTick=SystemClock.elapsedRealtime();
        lastUptime=SystemClock.uptimeMillis();
        deadline=lastTick+WINDOW;
        reconnectAt=lastTick;
        warned=false;
        try {
            cpu=power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"OneChime:saver");
            cpu.acquire(WINDOW);
        } catch (RuntimeException e) {
            cpu=null;
            Trace.event(service,"系统未允许省电模式下的处理器唤醒");
            return;
        }
        main.postDelayed(poll,INTERVAL);
        main.postDelayed(timeout,WINDOW);
        Trace.event(service,"省电模式增强已启动，最长 90 分钟");
    }
    private void timing(long now) {
        long uptime=SystemClock.uptimeMillis();
        long gap=now-lastTick;
        if (gap>INTERVAL+3000)
            Trace.event(service,"省电检查间隔 "+gap+" 毫秒，期间深睡约 "+Math.max(0,gap-(uptime-lastUptime))+" 毫秒");
        lastTick=now;
        lastUptime=uptime;
    }
    private void check() {
        if (!running()) return;
        if (!needed()) { stop(); return; }
        long now=SystemClock.elapsedRealtime();
        if (now>=deadline) { expire(); return; }
        timing(now);
        Listener listener=Listener.live;
        if (listener==null) {
            if (now>=reconnectAt) {
                reconnectAt=now+60_000L;
                Trace.event(service,"省电模式下通知监听未连接，尝试重连");
                Keeper.reconnect(service);
            }
        } else {
            try {
                listener.checkRecent(since);
            } catch (RuntimeException e) {
                if (!warned) Trace.event(service,"系统暂未允许核对通知");
                warned=true;
            }
        }
        if (running()) main.postDelayed(poll,INTERVAL);
    }
    private void expire() {
        stop();
        expired=true;
        Trace.event(service,"本次省电增强已到时，继续正常监听");
    }
    void stop() {
        main.removeCallbacks(poll);
        main.removeCallbacks(timeout);
        expired=false;
        if (cpu==null) return;
        timing(SystemClock.elapsedRealtime());
        if (cpu.isHeld()) cpu.release();
        cpu=null;
        Trace.event(service,"省电模式增强已停止");
    }
}
