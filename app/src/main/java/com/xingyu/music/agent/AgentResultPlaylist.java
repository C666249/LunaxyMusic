package com.xingyu.music.agent;

import org.json.JSONArray;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compile a reference to displayed recordings separately from the destination.
 * Only complete, positive clauses can bind a write. The name is opaque data.
 * An unresolved reference is never permission to search for substitutes.
 */
record AgentResultPlaylist(String name, String scope, boolean existing,boolean suggested) {
    private AgentResultPlaylist(String name,String scope,boolean existing){this(name,scope,existing,false);}
    private static final String N="[0-9零〇一二两三四五六七八九十]{1,3}";
    private static final String POINTER="(?:你)?(?:上面|以上|前面|刚才|刚刚|刚|新|上轮|上一轮|刚才那组|刚才那批)?"
            +"(?:你)?(?:新)?(?:推荐|推|列出|列|找到|搜到)?(?:给我)?(?:的)?";
    private static final String ORD="(?:倒数)?第"+N+"首";
    private static final String SCOPE="(?:(?:这|那)(?:些|组|批|几首|"+N+"首)|它们|全部|所有|前"+N+"首|"+ORD+"(?:[和、与]"+ORD+"){0,19})";
    private static final String WHEN="(?:刚才|刚刚|刚|上轮|上一轮|上面)";
    private static final String IMPLICIT="(?:你|它)?(?:(?:"+WHEN+"(?:你)?(?:新)?(?:推荐|推|列出|找到)?|新(?:推荐|推))"
            +"(?:给我)?的?(?:几首)?(?:歌曲|歌|曲目)|(?:"+WHEN+"(?:你)?)?(?:新)?(?:推荐|推)(?:给我)?的(?:歌曲|歌|曲目)?)";
    private static final String SOURCE="(?:把|将|用)?(?:"+IMPLICIT+"|"+POINTER+"(?<scope>"+SCOPE+")(?:推荐的)?(?:歌曲|歌|曲目|音乐)?)(?:都|全部|全都|一起|按顺序)?";
    private static final String VERB="(?:放到|放进|放入|存入|存到|加入|加到|加进|添加到|收进|整理成|做成|建成|保存到|保存为)";
    private static final String INTO="(?:放进去|放进去吧|放进来|放入其中|加进去|加入其中|加进来|添加进去|放到里面|加到里面|放进歌单|加入歌单|添加到里面)";
    private static final String CREATE="(?:新建|创建|建立|建|做|制作|生成)(?:一下)?(?:[一1]?[个张份组])?(?:新的?|的)?";
    private static final String NAMING="(?:(?:(?:名字|名称|名|就)?叫[做作]?|(?:名|名字|名称)为|取名为?|命名为)[:：]?)";
    private static final String TARGET="(?:歌单[,，:：]?"+NAMING+"?@|"+NAMING+"?@的?歌单)(?:里|中)?";
    private static final String THEN="[,，。;；]?(?:然后|并且|接着|再|并)?(?:再)?";
    private static final String BUILD=SOURCE+"[,，]?(?:(?:整理成|做成|建成)(?:一个)?|(?:"+VERB+")?(?:一个)?"+CREATE+")";
    private static final String ADD="(?:"+THEN+"(?:把|将)?(?<repeat>"+IMPLICIT+"|这几首|这些|它们|这"+N+"首)?(?:歌曲|歌)?(?:都|全部)?"+INTO+")?";
    private static final Pattern FIRST=Pattern.compile(BUILD+TARGET+ADD);
    private static final Pattern UNNAMED=Pattern.compile(BUILD+"歌单"+ADD);
    private static final Pattern LAST=Pattern.compile(CREATE+"(?:"+TARGET+"|歌单)"+THEN+"(?:"+SOURCE+")?"+INTO);
    // The visible recommendation is a complete source. A missing destination is
    // a local picker, never a missing track selection or a new discovery request.
    private static final String TRANSFER="(?:(?:"+SOURCE+")[,，]?)?(?:都|全部|一起)?"
            +"(?<verb>加入到?|加到|加进|添加到?|添加至|放到|放入|放进|收进|存入|存到|保存到|加)(?:\\k<verb>)?"
            +"(?:我的)?(?:已有的?|本地|现有的?)?";
    private static final Pattern EXISTING=Pattern.compile(TRANSFER+"(?:"+TARGET+"|歌单[里中]?)");
    private static final Pattern BARE_TARGET=Pattern.compile(TRANSFER+"(?:(?<before>[^,，。；;！!？?@]{1,64}?)的?歌单|歌单[:：]?(?<after>[^,，。；;！!？?@]{1,64}?))[里中]?");
    private static final Pattern RAW_NAME=Pattern.compile(NAMING+"\\s*([^,，。;；!！?？《》「」“”\"\\r\\n]{1,64}?)(?=然后|[,，。;；!！?？]|$)");
    private static final Pattern COUNT=Pattern.compile("[这那前]("+N+")首");

