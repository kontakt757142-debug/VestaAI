package com.vesta.ai;
import org.json.*;
public class GigaChatTest {
    public static void main(String[] args)throws Exception{
        int[] calls={0,0}; boolean[] exhausted={false},retry={false};
        GigaChatClient client=new GigaChatClient("dummy-key","GigaChat-2-Pro",(url,auth,type,body,oauth)->{
            if(oauth){calls[0]++;assert url.equals("https://ngw.devices.sberbank.ru:9443/api/v2/oauth");assert auth.equals("Basic dummy-key");assert body.equals("scope=GIGACHAT_API_PERS");return new JSONObject().put("access_token","fake").put("expires_at",(System.currentTimeMillis()+1800000)/1000);}
            calls[1]++;assert url.equals("https://api.giga.chat/v1/chat/completions");assert auth.equals("Bearer fake");
            JSONObject payload=new JSONObject(body);assert payload.getString("model").equals("GigaChat-2-Pro");assert !payload.has("functions");
            if(exhausted[0])throw new GigaChatClient.ApiError(402);
            if(retry[0]){retry[0]=false;throw new GigaChatClient.ApiError(401);}
            return new JSONObject("{\"choices\":[{\"message\":{\"content\":\"Привет\"}}],\"usage\":{\"total_tokens\":42}}");
        });
        assert GigaChatClient.expiryMillis(1800000000L)==1800000000000L;
        assert GigaChatClient.expiryMillis(1800000000000L)==1800000000000L;
        client.check();assert calls[0]==1&&calls[1]==0;
        OfflineVestaAdvisor.Context c=new OfflineVestaAdvisor.Context(null,null,null,0,System.currentTimeMillis());
        assert client.ask("Привет",c,""," ").equals("Привет");assert client.used()==42;assert calls[0]==1;
        retry[0]=true;client.ask("Как дела?",c,"","");assert calls[0]==2;assert client.used()==84;
        exhausted[0]=true;try{client.ask("Вопрос",c,"","");throw new AssertionError();}catch(GigaChatClient.ApiError e){assert e.status==402;}
        int before=calls[1];try{client.ask("Ещё вопрос",c,"","");throw new AssertionError();}catch(GigaChatClient.ApiError e){assert e.status==402;}
        assert client.exhausted()&&calls[1]==before;
        System.out.println("PASS GigaChat mocked auth, token reuse, refresh, accounting and quota stop");
    }
}
