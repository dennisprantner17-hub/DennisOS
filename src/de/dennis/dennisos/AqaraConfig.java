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

/** Explicit light allow-list. No discovery, scenes, camera, lock, other resources or arbitrary intents. */
final class AqaraConfig {
    final String appId,keyId,appKey,accessToken,refreshToken;
    final long expiresAt;
    final List<Light> lights;

    static final class Light {
        final String name,subjectId,resourceId,writeResourceId,onValue,offValue;
        Light(String n,String s,String r,String w,String on,String off) {
            name=n; subjectId=s; resourceId=r; writeResourceId=w; onValue=on; offValue=off;
        }
    }

    private AqaraConfig(String a,String k,String key,String at,String rt,long exp,List<Light> list) {
        appId=a;keyId=k;appKey=key;accessToken=at;refreshToken=rt;expiresAt=exp;
        lights=Collections.unmodifiableList(new ArrayList<Light>(list));
    }

    static AqaraConfig parse(byte[] bytes) throws Exception {
        if(bytes.length==0 || bytes.length>AqaraPairing.MAX_BYTES)throw new IOException("Ungültige Kopplungsdaten.");
        JSONObject doc=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        if(doc.getInt("version")!=1)throw new IOException("Unbekanntes Kopplungsformat.");
        long expiresAt=doc.getLong("expiresAt");
        if(expiresAt<=0)throw new IOException("Ungültiger Gültigkeitszeitraum.");
        JSONArray list=doc.getJSONArray("lights");
        if(list.length()<1 || list.length()>50)throw new IOException("Ungültige Lampenzuordnung.");
        List<Light> lights=new ArrayList<Light>();
        Set<String> names=new HashSet<String>(),reads=new HashSet<String>(),writes=new HashSet<String>();
        for(int i=0;i<list.length();i++){
            JSONObject l=list.getJSONObject(i);
            String name=clean(l.getString("name"),72);
            String subject=clean(l.getString("subjectId"),128);
            String r=resource(l.getString("resourceId"));
            String w=resource(l.optString("writeResourceId",r));
            String on=l.optString("onValue","1"),off=l.optString("offValue","0");
            // Only binary light endpoints, never command blobs, arbitrary modes, or scene values.
            if(!("1".equals(on)&&"0".equals(off)) && !("0".equals(on)&&"1".equals(off)))
                throw new IOException("Nur binäre Lampenressourcen werden unterstützt.");
            if(!subject.matches("[a-zA-Z0-9_.:-]+") || !names.add(name)
                    || !reads.add(subject+"|"+r) || !writes.add(subject+"|"+w))
                throw new IOException("Ungültige oder doppelte Lampenzuordnung.");
            lights.add(new Light(name,subject,r,w,on,off));
        }
        return new AqaraConfig(credential(doc.getString("appId")),credential(doc.getString("keyId")),
                credential(doc.getString("appKey")),credential(doc.getString("accessToken")),
                credential(doc.getString("refreshToken")),expiresAt,lights);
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
        if(!s.matches("[0-9]+\\.[0-9]+\\.[0-9]+") || s.length()>32)throw new IOException("Ungültige Lampenressource.");
        return s;
    }

    AqaraConfig withTokens(String access,String refresh,long expiry) throws IOException {
        if(expiry<=0)throw new IOException("Ungültiger Gültigkeitszeitraum.");
        return new AqaraConfig(appId,keyId,appKey,credential(access),credential(refresh),expiry,lights);
    }

    byte[] serialize() throws Exception {
        JSONObject doc=new JSONObject().put("version",1).put("appId",appId).put("keyId",keyId)
                .put("appKey",appKey).put("accessToken",accessToken).put("refreshToken",refreshToken)
                .put("expiresAt",expiresAt);
        JSONArray array=new JSONArray();
        for(Light l:lights)array.put(new JSONObject().put("name",l.name).put("subjectId",l.subjectId)
                .put("resourceId",l.resourceId).put("writeResourceId",l.writeResourceId)
                .put("onValue",l.onValue).put("offValue",l.offValue));
        return doc.put("lights",array).toString().getBytes(StandardCharsets.UTF_8);
    }

    Light light(String name) {
        for(Light l:lights)if(l.name.equals(name))return l;
        return null;
    }
}