    static AgentResultPlaylist parse(String input){
        if(input==null||input.length()>260||!input.contains("歌单")||input.contains("@"))return null;
        Matcher literal=AgentPlaylistDraft.LITERAL.matcher(input);
        String name="",masked=input;
        if(literal.find()){
            name=literal.group().substring(1,literal.group().length()-1).trim();
            masked=input.substring(0,literal.start())+"@"+input.substring(literal.end());
            if(literal.find())return null;
        }else{
            Matcher raw=RAW_NAME.matcher(input);
            if(raw.find()){
                name=raw.group(1).trim();
                String tail=name.replaceFirst("^(.*?)(的歌单[里中]?)$","$2");
                boolean before=!tail.equals(name)&&!input.substring(0,raw.start()).contains("歌单");
                if(before)name=name.substring(0,name.length()-tail.length()).trim();
                if(AgentEvidence.any(name,"然后","并且","再把","加到","加入","放进","放到","添加","删除","移除",
                        "播放","暂停","定时","清空","取消","不要","禁止","吗","么","如何","歌单","怎么","如果","别动","删掉","再删","改名"))return null;
                masked=input.substring(0,raw.start(1))+"@"+(before?tail:"")+input.substring(raw.end(1));
            }
        }
        if(name.length()>64||name.matches("(?s).*[\\p{Cntrl}《》「」“”\"].*"))return null;
        String compact=masked.replaceAll("\\s+","");
        String q=compact.replaceFirst("^(?:请|麻烦|帮我|给我|替我|为我|请你|先){0,4}","")
                .replaceFirst("(?:吧)?[。!！]?$","");
        if(AgentEvidence.blocked(q)||AgentEvidence.any(q,"不要","别","不许","禁止","如果","怎么","如何","吗","?","？","举例","假设"))return null;
        Matcher existing=EXISTING.matcher(q);
        if(existing.matches()&&(!name.isEmpty()||!q.contains("@")))
            return new AgentResultPlaylist(name,existing.group("scope"),true);
        if(name.isEmpty()){
            Matcher bare=BARE_TARGET.matcher(q);
            if(bare.matches()){
                String group=bare.group("before")!=null?"before":"after";
                String title=bare.group(group);
                if(!AgentEvidence.any(title,"播放","队列","待播","接下来","下一首","收藏","新建","创建","然后","再","删除",
                        "移除","清空","分享","定时","并","不要","取消","排序","下载","修改","改名","歌单","刚才","选","指定","一个","其中","任意","后","之前","加入","添加")){
                    // Recover the exact original spelling. “路上 1” and “路上1” can both exist.
                    int start=compact.indexOf(q)+bare.start(group);
                    Matcher token=Pattern.compile("\\S").matcher(input);
                    for(int i=0;i<=start;i++)if(!token.find())return null;
                    int first=token.start();
                    for(int i=1;i<title.length();i++)if(!token.find())return null;
                    String original=input.substring(first,token.end());
                    if(original.length()<=64&&!original.matches("(?s).*[\\p{Cntrl}《》「」“”\"].*"))
                        return new AgentResultPlaylist(original,bare.group("scope"),true);
                }
            }
        }
        if(!name.isEmpty()||!q.contains("@")){
            Matcher first=(name.isEmpty()?UNNAMED:FIRST).matcher(q);
            if(first.matches()){
                String repeat=first.group("repeat");
                if(repeat!=null&&COUNT.matcher(repeat).matches()&&!repeat.equals(first.group("scope")))return unresolved();
                return new AgentResultPlaylist(name.isEmpty()?"Agent推荐":name,first.group("scope"),false,name.isEmpty());
            }
            Matcher last=LAST.matcher(q);
            if(last.matches())return new AgentResultPlaylist(name.isEmpty()?"Agent推荐":name,last.group("scope"),false,name.isEmpty());
        }
        if(q.matches(SOURCE+VERB+"(?:我的)?歌单")||
                AgentEvidence.any(q,"新建","创建","建立")&&AgentEvidence.any(q,"上面","刚推荐","刚才","刚刚","这几首","这些","那些","它们","那几首","这批","那批","上轮"))
            return unresolved();
        return null;
    }
    private static AgentResultPlaylist unresolved(){return new AgentResultPlaylist("","",false);}

    AgentSelection.Display source(AgentSelection.Display latest)throws Exception{
        if(latest==null||scope==null||scope.startsWith("前"))return latest;
        Matcher number=COUNT.matcher(scope);
        if(!number.matches())return latest;
        try{return latest.wholeBatches(AgentQueuePlacement.ordinal(number.group(1)));}
        catch(IllegalArgumentException malformed){return latest;}
    }

    /** A demonstrative count must match the list. Only 前N authorizes a prefix. */
    JSONArray rows(AgentSelection.Display prior)throws Exception{
        if(prior==null||prior.source!=AgentSelection.Source.RESULTS||!prior.fresh()||name.isEmpty()&&!existing)return null;
        int size=prior.rows.length();
        String selector=scope==null?"全部":scope;
        Matcher count=COUNT.matcher(selector);
        if(count.matches()){
            int n;
            try{n=AgentQueuePlacement.ordinal(count.group(1));}catch(IllegalArgumentException malformed){return null;}
            if(n<1||n>size||!selector.startsWith("前")&&n!=size)return null;
            size=n;
        }
        JSONArray positions=AgentSemanticPlan.coordinates(selector,size),out=new JSONArray();
        if(positions!=null){
            for(int i=0;i<positions.length();i++)out.put(prior.rows.getJSONObject(positions.getInt(i)-1));
        }else if(!selector.contains("第")){
            for(int i=0;i<size;i++)out.put(prior.rows.getJSONObject(i));
        }
        return out.length()>0&&out.length()<=20?out:null;
    }
}
