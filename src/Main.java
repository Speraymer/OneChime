package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;

public final class Main extends Panel {
    private Options o;
    private NotificationManager nm;
    private TextView status,summary,info;
    private Button toggle,appearance;
    private LinearLayout list;
    private RadioGroup modes;
    void clearAlerts() {
        Cover.cancelPending();
        Chime.stop();
        Chime.releaseScreen();
        if (Keeper.instance!=null) { Keeper.instance.cancelTest(); Keeper.instance.show(); }
        for (android.service.notification.StatusBarNotification item:nm.getActiveNotifications())
            if (item.getId()!=Keeper.STATUS) nm.cancel(item.getId());
    }
    void changed() {
        clearAlerts();
        Keeper.sync(this);
        render();
        update();
    }
    void render() {
        list.removeAllViews();
        for (String s:o.people()) {
            Button b=button(list,s+"    /    "+Rule.rhythms[o.rhythm(s)],false,v->edit(s));
            b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            b.setContentDescription("编辑 "+s+"，"+Rule.rhythms[o.rhythm(s)]);
        }
    }
    void edit(String old) {
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(22),dp(8),dp(22),0);
        EditText field=put(form,new EditText(this),0);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING |
            android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setHint("通知栏里显示的完整备注");
        if (old!=null) field.setText(old);
        label(form,"振动节奏",14,MUTED,false,12);
        Spinner pick=put(form,new Spinner(this),6);
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,Rule.rhythms);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        pick.setAdapter(a);
        pick.setMinimumHeight(dp(48));
        pick.setSelection(old==null?0:o.rhythm(old));
        button(form,"试振一次（无声）",false,v->{
            if (!Chime.pulse(this,pick.getSelectedItemPosition())) message("请检查免打扰和振动设置");
        });
        if (old!=null) button(form,"系统通知设置",false,v->Access.channel(this,Chime.channel(this,o.rhythm(old))));
        ScrollView sc=new ScrollView(this);
        sc.addView(form);
        AlertDialog.Builder builder=new AlertDialog.Builder(this)
            .setTitle(old==null?"添加关注":"编辑关注").setView(sc)
            .setPositiveButton("保存",null).setNegativeButton("取消",null);
        if (old!=null) builder.setNeutralButton("移除",(x,y)->
            new AlertDialog.Builder(this).setMessage("不再关注「"+old+"」？此人的专属配图会一并移除，相册原图不受影响。")
                .setNegativeButton("取消",null).setPositiveButton("移除",(d,i)->{
                    String id=o.style(old);
                    if (o.edit(old,null,0) && !Art.SHARED.equals(id)) {
                        Art.reset(this,id,false);
                        Art.reset(this,id,true);
                    }
                    changed();
                }).show());
        AlertDialog d=builder.create();
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String s=field.getText().toString().trim();
            if (!o.edit(old,s,pick.getSelectedItemPosition())) {
                field.setError("请填完整、未重复的备注");
                return;
            }
            d.dismiss();
            changed();
        });
    }
    void choose(int value) {
        o.p.edit().putInt("mode",value).apply();
        modes.check(value+10);
        changed();
    }
    void addMode(int value,String text) {
        RadioButton b=new RadioButton(this);
        b.setText(text); b.setTextColor(INK); b.setTextSize(16);
        b.setMinHeight(dp(48)); b.setId(value+10);
        modes.addView(b);
        b.setOnClickListener(v->{
            if (value==o.mode()) return;
            if (value!=Rule.RING) { choose(value); return; }
            modes.check(o.mode()+10);
            new AlertDialog.Builder(this).setTitle("静音和振动模式下也响铃？")
                .setMessage("关注的人发来消息时，一声会按闹钟音量播放三声轻铃。上课前请切换到只振动。")
                .setPositiveButton("允许响铃",(d,i)->choose(Rule.RING))
                .setNegativeButton("取消",null).show();
        });
    }
    void update() {
        java.util.List<String> people=o.people();
        boolean active=o.active(),granted=Keeper.granted(this);
        String blocked=Access.blockedChannel(this);
        String state=!active?"已暂停":!granted || !nm.areNotificationsEnabled() || blocked!=null?
            "请检查提醒权限":"正在关注 "+people.size()+" 人";
        status.setText(state);
        appearance.setText(o.light() && o.full()?"设置全屏背景和头像":"全屏提醒与图片设置");
        String phone=Chime.interrupted(this)?"免打扰":Chime.quietPhone(this)?"静音或振动":"响铃";
        summary.setText("手机"+phone+"　/　"+new String[]{"跟随系统","上课只振动","静音也响铃"}[o.mode()]);
        info.setText(o.mode()==Rule.CLASS ?
            "一声只振动，不播放声音。上课请把手机设为静音，避免微信原来的通知响铃。" :
            o.mode()==Rule.RING?"手机静音或振动时，按闹钟音量播放轻铃。闹钟音量为零时听不到。":
            "声音和振动跟随手机设置。手机静音时可能只有通知卡片。");
        toggle.setText(people.isEmpty()?"添加第一位关注的人":active?"暂停提醒":"开启提醒");
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        o=new Options(this);
        nm=getSystemService(NotificationManager.class);
        LinearLayout root=page();
        LinearLayout hero=card(root,GREEN);
        TextView title=label(hero,"一声",30,0xfff8fbf4,true,0);
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.mark,0,0,0);
        title.setCompoundDrawablePadding(dp(10));
        status=label(hero,"",17,0xffffd48b,true,8);
        summary=label(hero,"",14,0xffd9ebe5,false,4);
        toggle=button(hero,"开启提醒",false,v->{
            if (o.people().isEmpty()) { edit(null); return; }
            o.p.edit().putBoolean("active",!o.active()).apply();
            changed();
            if (o.active() && (!Keeper.granted(this) || !nm.areNotificationsEnabled() || Access.blockedChannel(this)!=null)) Access.open(this);
        });
        LinearLayout sound=card(root,0xffffffff);
        label(sound,"提醒方式",18,INK,true,0);
        modes=put(sound,new RadioGroup(this),4);
        addMode(Rule.FOLLOW,"跟随系统");
        addMode(Rule.CLASS,"上课，只振动");
        addMode(Rule.RING,"静音也响铃");
        modes.check(o.mode()+10);
        info=label(sound,"",14,MUTED,false,4);
        Switch light=put(sound,new Switch(this),10);
        light.setText("锁屏亮屏提醒");
        light.setTextSize(17);
        light.setTextColor(INK);
        light.setMinHeight(dp(48));
        light.setChecked(o.light());
        light.setOnCheckedChangeListener((b,on)->{
            o.p.edit().putBoolean("light",on).apply();
            if (!on) Chime.releaseScreen();
            update();
        });
        label(sound,"熄屏锁定时，收到关注的人的消息会请求亮屏。全屏页只显示你设置的图片和通用提示。通话和免打扰期间不主动亮屏。",14,MUTED,false,3);
        appearance=button(sound,"设置全屏提醒、背景和头像",false,v->startActivity(new Intent(this,Studio.class)));
        label(sound,"免打扰期间，一声不会主动播放轻铃或振动。",13,MUTED,false,6);
        LinearLayout who=card(root,0xffffffff);
        label(who,"关注的人",18,INK,true,0);
        label(who,"点名字可更改振动节奏。请避开与好友或群聊重名的备注。",14,MUTED,false,5);
        list=put(who,new LinearLayout(this),0);
        list.setOrientation(LinearLayout.VERTICAL);
        button(who,"＋  添加关注",true,v->edit(null));
        render();
        LinearLayout bg=card(root,0xffffffff);
        Switch keep=put(bg,new Switch(this),0);
        keep.setText("后台常开"); keep.setTextSize(18); keep.setTextColor(INK);
        keep.setMinHeight(dp(48)); keep.setChecked(o.keep());
        keep.setOnCheckedChangeListener((b,on)->{
            o.p.edit().putBoolean("keep",on).apply();
            Keeper.sync(this);
            update();
        });
        label(bg,"保留一条常驻通知，划掉最近任务后仍可接收提醒。",14,MUTED,false,4);
        button(bg,"权限管理",false,v->Access.open(this));
        button(bg,"开发者工具",false,v->startActivity(new Intent(this,Diagnostics.class)));
        if (saved==null && Access.firstLaunch(this)) {
            startActivity(new Intent(this,Access.class).putExtra("intro",true));
        }
    }
    @Override public void onResume() { super.onResume(); Keeper.sync(this); update(); }
}
