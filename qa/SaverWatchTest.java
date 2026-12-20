package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.*;
import android.service.notification.StatusBarNotification;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={31,35})
public class SaverWatchTest {
    Application app;
    Options o;
    NotificationManager nm;
    PowerManager pm;
    Keeper keeper;
    Listener listener;
    AudioManager audio;
    @Before public void setup() {
        app=RuntimeEnvironment.getApplication();
        o=new Options(app);
        o.p.edit().clear().putString("name","甲").putBoolean("active",true)
            .putInt("mode",Rule.CLASS).putBoolean("light",false).apply();
        nm=app.getSystemService(NotificationManager.class);
        shadowOf(nm).setNotificationListenerAccessGranted(new ComponentName(app,Listener.class),true);
        shadowOf(nm).setNotificationPolicyAccessGranted(true);
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        audio=app.getSystemService(AudioManager.class);
        audio.setRingerMode(AudioManager.RINGER_MODE_SILENT);
        pm=app.getSystemService(PowerManager.class);
        shadowOf(pm).setIgnoringBatteryOptimizations(app.getPackageName(),true);
        shadowOf(pm).setIsPowerSaveMode(true);
        shadowOf(pm).setIsInteractive(false);
        shadowOf(app.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        keeper=Robolectric.buildService(Keeper.class).create().get();
        keeper.onStartCommand(null,0,1);
        listener=Robolectric.buildService(Listener.class).create().get();
        listener.onListenerConnected();
        Trace.begin(app);
    }
    @After public void cleanup() {
        Chime.stop();
        Chime.releaseScreen();
        Cover.cancelPending();
        keeper.onDestroy();
        listener.onDestroy();
    }
    void waitMs(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    void enable() {
        assertFalse(keeper.watch.running());
        o.p.edit().putBoolean("saverWatch",true).apply();
        Keeper.sync(app);
        assertTrue(keeper.watch.running());
        waitMs(100);
    }
    StatusBarNotification add(String pkg,int id,String title,long time,boolean group) {
        Notification n=new Notification.Builder(app,"fake").setContentTitle(title)
            .setContentText("private body").build();
        if (group) n.flags|=Notification.FLAG_GROUP_SUMMARY;
        StatusBarNotification item=new StatusBarNotification(pkg,pkg,id,null,123,1,0,n,android.os.Process.myUserHandle(),time);
        shadowOf(listener).addActiveNotification(item);
        return item;
    }
    @Test public void delayedCallbackDoesNotRepeatAfterRescue() {
        enable();
        keeper.onTaskRemoved(new Intent());
        StatusBarNotification item=add(Rule.WX,1,"甲",System.currentTimeMillis(),false);
        assertNull(shadowOf(nm).getNotification(100));
        waitMs(5100);
        String log=Trace.log(app);
        assertTrue(log,log.contains("省电检查发现新微信通知"));
        assertTrue(log,log.contains("已请求振动"));
        assertNotNull(shadowOf(nm).getNotification(100));
        nm.cancel(100);
        waitMs(5500);
        shadowOf(pm).setIsInteractive(true);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));
        waitMs(100);
        assertFalse(keeper.watch.running());
        listener.onNotificationPosted(item);
        assertNull(shadowOf(nm).getNotification(100));
        assertTrue(Trace.log(app).contains("跳过迟到的重复通知"));
        assertFalse(Trace.log(app).contains("甲"));
        assertFalse(Trace.log(app).contains("private body"));
    }
    @Test public void callbackFirstAndChangedNotificationSlot() {
        enable();
        StatusBarNotification item=add(Rule.WX,1,"甲",System.currentTimeMillis(),false);
        listener.onNotificationPosted(item);
        assertNotNull(shadowOf(nm).getNotification(100));
        nm.cancel(100);
        waitMs(5100);
        assertNull(shadowOf(nm).getNotification(100));
        add(Rule.WX,1,"甲",System.currentTimeMillis(),false);
        waitMs(5100);
        assertNotNull(shadowOf(nm).getNotification(100));
    }
    @Test public void ignoreOldOtherAppGroupAndUnwatched() {
        long before=System.currentTimeMillis();
        enable();
        long now=System.currentTimeMillis();
        add(Rule.WX,1,"甲",before-1,false);
        add("other",2,"甲",now,false);
        add(Rule.WX,3,"甲",now,true);
        add(Rule.WX,4,"乙",now,false);
        waitMs(5500);
        assertNull(shadowOf(nm).getNotification(100));
        assertFalse(Trace.log(app).contains("已请求振动"));
    }
    @Test public void optInAndPowerModeAndPermissionGates() {
        assertFalse(o.saverWatch());
        shadowOf(pm).setIsPowerSaveMode(false);
        o.p.edit().putBoolean("saverWatch",true).apply();
        Keeper.sync(app);
        assertFalse(keeper.watch.running());
        shadowOf(pm).setIsPowerSaveMode(true);
        app.sendBroadcast(new Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED));
        waitMs(50);
        assertTrue(keeper.watch.running());
        PowerManager.WakeLock held=ShadowPowerManager.getLatestWakeLock();
        assertTrue(held.isHeld());
        shadowOf(pm).setIsPowerSaveMode(false);
        app.sendBroadcast(new Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED));
        waitMs(50);
        assertFalse(held.isHeld());
        shadowOf(pm).setIsPowerSaveMode(true);
        Keeper.sync(app);
        assertTrue(keeper.watch.running());
        shadowOf(nm).setNotificationListenerAccessGranted(new ComponentName(app,Listener.class),false);
        waitMs(5100);
        assertFalse(keeper.watch.running());
    }
    @Test public void expiryDoesNotRenewOnServiceSync() {
        enable();
        PowerManager.WakeLock held=ShadowPowerManager.getLatestWakeLock();
        waitMs(SaverWatch.WINDOW+100);
        assertFalse(held.isHeld());
        Keeper.sync(app);
        assertFalse(keeper.watch.running());
    }
    @Test public void screenOffStartsProtectionAndPausingStopsIt() {
        shadowOf(pm).setIsInteractive(true);
        o.p.edit().putBoolean("saverWatch",true).apply();
        Keeper.sync(app);
        assertFalse(keeper.watch.running());
        shadowOf(pm).setIsInteractive(false);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        waitMs(100);
        assertTrue(keeper.watch.running());
        PowerManager.WakeLock held=ShadowPowerManager.getLatestWakeLock();
        add(Rule.WX,1,"甲",System.currentTimeMillis(),false);
        o.p.edit().putBoolean("active",false).apply();
        Keeper.sync(app);
        assertFalse(held.isHeld());
        waitMs(6000);
        assertNull(shadowOf(nm).getNotification(100));
    }
    @Test public void dndRemainsSilent() {
        enable();
        o.p.edit().putInt("mode",Rule.RING).apply();
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        add(Rule.WX,1,"甲",System.currentTimeMillis(),false);
        waitMs(5100);
        assertTrue(Trace.log(app).contains("免打扰期间只发送卡片"));
        assertFalse(shadowOf(app.getSystemService(Vibrator.class)).isVibrating());
    }
    @Test public void ringAndFullscreenWhenExplicitlyEnabled() {
        enable();
        ShadowMediaPlayer.setMediaInfoProvider(data->new ShadowMediaPlayer.MediaInfo(1550,0));
        audio.setStreamVolume(AudioManager.STREAM_ALARM,3,0);
        o.p.edit().putInt("mode",Rule.RING).putBoolean("light",true).putBoolean("full",true).apply();
        add(Rule.WX,1,"甲",System.currentTimeMillis(),false);
        waitMs(5100);
        assertTrue(Trace.log(app),Trace.log(app).contains("已请求响铃"));
        if (Cover.permitted(app)) assertNotNull(shadowOf(nm).getNotification(100).fullScreenIntent);
        assertEquals(AudioManager.RINGER_MODE_SILENT,audio.getRingerMode());
    }
}
