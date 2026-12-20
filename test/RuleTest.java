package local.onechime.wx;

public class RuleTest {
    public static void main(String[] args) {
        String name = "云朵 ☁";
        String[][] cases = {
            {"1", name, "在吗"},
            {"1", name + "（2条新消息）", "在吗"},
            {"1", name + " [8条]", "在吗"},
            {"0", name + "同学 (2条)", "在吗"},
            {"1", "[3条] " + name, ""},
            {"1", "【2条新消息】" + name, "[图片]"},
            {"1", "微信", name + ": 早"},
            {"1", "微信(3)", "[3条]" + name + "：[图片]"},
            {"1", "WeChat", name + ": hi"},
            {"0", "微信", "你有一条新消息"},
            {"0", "微信", "2个联系人发来3条消息"},
            {"0", "微信", "有人说" + name + "：早"},
            {"0", "其他好友", name + "：你好"},
            {"0", "群名", name + ": 你好"},
            {"0", name + "同学", "你好"},
            {"0", "微信", name + "同学：你好"},
            {"0", "微信", "群聊：" + name + "：早"},
            {"0", "", name + "：早"},
            {"0", name, "已标识的群聊、汇总或通话", "skip"},
            {"0", "微信", "其他人: 你好\n" + name + ": 早"},
            {"0", "微信", "你收到一条消息 " + name}
        };
        for (String[] x: cases)
            if (Rule.matches(name,x[1],x[2],x.length>3) != x[0].equals("1"))
                throw new AssertionError(java.util.Arrays.toString(x));
        if (Rule.valid("") || Rule.valid("微信") || Rule.valid("WeChat")) throw new AssertionError();
        System.out.println(cases.length + " notification fixtures and 3 input checks passed");
        java.util.List<String> people=Rule.names(" 云朵 ☁ \n小林\n小林\n小林同学\n微信\n\n小林：小雨");
        check(people.size()==4);
        check(people.get(0).equals(name));
        check(Rule.find(people,"小林同学","").equals("小林同学"));
        check(Rule.find(people,"微信","小林：小雨：在吗").equals("小林：小雨"));
        check(Rule.find(people,"微信","[3条]小林: 晚安").equals("小林"));
        check(Rule.find(people,"群聊","小林：在吗")==null);
        check(Rule.find(people,"微信","收到五条消息")==null);
        check(Rule.names("").isEmpty());
        Rule.Gate gate=new Rule.Gate();
        gate.record(name,2000);
        check(gate.recent(name,3799));
        check(!gate.recent("小林",2001));
        check(!gate.recent(name,3800));
        check(Rule.safe(-1)==0 && Rule.safe(900)==0);
        for (int i=0;i<Rule.rhythms.length;i++) {
            long[] wave=Rule.waves[i];
            check(wave[0]==0 && wave.length%2==0);
            long total=0;
            for(long t:wave) total+=t;
            check(total>0 && total<1500);
        }
        for(int mode=0;mode<3;mode++)
            for(boolean dnd:new boolean[]{true,false})
                for(boolean silent:new boolean[]{true,false})
                    check(Rule.ring(mode,dnd,silent)==(mode==2 && !dnd && silent));
        System.out.println(count+" multi-contact, timing, pattern and mode checks passed");
    }
    private static int count;
    static void check(boolean value) {
        if (!value) throw new AssertionError("check "+(count+1));
        count++;
    }
}
