package com.vesta.ai;

import java.io.IOException;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Experimental read-only UDS discovery in default session; no ECU names inferred. */
final class CanBlockScan {
    private static final String[][] PAIRS={{"7E0","7E8"},{"7E1","7E9"},{"7E2","7EA"},{"7E3","7EB"},{"7E4","7EC"},{"7E5","7ED"},{"7E6","7EE"},{"7E7","7EF"},{"752","772"},{"745","765"}};
    interface Link { String command(String command,long timeout) throws Exception; }
    static boolean allowed(String cmd){
        if(cmd.equals("ATDPN")||cmd.equals("ATH1")||cmd.equals("ATSH7DF")||cmd.equals("1901FF"))return true;
        for(String[] pair:PAIRS)if(cmd.equals("ATSH"+pair[0]))return true;
        return false;
    }
    private static void ok(Link c,String cmd)throws Exception {
        if(!c.command(cmd,2500).trim().equals("OK"))throw new IOException("Адаптер не подтвердил "+cmd);
    }
    static String describe(String response,String expected){
        for(String line:response.toUpperCase(Locale.ROOT).split("[\\r\\n]+")){
            String v=line.replaceAll("\\s+","");
            if(!v.startsWith(expected))continue;
            String frame=v.substring(expected.length());
            // ELM with headers and automatic CAN formatting: single frame, PCI length included.
            if(frame.matches("06 5901[0-9A-F]{8}".replace(" ","")+"[0-9A-F]*")){
                int count=Integer.parseInt(frame.substring(10,14),16);
                return "Ответ UDS 59 01; количество DTC по маске FF: "+count+"; тип блока не подтверждён";
            }
            if(frame.matches("037F19[0-9A-F]{2}[0-9A-F]*"))return "Блок ответил отрицательно (NRC "+frame.substring(6,8)+"); DTC неизвестны";
            return "Получен кадр ожидаемого CAN ID; формат не подтверждён: "+v;
        }
        return "Подтверждённого ответа нет; наличие блока неизвестно";
    }
    static String scan(Link c,BooleanSupplier active)throws Exception{
        String protocol=c.command("ATDPN",2500).trim();
        if(!protocol.equals("A6")&&!protocol.equals("6"))return "Поиск не выполнен: требуется ISO 15765-4 CAN 11 bit 500 kbit/s (ELM протокол 6). Ответ: "+protocol;
        StringBuilder report=new StringBuilder("Экспериментальный поиск UDS, "+new java.util.Date()+"\nНе полная диагностика. Имена ЭБУ не подтверждены.\n");
        try{
            ok(c,"ATH1");
            for(String[] pair:PAIRS){
                if(!active.getAsBoolean())throw new IOException("Поиск отменён");
                ok(c,"ATSH"+pair[0]);
                String raw=c.command("1901FF",3500);
                if(raw.contains("STOPPED")||raw.contains("CAN ERROR")||raw.contains("BUS ERROR"))throw new IOException("Ошибка шины; поиск остановлен");
                report.append(pair[0]).append(" → ").append(pair[1]).append(": ").append(describe(raw,pair[1])).append('\n');
            }
        }catch(Exception e){report.append("Поиск прерван: ").append(e.getMessage()).append('\n');}
        finally{if(active.getAsBoolean()){ok(c,"ATSH7DF");ok(c,"ATH0");}}
        return report.append("STAG-200: не проверен; отдельный интерфейс может быть необходим. Остальные блоки вне списка адресов не проверены.").toString();
    }
}
