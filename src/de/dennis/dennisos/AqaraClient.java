package de.dennis.dennisos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Narrow API client, transport injection used by tests to avoid contacting real devices. */
final class AqaraClient {
    static final String QUERY="query.resource.value";
    static final String WRITE="write.resource.device";
    static final String REFRESH="config.auth.refreshToken";
    enum State { ON, OFF, UNKNOWN }

    interface Transport { JSONObject post(AqaraConfig config,String intent,Object data,boolean includeToken) throws Exception; }
    interface Persist { void save(AqaraConfig updated) throws Exception; }
    interface Clock { long now(); }

    static final class ApiError extends IOException {
        final int code;
        ApiError(int code){super("Aqara API error "+code);this.code=code;}
        boolean tokenExpired(){return code==108 || code==2005;}
        boolean needsPairing(){return code==2004 || code==2006 || code==2007 || code==2010;}
    }

    private AqaraConfig config;
    private final Transport transport;
    private final Persist persist;
    private final Clock clock;
    AqaraClient(AqaraConfig config,Transport transport,Persist persist,Clock clock){
        this.config=config;this.transport=transport;this.persist=persist;this.clock=clock;
    }

    /** The vendor's mandated signature algorithm for the verified HTTPS endpoint. */
    static String sign(String access,String appId,String keyId,String nonce,String time,String appKey)throws Exception{
        String raw=(access==null || access.isEmpty() ? "" : "Accesstoken="+access+"&")+
                "Appid="+appId+"&Keyid="+keyId+"&Nonce="+nonce+"&Time="+time+appKey;
        return AqaraPairing.hex(MessageDigest.getInstance("MD5")
                .digest(raw.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)));
    }

    private JSONObject checked(String intent,Object data,boolean token)throws Exception{
        JSONObject response=transport.post(config,intent,data,token);
        int code=response.getInt("code");
        if(code!=0)throw new ApiError(code);
        return response;
    }

    private void refresh()throws Exception{
        JSONObject result=checked(REFRESH,new JSONObject().put("refreshToken",config.refreshToken),false)
                .getJSONObject("result");
        long seconds=result.getLong("expiresIn");
        if(seconds<1 || seconds>31L*24*3600)throw new IOException("Invalid token lifetime.");
        AqaraConfig updated=config.withTokens(result.getString("accessToken"),result.getString("refreshToken"),
                clock.now()+seconds*1000L);
        persist.save(updated);
        config=updated;
    }

    private void ensureToken()throws Exception{
        if(config.expiresAt-clock.now()<5*60*1000L)refresh();
    }

    Map<String,State> query(Set<String> names)throws Exception{
        List<AqaraConfig.Light> selected=new ArrayList<AqaraConfig.Light>();
        Map<String,State> states=new LinkedHashMap<String,State>();
        Map<String,JSONArray> groups=new LinkedHashMap<String,JSONArray>();
        for(AqaraConfig.Light l:config.lights)if(names.contains(l.name)){
            selected.add(l);states.put(l.name,State.UNKNOWN);
            JSONArray ids=groups.get(l.subjectId);
            if(ids==null){ids=new JSONArray();groups.put(l.subjectId,ids);}
            ids.put(l.resourceId);
        }
        if(selected.isEmpty())return states;
        JSONArray resources=new JSONArray();
        for(Map.Entry<String,JSONArray> item:groups.entrySet())
            resources.put(new JSONObject().put("subjectId",item.getKey()).put("resourceIds",item.getValue()));
        JSONObject data=new JSONObject().put("resources",resources);
        ensureToken();
        JSONObject response;
        try{response=checked(QUERY,data,true);}
        catch(ApiError error){if(!error.tokenExpired())throw error; refresh();response=checked(QUERY,data,true);}
        JSONArray rows=response.getJSONArray("result");
        Set<String> seen=new java.util.HashSet<String>();
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.optJSONObject(i);
            if(item==null)continue;
            String subject=item.optString("subjectId",""),resource=item.optString("resourceId",""),
                    val=item.optString("value","");
            for(AqaraConfig.Light l:selected)if(l.subjectId.equals(subject)&&l.resourceId.equals(resource)){
                State state=l.onValue.equals(val)?State.ON:l.offValue.equals(val)?State.OFF:State.UNKNOWN;
                if(!seen.add(l.name))state=State.UNKNOWN;
                states.put(l.name,state);
            }
        }
        return states;
    }

    void write(String name,boolean turnOn,Set<String> visibleNames)throws Exception{
        AqaraConfig.Light l=config.light(name);
        if(l==null || !visibleNames.contains(name))throw new IOException("Lamp not mapped.");
        ensureToken();
        JSONArray resources=new JSONArray().put(new JSONObject().put("resourceId",l.writeResourceId)
                .put("value",turnOn?l.onValue:l.offValue));
        JSONArray data=new JSONArray().put(new JSONObject().put("subjectId",l.subjectId).put("resources",resources));
        // Never replay a switch command automatically. On token rejection refresh only; caller may reissue intentionally.
        try{checked(WRITE,data,true);}catch(ApiError e){if(e.tokenExpired())refresh();throw e;}
    }
}
