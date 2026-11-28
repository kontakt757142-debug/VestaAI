package com.vesta.ai;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Offline rules, not an LLM. Does not send, modify or erase vehicle data. */
public final class OfflineVestaAdvisor {
    private OfflineVestaAdvisor() {}
    public static final class Context {
        public final Double rpm, coolant;
        public final String rawDtc;
        public final long dtcTimestamp, now;
        public Context(Double rpm, Double coolant, String rawDtc, long dtcTimestamp, long now){
            this.rpm=rpm;this.coolant=coolant;this.rawDtc=rawDtc;
            this.dtcTimestamp=dtcTimestamp;this.now=now;
        }
    }
    public static String answer(String phrase,Context c){
        if(phrase==null)phrase="";
        String q=phrase.toLowerCase(new Locale("ru","RU")).replace('ё','е');
        if(has(q,"давлен") || (has(q,"масл") && has(q,"ламп","горит","давлен","авари")))return "Я не измеряю реальное давление масла через текущие PID. Если горит красная лампа давления масла, заглуши двигатель и проверь причину, не продолжай движение.";
        if(has(q,"ошиб","код","чек","неисправ","диагност"))return explainDtc(c);
        if(has(q,"температур","охлажд","антифриз","перегрев"))return temperature(c);
        if(has(q,"оборот","холост","двигател","мотор"))return rpm(c);
        if(has(q,"обслуж","масло помен","ремонт","истори","фильтр","грм","пробег"))return "Журнал обслуживания доступен на экране. Пробег я сам пока не получаю. Добавляй выполненные работы с датой и пробегом вручную.";
        if(has(q,"газ","гбо","стаг","пропан","коробк","робот","амт"))return "Я знаю, что у тебя Веста с АМТ и газовым оборудованием. Но к их блокам я пока не подключена, поэтому не буду придумывать их состояние.";
        if(has(q,"совет","эконом","береж","лучше","состояни","как дела","как ты","здоров"))return assessment(c);
        if(has(q,"привет","здравств"))return "Привет! Я рядом. Пока умею объяснять доступные данные двигателя и вести журнал обслуживания.";
        return "Я офлайн-помощник с ограниченным набором проверенных правил. Спроси про температуру, обороты, ошибки, обслуживание или состояние двигателя.";
    }
    public static String assessment(Context c){
        StringBuilder s=new StringBuilder("Оценка ограничена двумя датчиками и сохранёнными кодами двигателя. ");
        if(c.rpm==null&&c.coolant==null)s.append("Сейчас свежих данных ЭБУ нет. ");
        else{
            if(c.coolant!=null){
                long t=Math.round(c.coolant);
                s.append("Температура охлаждающей жидкости: ").append(t).append(" градусов. ");
                if(t>=110)s.append("Температура высокая. Безопасно остановись, выключи двигатель при признаках перегрева и проверь систему охлаждения после остывания. Не открывай горячую крышку. ");
                else if(t>=100)s.append("Температура повышена — следи за показателем и штатными предупреждениями; одно значение само по себе не диагноз. ");
                else if(t<50)s.append("Двигатель ещё может быть холодным; избегай высокой нагрузки до прогрева. ");
            }
            if(c.rpm!=null){s.append("Обороты: ").append(Math.round(c.rpm)).append(" в минуту. ");
                if(c.rpm==0)s.append("Двигатель, вероятно, не вращается; проверь зажигание и актуальность данных. ");
                else if(c.rpm>4500)s.append("Обороты высокие, но без информации о передаче и нагрузке это не подтверждает неисправность. ");
            }
        }
        s.append("Сохранённые DTC: ").append(dtcShort(c)).append(" ");
        s.append("Не вижу давление масла, газовый ЭБУ, АМТ, топливный расход и пробег. При предупреждении о давлении масла или перегреве следуй штатной инструкции, а не моему диагнозу.");
        return s.toString();
    }
    public static String explainDtc(Context c){return "Результат последнего известного чтения Mode 03: "+dtcShort(c)+" Чтобы обновить данные, нажми «Прочитать ошибки двигателя». Это не проверяет ABS, AMT и ГБО. Я не удаляю ошибки.";}
    private static String dtcShort(Context c){
        if(c.rawDtc==null)return "ещё не прочитаны";
        EngineDtcDecoder.Result r=EngineDtcDecoder.decode(c.rawDtc);
        String suffix=c.dtcTimestamp==0?" (из истории; дата чтения не известна)":" (прошлая проверка, не онлайн)";
        if(r.state==EngineDtcDecoder.State.NO_CODES)return "в последнем ответе сохранённые ошибки не заявлены"+suffix;
        if(r.state==EngineDtcDecoder.State.UNKNOWN)return "ответ неоднозначный, наличие ошибок неизвестно"+suffix;
        String codes=r.details.replace("\n",", " );
        return codes+suffix+". Это коды, а не окончательный диагноз; нужна проверка по сервисной документации";
    }
    private static String temperature(Context c){return c.coolant==null?"Свежих данных температуры нет.":"Температура охлаждающей жидкости "+Math.round(c.coolant)+" градусов. "+(c.coolant>=110?"Высокая температура: безопасно остановись и проверь охлаждение после остывания.":"");}
    private static String rpm(Context c){return c.rpm==null?"Свежих данных об оборотах нет.":"Сейчас около "+Math.round(c.rpm)+" оборотов в минуту.";}
    private static boolean has(String q,String...parts){for(String part:parts)if(q.contains(part))return true;return false;}
}
