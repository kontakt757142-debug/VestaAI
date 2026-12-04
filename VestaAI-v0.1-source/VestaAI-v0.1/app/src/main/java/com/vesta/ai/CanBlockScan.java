package com.vesta.ai;

import java.io.IOException;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Fixed read-only profile probes; optional transient sessions require parked-user confirmation. */
final class CanBlockScan {
    private static final String[][] PROFILES={
        {"Двигатель M86 (кандидат)","7E0","7E8","0904","0906","07","0A"},
        {"AMT / BVR (кандидат)","7E1","7E9","0904","0906","2180","22F804","222005","22205E","222C7A","222E1F","222D87","222F62"},
        {"ABS / ESP","740","760","2180","224B00","224B01","224B02","224B03","224B04","224B10","224B11","22012F"}, {"ЭУР","742","762","2180","22012F","22012D","22012E","220104"},
        {"Приборная панель","743","763","220100","220129"}, {"Климат","744","764","2180"},
        {"BCM","745","765","2180","226059","22605A","22605B","22605C","22605D","2121","211D"},
        {"EMM","74D","76D","2180","2170","228019","228021","228023","228024"}, {"ЭРА-ГЛОНАСС","7CA","7DA","22F194"},
        {"SRS (общая карта адресов; профиль не подтверждён)","752","772"}, {"ABS (альтернативный адрес)","7E2","7EA"}
    };
    interface Link { String command(String command,long timeout) throws Exception; }
    private static final Set<String> SETUP=new HashSet<>(Arrays.asList("ATI","ATDP","ATDPN","ATRV","ATH1","ATH0","ATSH7DF","ATCRA","ATFCSM0","ATFCSM1","ATFCSD300000","ATCAF0","ATCAF1","ATCFC1","ATD0","ATAL","ATNL","ATSP6","ATSP0","ATAT0","ATAT1","ATSTFF","ATST32"));
    // Sessions are transient diagnostic state only, not coding or actuator control.
    private static final Set<String> SESSIONS=new HashSet<>(Arrays.asList("10C0","1081","1003","1001"));
    static boolean readCommand(String cmd){
        if(cmd.equals("1901FF")||cmd.equals("1902FF")||Arrays.asList("0100","0120","0140","0104","0105","0106","0107","010B","010C","010D","010F","0110","0111","0142").contains(cmd))return true;
        for(String[] p:PROFILES)for(int i=3;i<p.length;i++)if(cmd.equals(p[i]))return true;
        return false;
    }
    static String frame(String cmd){
        if(!readCommand(cmd)&&!SESSIONS.contains(cmd))throw new IllegalArgumentException("Запрещённый запрос");
        return String.format(Locale.ROOT,"%02X",cmd.length()/2)+cmd;
    }
    static boolean allowedRaw(String cmd){
        if(cmd.length()<4||!cmd.matches("[0-9A-F]+"))return false;
        String p=cmd.substring(2);
        return (readCommand(p)||SESSIONS.contains(p))&&frame(p).equals(cmd);
    }
    static boolean allowed(String cmd){
        if(SETUP.contains(cmd)||readCommand(cmd))return true;
        for(String[] p:PROFILES)if(cmd.equals("ATSH"+p[1])||cmd.equals("ATCRA"+p[2])||cmd.equals("ATFCSH"+p[1]))return true;
        return false;
    }
    private static void ok(Link c,String cmd)throws Exception{
        if(!c.command(cmd,2500).trim().equals("OK"))throw new IOException("Адаптер не подтвердил "+cmd);
    }
    /** ATH1, ATS0, CAN automatic formatting: ID + ISO-TP PCI + data. Reject partial/ambiguous frames. */
    static String payload(String response,String expected){
        if(response==null||response.contains("NO DATA")||response.contains("ERROR")||response.contains("STOPPED")||response.contains("BUFFER FULL"))return null;
        StringBuilder data=new StringBuilder(); int total=-1, seq=1; boolean complete=false; String pendingSid=null;
        for(String line:response.toUpperCase(Locale.ROOT).split("[\\r\\n]+")){
            String v=line.replaceAll("\\s+","");if(!v.startsWith(expected))continue;
            String f=v.substring(expected.length());if(!f.matches("(?:[0-9A-F]{2}){2,8}"))return null;
            int pci=Integer.parseInt(f.substring(0,2),16),kind=pci>>4;
            if(complete){
                String prev=data.toString();
                if(!prev.matches("7F[0-9A-F]{2}78"))return null;
                String sid=prev.substring(2,4);if(pendingSid!=null&&!pendingSid.equals(sid))return null;pendingSid=sid;
                data.setLength(0);total=-1;seq=1;complete=false;
            }
            if(kind==0){int n=pci&15;if(total!=-1||n<1||n>7||f.length()<2+n*2)return null;data.append(f,2,2+n*2);complete=true;}
            else if(kind==1){if(total!=-1||f.length()!=16)return null;total=Integer.parseInt(f.substring(0,4),16)&4095;if(total<8||total>2048)return null;data.append(f.substring(4));}
            else if(kind==2){if(total<0||(pci&15)!=(seq++&15))return null;int remaining=total*2-data.length();if(remaining<=0||f.length()-2<Math.min(14,remaining))return null;data.append(f,2,2+Math.min(remaining,f.length()-2));complete=data.length()==total*2;}
            else return null;
        }
        if(!complete)return null;
        String result=data.toString();
        if(pendingSid!=null&&!result.startsWith(String.format(Locale.ROOT,"%02X",Integer.parseInt(pendingSid,16)+64))&&!result.startsWith("7F"+pendingSid))return null;
        return result;
    }
    static String describe(String response,String expected){return describePayload(payload(response,expected),"1901FF");}
    static String describePayload(String p,String cmd){
        if(p==null)return "Подтверждённого полного ответа нет; состояние неизвестно";
        String sid=cmd.substring(0,2);
        if(p.equals("7F"+sid+"78"))return "Блок отвечает: обработка запроса не завершена (NRC 78); итог неизвестен";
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
        String prefix=String.format(Locale.ROOT,"%02X",Integer.parseInt(sid,16)+64)+((sid.equals("21")||sid.equals("09")||sid.equals("10")||sid.equals("01"))?cmd.substring(2,4):sid.equals("22")?cmd.substring(2,6):"");
        if(p.startsWith(prefix)&&(p.length()>prefix.length()||sid.equals("10")))return "Положительный ответ: "+p;
        return "Ответ не соответствует запросу; данные неизвестны";
    }
    static String status(int v){String[] names={"тест провален","провален в текущем цикле","ожидающая запись","подтверждена","тест не завершён после сброса","провален после сброса","тест не завершён в текущем цикле","запрошен индикатор"};StringJoiner j=new StringJoiner(", ");for(int i=0;i<8;i++)if((v&(1<<i))!=0)j.add(names[i]);return j.length()==0?"нет установленных битов":((v&0x0F)==0&& (v&0x50)!=0?"нет признака текущей/подтверждённой ошибки; ":"")+j.toString();}
    static String bodySignals(String p,String cmd,String id){
        if(p==null||!id.equals("765"))return "";
        String[] names={"передняя правая","задняя левая","задняя правая","водительская","багажник"};
        String[] cmds={"226059","22605A","22605B","22605C","22605D"};
        for(int i=0;i<cmds.length;i++)if(cmd.equals(cmds[i])&&p.matches("62"+cmd.substring(2)+"[0-9A-F]{2}")){
            int v=Integer.parseInt(p.substring(6,8),16);if(v>1)return " | BCM: значение вне ожидаемого 0/1; не интерпретируется";
            return " | Кандидат BCM: "+names[i]+" ="+v+" (проверить физически)";
        }
        if(cmd.equals("2121")&&p.startsWith("6121")&&p.length()>=24)return " | BCM: байт входов дверей="+p.substring(4,6);
        if(cmd.equals("211D")&&p.matches("611D[0-9A-F]{2}"))return " | BCM: байт переключателей света="+p.substring(4,6)+" (не доказательство свечения фар)";
        return "";
    }
    static String measurements(String p,String cmd,String id){
        if(p==null||!cmd.startsWith("22")||!p.startsWith("62"+cmd.substring(2)))return "";
        if(id.equals("7E9")&&p.length()==10){
            int u=Integer.parseInt(p.substring(6),16); int signed=(short)u;
            switch(cmd){
                case "222005":return String.format(Locale.ROOT," | Кандидат BVR: питание %.2f В",u*.01);
                case "22205E":return String.format(Locale.ROOT," | Кандидат BVR: температура ЭБУ %.1f °C",u*.1-273);
                case "222C7A":return " | Кандидат BVR: температура сцепления (расчётная) "+signed+" °C";
                case "222E1F":return " | Кандидат BVR: скорость входного вала "+signed+" об/мин";
                case "222D87":return String.format(Locale.ROOT," | Кандидат BVR: ток мотора сцепления %.2f А",signed*.01);
            }
        }
        if(id.equals("7E9")&&cmd.equals("222F62")&&p.length()==8){int u=Integer.parseInt(p.substring(6),16);String g=u==0?"N":u>=1&&u<=5?Integer.toString(u):u==6?"R":"неизвестно ("+u+")";return " | Кандидат BVR TS4: передача "+g;}
        if(id.equals("760")&&p.length()==10&&Arrays.asList("224B00","224B01","224B02","224B03","224B04").contains(cmd))return String.format(Locale.ROOT," | Кандидат ABS: %.2f км/ч",Integer.parseInt(p.substring(6),16)*.01);
        if(id.equals("760")&&cmd.equals("22012F")&&p.length()==8)return String.format(Locale.ROOT," | Кандидат ABS: %.1f В",Integer.parseInt(p.substring(6),16)*.1);
        if(id.equals("762")&&cmd.equals("22012F")&&p.length()==10)return String.format(Locale.ROOT," | Кандидат EPS: %.2f В",Integer.parseInt(p.substring(6),16)/256.0);
        if(id.equals("763")&&cmd.equals("220129")&&p.length()==12)return " | Кандидат IPC: пробег "+Integer.parseInt(p.substring(6),16)+" км";
        return "";
    }
    private static String send(Link c,BooleanSupplier active,String cmd,boolean raw)throws Exception{
        if(!active.getAsBoolean())throw new IOException("Поиск отменён");
        String request=raw?frame(cmd):cmd;
        String answer=c.command(request,6500);
        if(answer.contains("STOPPED")||answer.contains("CAN ERROR")||answer.contains("BUS ERROR")||answer.contains("BUFFER FULL")||answer.contains("RX ERROR")||answer.trim().equals("?"))throw new IOException("Ошибка шины/адаптера на "+cmd+"; поиск остановлен: "+answer);
        return answer;
    }
    private static String query(Link c,BooleanSupplier active,String cmd,String id,boolean raw,StringBuilder report)throws Exception{
        String answer=send(c,active,cmd,raw), p=payload(answer,id);
        report.append(cmd).append(": ").append(describePayload(p,cmd)).append(bodySignals(p,cmd,id)).append(measurements(p,cmd,id)).append(" | RAW: ").append(answer.replace('\r',' ').replace('\n',' ').trim()).append('\n');
        return p;
    }
    private static boolean matched(String payload,String cmd){
        if(payload==null)return false;
        if(payload.matches("7F"+cmd.substring(0,2)+"[0-9A-F]{2}"))return true;
        String sid=cmd.substring(0,2);String prefix=String.format(Locale.ROOT,"%02X",Integer.parseInt(sid,16)+64)+((sid.equals("21")||sid.equals("09")||sid.equals("19")||sid.equals("10")||sid.equals("01"))?cmd.substring(2,4):sid.equals("22")?cmd.substring(2,6):"");
        return payload.startsWith(prefix);
    }
    private static void configure(Link c,String[] p,StringBuilder report)throws Exception{
        for(String setup:new String[]{"ATSH"+p[1],"ATCRA"+p[2],"ATFCSH"+p[1],"ATFCSD300000","ATFCSM1"}){
            String ans=c.command(setup,2500).trim();report.append(setup).append(": ").append(ans).append('\n');if(!ans.equals("OK"))throw new IOException("Адаптер не подтвердил "+setup);
        }
    }
    static boolean supports(String p,int base,int pid){
        if(p==null||pid<=base||pid>base+32||!p.matches(String.format(Locale.ROOT,"41%02X[0-9A-F]{8}",base)))return false;
        long mask=Long.parseLong(p.substring(4),16);return (mask&(1L<<(32-(pid-base))))!=0;
    }
    static String engineValue(String p,int pid){
        if(p==null||!p.startsWith(String.format(Locale.ROOT,"41%02X",pid)))return "нет подтверждённого значения";
        int bytes=(pid==0x0C||pid==0x10||pid==0x42)?2:1;
        if(p.length()!=4+bytes*2)return "неверная длина";
        int a=Integer.parseInt(p.substring(4,6),16),v=Integer.parseInt(p.substring(4),16);double value;String unit,label;
        switch(pid){
            case 4:label="расчётная нагрузка";value=a*100.0/255;unit="%";break;
            case 5:label="ОЖ";value=a-40;unit="°C";break;
            case 6:label="краткосрочная коррекция B1";value=(a-128)*100.0/128;unit="%";break;
            case 7:label="долгосрочная коррекция B1";value=(a-128)*100.0/128;unit="%";break;
            case 0x0B:label="давление во впуске (абс.)";value=a;unit="кПа";break;
            case 0x0C:label="обороты";value=v/4.0;unit="об/мин";break;
            case 0x0D:label="скорость";value=a;unit="км/ч";break;
            case 0x0F:label="температура впуска";value=a-40;unit="°C";break;
            case 0x10:label="расход воздуха";value=v/100.0;unit="г/с";break;
            case 0x11:label="положение дросселя";value=a*100.0/255;unit="%";break;
            case 0x42:label="питание ЭБУ";value=v/1000.0;unit="В";break;
            default:return "неизвестный PID";
        }
        return String.format(Locale.ROOT,"%s %.2f %s",label,value,unit);
    }
    private static void engineSnapshot(Link c,BooleanSupplier active,StringBuilder report)throws Exception{
        report.append("Телеметрия двигателя в момент проверки (не заводская оценка нормы):\n");
        String m0=query(c,active,"0100","7E8",false,report);
        for(int pid:new int[]{4,5,6,7,0x0B,0x0C,0x0D,0x0F,0x10,0x11})if(supports(m0,0,pid)){
            String req=String.format(Locale.ROOT,"01%02X",pid);String data=query(c,active,req,"7E8",false,report);report.append("  ").append(engineValue(data,pid)).append('\n');
        }
        if(supports(m0,0,32)){
            String m20=query(c,active,"0120","7E8",false,report);
            if(supports(m20,32,64)){
                String m40=query(c,active,"0140","7E8",false,report);
                if(supports(m40,64,0x42)){String v=query(c,active,"0142","7E8",false,report);report.append("  ").append(engineValue(v,0x42)).append('\n');}
            }
        }
    }
    private static String sessionFor(String id){
        switch(id){case "760":case "762":case "764":case "765":case "76D":case "7DA":return "10C0";case "763":return "1003";default:return null;}
    }
    private static String closeSession(String cmd){return cmd.equals("10C0")?"1081":"1001";}
    private static String probe(String[] p){return p.length>3?p[3]:"1902FF";}
    private static boolean discover(Link c,BooleanSupplier active,String[] p,boolean raw,StringBuilder report,String first)throws Exception{
        String response=query(c,active,first,p[2],raw,report);
        if(matched(response,first))return true;
        if(!first.equals("1902FF")&&matched(query(c,active,"1902FF",p[2],raw,report),"1902FF"))return true;
        String extra=p[2].equals("765")?"22605C":p[2].equals("76D")?"2170":p[2].equals("760")?"224B00":p[2].equals("763")?"220129":null;
        return extra!=null&&!extra.equals(first)&&matched(query(c,active,extra,p[2],raw,report),extra);
    }
    private static void readAll(Link c,BooleanSupplier active,String[] p,boolean raw,StringBuilder report,String already)throws Exception{
        for(String cmd:new String[]{"1902FF","1901FF"})if(!cmd.equals(already))query(c,active,cmd,p[2],raw,report);
        for(int i=3;i<p.length;i++)if(!p[i].equals(already))query(c,active,p[i],p[2],raw,report);
    }
    static String scan(Link c,BooleanSupplier active)throws Exception{return scan(c,active,false);}
    static String scan(Link c,BooleanSupplier active,boolean extended)throws Exception{
        String protocol=c.command("ATDPN",2500).trim();if(!protocol.equals("A6")&&!protocol.equals("6"))return "Требуется CAN 11 bit 500 kbit/s (протокол 6). Ответ: "+protocol;
        StringBuilder report=new StringBuilder("Vesta AI 1.7.2 — профильная диагностика, "+new Date()+"\nРежим: "+(extended?"чтение + временные диагностические сессии по подтверждённым профилям":"только чтение в стандартной сессии")+"\nИмена/расшифровки — кандидаты, не подтверждение комплектации. RAW может содержать идентификаторы.\n");
        Exception failure=null; Set<String> accepted=new HashSet<>();
        try{
            for(String cmd:new String[]{"ATI","ATDP","ATRV"})report.append(cmd).append(": ").append(c.command(cmd,2500).trim()).append('\n');
            ok(c,"ATSP6");
            for(String cmd:new String[]{"ATH1","ATCAF1"})ok(c,cmd);
            for(String cmd:new String[]{"ATD0","ATCFC1","ATAL","ATAT0","ATSTFF"}){
                String result=c.command(cmd,2500).trim();report.append(cmd).append(": ").append(result).append('\n');
                // No unsafe fallback if a configuration command returned ambiguous garbage.
                if(result.equals("OK"))accepted.add(cmd);
                if(!result.equals("OK")&&!result.equals("?"))throw new IOException("Неоднозначный ответ адаптера: "+cmd);
            }
            Set<String> silent=new HashSet<>();
            for(int pass=0;pass<(extended?2:1);pass++){
            if(pass==1)report.append("\n=== Дополнительная проверка сессий на стоянке ===\n");
            List<String[]> order=new ArrayList<>(Arrays.asList(PROFILES));
            if(pass==1)order.sort(Comparator.comparingInt(x->x[2].equals("765")?0:x[2].equals("76D")?1:2));
            for(String[] p:order){
                if(pass==1&&(!silent.contains(p[2])||sessionFor(p[2])==null))continue;
                if(!active.getAsBoolean())throw new IOException("Поиск отменён");
                report.append("\n").append(p[0]).append(" ").append(p[1]).append(" → ").append(p[2]).append('\n');configure(c,p,report);
                // Preserve verified powertrain path; test peripheral identity before DTC.
                String first=p[1].startsWith("7E")&& !p[1].equals("7E2")?"1902FF":probe(p);
                boolean responded=discover(c,active,p,false,report,first);
                if(responded){readAll(c,active,p,false,report,first);if(p[2].equals("7E8"))engineSnapshot(c,active,report);continue;}
                if(p[1].equals("7E0")||p[1].equals("7E1")){readAll(c,active,p,false,report,first);continue;}
                if(p[1].equals("752")||p[1].equals("7E2")){report.append("Неподтверждённый адрес: без расширенной сессии.\n");continue;}
                report.append("Повтор: ручной ISO-TP (CAF0), фиксированный запрос чтения.\n");
                String rawSetup=c.command("ATCAF0",2500).trim();report.append("ATCAF0: ").append(rawSetup).append('\n');
                if(rawSetup.equals("?")){ok(c,"ATCAF1");report.append("Ручное форматирование не поддерживается адаптером.\n");continue;}
                if(!rawSetup.equals("OK"))throw new IOException("Не подтверждён режим CAF0");
                try{
                    responded=discover(c,active,p,true,report,first);
                    if(responded){readAll(c,active,p,true,report,first);continue;}
                    String session=sessionFor(p[2]);
                    if(pass==0||session==null){silent.add(p[2]);report.append("Не отвечает в стандартном режиме.\n");continue;}
                    // Fixed profile-only, explicit parked user choice; no SRS/programming/security access.
                    String opened=null;
                    try{
                        opened=query(c,active,session,p[2],true,report);
                        if(opened!=null&&opened.startsWith("50"+session.substring(2))){
                            report.append("Временная диагностическая сессия подтверждена; короткий пакет чтения.\n");
                            // No tester-present or prolonged session. Recheck identity + selected read requests.
                            query(c,active,first,p[2],true,report);
                            query(c,active,"1902FF",p[2],true,report);
                            if(p[2].equals("765")){
                                String door=query(c,active,"22605C",p[2],true,report);query(c,active,"211D",p[2],true,report);
                                if(door!=null&&door.startsWith("62605C"))for(String extra:new String[]{"226059","22605A","22605B","22605D"}){String v=query(c,active,extra,p[2],true,report);if(v==null)break;}
                            }
                            else if(p[2].equals("76D"))query(c,active,"2170",p[2],true,report);
                            else if(p[2].equals("760")){String wheel=query(c,active,"224B00",p[2],true,report);if(wheel!=null&&wheel.startsWith("624B00"))for(String extra:new String[]{"224B01","224B02","224B03"}){if(query(c,active,extra,p[2],true,report)==null)break;}}
                            else if(p[2].equals("763"))query(c,active,"220129",p[2],true,report);
                        }else report.append("Сессия не подтверждена; дополнительных запросов в ней нет.\n");
                    }finally{
                        if(active.getAsBoolean()&&(opened==null||!opened.matches("7F10[0-9A-F]{2}")||opened.equals("7F1078"))){
                            String closed=query(c,active,closeSession(session),p[2],true,report);
                            if(closed==null||!closed.startsWith("50"+closeSession(session).substring(2))) {
                                report.append("Возврат сессии не подтверждён. Поиск прекращён; выключи зажигание после отключения адаптера.\n");
                                // Ambiguous or successful open: stop if default session is not confirmed.
                                throw new IOException("Не подтверждён возврат диагностической сессии");
                            }
                        }
                    }
                }finally{if(active.getAsBoolean())ok(c,"ATCAF1");}
            }}
        }catch(Exception e){failure=e;report.append("Поиск прерван: ").append(e.getMessage()).append('\n');}
        finally{
            if(active.getAsBoolean())for(String cmd:new String[]{"ATCAF1","ATFCSM0",protocol.equals("A6")?"ATSP0":"ATSP6","ATCRA","ATSH7DF","ATNL","ATST32","ATAT1","ATH0"})try{if((cmd.equals("ATNL")&&!accepted.contains("ATAL"))||(cmd.equals("ATST32")&&!accepted.contains("ATSTFF"))||(cmd.equals("ATAT1")&&!accepted.contains("ATAT0")))continue;ok(c,cmd);}catch(Exception e){report.append("Восстановление ").append(cmd).append(": ").append(e.getMessage()).append('\n');if(failure==null)failure=e;}
        }
        if(failure!=null)throw new IOException(report.toString(),failure);
        return report.append("\nSTAG-200: не проверен; отдельный интерфейс. Неответившие блоки не считаются исправными или отсутствующими.").toString();
    }
}
