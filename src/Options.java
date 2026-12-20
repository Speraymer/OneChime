package local.onechime.wx;

import android.content.*;
import android.text.TextUtils;
import java.util.List;

final class Options {
    final SharedPreferences p;
    Options(Context c) { p=c.getSharedPreferences("options",Context.MODE_PRIVATE); }
    List<String> people() {
        return Rule.names(p.getString("people",p.getString("name","")));
    }
    int rhythm(String name) { return Rule.safe(p.getInt("wave/"+name,0)); }
    int mode() { return p.getInt("mode",Rule.FOLLOW); }
    boolean active() { return p.getBoolean("active",false) && !people().isEmpty(); }
    boolean keep() { return p.getBoolean("keep",true); }
    boolean saverWatch() { return p.getBoolean("saverWatch",false); }
    boolean light() { return p.getBoolean("light",true); }
    boolean full() { return p.getBoolean("full",true); }
    boolean compatibility() { return p.getBoolean("compat",false); }
    String style(String who) { return who==null?"shared":p.getString("style/"+who,"shared"); }
    String ensureStyle(String who) {
        String id=style(who);
        if (who!=null && "shared".equals(id)) {
            id=java.util.UUID.randomUUID().toString();
            p.edit().putString("style/"+who,id).apply();
        }
        return id;
    }
    boolean edit(String old, String name, int wave) {
        List<String> all=people();
        if (name!=null && (!Rule.valid(name) || (!name.equals(old) && all.contains(name)))) return false;
        SharedPreferences.Editor e=p.edit().remove("name");
        if (old!=null) {
            int i=all.indexOf(old);
            if (i<0) return false;
            e.remove("wave/"+old);
            String style=style(old);
            e.remove("style/"+old);
            if (name!=null && !"shared".equals(style)) e.putString("style/"+name,style);
            if (name==null) all.remove(i);
            else all.set(i,name);
        } else if (name!=null) all.add(name);
        if (name!=null) e.putInt("wave/"+name,Rule.safe(wave));
        if (all.isEmpty()) e.putBoolean("active",false);
        e.putString("people",TextUtils.join("\n",all)).apply();
        return true;
    }
}
