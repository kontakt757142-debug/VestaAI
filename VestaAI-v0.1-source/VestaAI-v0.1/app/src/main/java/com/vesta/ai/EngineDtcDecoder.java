package com.vesta.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Conservative Mode 03 decoder. No ECU commands, only interpreting received text. */
public final class EngineDtcDecoder {
    private EngineDtcDecoder() {}
    public enum State { NO_CODES, CODES, UNKNOWN }
    public static final class Result {
        public final State state;
        public final String details;
        Result(State state, String details) { this.state=state; this.details=details; }
        public String label() {
            if (state == State.NO_CODES) return "Сохранённые DTC двигателя не обнаружены (Mode 03).";
            if (state == State.CODES) return "Сохранённые DTC двигателя:";
            return "Состояние сохранённых DTC двигателя неизвестно.";
        }
    }
    public static Result decode(String raw) {
        if (raw == null || raw.trim().isEmpty()) return unknown("Пустой ответ.");
        String u=raw.toUpperCase(Locale.US);
        if (u.contains("NO DATA") || u.contains("ERROR") || u.contains("UNABLE TO CONNECT") || u.contains("STOPPED") || u.contains("?"))
            return unknown("ЭБУ не дал подтверждённого ответа Mode 03: " + preview(raw));
        // ELM commonly formats multiple identical replies separated by whitespace or lines.
        String[] chunks=u.trim().split("[\\r\\n\\t ]+");
        List<String> codes=new ArrayList<>();
        boolean sawZero=false;
        boolean sawValid=false;
        for(String chunk:chunks) {
            if (chunk.isEmpty() || chunk.equals(">") || chunk.equals("SEARCHING...") || chunk.equals("SEARCHING")) continue;
            if (!chunk.matches("[0-9A-F]+") || chunk.length()%2 != 0) continue;
            // Direct response only; unknown CAN framing deliberately not guessed.
            if (!chunk.startsWith("43") || chunk.length()<4) continue;
            int count=Integer.parseInt(chunk.substring(2,4),16);
            if (count>6) return unknown("Неоднозначный формат ответа Mode 03: "+preview(raw));
            if (count==0) {
                if (!chunk.substring(4).matches("(?:00)*")) return unknown("Неоднозначный ответ с нулевым счётчиком: "+preview(raw));
                sawZero=true;
                sawValid=true;
                continue;
            }
            int required=4+count*4;
            if (chunk.length()<required || !chunk.substring(required).matches("(?:00)*"))
                return unknown("Недостаточно данных или неизвестный формат Mode 03: "+preview(raw));
            for(int i=0;i<count;i++) {
                int a=Integer.parseInt(chunk.substring(4+i*4,6+i*4),16);
                int b=Integer.parseInt(chunk.substring(6+i*4,8+i*4),16);
                if(a==0 && b==0) return unknown("Нулевой код при ненулевом счётчике.");
                String code=decodeCode(a,b);
                if (!codes.contains(code)) codes.add(code);
            }
            sawValid=true;
        }
        if (!sawValid) return unknown("Формат Mode 03 не распознан: "+preview(raw));
        if (!codes.isEmpty() && sawZero) return unknown("Противоречивые ответы Mode 03 (ноль и ненулевые DTC).");
        if (!codes.isEmpty()) return new Result(State.CODES, String.join("\n",codes));
        return new Result(State.NO_CODES,"Ответ 43 00: сохранённых DTC в проверенном блоке не заявлено.");
    }
    private static String decodeCode(int a,int b) {
        char[] family={'P','C','B','U'};
        return ""+family[(a>>6)&3]+((a>>4)&3)+Integer.toHexString(a&15).toUpperCase(Locale.US)+String.format(Locale.US,"%02X",b);
    }
    private static Result unknown(String message) { return new Result(State.UNKNOWN,message); }
    private static String preview(String raw) {
        String t=raw.replace('\r',' ').replace('\n',' ').trim();
        return t.length()>120?t.substring(0,120):t;
    }
}
