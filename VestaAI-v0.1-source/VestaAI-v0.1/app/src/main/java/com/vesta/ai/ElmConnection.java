package com.vesta.ai;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Read-only ELM327 Bluetooth Classic RFCOMM SPP transport. One request at a time. */
public final class ElmConnection {
    public static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private volatile BluetoothSocket socket;
    private volatile boolean closed = false;
    private boolean rawCan=false;
    private InputStream input;
    private OutputStream output;
    public interface Listener { void onEvent(String message); }
    private volatile Listener listener;
    public void setListener(Listener listener) { this.listener=listener; }
    private void emit(String event) { Listener l=listener; if(l!=null) l.onEvent(event); }

    public void connect(BluetoothDevice device) throws Exception {
        closed = false;
        rawCan=false;
        BluetoothSocket s = device.createRfcommSocketToServiceRecord(SPP);
        socket = s;
        emit("RFCOMM: открываем сокет");
        s.connect();
        emit("RFCOMM: Bluetooth-сокет открыт");
        if (closed) throw new java.io.IOException("Отменено");
        input = s.getInputStream(); output = s.getOutputStream();
        emit("ELM: инициализация адаптера");
        command("ATZ", 4500);
        Thread.sleep(250); // некоторые клоны ещё восстанавливаются после сброса
        command("ATE0", 2500); // no echo
        command("ATL0", 2500); // no line feeds
        command("ATS0", 2500); // no spaces
        command("ATH0", 2500); // no headers
        String protocol = command("ATSP0", 3000); // automatic protocol selection
        if (protocol.contains("?") || protocol.contains("ERROR")) throw new java.io.IOException("ELM327 не принял настройку протокола");
        emit("ELM: команды настройки выполнены");
    }
    public synchronized String command(String cmd, long timeoutMs) throws Exception {
        if (closed || socket == null || !socket.isConnected() || input == null || output == null) throw new java.io.IOException("Нет соединения");
        // Never take untrusted text/AI output as a diagnostic command.
        boolean allowed;
        if(cmd.startsWith("AT"))allowed=cmd.equals("ATZ")||cmd.equals("ATE0")||cmd.equals("ATL0")||cmd.equals("ATS0")||cmd.equals("ATSP0")||CanBlockScan.allowed(cmd);
        else if(rawCan)allowed=CanBlockScan.allowedRaw(cmd);
        else allowed=cmd.equals("010C")||cmd.equals("0105")||cmd.equals("010D")||cmd.equals("03")||CanBlockScan.readCommand(cmd);
        if(!allowed)throw new IllegalArgumentException("Команда не разрешена в текущем режиме");
        emit("Запрос: "+cmd);
        while (input.available() > 0) input.read();
        output.write((cmd + "\r").getBytes(StandardCharsets.US_ASCII)); output.flush();
        ByteArrayOutputStream response = new ByteArrayOutputStream();
        long deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs;
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            if (closed) throw new java.io.IOException("Соединение закрыто");
            int n = input.available();
            if (n > 0) {
                for (int i = 0; i < Math.min(n, 512); i++) {
                    int b = input.read();
                    if (b < 0) throw new java.io.IOException("Поток закрыт");
                    if (b == '>') {
                        String result=response.toString("US-ASCII").toUpperCase(java.util.Locale.US);
                        if(result.trim().equals("OK")){if(cmd.equals("ATCAF0"))rawCan=true;else if(cmd.equals("ATCAF1"))rawCan=false;}
                        if(cmd.equals("ATZ"))rawCan=false;
                        String brief=result.replace('\r',' ').replace('\n',' ').trim();
                        emit("Ответ "+cmd+": "+(brief.length()>100?brief.substring(0,100):brief));
                        return result;
                    }
                    if (response.size() < 2048) response.write(b); else throw new java.io.IOException("Слишком длинный ответ ELM");
                }
            } else Thread.sleep(25);
        }
        emit("Тайм-аут команды: "+cmd);
        throw new java.io.IOException("Тайм-аут ответа ELM327: " + cmd);
    }
    public void close() {
        closed = true;
        BluetoothSocket s = socket; socket = null;
        if (s != null) try { s.close(); } catch (Exception ignored) {}
    }
}
