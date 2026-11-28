package com.vesta.ai;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Offline LADA Vesta 21129/AMT/LPG reference; retrieval only, no vehicle actuation. */
public final class VestaKnowledgeBase {
    private final JSONObject book;
    private final JSONArray entries;
    private static final String NO_MATCH = "По этому вопросу у меня нет подтверждённой карточки именно для твоей комплектации. Нужны дополнительные документы или диагностика.";
    private static final String[] STOP = {"какой","какая","какие","какое","своей","моей","нашей","машине","машина","машину","весте","веста","тебя","себя","можно","нужно","надо","почему","расскажи","скажи","меня","только","теперь","вроде","просто","есть","будет","если","после","когда","сколько","этот","этого","про","для","что","как","мне","моя","твой","такое","пожалуйста","работает","проблема"};
    public VestaKnowledgeBase(Context ctx) throws Exception {
        try (InputStream in = ctx.getAssets().open("vesta_knowledge_v1.json"); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer,0,n);
            book = new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
        }
        entries=book.optJSONArray("entries");
        if(entries==null||entries.length()<20)throw new IllegalStateException("Empty technical knowledge base");
    }
    public int entryCount(){return entries.length();}
    public String identity(){
        return "Я — твоя LADA Vesta SW первого поколения, модификация GFK120. По сведениям владельца выпущена в 2017 году, модельный год по VIN — 2018. У меня двигатель ВАЗ-21129, 1,6 литра, 106 лошадиных сил, пятиступенчатая роботизированная коробка АМТ и установленное позже пропан-бутановое ГБО семейства STAG-200. Я не новая Vesta NG и не метановая CNG. Точный ЭБУ, прошивка, исполнение АМТ и модель газового блока ещё требуют подтверждения.";
    }
    public String shortIdentity(){return "LADA Vesta SW (GFK120; модельный 2018, выпуск 2017 по данным владельца), ВАЗ-21129 1.6 106 л.с., AMT 5 ступеней, дополнительно LPG STAG-200; точные ревизии ЭБУ и ГБО неизвестны.";}
    public String catalogue(){
        return "Моя машина: "+shortIdentity()+"\n\nЛокальная библиотека: "+entryCount()+" оригинальных технических карточек. Разделы: двигатель и зажигание, охлаждение, масло, топливо, АМТ и сцепление, ГБО, диагностика DTC, техническое обслуживание, безопасность и личный профиль. Источники перечислены в каждой карточке. Не является полным дилерским руководством или заводской ведомостью комплектации.";
    }
    public boolean hasMatch(String question){return !matches(question,1).isEmpty();}
    public String search(String question, int maxItems){
        if(question==null||question.trim().isEmpty())return "Уточни вопрос о моей технике.";
        List<Hit> hits=matches(question,Math.min(Math.max(1,maxItems),3));
        if(hits.isEmpty())return NO_MATCH;
        StringBuilder out=new StringBuilder();
        for(int i=0;i<hits.size();i++){
            if(i>0)out.append("\n\n");
            JSONObject e=hits.get(i).entry;
            out.append("• ").append(e.optString("title")).append("\n").append(e.optString("content"));
            out.append("\nИсточник: ").append(sourceLabel(e.optString("source_id")));
            String conf=e.optString("confidence");
            if("owner_reported".equals(conf))out.append(" (со слов владельца)");
            else if("general".equals(conf))out.append(" (общая рекомендация, не заводская норма)");
            else if("conflict".equals(conf))out.append(" (есть противоречия)");
            JSONArray req=e.optJSONArray("requires_confirmation");
            if(req!=null&&req.length()>0)out.append("\nТребует проверки: ").append(req.optString(0));
        }
        return out.toString();
    }
    /** Safe limited excerpt for an explicitly initiated cloud question. */
    public String cloudExcerpt(String question,int limit){
        List<Hit> hits=matches(question,2);
        if(hits.isEmpty())return "";
        StringBuilder out=new StringBuilder();
        for(Hit hit:hits){
            JSONObject e=hit.entry;
            if("profile".equals(e.optString("topic")))continue;
            if(out.length()>0)out.append("\n");
            out.append(e.optString("title")).append(": ").append(e.optString("content"));
            out.append(" [").append(sourceLabel(e.optString("source_id"))).append(", ").append(e.optString("source_section")).append(", ").append(e.optString("confidence")).append("] Требует проверки: ").append(e.optJSONArray("requires_confirmation"));
        }
        int bound=Math.min(Math.max(limit,100),2400);
        String found=out.toString().replaceAll("(?i)\\b[A-HJ-NPR-Z0-9]{17}\\b", "[VIN скрыт]");
        return found.length()<=bound ? found : found.substring(0,bound)+"…";
    }
    private List<Hit> matches(String q, int max){
        List<String> terms=terms(q);
        if(terms.isEmpty())return Collections.emptyList();
        List<Hit> hits=new ArrayList<>();
        String nq=norm(q);
        for(int i=0;i<entries.length();i++){
            JSONObject e=entries.optJSONObject(i);if(e==null)continue;
            String title=norm(e.optString("title"));
            String content=norm(e.optString("content"));
            JSONArray keys=e.optJSONArray("keywords");
            int score=0, matched=0;
            String id=e.optString("id");
            for(String t:terms){
                boolean hit=false;
                if(keys!=null)for(int k=0;k<keys.length();k++){
                    String key=norm(keys.optString(k));
                    if(key.equals(t)){score+=12;hit=true;break;}
                    if(key.contains(t) && t.length()>=4){score+=7;hit=true;break;}
                }
                if(!hit && title.contains(t)){score+=5;hit=true;}
                if(!hit && content.contains(t)){score+=1;hit=true;}
                if(hit)matched++;
            }
            // Require at least one informative term, penalize entries matching only 1 of many.
            if(matched==0)continue;
            score+=matched*3;
            if(matched>=2)score+=matched*4;
            if(nq.matches(".*(кто ты|какая ты машина|какой у меня автомобиль|моя веста).*" )&&id.equals("profile.selfintro"))score+=100;
            if(score>0)hits.add(new Hit(e,score));
        }
        hits.sort((a,b)->{int c=Integer.compare(b.score,a.score);return c==0?a.entry.optString("id").compareTo(b.entry.optString("id")):c;});
        return hits.subList(0,Math.min(max,hits.size()));
    }
    private static List<String> terms(String question){
        String q=norm(question);
        Set<String> stops=new HashSet<>();Collections.addAll(stops,STOP);
        List<String> terms=new ArrayList<>();
        for(String raw:q.split("[^\\p{L}0-9]+")){
            if(raw.length()<3||stops.contains(raw))continue;
            terms.add(raw);
        }
        return terms;
    }
    private String sourceLabel(String id){
        JSONArray src=book.optJSONArray("sources");
        if(src!=null)for(int i=0;i<src.length();i++){
            JSONObject x=src.optJSONObject(i);
            if(x!=null&&id.equals(x.optString("id")))return x.optString("title");
        }
        return id;
    }
    private static String norm(String s){return s.toLowerCase(Locale.ROOT).replace('ё','е');}
    private static class Hit{final JSONObject entry;final int score;Hit(JSONObject e,int s){entry=e;score=s;}}
}
