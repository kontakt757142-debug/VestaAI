package com.vesta.ai;
public class CanBlockScanTest {
 public static void main(String[] args)throws Exception {
  assert CanBlockScan.describe("7E8 06 59 01 FF 01 00 03 00","7E8").contains("маске FF: 3");
  assert CanBlockScan.describe("7E9 06 59 01 FF 01 00 03","7E8").contains("неизвестно");
  assert CanBlockScan.describe("7E8 03 7F 19 11","7E8").contains("NRC 11");
  assert !CanBlockScan.allowed("14FFFFFF");assert !CanBlockScan.allowed("ATSH123");
  java.util.List<String> cmds=new java.util.ArrayList<>();
  String report=CanBlockScan.scan((cmd,t)->{cmds.add(cmd);return cmd.equals("ATDPN")?"A6":cmd.startsWith("AT")?"OK":"NO DATA";},()->true);
  assert report.contains("STAG-200");assert cmds.get(cmds.size()-2).equals("ATSH7DF");assert cmds.get(cmds.size()-1).equals("ATH0");
  assert CanBlockScan.payload("765 10 0C 61 21 01 00 00 00\r765 21 00 00 00 00 00 00 00","765").equals("612101000000000000000000");
  assert CanBlockScan.payload("765 10 0C 61 21 01 00 00 00\r765 22 00 00 00 00 00 00 00","765")==null;
  assert CanBlockScan.payload("765 10 0C 61 21 01 00 00 00","765")==null;
  assert CanBlockScan.describePayload("5902FF0523002F","1902FF").contains("P0523(00) status=2F");
  assert CanBlockScan.describePayload("5902FF0523","1902FF").contains("неизвестны");
  assert !CanBlockScan.allowed("1003");assert !CanBlockScan.allowed("2E605C01");assert !CanBlockScan.allowed("222E19");
  assert cmds.contains("ATCRA760")&&cmds.contains("ATFCSH740")&&cmds.contains("ATFCSM0")&&cmds.contains("ATCRA");
  assert !CanBlockScan.allowed("ATCRA123")&& !CanBlockScan.allowed("ATFCSH123");
  assert CanBlockScan.status(0x50).contains("нет признака");
  assert cmds.contains("ATSH740")&&cmds.contains("ATSH74D")&&cmds.contains("2121");
  assert CanBlockScan.describePayload("47010523","07").contains("P0523");
  assert CanBlockScan.describePayload("4A00","0A").contains("нет записей");
  assert CanBlockScan.bodySignals("62605C01","22605C","765").contains("=1");
  assert CanBlockScan.bodySignals("62605C01","22605C","76D").isEmpty();
  assert CanBlockScan.status(0x81).contains("индикатор");
  System.out.println("PASS CAN scan parser, whitelist and restore");
 }
}
