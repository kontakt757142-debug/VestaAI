package com.vesta.ai;
public final class RoadState {
 private RoadState(){}
 public static Double parseSpeed(String raw){if(raw==null)return null; String u=raw.toUpperCase(java.util.Locale.US);if(u.contains("NO DATA")||u.contains("ERROR")||u.contains("STOPPED")||u.contains("UNABLE"))return null; java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?<![0-9A-F])41\\s*0D\\s*([0-9A-F]{2})(?![0-9A-F])").matcher(u);Double value=null;while(m.find()){double n=Integer.parseInt(m.group(1),16);if(value!=null&&value!=n)return null;value=n;}return value;}
}