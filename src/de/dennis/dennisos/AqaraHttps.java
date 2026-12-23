package de.dennis.dennisos;

import android.content.Context;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import org.json.JSONObject;

/** Fixed official EU API. Uses system trust store and hostname validation, TLS 1.2 on KitKat. */
final class AqaraHttps implements AqaraClient.Transport {
    private static final String ENDPOINT="https://open-ger.aqara.com/v3.0/open/api";
    private final AqaraQuotaStore quota;
    AqaraHttps(Context context){quota=new AqaraQuotaStore(context);}
    @Override public JSONObject post(AqaraConfig config,String intent,Object data,boolean token)throws Exception{
        if(!AqaraClient.QUERY.equals(intent) && !AqaraClient.WRITE.equals(intent) && !AqaraClient.REFRESH.equals(intent) && !AqaraClient.specialIntentAllowed(intent,data))
            throw new IOException("Intent not permitted.");
        if(token==AqaraClient.REFRESH.equals(intent))throw new IOException("Invalid token policy.");
        byte[] body=new JSONObject().put("intent",intent).put("data",data).toString().getBytes(StandardCharsets.UTF_8);
        // Count attempted calls, even if TLS, transport, or server handling fails.
        quota.recordAttempt();
        HttpsURLConnection conn=(HttpsURLConnection)new URL(ENDPOINT).openConnection();
        try{
            SSLContext tls=SSLContext.getInstance("TLSv1.2");
            tls.init(null,null,null);
            conn.setSSLSocketFactory(new Tls12SocketFactory(tls.getSocketFactory()));
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(18000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
            conn.setRequestProperty("Accept","application/json");
            String nonce=AqaraPairing.hex(AqaraPairing.random(16)),time=Long.toString(System.currentTimeMillis());
            String access=token?config.accessToken:null;
            if(token)conn.setRequestProperty("Accesstoken",access);
            conn.setRequestProperty("Appid",config.appId);
            conn.setRequestProperty("Keyid",config.keyId);
            conn.setRequestProperty("Nonce",nonce);
            conn.setRequestProperty("Time",time);
            conn.setRequestProperty("Sign",AqaraClient.sign(access,config.appId,config.keyId,nonce,time,config.appKey));
            conn.setRequestProperty("Lang","en");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(body.length);
            try(OutputStream out=conn.getOutputStream()){out.write(body);}
            if(conn.getResponseCode()!=200)throw new IOException("Aqara server unavailable.");
            try(InputStream in=conn.getInputStream()){
                return new JSONObject(new String(FloorPlanData.read(in),StandardCharsets.UTF_8));
            }
        }finally{conn.disconnect();}
    }
}
