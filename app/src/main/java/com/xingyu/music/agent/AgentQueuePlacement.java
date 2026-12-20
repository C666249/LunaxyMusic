package com.xingyu.music.agent;

import java.util.Locale;

/** Resolves queue placement without depending on Android or changing the playback engine. */
public final class AgentQueuePlacement {
    /** next (-1), end (-2) or zero-based insertion slot [0, queueSize]. */
    private AgentQueuePlacement() { }
    /** 1 = immediately after currently playing; 3 = third upcoming slot. */
    public static int upcoming(int number,int currentIndex,int queueSize) {
        if(number<1 || currentIndex<0 || currentIndex>=queueSize)
            throw new IllegalArgumentException("无法确定当前播放位置");
        long slot=(long)currentIndex+number;
        if(slot>queueSize)throw new IllegalArgumentException("指定的待播位置超出队列");
        return (int)slot;
    }
    public static int anchor(java.util.List<String> keys,String wanted) {
        int found=-1;
        for(int i=0;i<keys.size();i++) if(wanted.equals(keys.get(i))){
            if(found>=0)throw new IllegalArgumentException("锚点歌曲出现多次，请指定具体序号");
            found=i;
        }
        if(found<0)throw new IllegalArgumentException("当前队列没有指定锚点");
        return found+1;
    }
    public static int resolve(String position, int insertIndex, int afterTrackNumber,
                              int beforeTrackNumber, int queueSize) {
        if (queueSize < 0) throw new IllegalArgumentException("无效的队列长度");
        String p = position == null ? "" : position.trim().toLowerCase(Locale.ROOT);
        boolean explicitIndex = insertIndex >= 0 || afterTrackNumber > 0 || beforeTrackNumber > 0;
        if (explicitIndex && ("next".equals(p) || "end".equals(p))) {
            // A supplied positional argument overrides the default next/end placement.
            p = "index";
        }
        if (p.isEmpty()) p = explicitIndex ? "index" : "next";
        if ("next".equals(p)) return -1;
        if ("end".equals(p)) return -2;
        if (!"index".equals(p)) throw new IllegalArgumentException("position 仅支持 next / end / index");
        int count = (insertIndex >= 0 ? 1 : 0) + (afterTrackNumber > 0 ? 1 : 0)
                + (beforeTrackNumber > 0 ? 1 : 0);
        if (count != 1) throw new IllegalArgumentException("只能指定 insert_index、after_track_number 或 before_track_number 其中一项");
        int slot = insertIndex >= 0 ? insertIndex : afterTrackNumber > 0 ? afterTrackNumber : beforeTrackNumber - 1;
        if (slot < 0 || slot > queueSize) throw new IllegalArgumentException("插入位置超出当前队列范围（共 " + queueSize + " 首）");
        return slot;
    }

