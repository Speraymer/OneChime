package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.view.*;

public final class Cover extends Activity {
    static final long DISPLAY_MS=7000;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable close=this::finish;
    private boolean preview;
    private Scene scene;
    private static Request current;
    private static long sequence;
    private static long litAt=-1;
    static String status="";
    private boolean focused,painted,reported;

    static void screenOn() {
        litAt=SystemClock.elapsedRealtime();
    }
    static void cancelPending() {
        if (current!=null && !current.shown && current.awaitingResult)
            status="显示前已取消";
        current=null;
        litAt=-1;
        sequence++;
    }

    static boolean permitted(Context c) {
        return Build.VERSION.SDK_INT<34 || c.getSystemService(NotificationManager.class).canUseFullScreenIntent();
    }
    static boolean eligible(Context c) {
        Options o=new Options(c);
        return o.active() && o.light() && o.full()
            && c.getSystemService(KeyguardManager.class).isKeyguardLocked()
            && !Chime.interrupted(c)
            && c.getSystemService(AudioManager.class).getMode()==AudioManager.MODE_NORMAL;
    }
    static Request prepare(Context c,Notification.Builder n,String id,int index,boolean test) {
        try {
            if (!eligible(c)) return null;
            if (c.getSystemService(PowerManager.class).isInteractive()) {
                // A notification can wake the keyguard just before the listener runs.
                if (current!=null || litAt<0 || SystemClock.elapsedRealtime()-litAt>1500
                    || !new Options(c).compatibility() || !Settings.canDrawOverlays(c)) return null;
                Trace.event(c,"锁屏刚点亮，继续请求全屏提醒");
            }
            if (!permitted(c)) {
                status="请先允许全屏通知";
                Trace.event(c,"系统未授权全屏提醒，保留普通亮屏");
                return null;
            }
            NotificationChannel ch=c.getSystemService(NotificationManager.class).getNotificationChannel(id);
            Intent show=new Intent(c,Cover.class).putExtra("index",index)
                .putExtra("issued",SystemClock.elapsedRealtime()).putExtra("seq",++sequence)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    |Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            current=new Request(c.getApplicationContext(),show);
            status="正在等待全屏页显示";
            Art.prepare(c.getApplicationContext(),appearance(c,show));
            if (ch==null || ch.getImportance()<NotificationManager.IMPORTANCE_HIGH) {
                status="通知类别优先级较低，请检查横幅和锁屏通知";
                Trace.event(c,"通知类别重要程度不足，未提交系统全屏通知");
                return current;
            }
            PendingIntent pi=PendingIntent.getActivity(c,test?10:1000+index,show,
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            n.setFullScreenIntent(pi,true);
            current.attached=true;
            return current;
        } catch (RuntimeException e) {
            Trace.event(c,"无法申请全屏，保留普通亮屏");
            cancelPending();
            return null;
        }
    }
    static final class Request {
        final Context app;
        final Intent intent;
        boolean attached,shown,awaitingResult=true;
        Request(Context c,Intent i) { app=c; intent=i; }
        boolean waiting() {
            return current==this && !shown &&
                SystemClock.elapsedRealtime()-intent.getLongExtra("issued",0)<4000 && eligible(app);
        }
        void monitor() {
            Handler main=new Handler(Looper.getMainLooper());
            main.postDelayed(()->{
                if (!waiting()) return;
                Trace.event(app,"尚未确认全屏图片显示");
                if (!new Options(app).compatibility() || !Settings.canDrawOverlays(app)) {
                    Trace.event(app,"兼容显示未启用或未获悬浮窗授权");
                    awaitingResult=false;
                    if (attached) status=new Options(app).compatibility()?"请允许一声使用悬浮窗权限":"未确认全屏显示，可在全屏设置开启兼容显示";
                    return;
                }
                try {
                    if (!permitted(app)) return;
                    app.startActivity(new Intent(intent).putExtra("compat",true));
                    status="已请求兼容显示，等待页面出现";
                    Trace.event(app,"已请求兼容显示");
                } catch (RuntimeException e) {
                    awaitingResult=false;
                    status="系统拒绝启动全屏页";
                    Trace.event(app,status);
                }
            },1150);
            main.postDelayed(()->{
                if (!waiting() || !awaitingResult) return;
                awaitingResult=false;
                if (new Options(app).compatibility() && Settings.canDrawOverlays(app))
                    status="仍未确认全屏显示，请检查系统的后台弹窗限制";
                Trace.event(app,"未确认锁屏页展示，请检查全屏通知和后台弹窗权限");
            },3000);
        }
    }
    static Intent preview(Context c,int index) {
        return new Intent(c,Cover.class).putExtra("preview",true).putExtra("index",index);
    }
    private static String appearance(Context c,Intent i) {
        Options o=new Options(c);
        java.util.List<String> people=o.people();
        int index=i.getIntExtra("index",-1);
        return index>=0 && index<people.size()?o.style(people.get(index)):Art.SHARED;
    }
    private boolean valid(Intent i) {
        long now=SystemClock.elapsedRealtime();
        long issued=i.getLongExtra("issued",-1);
        return issued>=0 && now>=issued && now-issued<10000 && eligible(this)
            && (sequence==0 || i.getLongExtra("seq",-1)==sequence);
    }
    private void confirm() {
        if (preview || !focused || !painted || reported || isFinishing()) return;
        reported=true;
        if (current!=null && getIntent().getLongExtra("seq",-1)==sequence) current.shown=true;
        status=getIntent().getBooleanExtra("compat",false)?"兼容提醒页已绘制":"全屏提醒页已绘制";
        Trace.event(this,"全屏页已获得焦点，背景和头像已绘制");
        handler.removeCallbacks(close);
        handler.postDelayed(close,DISPLAY_MS);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        focused=hasFocus;
        confirm();
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        preview=getIntent().getBooleanExtra("preview",false);
        if (!preview && !valid(getIntent())) {
            Trace.event(this,"全屏请求过期或已不符合锁屏条件");
            finish(); return;
        }
        Window w=getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setShowWhenLocked(!preview);
        setTurnScreenOn(!preview);
        if (!preview) {
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON |
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            handler.postDelayed(close,DISPLAY_MS);
            Trace.event(this,getIntent().getBooleanExtra("compat",false)?"已打开兼容提醒页":"已打开全屏提醒");
        }
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        scene=new Scene(this,false);
        scene.onPainted=()->{ painted=true; confirm(); };
        scene.setOnClickListener(v->{ if (!preview) cancelPending(); finish(); });
        setContentView(scene);
        scene.display(appearance(this,getIntent()));
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!preview && scene!=null && valid(i)) {
            if (i.getLongExtra("seq",-1)==getIntent().getLongExtra("seq",-2)) {
                Trace.event(this,"提醒页已创建，等待窗口可见");
                return;
            }
            setIntent(i);
            reported=painted=false;
            scene.display(appearance(this,i));
        }
    }
    @Override public void finish() {
        if (!preview && (reported || focused) && getIntent()!=null && getIntent().getLongExtra("seq",-1)==sequence)
            cancelPending();
        super.finish();
    }
    @Override protected void onStop() {
        super.onStop();
        if (!preview && !isFinishing()) finish();
    }
    @Override protected void onDestroy() {
        handler.removeCallbacks(close);
        super.onDestroy();
    }
}
