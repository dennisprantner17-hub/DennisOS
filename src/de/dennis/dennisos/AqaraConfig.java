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
    final List<Sensor> sensors;

    static final class Light {
        final String name,subjectId,resourceId,writeResourceId,onValue,offValue,kind;
        Light(String n,String s,String r,String w,String on,String off,String kind) {
            name=n; subjectId=s; resourceId=r; writeResourceId=w; onValue=on; offValue=off;this.kind=kind;
        }
        boolean isFan(){return "fan".equals(kind);}
    }

    static final class Blind {
        final String name,subjectId,upResourceId,downResourceId,upWriteResourceId,downWriteResourceId;
        final boolean interlockConfirmed;
        Blind(String n,String s,String u,String d,String uw,String dw){
            name=n;subjectId=s;upResourceId=u;downResourceId=d;upWriteResourceId=uw;downWriteResourceId=dw;
            interlockConfirmed=true;
        }
    }

    static final class Sensor {
        final String name,subjectId,resourceId,kind,unit;
        final double scale;
        Sensor(String n,String s,String r,String kind,double scale,String unit){
            name=n;subjectId=s;resourceId=r;this.kind=kind;this.scale=scale;this.unit=unit;
        }
    }

    private AqaraConfig(String a,String k,String key,String at,String rt,long exp,List<Light> list,List<Blind> blindList,List<Sensor> sensorList) {
        appId=a;keyId=k;appKey=key;accessToken=at;refreshToken=rt;expiresAt=exp;
        lights=Collections.unmodifiableList(new ArrayList<Light>(list));
        blinds=Collections.unmodifiableList(new ArrayList<Blind>(blindList));
        sensors=Collections.unmodifiableList(new ArrayList<Sensor>(sensorList));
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
        JSONArray sensorList=doc.optJSONArray("sensors");
        if(sensorList==null){
            if(doc.has("sensors"))throw new IOException("Ungültige Sensorzuordnung.");
            sensorList=new JSONArray();
        }
        if(list.length()+blindList.length()+sensorList.length()<1 || list.length()+2*blindList.length()+sensorList.length()>50)
            throw new IOException("Ungültige Gerätezuordnung.");
        List<Light> lights=new ArrayList<Light>();
        List<Blind> blinds=new ArrayList<Blind>();
        List<Sensor> sensors=new ArrayList<Sensor>();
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
            String kind=l.optString("kind","light");
            if(!"light".equals(kind)&&!"fan".equals(kind))throw new IOException("Ungültige binäre Geräteart.");
            lights.add(new Light(name,subject,r,w,on,off,kind));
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
        Set<String> sensorKinds=new HashSet<String>();
        for(int i=0;i<sensorList.length();i++){
            JSONObject row=sensorList.getJSONObject(i);
            String name=clean(row.getString("name"),72),subject=subject(row.getString("subjectId"));
            String resource=resource(row.getString("resourceId")),kind=row.getString("kind"),unit=row.getString("unit");
            double scale=row.getDouble("scale");
            if(names.contains(name)||!sensorKinds.add(name+"|"+kind)
                    || Double.isNaN(scale)||Double.isInfinite(scale)||scale<=0||scale>10000)
                throw new IOException("Ungültige Sensorzuordnung.");
            if(!("temperature".equals(kind)&&"°C".equals(unit))
                    && !("humidity".equals(kind)&&"%".equals(unit))
                    && !("pressure".equals(kind)&&"hPa".equals(unit)))
                throw new IOException("Unbekannte Sensorart.");
            addResources(endpoints,subject,resource,resource);
            sensors.add(new Sensor(name,subject,resource,kind,scale,unit));
        }
        return new AqaraConfig(credential(doc.getString("appId")),credential(doc.getString("keyId")),
                credential(doc.getString("appKey")),credential(doc.getString("accessToken")),
                credential(doc.getString("refreshToken")),expiresAt,lights,blinds,sensors);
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
        return new AqaraConfig(appId,keyId,appKey,credential(access),credential(refresh),expiry,lights,blinds,sensors);
    }

    byte[] serialize() throws Exception {
        JSONObject doc=new JSONObject().put("version",1).put("appId",appId).put("keyId",keyId)
                .put("appKey",appKey).put("accessToken",accessToken).put("refreshToken",refreshToken)
                .put("expiresAt",expiresAt);
        JSONObject mapping=mapping();
        return doc.put("lights",mapping.getJSONArray("lights")).put("blinds",mapping.getJSONArray("blinds"))
                .put("sensors",mapping.getJSONArray("sensors")).toString().getBytes(StandardCharsets.UTF_8);
    }

    JSONObject mapping()throws Exception{
        JSONArray array=new JSONArray(),blindArray=new JSONArray(),sensorArray=new JSONArray();
        for(Light l:lights)array.put(new JSONObject().put("name",l.name).put("subjectId",l.subjectId)
                .put("resourceId",l.resourceId).put("writeResourceId",l.writeResourceId)
                .put("onValue",l.onValue).put("offValue",l.offValue).put("kind",l.kind));
        for(Blind b:blinds)blindArray.put(new JSONObject().put("name",b.name).put("subjectId",b.subjectId)
                .put("upResourceId",b.upResourceId).put("downResourceId",b.downResourceId)
                .put("upWriteResourceId",b.upWriteResourceId).put("downWriteResourceId",b.downWriteResourceId)
                .put("interlockConfirmed",true));
        for(Sensor r:sensors)sensorArray.put(new JSONObject().put("name",r.name).put("subjectId",r.subjectId)
                .put("resourceId",r.resourceId).put("kind",r.kind).put("scale",r.scale).put("unit",r.unit));
        return new JSONObject().put("lights",array).put("blinds",blindArray).put("sensors",sensorArray);
    }

    AqaraConfig withMapping(JSONObject mapping)throws Exception{
        JSONObject root=new JSONObject(new String(serialize(),StandardCharsets.UTF_8));
        AqaraConfig next=parse(root.put("lights",mapping.getJSONArray("lights"))
                .put("blinds",mapping.getJSONArray("blinds")).put("sensors",mapping.getJSONArray("sensors"))
                .toString().getBytes(StandardCharsets.UTF_8));
        // Existing live control bindings must remain exactly the same in a visual/mapping OTA.
        for(Light l:lights){
            Light n=next.light(l.name);
            if(n==null || !l.subjectId.equals(n.subjectId)||!l.resourceId.equals(n.resourceId)
                    || !l.writeResourceId.equals(n.writeResourceId)||!l.onValue.equals(n.onValue)
                    || !l.offValue.equals(n.offValue)||!l.kind.equals(n.kind))
                throw new IOException("Existing control binding changed.");
        }
        for(Light n:next.lights)if(light(n.name)==null&&!n.isFan()){
            boolean pairedFan=false;
            for(Light fan:next.lights)if(fan.isFan()&&fan.subjectId.equals(n.subjectId)
                    &&!fan.resourceId.equals(n.resourceId)&&!fan.writeResourceId.equals(n.writeResourceId)
                    &&("4.1.85".equals(n.resourceId)&&"4.2.85".equals(fan.resourceId)
                    ||"4.2.85".equals(n.resourceId)&&"4.1.85".equals(fan.resourceId)))pairedFan=true;
            if(!pairedFan)throw new IOException("Unexpected new light control.");
        }
        for(Blind b:blinds){
            Blind n=next.blind(b.name);
            if(n==null||!n.interlockConfirmed||!b.subjectId.equals(n.subjectId)
                    || !b.upResourceId.equals(n.upResourceId)||!b.downResourceId.equals(n.downResourceId)
                    || !b.upWriteResourceId.equals(n.upWriteResourceId)||!b.downWriteResourceId.equals(n.downWriteResourceId))
                throw new IOException("Existing blind binding changed.");
        }
        if(blinds.size()!=next.blinds.size())throw new IOException("Unexpected blind control.");
        return next;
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
