package com.vesta.ai;
public class CanBlockScanTest {
 public static void main(String[] args)throws Exception {
  assert CanBlockScan.describe("7E8 06 59 01 FF 01 00 03 00","7E8").contains("маске FF: 3");
  assert CanBlockScan.describe("7E9 06 59 01 FF 01 00 03","7E8").contains("неизвестно");
  assert CanBlockScan.describe("7E8 03 7F 19 11","7E8").contains("NRC 11");
  assert !CanBlockScan.allowed("14FFFFFF");assert !CanBlockScan.allowed("ATSH123");
  java.util.List<String> cmds=new java.util.ArrayList<>();
  String report=CanBlockScan.scan((cmd,t)->{cmds.add(cmd);return cmd.equals("ATDPN")?"A6":cmd.equals("1901FF")?"NO DATA":"OK";},()->true);
  assert report.contains("STAG-200");assert cmds.get(cmds.size()-2).equals("ATSH7DF");assert cmds.get(cmds.size()-1).equals("ATH0");
  System.out.println("PASS CAN scan parser, whitelist and restore");
 }
}
