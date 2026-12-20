package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={31,35})
public class AccessTest {
    Application app;
    NotificationManager nm;
    Options o;
    ComponentName listener;
    @Before public void fresh() {
        app=RuntimeEnvironment.getApplication();
        nm=app.getSystemService(NotificationManager.class);
        listener=new ComponentName(app,Listener.class);
        o=new Options(app);
        o.p.edit().clear().apply();
        shadowOf(nm).setNotificationsEnabled(true);
        shadowOf(app.getSystemService(PowerManager.class)).setIgnoringBatteryOptimizations(app.getPackageName(),true);
        shadowOf(nm).setNotificationListenerAccessGranted(listener,false);
        ShadowSettings.setCanDrawOverlays(false);
        ShadowBuild.setManufacturer("generic");
        ShadowBuild.setBrand("generic");
    }
    private TextView find(View v,String text) {
        return find(v,text,false);
    }
    private TextView find(View v,String text,boolean clickable) {
        if (v.getVisibility()!=View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView)v).getText().toString().contains(text)
            && (!clickable || v.isClickable())) return (TextView)v;
        if (v instanceof ViewGroup) {
            ViewGroup p=(ViewGroup)v;
            for (int i=0;i<p.getChildCount();i++) {
                TextView found=find(p.getChildAt(i),text,clickable);
                if (found!=null) return found;
            }
        }
        return null;
    }
    private TextView item(Activity a,String key) { return find(a.findViewById(android.R.id.content),key); }
    private void click(Activity a,String text) {
        TextView v=find(a.findViewById(android.R.id.content),text,true);
        assertNotNull(text,v);
        assertTrue(text,v.isEnabled());
        if (v instanceof CheckBox) {
            boolean before=((CheckBox)v).isChecked();
            v.performClick();
            assertNotEquals(before,((CheckBox)v).isChecked());
        } else assertTrue(text,v.performClick());
        shadowOf(Looper.getMainLooper()).idle();
    }
    private ActivityController<Access> intro() {
        return Robolectric.buildActivity(Access.class,new Intent(app,Access.class).putExtra("intro",true)).setup();
    }
    private Intent take(String action) {
        Intent i=shadowOf(app).getNextStartedActivity();
        assertNotNull(action,i);
        assertEquals(action,i.getAction());
        return i;
    }
    private void result(Access a,Intent i) {
        shadowOf(a).receiveResult(i,Activity.RESULT_CANCELED,null);
        shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void introOnceAndAllDebuggingOutsideHome() {
        try (ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()) {
            assertEquals(Access.class.getName(),take(null).getComponent().getClassName());
            assertFalse(Access.firstLaunch(app));
            for (String key:new String[]{"测试","诊断","识别结果","通知监听","连接","服务运行","省电","电池优化","上次全屏"})
                assertNull(key,item(c.get(),key));
            click(c.get(),"开发者工具");
            assertEquals(Diagnostics.class.getName(),take(null).getComponent().getClassName());
            click(c.get(),"权限管理");
            assertEquals(Access.class.getName(),take(null).getComponent().getClassName());
        }
        try (ActivityController<Main> c=Robolectric.buildActivity(Main.class).setup()) {
            assertNull(shadowOf(app).getNextStartedActivity());
        }
        try (ActivityController<Diagnostics> c=Robolectric.buildActivity(Diagnostics.class).setup()) {
            for (String key:new String[]{"测试提醒","重新连接","锁屏诊断","最近的识别结果","10 秒后"})
                assertNotNull(key,item(c.get(),key));
            click(c.get(),"开始 15 分钟诊断");
            assertTrue(Trace.active(app));
            click(c.get(),"结束诊断");
            assertFalse(Trace.active(app));
        }
    }
    @Test public void skipGrantedUpgradeAndKeepChoices() {
        shadowOf(nm).setNotificationListenerAccessGranted(listener,true);
        ShadowSettings.setCanDrawOverlays(true);
        o.p.edit().putString("name","甲").putBoolean("compat",true).putBoolean("full",false).apply();
        assertFalse(Access.firstLaunch(app));
        try (ActivityController<Access> c=Robolectric.buildActivity(Access.class).setup()) {
            assertNull(item(c.get(),"开始授权"));
            assertNull(item(c.get(),"悬浮窗"));
            assertNull(shadowOf(app).getNextStartedActivity());
            assertTrue(o.compatibility());
            assertFalse(o.full());
        }
    }
    @Test public void saverSwitchIsOptionalAndDoesNotRequestMorePermissions() {
        try (ActivityController<Access> c=Robolectric.buildActivity(Access.class).setup()) {
            Switch toggle=(Switch)item(c.get(),"省电模式增强");
            assertFalse(toggle.isChecked());
            toggle.performClick();
            assertTrue(o.saverWatch());
            c.recreate();
            toggle=(Switch)item(c.get(),"省电模式增强");
            assertTrue(toggle.isChecked());
            toggle.performClick();
            assertFalse(o.saverWatch());
            assertNull(shadowOf(app).getNextStartedActivity());
        }
    }
    @Test public void completeSequenceIncludingDenialAndNoLoop() {
        shadowOf(nm).setNotificationsEnabled(false);
        try (ActivityController<Access> c=intro()) {
            Access a=c.get();
            click(a,"开始授权");
            click(a,"去设置");
            if (Build.VERSION.SDK_INT>=33) {
                ShadowActivity.PermissionsRequest post=shadowOf(a).getLastRequestedPermission();
                assertArrayEquals(new String[]{"android.permission.POST_NOTIFICATIONS"},post.requestedPermissions);
                take("android.content.pm.action.REQUEST_PERMISSIONS");
                shadowOf(nm).setNotificationsEnabled(true);
                a.onRequestPermissionsResult(post.requestCode,post.requestedPermissions,new int[]{0});
                shadowOf(Looper.getMainLooper()).idle();
            } else {
                Intent post=take(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                shadowOf(nm).setNotificationsEnabled(true);
                result(a,post);
            }
            click(a,"去设置");
            result(a,take(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            if (Build.VERSION.SDK_INT>=34 && !Cover.permitted(app)) {
                click(a,"去设置");
                result(a,take(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT));
            }
            click(a,"去设置");
            Intent overlay=take(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            ShadowSettings.setCanDrawOverlays(true);
            result(a,overlay);
            assertTrue(o.compatibility());
            assertNotNull(item(a,"继续授权"));
            assertNotNull(item(a,"还缺少通知权限"));
            assertNull(shadowOf(app).getNextStartedActivity());
            click(a,"继续授权");
            click(a,"去设置");
            take(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            assertNull(shadowOf(app).getNextStartedActivity());
        }
    }
    @Test @Config(sdk=31) public void huaweiExplicitConfirmationAndOptionalOverlay() {
        ShadowBuild.setManufacturer("HUAWEI");
        shadowOf(nm).setNotificationListenerAccessGranted(listener,true);
        try (ActivityController<Access> c=intro()) {
            Access a=c.get();
            click(a,"启用锁屏兼容显示");
            click(a,"开始授权");
            assertNotNull(item(a,"两个开关"));
            click(a,"跳过此项");
            assertFalse(o.p.getBoolean("popupChecked",false));
            click(a,"打开应用启动管理");
            Intent huawei=take(null);
            assertEquals("com.huawei.systemmanager",huawei.getComponent().getPackageName());
            result(a,huawei);
            assertFalse(o.p.getBoolean("startupChecked",false));
            click(a,"已确认开启");
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(o.p.getBoolean("startupChecked",false));
            assertNull(shadowOf(app).getNextStartedActivity());
            assertFalse(o.compatibility());
        }
    }
    @Test @Config(sdk=31) public void returningFromSettingsAfterRotationContinuesOnce() {
        try (ActivityController<Access> c=intro()) {
            click(c.get(),"开始授权");
            click(c.get(),"去设置");
            take(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            c.recreate();
            assertNull(shadowOf(app).getNextStartedActivity());
            shadowOf(nm).setNotificationListenerAccessGranted(listener,true);
            c.get().onActivityResult(61,Activity.RESULT_CANCELED,null);
            c.get().onActivityResult(61,Activity.RESULT_CANCELED,null);
            shadowOf(Looper.getMainLooper()).idle();
            click(c.get(),"去设置");
            take(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            assertNull(shadowOf(app).getNextStartedActivity());
        }
    }
    @Test @Config(sdk=31) public void upgradeGuidesPopupOnceAndPreservesSettings() {
        ShadowBuild.setManufacturer("HUAWEI");
        o.p.edit().putBoolean("accessSeen",true).putBoolean("compat",true)
            .putBoolean("startupChecked",true).putBoolean("saverWatch",true).putString("name","甲").apply();
        shadowOf(nm).setNotificationListenerAccessGranted(listener,true);
        ShadowSettings.setCanDrawOverlays(true);
        assertTrue(Access.firstLaunch(app));
        assertFalse(Access.firstLaunch(app));
        try (ActivityController<Access> c=intro()) {
            click(c.get(),"开始授权");
            assertNotNull(item(c.get(),"其他权限"));
            click(c.get(),"打开一声的应用信息");
            Intent i=take(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            assertEquals("package:"+app.getPackageName(),i.getDataString());
            result(c.get(),i);
            assertFalse(o.p.getBoolean("popupChecked",false));
            c.recreate();
            click(c.get(),"已确认开启");
            assertTrue(o.p.getBoolean("popupChecked",false));
            assertTrue(o.saverWatch() && o.compatibility());
            assertEquals("甲",o.people().get(0));
            assertNotNull(item(c.get(),"已手动确认"));
            assertNull(item(c.get(),"继续授权"));
        }
    }
    @Test @Config(sdk=31) public void huaweiNewUserCanCompleteAllSteps() {
        ShadowBuild.setBrand("HUAWEI");
        shadowOf(app.getSystemService(PowerManager.class)).setIgnoringBatteryOptimizations(app.getPackageName(),false);
        try (ActivityController<Access> c=intro()) {
            Access a=c.get();
            click(a,"开始授权");
            click(a,"去设置");
            shadowOf(nm).setNotificationListenerAccessGranted(listener,true);
            result(a,take(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            click(a,"去设置");
            ShadowSettings.setCanDrawOverlays(true);
            result(a,take(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            click(a,"打开一声的应用信息");
            result(a,take(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
            click(a,"已确认开启");
            click(a,"打开应用启动管理");
            result(a,take(null));
            click(a,"已确认开启");
            assertNotNull(item(a,"可以先跳过"));
            click(a,"去设置");
            shadowOf(app.getSystemService(PowerManager.class)).setIgnoringBatteryOptimizations(app.getPackageName(),true);
            result(a,take(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            assertNotNull(item(a,"已完成设置"));
            assertFalse(o.saverWatch());
            assertFalse(o.active());
            assertNull(shadowOf(app).getNextStartedActivity());
        }
    }
    @Test public void nonHuaweiNoVendorRowsOrAutomaticLaunch() {
        try (ActivityController<Access> c=intro()) {
            assertNull(item(c.get(),"后台弹窗"));
            assertNull(item(c.get(),"应用启动管理"));
            click(c.get(),"开始授权");
            assertNull(shadowOf(app).getNextStartedActivity());
            if (Build.VERSION.SDK_INT>=33) assertNotNull(item(c.get(),"灰色"));
            click(c.get(),"权限清单");
            assertNotNull(item(c.get(),"还缺少通知权限"));
            assertNull(shadowOf(app).getNextStartedActivity());
        }
    }
}
