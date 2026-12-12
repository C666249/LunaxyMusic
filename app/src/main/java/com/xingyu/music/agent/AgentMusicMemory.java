package com.xingyu.music.agent;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small offline music ontology. Query expansion, not embeddings or a second model service.
 * Extraction stays local; a provider can propose query paraphrases, never extra writes. */
final class AgentMusicMemory {
    private AgentMusicMemory() { }
    private static final String[][] FACETS = {
        {"夜晚","睡前","临睡","入睡","夜里","深夜","晚上","夜间","晚间","夜晚","夜深","助眠","失眠","晚安","午夜","睡觉","睡眠","夜跑"},
        {"早晨","早起","清晨","起床","早上","晨间","早晨","晨跑"},
        {"通勤","通勤","上班路","下班路","地铁","开车","驾车","自驾","车上"},
        {"运动","训练","运动","健身","跑步","锻炼","夜跑","晨跑"},
        {"专注","学习","工作","阅读","写作业","办公","专心","专注","自习","复习"},
        {"放松","舒缓","治愈","柔和","轻柔","安静","放松","轻松","舒适","平静","慢歌","解压"},
        {"活力","动感","提神","节奏感","欢快","有活力","嗨歌","燃歌"},
        {"r&b","r&b","rnb","节奏布鲁斯","节奏蓝调","rhythmandblues","r＆b"},
        {"爵士","爵士","jazz"},{"摇滚","摇滚","rock"},{"说唱","说唱","嘻哈","hiphop","rap"},
        {"古典","古典","classical"},{"电子","电子乐","电音","edm"},{"民谣","民谣","folk"},
        {"排除","不喜欢","讨厌","别放","避开","不爱","不想听","不听","不要推荐","别推荐"},
        {"规则","默认","总是","只听","每次","都要","不要","规则","禁止"}
    };
    private static final Pattern EDIT = Pattern.compile("(?:改成|改为|换成|换为|更新为|修改为|替换为)(.+)");
    private static final Pattern SECRET = Pattern.compile("(?i)密码|密钥|验证码|私钥|api[ _-]?key|bearer\\s+|gh[pousr]_|sk-[\\w-]{10,}");
    static String normalize(String raw) {
        return Normalizer.normalize(raw == null ? "" : raw, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[\\s，。！？、：；,.;:!?《》“”「」-]", "");
    }
    static Set<String> facets(String raw) {
        String s=normalize(raw);
        Set<String> out=new LinkedHashSet<>();
        for (String[] group:FACETS) for (int i=1;i<group.length;i++)
            if(s.contains(group[i])){out.add(group[0]);break;}
        return out;
    }
    static String clean(String note) {
        String s=note==null?"":note.trim().replaceAll("\\s+"," ");
        if (s.isEmpty() || s.length()>240 || SECRET.matcher(s).find())
            throw new IllegalArgumentException("音乐偏好需为 1 到 240 字，且不能包含敏感凭据");
        return s;
    }
    static String topic(String q) {
        Matcher m=EDIT.matcher(q);
        String s=m.find()?q.substring(0,m.start()):q;
        return normalize(s).replaceAll("可不可以|帮我|之前|关于|原来|以前|曾经|上次|你还|你都|长期|记住|记得|记下|保存|忘记|忘掉|清除|删除|修改|更新|查一查|查询|看看|告诉|列出|有哪些|哪些|什么|音乐|歌曲|听歌|偏好|习惯|记忆|风格|歌手|喜欢|一下|说过|我|你|的|过|了|都|把|将|在|听|歌|有|吗|是|呢|呀|啥", "");
    }
    static int score(String q,String text) {
        String query=normalize(q), body=normalize(text);
        if(query.isEmpty())return 1;
        if(body.contains(query))return 200;
        String t=topic(q);
        Set<String> wants=facets(q), actual=facets(text);
        if(wants.isEmpty()&&t.isEmpty())return 1;
        if(!t.isEmpty()&&body.contains(t))return 150;
        int n=0;
        for(String tag:wants) if(actual.contains(tag)) n+=28;
        if(!wants.isEmpty() && n==0)return 0;
        for(int i=0;i+1<t.length();i++)if(body.contains(t.substring(i,i+2))) n++;
        return n;
    }
    static JSONArray search(JSONArray rows,String query,int limit) {
        List<JSONObject> ranked=new ArrayList<>();
        for(int i=rows.length()-1;i>=0;i--){
            JSONObject item=rows.optJSONObject(i);
            if(item!=null && score(query,item.optString("text"))>0)ranked.add(item);
        }
        Collections.sort(ranked,(a,b)->Integer.compare(score(query,b.optString("text")),score(query,a.optString("text"))));
        JSONArray out=new JSONArray();
        for(JSONObject item:ranked){ if(out.length()>=limit)break;out.put(item); }
        return out;
    }
    static String explicitNote(String input){
        return clean(input.replaceFirst("^(?:请|麻烦)?(?:你)?(?:帮我)?(?:记住|记下|保存偏好|保存我的音乐偏好|记到音乐记忆)(?:一下)?[：:，,\\s]*",""));
    }
    static boolean isEdit(String input){return EDIT.matcher(input).find();}
    static String replacement(String input){
        Matcher m=EDIT.matcher(input);
        if(!m.find())throw new IllegalArgumentException("请说明要改成什么偏好");
        String subject=topic(input);
        String value=m.group(1).trim();
        if(!subject.isEmpty()&&!normalize(value).contains(subject))value=subject+"听歌偏好："+value;
        return clean(value);
    }
    /** A high lexical score alone is never sufficient to change a record. */
    static JSONObject unique(JSONArray rows,String input) {
        String t=topic(input);
        if(t.isEmpty())return null;
        Set<String> selectors=facets(t);
        JSONObject found=null;
        for (int i=0;i<rows.length();i++){
            JSONObject item=rows.optJSONObject(i);
            if(item==null||!"user_explicit".equals(item.optString("source")))continue;
            String note=item.optString("text");
            boolean direct=normalize(note).contains(t);
            String residual=t;
            for(String[] group:FACETS)if(selectors.contains(group[0]))
                for(int j=1;j<group.length;j++)residual=residual.replace(normalize(group[j]),"");
            boolean matching=!selectors.isEmpty()&&facets(note).containsAll(selectors)
                    && (residual.isEmpty()||normalize(note).contains(residual));
            if(!direct&&!matching)continue;
            if(found!=null)return null;
            found=item;
        }
        return found;
    }
    static String summary(JSONObject fixed,JSONObject notes) {
        StringBuilder answer=new StringBuilder();
        String style=fixed.optString("preferred_style",""),avoid=fixed.optString("avoid_artist","");
        if(!style.isEmpty())answer.append("\n- 偏好风格：").append(style);
        if(!avoid.isEmpty())answer.append("\n- 避开的歌手：").append(avoid);
        JSONArray a=notes.optJSONArray("memory");
        if(a!=null)for(int i=0;i<a.length();i++) {
            JSONObject row=a.optJSONObject(i);
            if(row!=null)answer.append("\n- ").append(row.optString("text"));
        }
        return answer.length()==0?"没有找到匹配的明确记录。听歌行为推测不算你主动保存的偏好。":
                "这是你明确保存的音乐偏好："+answer;
    }
}
