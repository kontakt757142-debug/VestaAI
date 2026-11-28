package com.vesta.ai;
import java.util.ArrayDeque;
import java.util.Locale;
/** Bounded session memory; no persistent cloud transcript or vehicle commands. */
public final class DialogueMemory {
    private final ArrayDeque<String> turns=new ArrayDeque<>();
    private String last="";
    public synchronized void clear(){turns.clear();last="";}
    public synchronized void add(String question,String answer){last=redact(question);turns.addLast("Водитель: "+clip(last,350)+"\nВеста: "+clip(redact(answer),450));while(turns.size()>3)turns.removeFirst();}
    public synchronized String lastQuestion(){return last;}
    public synchronized String context(){return String.join("\n",turns);}
    private static String clip(String s,int n){return s.length()>n?s.substring(0,n):s;}
    public static String redact(String s){return s.replaceAll("(?i)\\b[A-HJ-NPR-Z0-9]{17}\\b","[VIN скрыт]").replaceAll("(?i)(номер\\s+(?:двигателя|баллона)\\s*[:№]?\\s*)[0-9]+", "$1[номер скрыт]");}
    private static String normalize(String q){return q.toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("[?!.,]+$","").trim();}
    public static boolean serviceQuestion(String q){q=normalize(q);return q.matches("(покажи|прочитай|расскажи) (мне )?(журнал|историю) обслуживания.*")||q.equals("журнал обслуживания")||q.equals("история обслуживания");}
    public static String directFact(String q,OfflineVestaAdvisor.Context c){q=normalize(q);
        if(q.matches("(какие сейчас обороты|сколько оборотов|сколько сейчас оборотов|обороты|обороты сейчас)"))return OfflineVestaAdvisor.answer("обороты",c);
        if(q.matches("(какая сейчас температура|температура сейчас|сколько градусов сейчас|температура ож)"))return OfflineVestaAdvisor.answer("температура",c);
        if(q.matches("(какие ошибки|есть ошибки|ошибки сейчас|последние ошибки)"))return OfflineVestaAdvisor.explainDtc(c);
        if(q.contains("давлен")&&q.contains("масл")&&(q.contains("горит")||q.contains("красн")))return OfflineVestaAdvisor.answer(q,c);
        return null;
    }
    public static String casual(String q){q=normalize(q);if(q.matches("(привет|здравствуй|доброе утро|добрый вечер)"))return "Привет! Я рядом. О чем поговорим?";if(q.matches("(спасибо|благодарю|спасибо веста)"))return "Всегда пожалуйста.";if(q.matches("(как дела|как ты|как настроение)"))return "Настроение бодрое. А о состоянии двигателя скажу только по доступным замерам.";return null;}
}
