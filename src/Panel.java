package local.onechime.wx;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;

abstract class Panel extends Activity {
    static final int PAPER = 0xfff3f6f2, INK = 0xff142e2a, GREEN = 0xff07584f, MUTED = 0xff536b65;
    int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    GradientDrawable shape(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }
    <T extends View> T put(LinearLayout p, T v, int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = dp(margin);
        p.addView(v,lp);
        return v;
    }
    TextView label(LinearLayout p, String s, int size, int color, boolean bold, int top) {
        TextView v = put(p,new TextView(this),top);
        v.setText(s); v.setTextSize(size); v.setTextColor(color);
        v.setLineSpacing(dp(2),1.06f);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    LinearLayout card(LinearLayout p, int color) {
        LinearLayout l = put(p, new LinearLayout(this), 14);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(shape(color,22));
        l.setPadding(dp(18),dp(16),dp(18),dp(18));
        return l;
    }
    Button button(LinearLayout p, String s, boolean primary, View.OnClickListener tap) {
        Button b = put(p,new Button(this),12);
        b.setText(s); b.setAllCaps(false); b.setTextSize(15);
        b.setTextColor(primary ? 0xffffffff : GREEN);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x27058372),
            shape(primary ? GREEN : 0xffe4f1ec,14),null));
        b.setMinHeight(dp(48));
        b.setPadding(dp(10),dp(10),dp(10),dp(10));
        b.setStateListAnimator(null); b.setOnClickListener(tap);
        return b;
    }
    void message(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    LinearLayout page() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(PAPER);
        getWindow().setNavigationBarColor(PAPER);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView sc=new ScrollView(this);
        sc.setBackgroundColor(PAPER);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18),dp(8),dp(18),dp(36));
        sc.addView(root);
        setContentView(sc);
        return root;
    }
    void back(LinearLayout root,String title) {
        TextView link=label(root,"‹  返回",16,GREEN,true,0);
        link.setMinHeight(dp(44));
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setOnClickListener(v->finish());
        label(root,title,24,INK,true,4);
    }
}
