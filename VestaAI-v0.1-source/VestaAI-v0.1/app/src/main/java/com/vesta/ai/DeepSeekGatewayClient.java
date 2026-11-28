package com.vesta.ai;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** HTTPS only. No DeepSeek API secret ever stored on the device. */
public final class DeepSeekGatewayClient {
    private DeepSeekGatewayClient() {}
    public static boolean validHttpsUrl(String url) {
        try {
            URL u = new URL(url);
            return "https".equalsIgnoreCase(u.getProtocol()) && u.getHost()!=null && !u.getHost().isEmpty()
                && u.getUserInfo()==null && u.getQuery()==null && u.getRef()==null
                && (u.getPort()==-1 || u.getPort()==443);
        } catch(Exception ex){return false;}
    }
    static JSONObject payload(String question,OfflineVestaAdvisor.Context c,String knowledge,String history) throws Exception {
        JSONObject payload=new JSONObject();
        payload.put("question",question);
        payload.put("knowledge",knowledge);
        payload.put("history",history);
        JSONObject car=new JSONObject();
        car.put("model","LADA Vesta SW 2017, VAZ-21129 1.6 AMT, LPG STAG-200");
        if(c.rpm!=null)car.put("rpm",c.rpm);
        if(c.coolant!=null)car.put("coolant_c",c.coolant);
        car.put("fresh",c.rpm!=null || c.coolant!=null);
        car.put("snapshot_at_ms",c.now);
        if(c.rawDtc!=null && c.rawDtc.length()<=300) {
            car.put("last_mode03_raw",c.rawDtc);
            car.put("last_mode03_observed_at_ms",c.dtcTimestamp==0?JSONObject.NULL:c.dtcTimestamp);
            car.put("last_mode03_is_current",false);
        }
        payload.put("vehicle",car);
        return payload;
    }
    public static String ask(String baseUrl,String token,String question,OfflineVestaAdvisor.Context c,String knowledge,String history) throws Exception {
        if(!validHttpsUrl(baseUrl))throw new IllegalArgumentException("Нужен HTTPS-шлюз");
        if(question==null||question.isEmpty()||question.length()>1200)throw new IllegalArgumentException("Вопрос должен содержать 1–1200 символов");
        JSONObject payload=payload(question,c,knowledge,history);
        String endpoint=baseUrl.endsWith("/")?baseUrl+"ask":baseUrl+"/ask";
        HttpURLConnection conn=(HttpURLConnection)new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");conn.setConnectTimeout(9000);conn.setReadTimeout(25000);
        conn.setDoOutput(true);conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
        conn.setRequestProperty("Authorization","Bearer "+token);
        byte[] bytes=payload.toString().getBytes(StandardCharsets.UTF_8);
        try {
            try(OutputStream out=conn.getOutputStream()){out.write(bytes);}
            int status=conn.getResponseCode();
            if(status>=300&&status<400)throw new java.io.IOException("Шлюз перенаправляет запрос (HTTP "+status+")");
            if(status!=200)throw new java.io.IOException("Шлюз ответил HTTP "+status);
            byte[] body;
            try(InputStream input=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;
                while((n=input.read(buf))!=-1){out.write(buf,0,n);if(out.size()>20000)throw new java.io.IOException("Ответ слишком большой");}
                body=out.toByteArray();
            }
            String answer=new JSONObject(new String(body,StandardCharsets.UTF_8)).optString("answer","").trim();
            if(answer.isEmpty())throw new java.io.IOException("Пустой ответ от шлюза");
            return answer.length()>3500?answer.substring(0,3500):answer;
        } finally{conn.disconnect();}
    }
}
