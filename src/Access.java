package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.View;
import android.widget.*;

public final class Access extends Panel {
    static final int POST=0, LISTEN=1, FULL=2, OVERLAY=3, POPUP=4, STARTUP=5, BATTERY=6, END=7;
    private static final int REQUEST=60;
    private static final String[] names={"发送通知","通知使用权","全屏通知","悬浮窗","后台弹窗","应用启动管理","电池优化"};
    private static final String[] help={
        "允许一声发送通知，才能显示提醒卡片。若出现系统弹窗，点「允许」。若进入通知管理，打开「允许通知」。",
        "在通知使用权列表找到「一声」，打开开关并确认。这个权限可读取各应用的通知。一声只在本机匹配微信通知，不保存聊天正文。",
        "让锁屏时的提醒显示背景和头像。在系统列表中选择「一声」，打开「允许全屏通知」。跳过后仍可收到普通提醒。",
        "兼容显示需要悬浮窗权限。选择「一声」，允许「显示在其他应用的上层」。锁屏图片没有弹出时，一声会再试一次，不会解锁手机。",
        "打开一声的应用信息，展开「其他权限」，点「后台弹窗」，选择「允许」。\n\n它和「悬浮窗」是两个开关。只允许悬浮窗，手机可能会响铃、亮屏，却只显示原来的壁纸。找不到时可在系统设置中搜索「后台弹窗」。",
        "在「应用启动管理」找到一声，关闭自动管理，改为手动管理。打开「自启动」「关联启动」「后台活动」三项并确认。这样划掉最近任务后仍可接收提醒。",
        "如果熄屏后提醒延迟，可以在电池优化列表中切换到「所有应用」，找到一声，选择「不优化」或「不允许优化」。这可能增加耗电，可以先跳过。"
    };
    private final Button[] rows=new Button[END];
    private Options o;
    private NotificationManager nm;
    private boolean intro, resumed, reviewed, batch, confirming, returning;
    private int step=-1, pending=-1;
    private Button start,channels,exit,action,skip,again;
    private TextView hint,progress,title,instruction,detail,helpLink;
    private LinearLayout overview,guide;
    private ScrollView scroll;
    private CheckBox compatibility;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable resumeStep=this::finishReturn;

