package de.dennis.dennisos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** Explicit light and interlocked blind allow-list. No discovery, scenes, camera, lock, other resources or arbitrary intents. */
final class AqaraConfig {
    final String appId,keyId,appKey,accessToken,refreshToken;
    final long expiresAt;
    final List<Light> lights;
    final List<Blind> blinds;

    static final class Light {
        final String name,subjectId,resourceId,writeResourceId,onValue,offValue;
        Light(String n,String s,String r,String w,String on,String off) {
            name=n; subjectId=s; resourceId=r; writeResourceId=w; onValue=on; offValue=off;
        }
    }

    static final class Blind {
        final String name,subjectId,upResourceId,downResourceId,upWriteResourceId,downWriteResourceId;
        final boolean interlockConfirmed;
        Blind(String n,String s,String u,String d,String uw,String dw){
            name=n;subjectId=s;upResourceId=u;downResourceId=d;upWriteResourceId=uw;downWriteResourceId=dw;
            interlockConfirmed=true;
        }
    }

    private AqaraConfig(String a,String k,String key,String at,String rt,long exp,List<Light> list,List<Blind> blindList) {
        appId=a;keyId=k;appKey=key;accessToken=at;refreshToken=rt;expiresAt=exp;
        lights=Collections.unmodifiableList(new ArrayList<Light>(list));
        blinds=Collections.unmodifiableList(new ArrayList<Blind>(blindList));
    }

    static AqaraConfig parse(byte[] bytes) throws Exception {
        if(bytes.length==0 || bytes.length>AqaraPairing.MAX_BYTES)throw new IOException("Ungültige Kopplungsdaten.");
        JSONObject doc=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if(doc.getInt("version")!=1)throw new IOException("Unbekanntes Kopplungsformat.");
        long expiresAt=doc.getLong("expiresAt");
        if(expiresAt<=0)throw new IOException("Ungültiger Gültigkeitszeitraum.");
        JSONArray list=doc.getJSONArray("lights");
        JSONArray blindList=doc.optJSONArray("blinds");
        if(blindList==null){
            if(doc.has("blinds"))throw new IOException("Ungültige Rollo-Zuordnung.");
            blindList=new JSONArray();
        }
        if(list.length()+blindList.length()<1 || list.length()+2*blindList.length()>50)
            throw new IOException("Ungültige Gerätezuordnung.");
        List<Light> lights=new ArrayList<Light>();
        List<Blind> blinds=new ArrayList<Blind>();
        Set<String> names=new HashSet<String>(),endpoints=new HashSet<String>();
        for(int i=0;i<list.length();i++){
            JSONObject l=list.getJSONObject(i);
            String name=clean(l.getString("name"),72);
            String subject=subject(l.getString("subjectId"));
            String r=resource(l.getString("resourceId"));
            String w=resource(l.optString("writeResourceId",r));
            String on=l.optString("onValue","1"),off=l.optString("offValue","0");
            if(!("1".equals(on)&&"0".equals(off)) && !("0".equals(on)&&"1".equals(off)))
                throw new IOException("Nur binäre Lampenressourcen werden unterstützt.");
            uniqueName(names,name);
            addResources(endpoints,subject,r,w);
            lights.add(new Light(name,subject,r,w,on,off));
        }
        for(int i=0;i<blindList.length();i++){
            JSONObject b=blindList.getJSONObject(i);
            if(!Boolean.TRUE.equals(b.opt("interlockConfirmed")))
                throw new IOException("Rollo-Verriegelung nicht bestätigt.");
            String name=clean(b.getString("name"),72),subject=subject(b.getString("subjectId"));
            String up=resource(b.getString("upResourceId")),down=resource(b.getString("downResourceId"));
            String upWrite=resource(b.optString("upWriteResourceId",up)),downWrite=resource(b.optString("downWriteResourceId",down));
            uniqueName(names,name);
            // Do not allow any cross-over between opposing directions or other devices.
            addResources(endpoints,subject,up,upWrite);
            addResources(endpoints,subject,down,downWrite);
            blinds.add(new Blind(name,subject,up,down,upWrite,downWrite));
        }
        return new AqaraConfig(credential(doc.getString("appId")),credential(doc.getString("keyId")),
                credential(doc.getString("appKey")),credential(doc.getString("accessToken")),
                credential(doc.getString("refreshToken")),expiresAt,lights,blinds);
    }

    private static void uniqueName(Set<String> names,String name)throws IOException{
        if(!names.add(name))throw new IOException("Doppelte Gerätezuordnung.");
    }

    private static void addResources(Set<String> all,String subject,String read,String write)throws IOException{
        if(!all.add(subject+"|"+read) || (!write.equals(read) && !all.add(subject+"|"+write)))
            throw new IOException("Doppelte Geräte-Ressource.");
    }

    private static String subject(String s)throws IOException{
        s=clean(s,128);
        if(!s.matches("[a-zA-Z0-9_.:-]+"))throw new IOException("Ungültige Gerätezuordnung.");
        return s;
    }

    private static String clean(String s,int max) throws IOException {
        if(s.isEmpty() || s.length()>max || !s.trim().equals(s))throw new IOException("Ungültige Kopplungsdaten.");
        for(int i=0;i<s.length();i++)if(Character.isISOControl(s.charAt(i)))throw new IOException("Ungültige Kopplungsdaten.");
        return s;
    }

    private static String credential(String s) throws IOException {
        s=clean(s,512);
        if(!s.matches("[a-zA-Z0-9_.=+/:_-]+"))throw new IOException("Ungültige Zugangsdaten.");
        return s;
    }

    private static String resource(String s) throws IOException {
        if(!s.matches("[0-9]+\\.[0-9]+\\.[0-9]+") || s.length()>32)throw new IOException("Ungültige Geräte-Ressource.");
        return s;
    }

    AqaraConfig withTokens(String access,String refresh,long expiry) throws IOException {
        if(expiry<=0)throw new IOException("Ungültiger Gültigkeitszeitraum.");
        return new AqaraConfig(appId,keyId,appKey,credential(access),credential(refresh),expiry,lights,blinds);
    }

    byte[] serialize() throws Exception {
        JSONObject doc=new JSONObject().put("version",1).put("appId",appId).put("keyId",keyId)
                .put("appKey",appKey).put("accessToken",accessToken).put("refreshToken",refreshToken)
                .put("expiresAt",expiresAt);
        JSONArray array=new JSONArray(),blindArray=new JSONArray();
        for(Light l:lights)array.put(new JSONObject().put("name",l.name).put("subjectId",l.subjectId)
                .put("resourceId",l.resourceId).put("writeResourceId",l.writeResourceId)
                .put("onValue",l.onValue).put("offValue",l.offValue));
        for(Blind b:blinds)blindArray.put(new JSONObject().put("name",b.name).put("subjectId",b.subjectId)
                .put("upResourceId",b.upResourceId).put("downResourceId",b.downResourceId)
                .put("upWriteResourceId",b.upWriteResourceId).put("downWriteResourceId",b.downWriteResourceId)
                .put("interlockConfirmed",true));
        return doc.put("lights",array).put("blinds",blindArray).toString().getBytes(StandardCharsets.UTF_8);
    }

    Light light(String name) {
        for(Light l:lights)if(l.name.equals(name))return l;
        return null;
    }

    Blind blind(String name){
        for(Blind b:blinds)if(b.name.equals(name))return b;
        return null;
    }
}
