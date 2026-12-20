package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;

public final class Diagnostics extends Panel {
    private Options o;
    private TextView latest,bgState,power,report;
    private Button delayed,record;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        public void run() {
            update();
            handler.postDelayed(this, 1200);
        }
    };
    private void update() {
        boolean granted=Keeper.granted(this),active=o.active();
        String service=!o.keep()?"常开已关闭":!active?"提醒已暂停":
            !granted?"未授权通知使用权":Keeper.instance!=null?"常开服务运行中":
            Keeper.restricted?"系统限制了后台启动，请检查启动管理":"等待常开服务启动";
        bgState.setText((Listener.connected?"通知监听已连接":"通知监听未连接")+"\n"+service);
        delayed.setText(Keeper.testing()?"取消延时测试":"10 秒后测试锁屏提醒");
        record.setText(Trace.active(this)?"结束诊断":"开始 15 分钟诊断");
        power.setText(Trace.power(this)+"\n省电模式增强  "+(!o.saverWatch()?"未开启":
            Keeper.instance!=null && Keeper.instance.watch.running()?"已启动":"待机"));
        String logs=Trace.log(this);
        report.setText(logs.isEmpty()?"暂无诊断记录":logs.substring(logs.lastIndexOf('\n')+1));
        String details=Listener.last.isEmpty()?"暂无识别记录":Listener.last;
        if (!Listener.hit.isEmpty()) details+="\n最近一次专属提醒  "+Listener.hit;
        if (!Cover.status.isEmpty()) details+="\n上次全屏提醒  "+Cover.status;
        latest.setText(details);
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        o=new Options(this);
        LinearLayout root=page();
        back(root,"开发者工具");
        LinearLayout bg=card(root,0xffffffff);
        label(bg,"运行状态",18,INK,true,0);
        bgState=label(bg,"",15,GREEN,true,4);
        button(bg,"重新连接通知服务",false,v->{
            if (!o.active() || !Keeper.granted(this)) { message("请先开启提醒并授权通知使用权"); return; }
            Keeper.sync(this);
            Keeper.reconnect(this);
            update();
        });
        LinearLayout check=card(root,0xffffffff);
        label(check,"测试提醒",18,INK,true,0);
        label(check,"按第一位联系人的节奏和当前模式测试。要试亮屏，请开启「锁屏亮屏提醒」，点下方的延时测试并按电源键锁屏。测试不经过微信。",14,MUTED,false,6);
        button(check,"立即测试",false,v->{
            if (o.people().isEmpty()) { message("请先添加关注的人"); return; }
            message(Chime.send(this,o.people().get(0),true,null));
        });
        delayed=button(check,"10 秒后测试锁屏提醒",true,v->{
            if (!Keeper.wanted(this) || Keeper.instance==null) { message("请先开启提醒、通知使用权和后台常开"); return; }
            if (Keeper.testing()) { Keeper.instance.cancelTest(); Keeper.instance.show(); }
            else { Keeper.instance.schedule(); message("请在 10 秒内锁屏"); }
            update();
        });
        label(check,"最近的识别结果",16,INK,true,18);
        latest=label(check,"",14,GREEN,true,6);
        label(check,"没有系统通知或多条消息合并后看不到发件人时，可能漏提醒。",14,MUTED,false,6);
        LinearLayout diagnosis=card(root,0xffffffff);
        label(diagnosis,"锁屏诊断",18,INK,true,0);
        power=label(diagnosis,"",14,GREEN,true,6);
        label(diagnosis,"开始后，点上面的 10 秒测试，划掉一声并锁屏。再等一条真实微信，解锁后查看时间记录。",14,MUTED,false,6);
        label(diagnosis,"仅在本机保留最近 45 条时间和状态，不记姓名或正文。15 分钟后停止，重新开始会清空记录。",13,MUTED,false,5);
        record=button(diagnosis,"开始 15 分钟诊断",true,v->{
            if (Trace.active(this)) Trace.end(this);
            else Trace.begin(this);
            update();
        });
        report=label(diagnosis,"",14,INK,false,8);
        button(diagnosis,"查看诊断记录",false,v->{
            String log=Trace.log(this);
            if (log.isEmpty()) { message("请先开始诊断"); return; }
            new AlertDialog.Builder(this).setTitle("锁屏诊断")
                .setMessage("下方时间按先后排列。系统发布时间指手机收到微信通知的时间，不代表对方发送时间。振动请求不代表手机已经振动。\n\n"+log)
                .setPositiveButton("关闭",null)
                .setNeutralButton("复制记录",(d,i)->{
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("一声诊断",log));
                    message("已复制时间和状态");
                })
                .setNegativeButton("清空",(d,i)->{ Trace.clear(this); update(); }).show();
        });
    }
    @Override public void onResume() { super.onResume(); Keeper.sync(this); refresh.run(); }
    @Override public void onPause() { handler.removeCallbacks(refresh); super.onPause(); }
}
