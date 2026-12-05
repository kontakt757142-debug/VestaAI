package com.vesta.ai;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Prompt-framed ELM serial exchange. A timeout invalidates the connection. */
final class ElmWire {
    interface Clock { long now(); void sleep(long ms) throws InterruptedException; }
    private final InputStream in;
    private final OutputStream out;
    private final Clock clock;
    private final BooleanSupplier active;
    private boolean usable = true;
    ElmWire(InputStream in, OutputStream out, Clock clock, BooleanSupplier active) {
        this.in=in; this.out=out; this.clock=clock; this.active=active;
    }
    private void check() throws IOException {
        if(!active.getAsBoolean() || !usable) throw new IOException("ELM: соединение потеряло синхронизацию; подключись заново");
    }
    // Only the specific late Mode 01 PID 00 reply observed in the vehicle log.
    // No generic hex stripping: unrelated data must never be treated as an ACK.
    static String stripLatePid00(String frame) {
        String s=frame.trim().toUpperCase(Locale.ROOT);
        String pattern="(?m)(?<![0-9A-Z])(?:7E[89][ ]*06[ ]*)?41[ ]*00(?:[ ]*[0-9A-F]{2}){4}(?:[ ]*[0-9A-F]{2})?(?=\\s|$)";
        return s.replaceAll(pattern, "").trim();
    }
    private void quietBoundary() throws Exception {
        long start=clock.now(), last=start; boolean partial=false;
        while(clock.now()-start<1000) {
            check();
            if(in.available()>0) {
                int b=in.read(); if(b<0)throw new EOFException();
                last=clock.now();
                if(b=='>')partial=false; else if(!Character.isWhitespace((char)b))partial=true;
            } else {
                if(!partial && clock.now()-last>=120)return;
                clock.sleep(10);
            }
        }
        throw new IOException("ELM: не получена чистая граница приглашения > перед запросом");
    }
    synchronized String exchange(String cmd,long timeout) throws Exception {
        check();
        try {
            quietBoundary();
            out.write((cmd+"\r").getBytes(StandardCharsets.US_ASCII)); out.flush();
            long deadline=clock.now()+timeout;
            ByteArrayOutputStream frame=new ByteArrayOutputStream();
            boolean staleSeen=false;
            while(clock.now()<deadline) {
                check();
                if(in.available()==0){clock.sleep(10);continue;}
                int b=in.read(); if(b<0)throw new EOFException();
                if(b!='>') {
                    if(frame.size()>=16384)throw new IOException("Слишком длинный ответ ELM");
                    frame.write(b);continue;
                }
                String result=frame.toString("US-ASCII").toUpperCase(Locale.ROOT);
                frame.reset();
                if(cmd.startsWith("AT")) {
                    String clean=stripLatePid00(result);
                    if(!clean.equals(result.trim()))staleSeen=true;
                    if(clean.isEmpty() && (staleSeen || result.trim().isEmpty()))continue;
                    // A mixed reply is accepted only when the residue is the actual
                    // expected ACK, or an informational AT command's own response.
                    if(staleSeen && !clean.equals("OK") && !clean.equals("?") && !cmd.equals("ATI") && !cmd.equals("ATDP") && !cmd.equals("ATDPN") && !cmd.equals("ATRV"))
                        throw new IOException("ELM: неоднозначный ответ "+cmd+": "+result.trim());
                    return clean;
                }
                if(result.trim().isEmpty())continue;
                return result;
            }
            throw new IOException("Тайм-аут ответа ELM327: "+cmd+(staleSeen?" (получен только запоздалый PID 00)":""));
        } catch(Exception e) {usable=false;throw e;}
    }
}