    /** A destination describes a gap relative to a specific occurrence, or a final ordinal.
     * Numbers inside song titles and source selections are not destination evidence. */
    enum Kind { UNSPECIFIED, NEXT, END, UPCOMING, FINAL, AFTER, BEFORE, NAMED_AFTER, NAMED_BEFORE }
    static final class Intent {
        final Kind kind; final int number; final String title,qualifier;
        Intent(Kind k,int n,String t,String q){kind=k;number=n;title=t;qualifier=q;}
    }
    private static final String NUM="([0-9]{1,6}|[零〇一二两三四五六七八九十百千]{1,8})";
    private static final String UNIT="(?:首|个(?:位置)?|位(?:置)?|曲|项)";
    // "第 N 个待播位置" is relative even without an explicit playhead prefix.
    // Bind the complete ordinal *before* considering an immediate-next default.
    // The native single-title route and provider preflight share this grammar.
    private static final String CURRENT="(?:当前(?:正在播放的)?(?:这首)?|这首|现在播放的|正在播放的)(?:歌曲|曲目|歌|音乐)?";
    private static final String RELATIVE="(?:下(?:面的)?|待播(?:队列|列表)?(?:里|中|的)?|接下来(?:(?:要|会|将|准备)?(?:播放|播|听|放))?(?:的)?"
            +"|(?:从)?"+CURRENT+"(?:之后|后面|后边|往后数|向后数|起往后|往后|向后|后))(?:排在|排到|排|的)?";
    private static final String PENDING_UNIT="(?:个|首|位)?待播(?:位置|顺位|位|歌曲|曲目|歌)?";
    private static final String UPCOMING_UNIT="(?:"+PENDING_UNIT+"|"+UNIT+")";
    private static final java.util.regex.Pattern UPC=java.util.regex.Pattern.compile(
            RELATIVE+"第"+NUM+UPCOMING_UNIT+"|第"+NUM+PENDING_UNIT);
    private static final java.util.regex.Pattern PLACE=java.util.regex.Pattern.compile(
            "(?:"+RELATIVE+"第"+NUM+UPCOMING_UNIT+"|第"+NUM+PENDING_UNIT+"|(?:播放队列|队列)?(?:的)?第"+NUM+UNIT+")(?:歌曲|歌)?");
    static boolean singleDestination(String text){return PLACE.matcher(text).matches();}
    /** This is a read-only reference to the previous placement, never permission
     * to move a track or skip playback in response to "怎么变成下一首了". */
    static boolean asksPosition(String input){
        String text=norm(input);
        if(text.length()>90||text.matches(".*(?:[《「“]|不要|别查|别读|不许|禁止|别调用|只解释|重排|从队列|重新|改到|挪到|移动到).*"))return false;
        return text.matches(".*(?:怎么|为什么|为啥).*(?:变|排|放|加).*(?:下一首|待播|第"+NUM+UNIT+").*")
                ||text.matches("(?:刚刚|刚才|那首|这首|它|现在|目前|到底|实际|最新|的|歌|曲|呢|又|在|排|队列|待播){1,20}第几(?:个|位|首|个位置)?[啊呀吗呢。?!]*");
    }
    private static final java.util.regex.Pattern GAP=java.util.regex.Pattern.compile(
        "第"+NUM+UNIT+"(?:歌曲|歌)?(?:的)?(后面|后边|之后|后|前面|前边|之前|前)");
    private static final java.util.regex.Pattern FIN=java.util.regex.Pattern.compile(
        "(?:(?:插|放|排|加|移|调|挪)(?:入|进|到|在|为|成|至)?(?:播放)?(?:队列|列表|清单)?(?:的|中|里)?|(?:播放)?(?:队列|列表)(?:的|中|里)?|位置(?:是|为))第"+NUM+UNIT);
    private static final java.util.regex.Pattern QUOTED=java.util.regex.Pattern.compile("[《「“]([^》」”]+)[》」”](?:的)?(后面|后边|之后|后|前面|前边|之前|前)");
    private static final java.util.regex.Pattern SOURCE_ONE=java.util.regex.Pattern.compile("^(?:把|将|从|请把|帮我把)(?:当前|我的)?(?:播放)?(?:队列|列表)(?:中的|里的|中|里|的)?第"+NUM+UNIT+"(?:歌曲|歌)?(?=(?:放到|放在|加到|加进|加在|加入|添加|插到|插在|排到|排在|挪到|移到|移动到|挪动到))");
    static int sourceNumber(String raw){java.util.regex.Matcher m=SOURCE_ONE.matcher(norm(raw));return m.find()?ordinal(m.group(1)):-1;}
    private static String norm(String s){return java.text.Normalizer.normalize(s==null?"":s,java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("\\s+","");}
    static int ordinal(String s){
        if(s.matches("[0-9]+"))return Integer.parseInt(s);
        s=s.replace('两','二').replace('〇','零');
        if(!s.matches("(?:[一二三四五六七八九]千)?(?:零?[一二三四五六七八九]百)?(?:零?[一二三四五六七八九]?十)?(?:零?[一二三四五六七八九])?")||s.isEmpty())throw new IllegalArgumentException("队列序号不明确");
        int sum=0,digit=0;for(char c:s.toCharArray()){int d="零一二三四五六七八九".indexOf(c);if(d>=0)digit=d;else{int unit=c=='十'?10:c=='百'?100:1000;sum+=(digit==0?1:digit)*unit;digit=0;}}return sum+digit;
    }
    private static Intent gap(String dir,String title,String prefix){return new Intent(dir.startsWith("后")||dir.equals("之后")?Kind.NAMED_AFTER:Kind.NAMED_BEFORE,0,title,prefix);}
    static Intent interpret(String raw,java.util.List<String> queueTitles){
        String text=norm(raw);
        java.util.List<Intent> found=new java.util.ArrayList<>();
        java.util.regex.Matcher quoted=QUOTED.matcher(text);
        while(quoted.find())found.add(gap(quoted.group(2),quoted.group(1),text.substring(0,quoted.start())));
        String plain=text.replaceAll("[《「“][^》」”]*[》」”]","名称");
        // “把队列第2首放到第5首” has one source ordinal and one destination, not two targets.
        plain=SOURCE_ONE.matcher(plain).replaceFirst("");
        java.util.regex.Matcher m=UPC.matcher(plain);
        while(m.find())found.add(new Intent(Kind.UPCOMING,ordinal(m.group(1)!=null?m.group(1):m.group(2)),"",""));
        // The suffix of "接下来的第三首" is not an additional absolute destination.
        plain=UPC.matcher(plain).replaceAll("相对落点");
        // A new or malformed relative expression must not collapse to NEXT or FINAL.
        if(plain.matches(".*"+CURRENT+"(?:之后|后面|后边|往后|向后|后)[^,。;!?]{0,15}第[0-9零〇一二两三四五六七八九十百千].*")
                ||plain.matches(".*第[^,。;!?]{1,15}待播位置.*"))
            throw new IllegalArgumentException("待播位置不明确，请指定从当前歌曲往后数的第几首，未改动队列");
        m=GAP.matcher(plain);while(m.find())found.add(new Intent(m.group(2).startsWith("后")||m.group(2).equals("之后")?Kind.AFTER:Kind.BEFORE,ordinal(m.group(1)),"",""));
        plain=GAP.matcher(plain).replaceAll("序号锚点");
        m=FIN.matcher(plain);while(m.find())found.add(new Intent(Kind.FINAL,ordinal(m.group(1)),"",""));
        if(found.isEmpty()){
            // Match an actual queue title immediately adjoining the relation, not a model-invented anchor.
            // Longest exact suffix at a given occurrence wins (e.g. 神话 / 美丽的神话).
            java.util.Map<Integer,Intent> matches=new java.util.HashMap<>();
            for(String t:queueTitles){
                String title=norm(t);if(title.isEmpty())continue;
                m=java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(title)+"(?:的)?(后面|后边|之后|后|前面|前边|之前|前)").matcher(plain);
                while(m.find()){
                    Intent old=matches.get(m.end());
                    if(old==null||old.title.length()<title.length())matches.put(m.end(),gap(m.group(1),title,plain.substring(0,m.start())));
                }
            }
            found.addAll(matches.values());
        }
        if(found.isEmpty()){
            if(plain.matches(".*(?:队尾|队列末尾|列表末尾|队列最后|列表最后|放在最后|放到最后|排在最后|排到最后|放最后).*"))return new Intent(Kind.END,0,"","");
            if(plain.matches(".*(?:接下来(?:要)?播放|下一首|下一个播放|紧接着(?:播|放)|当前(?:曲目|歌曲|这首歌)(?:之后|后面)).*"))return new Intent(Kind.NEXT,1,"","");
            if(plain.matches(".*(?:到|在|入).{1,38}(?:后面|之后|前面|之前).*"))
                throw new IllegalArgumentException("没有在最新队列中找到明确的锚点，请指定歌名和歌手或队列序号");
            return new Intent(Kind.UNSPECIFIED,0,"","");
        }
        Intent first=found.get(0);for(Intent other:found)
            if(first.kind!=other.kind||first.number!=other.number||!first.title.equals(other.title))
                throw new IllegalArgumentException("存在多个队列落点，请先指定一个位置");
        if(first.kind!=Kind.NAMED_AFTER&&first.kind!=Kind.NAMED_BEFORE&&first.number<1)throw new IllegalArgumentException("队列序号必须从 1 开始");
        return first;
    }
    static boolean sameTitle(String a,String b){return norm(a).equals(norm(b));}
    // Keep extraction and fail-closed validation on the same set of verbs.
    private static final String ANCHOR_VERB="(?:加到|加在|加入|放到|放在|放入|插到|插在|插入|接在|排在|排到|移动到|移到|挪到)";
    static boolean explicitlyNamesArtist(String prefix){
        // e.g. “加到陈奕迅的《…》后面” is NOT authority to use another artist's recording.
        // A possessive location (“播放列表里的”) is not an artist qualifier.
        String q=norm(prefix);
        if(!q.endsWith("的")||q.matches(".*(?:队列|列表|清单|里面|里|中|提到|说过|正在听|当前|指定)的$"))return false;
        return q.matches(".*"+ANCHOR_VERB+".{1,60}的$");
    }
    static boolean namesArtist(String qualifier,String artist){
        String a=norm(artist),q=norm(qualifier);
        if(q.endsWith("的"))q=q.substring(0,q.length()-1);
        q=q.replaceFirst("^.*"+ANCHOR_VERB,"")
             .replaceFirst("^(?:当前)?(?:播放)?(?:队列|列表|清单)(?:里面的|里的|中的|里面|中|里|的)?","");
        return !a.isEmpty()&&q.equals(a);
    }
}
