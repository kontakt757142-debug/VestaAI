package com.vesta.ai;

import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Read-only profile probes, default session only. Profiles are candidates, not ECU identities. */
final class CanBlockScan {
    private static final String[][] PROFILES={
        {"Двигатель M86 (кандидат)","7E0","7E8","0904","0906","07","0A"},
        {"AMT / BVR (кандидат)","7E1","7E9","0904","0906","2180","22F804"},
        {"ABS / ESP","740","760","2180"}, {"ЭУР","742","762","2180","22012F"},
        {"Приборная панель","743","763","220100"}, {"Климат","744","764","2180"},
        {"BCM","745","765","2180","22605C","22605D","2121","211D"},
        {"EMM","74D","76D","2180","2170"}, {"ЭРА-ГЛОНАСС","7CA","7DA","22F194"},
        {"SRS (адрес не подтверждён)","752","772"}, {"ABS (альтернативный адрес)","7E2","7EA"}
    };
    interface Link { String command(String command,long timeout) throws Exception; }
    static boolean allowed(String cmd){
        if(Arrays.asList("ATDPN","ATH1","ATH0","ATSH7DF","ATCRA","ATFCSM0","ATFCSM1","ATFCSD300000","1901FF","1902FF").contains(cmd))return true;
        for(String[] p:PROFILES){if(cmd.equals("ATSH"+p[1])||cmd.equals("ATCRA"+p[2])||cmd.equals("ATFCSH"+p[1]))return true;for(int i=3;i<p.length;i++)if(cmd.equals(p[i]))return true;}
        return false;
    }
    private static void ok(Link c,String cmd)throws Exception{
        if(!c.command(cmd,2500).trim().equals("OK"))throw new IOException("Адаптер не подтвердил "+cmd);
    }
    /** ATH1, ATS0, CAN automatic formatting: ID + ISO-TP PCI + data. Reject partial/ambiguous frames. */
    static String payload(String response,String expected){
        if(response==null||response.contains("NO DATA")||response.contains("ERROR")||response.contains("STOPPED")||response.contains("BUFFER FULL"))return null;
        StringBuilder data=new StringBuilder(); int total=-1, seq=1; boolean complete=false;
        for(String line:response.toUpperCase(Locale.ROOT).split("[\\r\\n]+")){
            String v=line.replaceAll("\\s+","");if(!v.startsWith(expected))continue;
            String f=v.substring(expected.length());if(!f.matches("(?:[0-9A-F]{2}){2,8}"))return null;
            int pci=Integer.parseInt(f.substring(0,2),16),kind=pci>>4;
            if(complete)return null;
            if(kind==0){int n=pci&15;if(total!=-1||n<1||n>7||f.length()<2+n*2)return null;data.append(f,2,2+n*2);complete=true;}
            else if(kind==1){if(total!=-1||f.length()!=16)return null;total=Integer.parseInt(f.substring(0,4),16)&4095;if(total<8||total>2048)return null;data.append(f.substring(4));}
            else if(kind==2){if(total<0||(pci&15)!=(seq++&15))return null;int remaining=total*2-data.length();if(remaining<=0||f.length()-2<Math.min(14,remaining))return null;data.append(f,2,2+Math.min(remaining,f.length()-2));complete=data.length()==total*2;}
            else return null;
        }
        return complete?data.toString():null;
    }
    static String describe(String response,String expected){return describePayload(payload(response,expected),"1901FF");}
    static String describePayload(String p,String cmd){
        if(p==null)return "Подтверждённого полного ответа нет; состояние неизвестно";
        String sid=cmd.substring(0,2);
        if(p.matches("7F"+sid+"[0-9A-F]{2}"))return "Блок ответил отрицательно (NRC "+p.substring(4)+"); данные неизвестны";
        if(cmd.equals("1901FF")&&p.matches("5901[0-9A-F]{8}"))return "Ответ UDS 59 01; количество DTC по маске FF: "+Integer.parseInt(p.substring(8,12),16);
        if(cmd.equals("1902FF")&&p.startsWith("5902")&&p.length()>=6&&(p.length()-6)%8==0){
            StringBuilder b=new StringBuilder("DTC по маске FF (представление P/C/B/U предварительное, формат ЭБУ требует сверки); доступная маска "+p.substring(4,6)+": ");
            if(p.length()==6)return b.append("записей нет в этом ответе").toString();
            for(int i=6;i<p.length();i+=8){int a=Integer.parseInt(p.substring(i,i+2),16);String code=""+"PCBU".charAt(a>>6)+((a>>4)&3)+Integer.toHexString(a&15).toUpperCase(Locale.ROOT)+p.substring(i+2,i+4);b.append(code).append('(').append(p.substring(i+4,i+6)).append(") status=").append(p.substring(i+6,i+8)).append(" [RAW DTC ").append(p.substring(i,i+6)).append("; ").append(status(Integer.parseInt(p.substring(i+6,i+8),16))).append("]; ");}return b.toString();
        }
        if(cmd.startsWith("19"))return "Некорректный формат DTC; данные неизвестны";
        if(cmd.equals("07")||cmd.equals("0A")){
            String expected=cmd.equals("07")?"47":"4A";
            if(!p.startsWith(expected)||p.length()<4)return "Формат OBD DTC неизвестен";
            int n=Integer.parseInt(p.substring(2,4),16);
            if(p.length()!=4+4*n)return "Неполный/неоднозначный OBD DTC";
            StringBuilder b=new StringBuilder(cmd.equals("07")?"Ожидающие DTC: ":"Постоянные DTC: ");
            if(n==0)return b.append("нет записей в ответе").toString();
            for(int i=4;i<p.length();i+=4){int a=Integer.parseInt(p.substring(i,i+2),16);if(a==0&&p.substring(i+2,i+4).equals("00"))return "Неоднозначный нулевой DTC";b.append("PCBU".charAt(a>>6)).append((a>>4)&3).append(Integer.toHexString(a&15).toUpperCase(Locale.ROOT)).append(p.substring(i+2,i+4)).append("; ");}return b.toString();
        }
        String prefix=String.format(Locale.ROOT,"%02X",Integer.parseInt(sid,16)+64)+((sid.equals("21")||sid.equals("09"))?cmd.substring(2,4):sid.equals("22")?cmd.substring(2,6):"");
        if(p.startsWith(prefix)&&p.length()>prefix.length())return "Положительный ответ: "+p;
        return "Ответ не соответствует запросу; данные неизвестны";
    }
    static String status(int v){String[] names={"тест провален","провален в текущем цикле","ожидающая запись","подтверждена","тест не завершён после сброса","провален после сброса","тест не завершён в текущем цикле","запрошен индикатор"};StringJoiner j=new StringJoiner(", ");for(int i=0;i<8;i++)if((v&(1<<i))!=0)j.add(names[i]);return j.length()==0?"нет установленных битов":((v&0x0F)==0&& (v&0x50)!=0?"нет признака текущей/подтверждённой ошибки; ":"")+j.toString();}
    static String bodySignals(String p,String cmd,String id){
        if(p==null||!id.equals("765"))return "";
        if(cmd.equals("22605C")&&p.matches("62605C[0-9A-F]{2}"))return " | Кандидат BCM: DRIVER_DOOR_OPENED="+(Integer.parseInt(p.substring(6,8),16)&1);
        if(cmd.equals("22605D")&&p.matches("62605D[0-9A-F]{2}"))return " | Кандидат BCM: TAILGATE_OPENED="+(Integer.parseInt(p.substring(6,8),16)&1);
        // Report original byte, not guessed door polarity or actual headlamp illumination.
        if(cmd.equals("2121")&&p.startsWith("6121")&&p.length()>=24)return " | BCM: байт входов дверей (для сопоставления)="+p.substring(4,6);
        if(cmd.equals("211D")&&p.startsWith("611D")&&p.length()>=6)return " | BCM: байт переключателей света="+p.substring(4,6)+" (не доказательство свечения фар)";
        return "";
    }
    private static String query(Link c,BooleanSupplier active,String cmd,String id)throws Exception{
        if(!active.getAsBoolean())throw new IOException("Поиск отменён");
        String raw=c.command(cmd,5500);if(raw.contains("STOPPED")||raw.contains("CAN ERROR")||raw.contains("BUS ERROR")||raw.contains("BUFFER FULL"))throw new IOException("Ошибка шины/адаптера; поиск остановлен");
        String p=payload(raw,id);return describePayload(p,cmd)+bodySignals(p,cmd,id)+" | RAW: "+raw.replace('\r',' ').replace('\n',' ').trim();
    }
    static String scan(Link c,BooleanSupplier active)throws Exception{
        String protocol=c.command("ATDPN",2500).trim();if(!protocol.equals("A6")&&!protocol.equals("6"))return "Требуется CAN 11 bit 500 kbit/s (протокол 6). Ответ: "+protocol;
        StringBuilder report=new StringBuilder("Профильная диагностика (только чтение), "+new Date()+"\nНазвания — кандидаты; ревизии не подтверждены. RAW может содержать идентификаторы; перед отправкой проверь отчёт.\n");
        try{ok(c,"ATH1");for(String[] p:PROFILES){if(!active.getAsBoolean())throw new IOException("Поиск отменён");ok(c,"ATSH"+p[1]);report.append("\n").append(p[0]).append(" ").append(p[1]).append(" → ").append(p[2]).append('\n');
            // Explicit receive address and ISO-TP flow control, as in DDT-style transport.
            for(String setup:new String[]{"ATCRA"+p[2],"ATFCSH"+p[1],"ATFCSD300000","ATFCSM1"}){
                String answer=c.command(setup,2500).trim();report.append(setup).append(": ").append(answer).append('\n');
                if(!answer.equals("OK"))throw new IOException("Адаптер не подтвердил "+setup);
            }
            for(String cmd:new String[]{"1902FF","1901FF"})report.append(cmd).append(": ").append(query(c,active,cmd,p[2])).append('\n');
            for(int i=3;i<p.length;i++)report.append(p[i]).append(": ").append(query(c,active,p[i],p[2])).append('\n');
        }}catch(Exception e){report.append("Поиск прерван: ").append(e.getMessage()).append('\n');throw new IOException(report.toString(),e);}
        finally{if(active.getAsBoolean()){ok(c,"ATFCSM0");ok(c,"ATCRA");ok(c,"ATSH7DF");ok(c,"ATH0");}}
        return report.append("\nSTAG-200: не проверен; отдельный интерфейс. Неответившие блоки не считаются исправными или отсутствующими.").toString();
    }
}
