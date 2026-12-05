package com.vesta.ai;
public class CanBlockScanTest {
 public static void main(String[] args)throws Exception {
  assert CanBlockScan.describe("7E8 06 59 01 FF 01 00 03 00","7E8").contains("маске FF: 3");
  assert CanBlockScan.describe("7E9 06 59 01 FF 01 00 03","7E8").contains("неизвестно");
  assert CanBlockScan.describe("7E8 03 7F 19 11","7E8").contains("NRC 11");
  assert !CanBlockScan.allowed("14FFFFFF");assert !CanBlockScan.allowed("ATSH123");
  java.util.List<String> cmds=new java.util.ArrayList<>();
  String report=CanBlockScan.scan((cmd,t)->{cmds.add(cmd);return cmd.equals("ATDPN")?"A6":cmd.startsWith("AT")?"OK":"NO DATA";},()->true);
  assert report.contains("STAG-200");assert !cmds.contains("ATAT0")&&!cmds.contains("ATSP6")&&!cmds.contains("ATSTFF");assert cmds.get(cmds.size()-3).equals("ATSH7DF");assert cmds.get(cmds.size()-1).equals("ATH0");
  assert CanBlockScan.payload("765 10 0C 61 21 01 00 00 00\r765 21 00 00 00 00 00 00 00","765").equals("612101000000000000000000");
  assert CanBlockScan.payload("765 10 0C 61 21 01 00 00 00\r765 22 00 00 00 00 00 00 00","765")==null;
  assert CanBlockScan.payload("765 10 0C 61 21 01 00 00 00","765")==null;
  assert CanBlockScan.describePayload("5902FF0523002F","1902FF").contains("P0523(00) status=2F");
  assert CanBlockScan.describePayload("5902FF0523","1902FF").contains("неизвестны");
  assert !CanBlockScan.allowed("1003");assert !CanBlockScan.allowed("2E605C01");assert !CanBlockScan.allowed("222E19");
  assert cmds.contains("ATCRA760")&&cmds.contains("ATFCSH740")&&cmds.contains("ATFCSM0")&&cmds.contains("ATCRA");
  assert !CanBlockScan.allowed("ATCRA123")&& !CanBlockScan.allowed("ATFCSH123");
  assert CanBlockScan.status(0x50).contains("нет признака");
  assert cmds.contains("ATSH740")&&cmds.contains("ATSH74D")&&cmds.contains("0322605C");
  assert CanBlockScan.describePayload("47010523","07").contains("P0523");
  assert CanBlockScan.describePayload("4A00","0A").contains("нет записей");
  assert CanBlockScan.bodySignals("62605C01","22605C","765").contains("=1");
  assert CanBlockScan.bodySignals("62605C01","22605C","76D").isEmpty();
  assert CanBlockScan.payload("765037F2278\r7650462605C01","765").equals("62605C01");
  assert CanBlockScan.payload("765037F2278\r76503612101","765")==null;
  assert CanBlockScan.payload("7650462605C01\r7650462605C00","765")==null;
  assert CanBlockScan.status(0x81).contains("индикатор");
  assert !cmds.contains("0210C0") && !cmds.contains("021003");
  assert CanBlockScan.allowedRaw("0322605C") && CanBlockScan.allowedRaw("0210C0");
  assert !CanBlockScan.allowedRaw("042E605C01") && !CanBlockScan.allowedRaw("0414FFFFFF") && !CanBlockScan.allowedRaw("021085") && !CanBlockScan.allowedRaw("021002") && !CanBlockScan.allowedRaw("0222605C");
  assert CanBlockScan.supports("410080000001",0,1)&&CanBlockScan.supports("410080000001",0,32)&&!CanBlockScan.supports("410080000001",0,2);
  assert CanBlockScan.engineValue("41423390",0x42).contains("13.20");
  assert CanBlockScan.engineValue("410680",6).contains("0.00");
  assert CanBlockScan.measurements("62200504E2","222005","7E9").contains("12.50");
  assert CanBlockScan.measurements("622D87FF9C","222D87","7E9").contains("-1.00");
  assert CanBlockScan.measurements("624B0004D2","224B00","760").contains("12.34");
  assert CanBlockScan.bodySignals("62605CFF","22605C","765").contains("не интерпретируется");
  java.util.List<String> ext=new java.util.ArrayList<>();String[] id={""};boolean[] raw={false};
  String extReport=CanBlockScan.scan((cmd,t)->{ext.add(cmd);if(cmd.startsWith("ATSH"))id[0]=cmd.substring(4);if(cmd.equals("ATCAF0"))raw[0]=true;if(cmd.equals("ATCAF1"))raw[0]=false;if(cmd.equals("ATDPN"))return "6";if(cmd.startsWith("AT"))return "OK";
    if(id[0].equals("745")&&raw[0]&&cmd.equals("0210C0"))return "7650250C0";
    if(raw[0]&&cmd.equals("021081"))return id[0].equals("745")?"765025081":"76D025081";
    if(raw[0]&&cmd.equals("0210C0"))return id[0].equals("74D")?"76D037F1012":id[0].equals("740")?"760037F1012":id[0].equals("742")?"762037F1012":id[0].equals("744")?"764037F1012":"7DA037F1012";
    if(raw[0]&&cmd.equals("021003"))return "763037F1012";
    if(raw[0]&&cmd.equals("021001"))return "763025001";
    return "NO DATA";},()->true,true);
  assert CanBlockScan.payload("7E9102B5902FF09011D\r7E9214009111D400915\r7E9221D400915745009\r7E92311745007309440\r7E92408117440071638\r7E92540173D86400715\r7E92629400000000000","7E9").equals("5902FF09011D4009111D4009151D400915745009117450073094400811744007163840173D864007152940");
  assert CanBlockScan.describePayload("5902FF05230027","1902FF").contains("status=27");
  assert extReport.contains("Временная диагностическая сессия подтверждена")&&ext.contains("021081")&&!raw[0];
  java.util.List<String> stopped=new java.util.ArrayList<>();try{CanBlockScan.scan((cmd,t)->{stopped.add(cmd);return cmd.equals("ATDPN")?"6":cmd.startsWith("AT")?"OK":"NO DATA";},()->true,true);throw new AssertionError("Expected unconfirmed session close to stop");}catch(java.io.IOException expected){assert expected.getMessage().contains("Возврат сессии не подтверждён");assert stopped.get(stopped.size()-1).equals("ATH0");}
  System.out.println("PASS CAN scan parser, profile reads, raw whitelist, sessions, measurements and restore");
 }
}
