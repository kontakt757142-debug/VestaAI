package com.vesta.ai;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public class ElmWireTest {
 static class Fake implements ElmWire.Clock {
  long time; final Queue<Integer> bytes=new ArrayDeque<>(); final TreeMap<Long,String> events=new TreeMap<>(); int writes=0; String response; String delayed;
  public long now(){return time;}
  public void sleep(long ms){time+=ms; while(!events.isEmpty()&&events.firstKey()<=time) add(events.pollFirstEntry().getValue());}
  void add(String s){for(byte b:s.getBytes(StandardCharsets.US_ASCII))bytes.add(b&255);}
  InputStream input=new InputStream(){public int available(){return bytes.size();} public int read(){return bytes.isEmpty()?-1:bytes.remove();}};
  OutputStream output=new OutputStream(){public void write(int b){if(b=='\r'){writes++;if(response!=null)add(response);if(delayed!=null)events.put(time+200,delayed);}}};
  ElmWire wire(){return new ElmWire(input,output,this,()->true);}
 }
 public static void main(String[] args)throws Exception {
  Fake f=new Fake(); f.response="7E906410098180011\rOK\r>";assert f.wire().exchange("ATAT0",2500).equals("OK");
  f=new Fake();f.response="7E8064100BE1FB811\r>";f.delayed="OK\r>";assert f.wire().exchange("ATAT0",2500).equals("OK");
  f=new Fake();f.response="7E8064100BE1FB811\r>";ElmWire w=f.wire();try{w.exchange("ATAT0",2500);throw new AssertionError();}catch(IOException e){assert e.getMessage().contains("запоздалый");}try{w.exchange("ATCAF1",2500);throw new AssertionError();}catch(IOException e){assert f.writes==1;}
  f=new Fake();f.add("7E8064100BE1FB811");f.events.put(50L,"\r>");f.response="OK\r>";assert f.wire().exchange("ATH1",2500).equals("OK");
  f=new Fake();f.response="7E8075902FF05230027\r>";assert f.wire().exchange("1902FF",2500).contains("5902FF05230027");
  f=new Fake();f.response="7E906410098180011 OK\r>";assert f.wire().exchange("ATAT0",2500).equals("OK");
  f=new Fake();f.response="7E906410098180011\rERROR\r>";try{f.wire().exchange("ATH1",2500);throw new AssertionError();}catch(IOException expected){}
  f=new Fake();f.response="OK\r";w=f.wire();try{w.exchange("ATH1",2500);throw new AssertionError();}catch(IOException expected){};try{w.exchange("ATCAF1",2500);throw new AssertionError();}catch(IOException expected){assert f.writes==1;}
  f=new Fake();f.response="7E9102B5902FF09011D\r7E9214009111D400915\r>";assert f.wire().exchange("1902FF",2500).contains("7E921");
  System.out.println("PASS ElmWire: 9 transport regression cases");
 }
}