    static void open(Context c) { c.startActivity(new Intent(c,Access.class)); }
    static boolean firstLaunch(Context c) {
        Options o=new Options(c);
        if (o.p.getBoolean("accessSeen",false)) {
            if (!huawei() || !o.full() || !o.light() || o.p.getBoolean("popupGuideSeen",false)) return false;
            o.p.edit().putBoolean("popupGuideSeen",true).apply();
            return !o.p.getBoolean("popupChecked",false);
        }
        boolean fresh=o.p.getAll().isEmpty();
        boolean missing=!Keeper.granted(c) || !c.getSystemService(NotificationManager.class).areNotificationsEnabled()
            || (o.light() && o.full() && (!Cover.permitted(c)
                || (o.compatibility() && !Settings.canDrawOverlays(c))));
        o.p.edit().putBoolean("accessSeen",true).putBoolean("popupGuideSeen",true).apply();
        return fresh || missing || (huawei() && o.full() && o.light());
    }
    static String blockedChannel(Context c) {
        Options o=new Options(c);
        for (String who:o.people()) {
            String id=Chime.channel(c,o.rhythm(who));
            if (!Chime.ready(c,id) || (Chime.QUIET.equals(id) && !Chime.safeCard(c))) return id;
        }
        return null;
    }
    private static Intent notifications(Context c) {
        return new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,c.getPackageName());
    }
    static void channel(Panel c,String id) {
        Intent action=notifications(c);
        if (id!=null && c.getSystemService(NotificationManager.class).areNotificationsEnabled())
            action.setAction(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_CHANNEL_ID,id);
        try { c.startActivity(action); }
        catch (RuntimeException ex) { c.message("请在手机设置中搜索“通知管理”，选择一声"); }
    }
    static boolean huawei() {
        return "HUAWEI".equalsIgnoreCase(Build.MANUFACTURER) || "HUAWEI".equalsIgnoreCase(Build.BRAND)
            || "HONOR".equalsIgnoreCase(Build.BRAND);
    }
    private boolean relevant(int step) {
        if (step==POPUP) return huawei() && o.light() && o.full();
        if (step==BATTERY) return o.keep();
        if (step==STARTUP) return huawei() && o.keep();
        if (step==FULL) return o.light() && o.full() && Build.VERSION.SDK_INT>=34;
        if (step==OVERLAY) return o.light() && o.full() && compatibility.isChecked();
        return true;
    }
    private boolean granted(int step) {
        switch (step) {
            case POST: return nm.areNotificationsEnabled();
            case LISTEN: return Keeper.granted(this);
            case FULL: return Cover.permitted(this);
            case OVERLAY: return Settings.canDrawOverlays(this);
            case POPUP: return o.p.getBoolean("popupChecked",false);
            case STARTUP: return o.p.getBoolean("startupChecked",false);
            default: return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        }
    }
    private boolean manual(int i) { return i==POPUP || i==STARTUP; }
    private void render() {
        boolean guiding=step>=0;
        overview.setVisibility(guiding?View.GONE:View.VISIBLE);
        guide.setVisibility(guiding?View.VISIBLE:View.GONE);
        int count=0,missing=0,position=0;
        for (int i=0;i<END;i++) {
            boolean show=relevant(i);
            rows[i].setVisibility(show?View.VISIBLE:View.GONE);
            if (!show) continue;
            count++;
            if (i<=step) position++;
            boolean done=granted(i);
            if (!done) missing++;
            String state=manual(i)?(done?"已手动确认":"需手动核对"):
                i==BATTERY?(done?"已豁免":"可选设置"):(done?"已允许":"去开启");
            rows[i].setText(names[i]+"　　"+state);
        }
        if (guiding) {
            progress.setText((batch?"第 "+position+" / "+count+" 项　":"")+
                (step<=LISTEN?"基础提醒必需":step<=POPUP?"锁屏图片":"后台运行"));
            title.setText(names[step]);
            instruction.setText(confirming?(step==POPUP?
                "你在「其他权限」里看到「后台弹窗」已设为「允许」了吗？":
                "一声的自启动、关联启动和后台活动都已打开了吗？"):help[step]);
            detail.setText(confirming?"一声无法自动读取这项设置。请按手机上实际看到的状态确认。":
                "设置后返回一声。"+(manual(step)?"这项需要你手动确认。":"一声会重新检查是否已允许。"));
            action.setText(confirming?"已确认开启":step==POPUP?"打开一声的应用信息":step==STARTUP?"打开应用启动管理":"去设置");
            again.setVisibility(confirming?View.VISIBLE:View.GONE);
            helpLink.setVisibility(step==LISTEN && Build.VERSION.SDK_INT>=33?View.VISIBLE:View.GONE);
            skip.setText(confirming?"还没开启":batch?"跳过此项":"返回权限管理");
            action.setEnabled(pending<0 && !returning);
            return;
        }
        boolean core=granted(POST) && granted(LISTEN);
        boolean blocked=granted(POST) && blockedChannel(this)!=null;
        boolean save=compatibility.isChecked()!=o.compatibility();
        start.setVisibility(missing>0 || save?View.VISIBLE:View.GONE);
        start.setText(missing==0?"保存选择":reviewed?"继续授权":"开始授权");
        String state=!core?"还缺少通知权限。请开启"+(!granted(POST) && !granted(LISTEN)?"发送通知和通知使用权。":!granted(POST)?"发送通知。":"通知使用权。"):
            blocked?"提醒类别已关闭或被改动，请在下方检查。":
            missing>0?"基础提醒已就绪。锁屏和后台运行还有 "+missing+" 项可按需设置。":
            save?"保存后启用锁屏兼容显示。":"已完成设置。"+(o.people().isEmpty()?"返回首页添加关注的人，再开启提醒。":o.active()?"":"返回首页开启提醒。");
        hint.setText(state);
        exit.setText(intro && !core?"稍后设置":intro?"进入一声":"完成");
        channels.setVisibility(!intro || blocked || reviewed?View.VISIBLE:View.GONE);
        channels.setText(blocked?"检查被关闭或改动的提醒类别":"管理提醒类别");
    }
    private Intent appDetails() {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()));
    }
    private Intent settings(int step) {
        Uri pkg=Uri.parse("package:"+getPackageName());
        switch (step) {
            case POST: return notifications(this);
            case LISTEN: return new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            case FULL: return new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,pkg);
            case OVERLAY: return new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,pkg);
            case POPUP: return appDetails();
            case BATTERY: return new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            default: return new Intent().setClassName("com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity");
        }
    }
    private void request(int step) {
        if (pending>=0) return;
        pending=step;
        try {
            if (step==POST && Build.VERSION.SDK_INT>=33 && !granted(POST) && !o.p.getBoolean("asked",false)) {
                o.p.edit().putBoolean("asked",true).apply();
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},REQUEST+step);
            } else {
                startActivityForResult(settings(step),REQUEST+step);
            }
        } catch (RuntimeException ex) {
            message("请在手机设置中搜索“"+names[step]+"”，选择一声");
            try { startActivityForResult(new Intent(Settings.ACTION_SETTINGS),REQUEST+step); }
            catch (RuntimeException ignored) { pending=-1; render(); }
        }
    }
    private void showStep(int i) {
        step=i;
        confirming=false;
        render();
        scroll.scrollTo(0,0);
    }
    private void begin() {
        o.p.edit().putBoolean("compat",compatibility.isChecked()).apply();
        batch=true;
        step=-1;
        advance();
    }
    private void advance() {
        if (batch) for (int i=step+1;i<END;i++) {
            if (relevant(i) && !granted(i)) { showStep(i); return; }
        }
        batch=false;
        reviewed=true;
        showStep(-1);
    }
    private void confirmManual(boolean done) {
        o.p.edit().putBoolean(step==POPUP?"popupChecked":"startupChecked",done).apply();
        advance();
    }
    private void returned(int code) {
        if (pending<0 || code!=REQUEST+pending) return;
        pending=-1;
        returning=true;
        if (resumed) handler.post(resumeStep);
    }
    private void finishReturn() {
        if (!resumed || !returning || step<0 || isFinishing()) return;
        returning=false;
        if (manual(step)) {
            confirming=true;
            render();
            scroll.scrollTo(0,0);
        } else advance();
    }
    @Override public void onBackPressed() {
        if (step<0) { super.onBackPressed(); return; }
        batch=false;
        returning=false;
        pending=-1;
        showStep(-1);
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        returned(code);
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        returned(code);
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("step",step);
        b.putInt("pending",pending);
        b.putBoolean("batch",batch);
        b.putBoolean("confirming",confirming);
        b.putBoolean("returning",returning);
        b.putBoolean("reviewed",reviewed);
        b.putBoolean("check",compatibility.isChecked());
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        o=new Options(this);
        nm=getSystemService(NotificationManager.class);
        intro=getIntent().getBooleanExtra("intro",false);
        boolean selected=o.compatibility() || (intro && !o.p.contains("compat") && o.people().isEmpty()
            && o.light() && o.full());
        if (saved!=null) {
            step=saved.getInt("step",-1);
            pending=saved.getInt("pending",-1);
            batch=saved.getBoolean("batch");
            confirming=saved.getBoolean("confirming");
            returning=saved.getBoolean("returning");
            reviewed=saved.getBoolean("reviewed");
            selected=saved.getBoolean("check");
        }
        LinearLayout body=page();
        scroll=(ScrollView)body.getParent();
        overview=put(body,new LinearLayout(this),0);
        overview.setOrientation(LinearLayout.VERTICAL);
        LinearLayout root=overview;
        if (intro) label(root,"设置一声",26,INK,true,16);
        else back(root,"权限管理");
        LinearLayout hero=card(root,GREEN);
        label(hero,"微信提醒",19,0xffffffff,true,0);
        label(hero,"一声用通知使用权识别关注的人，再发送提醒。该权限覆盖各应用。一声只在本机匹配微信通知，不保存聊天正文。",14,0xffe2f4ef,false,6);
        hint=label(hero,"",15,0xffffd48b,true,10);
        start=button(hero,"开始授权",false,v->begin());
        exit=button(hero,"完成",false,v->finish());
        LinearLayout list=card(root,0xffffffff);
        label(list,"基础提醒",18,INK,true,0);
        label(list,"以下两项都需要开启。点任意一项可查看步骤。",14,MUTED,false,4);
        rows[POST]=row(list,POST);
        rows[LISTEN]=row(list,LISTEN);
        channels=button(list,"管理提醒类别",false,v->channel(this,blockedChannel(this)));
        LinearLayout lock=card(root,0xffffffff);
        lock.setVisibility(o.light() && o.full()?View.VISIBLE:View.GONE);
        label(lock,"锁屏图片",18,INK,true,0);
        compatibility=put(lock,new CheckBox(this),6);
        compatibility.setText("启用锁屏兼容显示");
        compatibility.setTextSize(16);
        compatibility.setTextColor(INK);
        compatibility.setChecked(selected);
        compatibility.setMinHeight(dp(44));
        label(lock,"兼容显示需要悬浮窗权限。"+(huawei()?"这台手机还要单独允许「后台弹窗」。":"如果只想收普通提醒，可以跳过锁屏设置。"),14,MUTED,false,0);
        for (int i=FULL;i<=POPUP;i++) rows[i]=row(lock,i);
        compatibility.setOnCheckedChangeListener((v,on)->{
            o.p.edit().putBoolean("compat",on).apply();
            render();
        });
        LinearLayout battery=card(root,0xffffffff);
        label(battery,"后台运行",18,INK,true,0);
        label(battery,!o.keep()?"请先在首页打开「后台常开」。":
            huawei()?"启动管理需要手动核对。电池优化可按需调整。":"手机若限制后台运行，请在系统设置中检查一声的自启动和后台活动。",14,MUTED,false,6);
        rows[STARTUP]=row(battery,STARTUP);
        rows[BATTERY]=row(battery,BATTERY);
        Switch saver=put(battery,new Switch(this),8);
        saver.setText("省电模式增强");
        saver.setTextSize(17);
        saver.setTextColor(INK);
        saver.setMinHeight(dp(48));
        saver.setChecked(o.saverWatch());
        saver.setOnCheckedChangeListener((v,on)->{
            o.p.edit().putBoolean("saverWatch",on).apply();
            Keeper.sync(this);
            if (on && !o.keep()) message("还需要在首页打开「后台常开」");
        });
        label(battery,"适合开了省电模式、解锁后才收到提醒的情况。需要开启「后台常开」。",14,MUTED,false,4);
        label(battery,"省电模式下熄屏时，一声会尝试让处理器保持唤醒，每 5 秒检查一次通知栏里的新微信通知。每次最长 90 分钟，亮屏即停。会增加耗电。",14,MUTED,false,6);
        label(battery,"如果微信本身也收不到新消息，请检查微信的后台活动和休眠联网设置。",14,MUTED,false,6);
        try {
            String version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
            label(root,"一声  "+version,14,MUTED,false,18).setGravity(android.view.Gravity.CENTER);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        guide=put(body,new LinearLayout(this),0);
        guide.setOrientation(LinearLayout.VERTICAL);
        TextView back=label(guide,"‹  权限清单",16,GREEN,true,0);
        back.setGravity(android.view.Gravity.CENTER_VERTICAL);
        back.setMinHeight(dp(48));
        back.setOnClickListener(v->onBackPressed());
        LinearLayout task=card(guide,0xffffffff);
        progress=label(task,"",15,GREEN,true,0);
        title=label(task,"",25,INK,true,10);
        instruction=label(task,"",17,INK,false,16);
        detail=label(task,"",14,MUTED,false,14);
        action=button(task,"去设置",true,v->{
            if (confirming) confirmManual(true);
            else {
                if (step==OVERLAY) o.p.edit().putBoolean("compat",true).apply();
                request(step);
            }
        });
        again=button(task,"再去检查",false,v->{confirming=false; request(step);});
        skip=button(task,"跳过此项",false,v->{if (confirming) confirmManual(false); else advance();});
        helpLink=button(guide,"通知使用权开关是灰色的？",false,v->new AlertDialog.Builder(this)
            .setTitle("系统提示设置受限时")
            .setMessage("通知使用权可能涉及敏感信息。仅在确认安装来源和开发者可信时，打开一声的应用信息，查看右上角「更多」中的「允许受限制的设置」。完成后再回这里开启通知使用权。不确定时请跳过。")
            .setPositiveButton("查看应用信息",(d,i)->{
                try { startActivity(appDetails()); } catch (RuntimeException ex) { message("请在系统设置里搜索一声"); }
            }).setNegativeButton("返回",null).show());
    }
    private Button row(LinearLayout list,int index) {
        return button(list,names[index],false,v->{batch=false; showStep(index);});
    }
    @Override protected void onResume() {
        super.onResume();
        resumed=true;
        render();
        if (returning) handler.post(resumeStep);
    }
    @Override protected void onPause() {
        resumed=false;
        handler.removeCallbacks(resumeStep);
        super.onPause();
    }
}
