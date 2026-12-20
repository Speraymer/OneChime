package local.onechime.wx;

import java.util.regex.Pattern;
import java.util.*;

final class Rule {
    static final String WX = "com.tencent.mm";
    static final int FOLLOW=0, CLASS=1, RING=2;
    static final String[] rhythms = {"两短一长", "轻振一下", "两次轻振", "三次短振", "一长两短", "两次长振"};
    static final long[][] waves = {
        {0,85,95,85,160,270}, {0,80}, {0,90,130,90},
        {0,85,110,85,110,85}, {0,310,155,85,95,85}, {0,340,185,340}
    };
    static int safe(int i) { return i >= 0 && i < waves.length ? i : 0; }
    static List<String> names(String stored) {
        Set<String> all = new LinkedHashSet<>();
        for (String s : stored.split("\n")) if (valid(s.trim())) all.add(s.trim());
        return new ArrayList<>(all);
    }
    static String find(List<String> list, String title, String text) {
        if (list.contains(title.trim())) return title.trim();
        String chosen = null;
        for (String s:list) if (matches(s,title,text,false)
                && (chosen == null || s.length() > chosen.length())) chosen = s;
        return chosen;
    }
    static boolean ring(int mode, boolean interrupted, boolean quietPhone) {
        return mode == RING && !interrupted && quietPhone;
    }
    static final class Gate {
        private final Map<String,Long> sent = new HashMap<>();
        boolean recent(String s,long now) {
            Long then=sent.get(s);
            return then != null && now-then < 1800;
        }
        void record(String s,long now) { sent.put(s,now); }
    }
    private static final Pattern COUNT = Pattern.compile(
        "^(?:[\\[【]\\d+条(?:新?消息)?[\\]】]\\s*|[（(]\\d+条(?:新?消息)?[）)]\\s*)");
    private static final Pattern SUFFIX = Pattern.compile(
        "\\s*(?:[（(]\\d+条(?:新?消息)?[）)]|[\\[【]\\d+条(?:新?消息)?[\\]】])$");
    static boolean generic(String s) {
        return s.isEmpty() || s.equals("微信") || s.equalsIgnoreCase("WeChat")
            || s.matches("(?:微信|WeChat)\\s*[（(]\\d+[+＋]?[）)]");
    }
    static boolean valid(String name) {
        return !generic(name) && !name.contains("\n") && !name.contains("\r");
    }
    static String clean(String name) {
        return COUNT.matcher(name.trim()).replaceFirst("").trim();
    }
    static boolean matches(String target, String title, String text, boolean groupOrCall) {
        if (groupOrCall || !valid(target)) return false;
        if (target.equals(title.trim())) return true;
        String name = SUFFIX.matcher(clean(title)).replaceFirst("");
        if (!generic(name)) return name.equals(target);
        // With a generic title only accept a complete sender prefix, never a body substring.
        if (title.trim().isEmpty()) return false;
        String line = clean(text);
        return line.startsWith(target + ": ") || line.startsWith(target + "：");
    }
}
