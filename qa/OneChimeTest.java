package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.*;
import android.service.notification.StatusBarNotification;
import android.widget.*;
import java.util.Arrays;
import java.time.Duration;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import static org.robolectric.Shadows.shadowOf;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={31,35})
public class OneChimeTest {
    Application app;
    NotificationManager nm;
    Options o;
    AudioManager audio;
    @Before public void setup() {
        Chime.releaseScreen();
        Cover.cancelPending();
        ShadowSettings.setCanDrawOverlays(false);
        app=RuntimeEnvironment.getApplication();
        o=new Options(app);
        nm=app.getSystemService(NotificationManager.class);
        audio=app.getSystemService(AudioManager.class);
        shadowOf(nm).setNotificationListenerAccessGranted(new ComponentName(app,Listener.class),true);
        shadowOf(nm).setNotificationPolicyAccessGranted(true);
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        audio.setRingerMode(AudioManager.RINGER_MODE_SILENT);
        o.p.edit().clear().putString("name","甲").putBoolean("active",true).apply();
    }
    @Test public void oldSettingsAndContactEditing() {
        assertTrue(o.active());
        assertTrue(o.keep());
        assertEquals(Rule.FOLLOW,o.mode());
        assertEquals(Arrays.asList("甲"),o.people());
        assertTrue(o.edit(null,"乙",4));
        assertFalse(o.edit(null,"乙",1));
        assertFalse(o.edit("甲","乙",3));
        assertEquals(4,new Options(app).rhythm("乙"));
        assertTrue(o.edit("乙","丙",2));
        assertEquals(Arrays.asList("甲","丙"),o.people());
        assertEquals(2,o.rhythm("丙"));
        assertTrue(o.edit("甲",null,0));
        assertTrue(o.active());
        assertTrue(o.edit("丙",null,0));
        assertFalse(o.active());
    }
    @Test public void classModeNeverConfiguresAudio() {
        o.p.edit().putInt("mode",Rule.CLASS).apply();
        o.edit("甲","甲",3);
        for (int ringer:new int[]{0,1,2}) {
            audio.setRingerMode(ringer);
            int volume=audio.getStreamVolume(AudioManager.STREAM_ALARM);
            assertEquals("已请求振动",Chime.send(app,"甲",true,null));
            assertTrue(Chime.safeCard(app));
            assertEquals(Chime.QUIET,shadowOf(nm).getNotification(2).getChannelId());
            assertEquals(ringer,audio.getRingerMode());
            assertEquals(volume,audio.getStreamVolume(AudioManager.STREAM_ALARM));
            assertArrayEquals(Rule.waves[3],shadowOf(app.getSystemService(Vibrator.class)).getPattern());
        }
    }
    @Test public void dndHonoredEvenIfRingOptedIn() {
        o.p.edit().putInt("mode",Rule.RING).apply();
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        assertEquals("免打扰期间只发送卡片",Chime.send(app,"甲",true,null));
        assertFalse(shadowOf(app.getSystemService(Vibrator.class)).isVibrating());
    }
    @Test public void zeroAlarmVolumeStaysZero() {
        o.p.edit().putInt("mode",Rule.RING).apply();
        audio.setStreamVolume(AudioManager.STREAM_ALARM,0,0);
        assertTrue(Chime.send(app,"甲",true,null).contains("闹钟音量"));
        assertEquals(0,audio.getStreamVolume(AudioManager.STREAM_ALARM));
        assertEquals(0,audio.getRingerMode());
    }
    @Test public void explicitSoundInSilentMode() {
        ShadowMediaPlayer.setMediaInfoProvider(data->new ShadowMediaPlayer.MediaInfo(1550,0));
        MediaPlayer[] started=new MediaPlayer[1];
        ShadowMediaPlayer.setCreateListener((p,s)->started[0]=p);
        audio.setStreamVolume(AudioManager.STREAM_ALARM,3,0);
        o.p.edit().putInt("mode",Rule.CLASS).apply();
        Chime.send(app,"甲",true,null);
        assertNull(started[0]);
        o.p.edit().putInt("mode",Rule.RING).apply();
        assertTrue(Chime.send(app,"甲",true,null).contains("已请求响铃"));
        assertNotNull(started[0]);
        assertTrue(started[0].isPlaying());
        assertEquals(AudioAttributes.USAGE_ALARM,shadowOf(started[0]).getAudioAttributes().getUsage());
        assertEquals(.25f,shadowOf(started[0]).getLeftVolume(),.001f);
        assertEquals(3,audio.getStreamVolume(AudioManager.STREAM_ALARM));
        assertEquals(0,audio.getRingerMode());
        Chime.stop();
    }
    @Test public void confirmationRequiredForSound() {
        try (org.robolectric.android.controller.ActivityController<Main> activity=Robolectric.buildActivity(Main.class).setup()) {
            Main ui=activity.get();
            ui.findViewById(11).performClick();
            assertEquals(Rule.CLASS,o.mode());
            ui.findViewById(12).performClick();
            assertEquals(Rule.CLASS,o.mode());
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Rule.RING,o.mode());
            ui.edit("甲");
            assertNotNull(ShadowAlertDialog.getLatestAlertDialog());
        }
    }
    @Test public void stickyAndDelayedWhileTaskRemoved() {
        o.p.edit().putInt("mode",Rule.CLASS).apply();
        Keeper k=Robolectric.buildService(Keeper.class).create().get();
        assertEquals(Service.START_STICKY,k.onStartCommand(null,0,1));
        assertEquals(Keeper.STATUS,shadowOf(k).getLastForegroundNotificationId());
        k.schedule();
        k.onTaskRemoved(new Intent());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9));
        assertNull(shadowOf(nm).getNotification(2));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertNotNull(shadowOf(nm).getNotification(2));
        assertFalse(Keeper.testing());
        k.schedule();
        o.p.edit().putBoolean("active",false).apply();
        Keeper.sync(app);
        assertFalse(Keeper.testing());
        assertNull(Keeper.instance);
        assertEquals(Service.START_NOT_STICKY,k.onStartCommand(null,0,2));
        k.onDestroy();
    }
    @Test public void restartHonorsSwitchAndPermission() {
        Restore receiver=new Restore();
        receiver.onReceive(app,new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertEquals(Keeper.class.getName(),shadowOf(app).getNextStartedService().getComponent().getClassName());
        o.p.edit().putBoolean("keep",false).apply();
        receiver.onReceive(app,new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNull(shadowOf(app).getNextStartedService());
        o.p.edit().putBoolean("keep",true).apply();
        shadowOf(nm).setNotificationListenerAccessGranted(new ComponentName(app,Listener.class),false);
        receiver.onReceive(app,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertNull(shadowOf(app).getNextStartedService());
    }
    StatusBarNotification fake(String source,String title) {
        Notification n=new Notification.Builder(app,"fake").setContentTitle(title).setContentText("private text").build();
        return new StatusBarNotification(source,source,0,null,123,1,0,n,android.os.Process.myUserHandle(),123);
    }
    @Test public void twoWeChatNotificationsDifferentRhythms() {
        Listener listener=Robolectric.buildService(Listener.class).create().get();
        o.edit(null,"乙",3);
        listener.onNotificationPosted(fake("other","甲"));
        listener.onNotificationPosted(fake(Rule.WX,"丙"));
        assertEquals(0,shadowOf(nm).size());
        listener.onNotificationPosted(fake(Rule.WX,"甲"));
        listener.onNotificationPosted(fake(Rule.WX,"乙"));
        assertEquals(2,shadowOf(nm).size());
        for (int i=0;i<2;i++) {
            Notification n=shadowOf(nm).getNotification(100+i);
            assertArrayEquals(Rule.waves[i*3],nm.getNotificationChannel(n.getChannelId()).getVibrationPattern());
            assertFalse(n.extras.toString().contains("private text"));
        }
        listener.onNotificationPosted(fake(Rule.WX,"甲"));
        assertTrue(Listener.last.contains("合并"));
    }
    @Test public void timingTraceOnlyRecordsStates() {
        Trace.clear(app);
        Listener listener=Robolectric.buildService(Listener.class).create().get();
        listener.onNotificationPosted(fake(Rule.WX,"乙"));
        assertEquals("",Trace.log(app));
        Trace.begin(app);
        Trace.received(app,100000,110000);
        listener.onNotificationPosted(fake(Rule.WX,"甲"));
        String rows=Trace.log(app);
        assertTrue(rows.contains("10000 毫秒"));
        assertTrue(rows.contains("关注匹配"));
        assertFalse(rows.contains("甲"));
        assertFalse(rows.contains("private text"));
        for (int i=0;i<60;i++) Trace.event(app,"test"+i);
        assertEquals(45,Trace.log(app).split("\n").length);
        Trace.end(app);
        String ended=Trace.log(app);
        listener.onNotificationPosted(fake(Rule.WX,"甲"));
        assertEquals(ended,Trace.log(app));
        Trace.clear(app);
        assertEquals("",Trace.log(app));
    }
    @Test public void screenOffDelayedTestOnlyFiresOnce() {
        o.p.edit().putInt("mode",Rule.CLASS).putBoolean("full",false).apply();
        Trace.begin(app);
        Keeper k=Robolectric.buildService(Keeper.class).create().get();
        k.onStartCommand(null,0,1);
        k.schedule();
        k.onTaskRemoved(new Intent());
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
        shadowOf(app.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12));
        String log=Trace.log(app);
        assertTrue(log,log.contains("最近任务划掉"));
        assertTrue(log,log.contains("熄屏锁定"));
        assertEquals(log,1,log.split("延时测试执行",-1).length-1);
        assertEquals(log,1,log.split("已请求振动",-1).length-1);
        assertEquals(log,1,log.split("已请求锁屏亮屏",-1).length-1);
        assertFalse(Keeper.testing());
        k.schedule();
        k.cancelTest();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12));
        assertEquals(1,Trace.log(app).split("延时测试执行",-1).length-1);
        k.onDestroy();
    }
    @Test public void sameSlotUpdatedAfterUnlock() {
        Trace.begin(app);
        Listener listener=Robolectric.buildService(Listener.class).create().get();
        shadowOf(app.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        listener.onNotificationPosted(fake(Rule.WX,"微信"));
        assertEquals(0,shadowOf(nm).size());
        shadowOf(app.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        listener.onNotificationPosted(fake(Rule.WX,"甲"));
        assertEquals(1,shadowOf(nm).size());
        String log=Trace.log(app);
        assertTrue(log,log.contains("解锁后匹配"));
        assertFalse(log.contains("甲"));
        assertFalse(log.contains("private text"));
    }
    private void lockPhone() {
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
        shadowOf(app.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        audio.setMode(AudioManager.MODE_NORMAL);
        Trace.begin(app);
    }
    @Test public void lightForWatchedOnlyAndRelease() {
        lockPhone();
        assertTrue(o.light());
        o.p.edit().putBoolean("full",false).apply();
        o.p.edit().putInt("mode",Rule.CLASS).apply();
        Listener listener=Robolectric.buildService(Listener.class).create().get();
        listener.onNotificationPosted(fake("other","甲"));
        listener.onNotificationPosted(fake(Rule.WX,"乙"));
        assertFalse(Trace.log(app).contains("已请求锁屏亮屏"));
        listener.onNotificationPosted(fake(Rule.WX,"甲"));
        PowerManager.WakeLock wake=ShadowPowerManager.getLatestWakeLock();
        assertEquals("OneChime:screen",shadowOf(wake).getTag());
        assertTrue(wake.isHeld());
        assertTrue(app.getSystemService(KeyguardManager.class).isKeyguardLocked());
        Notification n=shadowOf(nm).getNotification(100);
        assertNull(n.fullScreenIntent);
        assertEquals(Notification.VISIBILITY_PRIVATE,n.visibility);
        assertFalse(n.extras.toString().contains("甲"));
        assertFalse(n.extras.toString().contains("private text"));
        assertTrue(Chime.safeCard(app));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        assertTrue(wake.isHeld());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertFalse(wake.isHeld());
    }
    @Test public void noWakeWhileDisabledUnlockedOrScreenOn() {
        lockPhone();
        o.p.edit().putBoolean("light",false).apply();
        Chime.send(app,"甲",true,null);
        assertFalse(new Options(app).light());
        assertNotNull(shadowOf(nm).getNotification(2));
        o.p.edit().putBoolean("light",true).apply();
        shadowOf(app.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        Chime.send(app,"甲",true,null);
        shadowOf(app.getSystemService(KeyguardManager.class)).setKeyguardLocked(true);
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        Chime.send(app,"甲",true,null);
        assertFalse(Trace.log(app).contains("已请求锁屏亮屏"));
    }
    @Test public void noWakeInDndOrCalls() {
        lockPhone();
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        Chime.send(app,"甲",true,null);
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
        Chime.send(app,"甲",true,null);
        assertFalse(Trace.log(app).contains("已请求锁屏亮屏"));
        assertEquals(2,Trace.log(app).split("跳过亮屏",-1).length-1);
    }
    @Test public void multipleMessagesDoNotExtendScreenLock() {
        lockPhone();
        o.p.edit().putBoolean("full",false).apply();
        o.edit(null,"乙",1);
        Chime.send(app,"甲",false,null);
        PowerManager.WakeLock first=ShadowPowerManager.getLatestWakeLock();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        Chime.send(app,"乙",false,null);
        assertEquals(1,Trace.log(app).split("已请求锁屏亮屏",-1).length-1);
        assertEquals(2,shadowOf(nm).size());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
        assertFalse(first.isHeld());
    }
    @Test public void fullScreenAndFallback() {
        lockPhone();
        o.p.edit().putInt("mode",Rule.CLASS).apply();
        assertTrue(o.full());
        Chime.send(app,"甲",false,null);
        Notification n=shadowOf(nm).getNotification(100);
        assertNotNull(n);
        if (Build.VERSION.SDK_INT<34 || Cover.permitted(app)) {
            assertNotNull(n.fullScreenIntent);
            Intent i=shadowOf(n.fullScreenIntent).getSavedIntent();
            assertEquals(Cover.class.getName(),i.getComponent().getClassName());
            assertFalse(i.getExtras().toString().contains("甲"));
            try (org.robolectric.android.controller.ActivityController<Cover> ctrl=Robolectric.buildActivity(Cover.class,i).setup()) {
                assertFalse(ctrl.get().isFinishing());
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8));
                assertTrue(ctrl.get().isFinishing());
                assertTrue(app.getSystemService(KeyguardManager.class).isKeyguardLocked());
            }
        } else {
            assertNull(n.fullScreenIntent);
            assertTrue(Trace.log(app).contains("保留普通亮屏"));
        }
        assertTrue(shadowOf(nm).getNotification(100).extras.toString().indexOf("甲")<0);
    }
    private void startCompatibleAlert() {
        lockPhone();
        ShadowSettings.setCanDrawOverlays(true);
        o.p.edit().putBoolean("compat",true).putInt("mode",Rule.CLASS).apply();
        Chime.send(app,"甲",false,null);
    }
    @Test @Config(sdk=31) public void missingFullScreenRetriesOnlyOnceWhileLocked() {
        startCompatibleAlert();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
        assertNull(shadowOf(app).getNextStartedActivity());
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        Intent retry=shadowOf(app).getNextStartedActivity();
        assertNotNull(retry);
        assertEquals(Cover.class.getName(),retry.getComponent().getClassName());
        assertTrue(retry.getBooleanExtra("compat",false));
        assertFalse(retry.getExtras().toString().contains("甲"));
        try (org.robolectric.android.controller.ActivityController<Cover> ctrl=Robolectric.buildActivity(Cover.class,retry).setup()) {
            assertFalse(ctrl.get().isFinishing());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3));
            assertNull(shadowOf(app).getNextStartedActivity());
            assertTrue(app.getSystemService(KeyguardManager.class).isKeyguardLocked());
        }
    }
    @Test @Config(sdk=31) public void lockScreenLitJustBeforeWeChat() {
        lockPhone();
        ShadowSettings.setCanDrawOverlays(true);
        o.p.edit().putBoolean("compat",true).apply();
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        Cover.screenOn();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        Chime.send(app,"甲",false,null);
        assertNotNull(shadowOf(nm).getNotification(100).fullScreenIntent);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1200));
        assertTrue(shadowOf(app).getNextStartedActivity().getBooleanExtra("compat",false));
        Cover.cancelPending();
        Cover.screenOn();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        Chime.send(app,"甲",false,null);
        assertNull(shadowOf(nm).getNotification(100).fullScreenIntent);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertNull(shadowOf(app).getNextStartedActivity());
    }
    @Test @Config(sdk=31) public void retryNeedsOptInAndPermission() {
        lockPhone();
        ShadowSettings.setCanDrawOverlays(true);
        Chime.send(app,"甲",false,null);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertNull(shadowOf(app).getNextStartedActivity());
        startCompatibleAlert();
        ShadowSettings.setCanDrawOverlays(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertNull(shadowOf(app).getNextStartedActivity());
    }
    @Test @Config(sdk=31) public void noRetryAfterUnlockOrCancel() {
        startCompatibleAlert();
        shadowOf(app.getSystemService(KeyguardManager.class)).setKeyguardLocked(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertNull(shadowOf(app).getNextStartedActivity());
        startCompatibleAlert();
        Cover.cancelPending();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertNull(shadowOf(app).getNextStartedActivity());
    }
    @Test @Config(sdk=31) public void focusedAndPaintedCoverSuppressesRetry() throws Exception {
        startCompatibleAlert();
        Notification n=shadowOf(nm).getNotification(100);
        Intent i=shadowOf(n.fullScreenIntent).getSavedIntent();
        try (org.robolectric.android.controller.ActivityController<Cover> ctrl=Robolectric.buildActivity(Cover.class,i).setup()) {
            ctrl.get().onWindowFocusChanged(true);
            Art.worker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            Scene view=(Scene)((android.view.ViewGroup)ctrl.get().findViewById(android.R.id.content)).getChildAt(0);
            view.layout(0,0,540,1200);
            view.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(540,1200,android.graphics.Bitmap.Config.ARGB_8888)));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
            assertTrue(Trace.log(app),Trace.log(app).contains("背景和头像已绘制"));
            assertNull(shadowOf(app).getNextStartedActivity());
        }
    }
    @Test public void studioAndPreviewDoNotRequireLock() throws Exception {
        try (org.robolectric.android.controller.ActivityController<Studio> ctrl=Robolectric.buildActivity(Studio.class).setup()) {
            assertFalse(ctrl.get().isFinishing());
            try (org.robolectric.android.controller.ActivityController<Cover> pv=Robolectric.buildActivity(Cover.class,Cover.preview(app,-1)).setup()) {
                Art.worker.submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8));
                assertFalse(pv.get().isFinishing());
                ((android.view.ViewGroup)pv.get().findViewById(android.R.id.content)).getChildAt(0).performClick();
                assertTrue(pv.get().isFinishing());
            }
        }
    }
    @Test public void noFullScreenWhenUserIsBusy() {
        lockPhone();
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
        Chime.send(app,"甲",false,null);
        assertNull(shadowOf(nm).getNotification(100).fullScreenIntent);
        shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
        o.p.edit().putBoolean("light",false).apply();
        Chime.send(app,"甲",false,null);
        assertNull(shadowOf(nm).getNotification(100).fullScreenIntent);
        o.p.edit().putBoolean("light",true).apply();
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        Chime.send(app,"甲",false,null);
        assertNull(shadowOf(nm).getNotification(100).fullScreenIntent);
    }
    @Test public void photosFollowRenameAndResetIndependently() throws Exception {
        assertTrue(o.edit(null,"乙",1));
        String id=o.ensureStyle("甲");
        assertFalse(id.equals(o.style("乙")));
        android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(96,96,android.graphics.Bitmap.Config.ARGB_8888);
        Art.store(app,id,true,b);
        Art.store(app,id,false,b);
        assertTrue(o.edit("甲","丙",2));
        assertEquals(id,o.style("丙"));
        assertTrue(Art.custom(app,id,true));
        assertTrue(Art.custom(app,id,false));
        assertFalse(Art.custom(app,o.style("乙"),true));
        Art.reset(app,id,true);
        assertFalse(Art.custom(app,id,true));
        assertTrue(Art.custom(app,id,false));
        assertNotNull(Art.read(app,id,true));
        Art.reset(app,id,false);
        assertNotNull(Art.read(app,id,false));
    }
}
