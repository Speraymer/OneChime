package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class Studio extends Panel {
    static final int BACKGROUND=71, AVATAR=72;
    private Options o;
    private Scene thumbnail;
    private TextView note,selection;
    private Button access,restore,chooseWall,chooseFace;
    private Switch compatibility;
    private TextView compatNote;
    private Spinner targets;
    private List<String> people;
    private int selected=-1;
    private String pickingFor;
    private boolean busy;
    private String who() { return selected<0?null:people.get(selected); }
    private void refresh() {
        String style=o.style(who());
        thumbnail.display(style);
        boolean wall=Art.custom(this,style,false), face=Art.custom(this,style,true);
        boolean shared=selected<0;
        String from=shared?"内置":"通用";
        if (!shared && Art.SHARED.equals(style)) { wall=false; face=false; }
        selection.setText(busy?"正在处理照片…":"背景　"+(wall?"自选照片":from+"图片")
            +"\n头像　"+(face?"自选照片":from+"图片"));
        restore.setText(shared?"恢复内置图片":"恢复通用图片");
        restore.setEnabled(!busy && (wall || face));
        restore.setAlpha(restore.isEnabled()?1f:.45f);
        targets.setEnabled(!busy);
        chooseFace.setEnabled(!busy);
        chooseWall.setEnabled(!busy);
    }
    private void permissions() {
        if (compatibility.isChecked()!=o.compatibility()) compatibility.setChecked(o.compatibility());
        boolean enabled=o.full() && o.light();
        boolean allowed=Cover.permitted(this);
        note.setText(!o.light()?"请先在首页开启「锁屏亮屏提醒」。":!o.full()?"目前仅亮屏，仍可在这里预览和选图。":
            allowed?"锁屏熄屏时显示约 7 秒，轻触关闭。系统未弹出全屏页时会保留普通提醒。":
            "系统尚未允许一声全屏显示。你仍能收到普通提醒。");
        compatibility.setEnabled(enabled && allowed);
        boolean granted=Settings.canDrawOverlays(this);
        boolean needsOverlay=enabled && o.compatibility() && !granted;
        access.setVisibility(enabled && (!allowed || needsOverlay || Access.huawei())?View.VISIBLE:View.GONE);
        compatNote.setText(!enabled?"开启亮屏和全屏提醒后可用。":
            !o.compatibility()?"如果亮屏后只有原来的锁屏壁纸，可以开启此项。":
            !granted?"请在权限管理中允许一声使用悬浮窗。":
            "全屏页未显示时，一声会在锁屏状态下再尝试打开一次。");
    }
    private void pick(boolean face) {
        if (busy) return;
        pickingFor=who();
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        int code=face?AVATAR:BACKGROUND;
        try { startActivityForResult(pick,code); }
        catch (ActivityNotFoundException ex) {
            try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"),code); }
            catch (ActivityNotFoundException missing) { message("手机没有可用的相册或文件选择器"); }
        }
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if ((code!=BACKGROUND && code!=AVATAR) || result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData();
        if (pickingFor!=null && !o.people().contains(pickingFor)) { message("这位联系人已被移除"); return; }
        String id=o.ensureStyle(pickingFor);
        busy=true;
        refresh();
        Context app=getApplicationContext();
        Art.worker.execute(()->{
            String resultText;
            try {
                Art.save(app,id,code==AVATAR,uri);
                resultText="图片已保存";
            } catch (Exception|OutOfMemoryError e) { resultText="无法读取这张照片，原图设置已保留"; }
            final String text=resultText;
            runOnUiThread(()->{
                if (isDestroyed() || isFinishing()) return;
                busy=false;
                refresh();
                message(text);
            });
        });
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("target",selected);
        out.putString("pickingFor",pickingFor);
        super.onSaveInstanceState(out);
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(PAPER);
        getWindow().setNavigationBarColor(PAPER);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        o=new Options(this);
        people=o.people();
        if (state!=null) {
            selected=state.getInt("target",-1);
            if (selected>=people.size()) selected=-1;
            pickingFor=state.getString("pickingFor");
        }
        ScrollView sc=new ScrollView(this);
        sc.setBackgroundColor(PAPER);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(6),dp(18),dp(30));
        sc.addView(root);
        TextView back=label(root,"‹  返回一声",16,GREEN,true,0);
        back.setMinHeight(dp(46));
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setOnClickListener(v->finish());
        Switch enable=put(root,new Switch(this),0);
        enable.setText("锁屏全屏提醒");
        enable.setMinHeight(dp(48));
        enable.setTextColor(INK);
        enable.setTypeface(Typeface.DEFAULT_BOLD);
        enable.setTextSize(23);
        enable.setChecked(o.full());
        note=label(root,"",14,MUTED,false,4);
        enable.setOnCheckedChangeListener((v,on)->{ o.p.edit().putBoolean("full",on).apply(); permissions(); });
        LinearLayout support=card(root,0xffffffff);
        compatibility=put(support,new Switch(this),0);
        compatibility.setText("兼容显示");
        compatibility.setTextSize(17);
        compatibility.setTextColor(INK);
        compatibility.setMinHeight(dp(44));
        compatibility.setChecked(o.compatibility());
        compatNote=label(support,"",14,MUTED,false,3);
        if (Access.huawei()) label(support,"请单独核对「后台弹窗」。只允许悬浮窗，亮屏后仍可能看不到图片。",14,MUTED,false,5);
        access=button(support,Access.huawei()?"权限管理与后台弹窗":"权限管理",false,v->Access.open(this));
        compatibility.setOnCheckedChangeListener((v,on)->{
            o.p.edit().putBoolean("compat",on).apply();
            permissions();
        });
        LinearLayout panel=card(root,0xffffffff);
        label(panel,"应用范围",15,INK,true,0);
        ArrayList<String> labels=new ArrayList<>();
        labels.add("通用图片（所有联系人）");
        labels.addAll(people);
        targets=put(panel,new Spinner(this),2);
        targets.setMinimumHeight(dp(46));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        targets.setAdapter(adapter);
        targets.setSelection(selected+1);
        LinearLayout row=put(panel,new LinearLayout(this),10);
        row.setGravity(Gravity.CENTER_VERTICAL);
        thumbnail=new Scene(this,true);
        int width=Math.min(dp(136),getResources().getDisplayMetrics().widthPixels/3);
        row.addView(thumbnail,new LinearLayout.LayoutParams(width,(int)(width*2.13f)));
        final int corner=dp(15);
        thumbnail.setOutlineProvider(new ViewOutlineProvider(){
            @Override public void getOutline(View v,Outline outline) {
                outline.setRoundRect(0,0,v.getWidth(),v.getHeight(),corner);
            }
        });
        thumbnail.setClipToOutline(true);
        View.OnClickListener preview=v->startActivity(Cover.preview(this,selected));
        thumbnail.setOnClickListener(preview);
        LinearLayout side=new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(dp(14),0,0,0);
        row.addView(side,new LinearLayout.LayoutParams(0,-2,1));
        selection=label(side,"",13,MUTED,false,0);
        chooseWall=button(side,"更换背景",false,v->pick(false));
        chooseFace=button(side,"更换头像",false,v->pick(true));
        button(side,"全屏预览",true,preview);
        restore=button(panel,"恢复内置图片",false,v->{
            String id=o.style(who());
            boolean wall=Art.custom(this,id,false),face=Art.custom(this,id,true);
            String[] items=wall && face?new String[]{"恢复背景","恢复头像","两张都恢复"}:
                new String[]{wall?"恢复背景":"恢复头像"};
            new AlertDialog.Builder(this).setTitle(selected<0?"恢复内置图片":"恢复通用图片")
                .setItems(items,(d,i)->{
                    if (wall && (!face || i!=1)) Art.reset(this,id,false);
                    if (face && (!wall || i!=0)) Art.reset(this,id,true);
                    refresh();
                }).setNegativeButton("取消",null).show();
        });
        targets.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> a,View v,int pos,long id) {
                selected=pos-1;
                refresh();
            }
            @Override public void onNothingSelected(AdapterView<?> a) {}
        });
        label(panel,"选择联系人可以单独换图。没有单独设置的图片会跟随通用设置。",14,MUTED,false,12);
        label(root,"图片会居中裁切，建议选竖图作背景、方图作头像。更改会自动保存，只保存在本机。",14,MUTED,false,16);
        label(root,"锁屏时旁人也能看到这些图片。提醒页不显示联系人姓名或消息正文。",14,INK,false,10);
        setContentView(sc);
        refresh();
    }
    @Override protected void onResume() { super.onResume(); permissions(); }
}
