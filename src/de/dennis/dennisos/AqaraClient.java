package de.dennis.dennisos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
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
    static final String DEVICE_INFO="query.device.info", MODEL_INFO="spec.query.qlinkmodel.config";
    static final String TRAIT_READ="spec.query.trait", TRAIT_WRITE="spec.write.trait";
    private static final String HEATER_MODEL="lumi.airrtc.aeu001",LOCK_MODEL="aqara.matter.4957_177";
    private static final String HEATER="HeaterCooler",LOCK="DoorLock",CURRENT="CurrentTemperature",
            TARGET="HeatingTemperature",LOCK_STATE="LockState";
    static final long BLIND_DEAD_TIME_MS=1200L;
    enum State { ON, OFF, UNKNOWN }
    enum BlindState { UP_RELAY, DOWN_RELAY, BOTH_OFF, CONFLICT, UNKNOWN }
    enum BlindCommand { UP, STOP, DOWN }

    static boolean canStartBlind(boolean visible,boolean busy,boolean fresh,BlindState state){
        return visible&&!busy&&fresh&&state!=null&&state!=BlindState.UNKNOWN&&state!=BlindState.CONFLICT;
    }

    interface Transport { JSONObject post(AqaraConfig config,String intent,Object data,boolean includeToken) throws Exception; }
    interface Persist { void save(AqaraConfig updated) throws Exception; }
    interface Clock { long now(); }
    interface Sleep { void waitMs(long ms)throws InterruptedException; }
    interface StartPermission { boolean mayStart(); }

    static final class ApiError extends IOException {
        final int code;
        ApiError(int code){super("Aqara API error "+code);this.code=code;}
        boolean tokenExpired(){return code==108 || code==2005;}
        boolean needsPairing(){return code==2004 || code==2006 || code==2007 || code==2010;}
    }

    private static final class Reading {
        final String value;
        final long stamp;
        Reading(String v,long t){value=v;stamp=t;}
        boolean validBinary(){return ("0".equals(value)||"1".equals(value)) && stamp>0;}
    }

    private static final class PairReading {
        final Reading up,down;
        PairReading(Reading up,Reading down){this.up=up;this.down=down;}
        BlindState state(){
            if(up==null || down==null || !up.validBinary() || !down.validBinary())return BlindState.UNKNOWN;
            boolean u="1".equals(up.value),d="1".equals(down.value);
            if(u&&d)return BlindState.CONFLICT;
            return u?BlindState.UP_RELAY:d?BlindState.DOWN_RELAY:BlindState.BOTH_OFF;
        }
        boolean offAfter(PairReading previous){
            if(state()!=BlindState.BOTH_OFF || previous==null || previous.state()==BlindState.UNKNOWN
                    || previous.state()==BlindState.CONFLICT)return false;
            // Aqara reports last state-change timestamps. Old timestamps are normal for an
            // unchanged relay; a transition from on to off must have a newer state report.
            return newerOrUnchanged(up,previous.up)&&newerOrUnchanged(down,previous.down);
        }
        private static boolean newerOrUnchanged(Reading current,Reading previous){
            return current.stamp>=previous.stamp
                    && (current.value.equals(previous.value) || current.stamp>previous.stamp);
        }
    }

    static final class Snapshot {
        final Map<String,State> lights;
        final Map<String,BlindState> blinds;
        final Map<String,Map<String,Double>> climate;
        private final Map<String,PairReading> relayPairs;
        Snapshot(Map<String,State> l,Map<String,BlindState> b,Map<String,PairReading> p,Map<String,Map<String,Double>> c){
            lights=Collections.unmodifiableMap(l);blinds=Collections.unmodifiableMap(b);
            relayPairs=Collections.unmodifiableMap(p);climate=Collections.unmodifiableMap(c);
        }
    }

    private AqaraConfig config;
    private final Transport transport;
    private final Persist persist;
    private final Clock clock;
    private final Sleep sleep;
    AqaraClient(AqaraConfig config,Transport transport,Persist persist,Clock clock){
        this(config,transport,persist,clock,Thread::sleep);
    }
    AqaraClient(AqaraConfig config,Transport transport,Persist persist,Clock clock,Sleep sleep){
        this.config=config;this.transport=transport;this.persist=persist;this.clock=clock;this.sleep=sleep;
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

    private static String key(String subject,String resource){return subject+"|"+resource;}

    private void addQueryResource(Map<String,JSONArray> groups,Set<String> requested,String subject,String resource){
        if(!requested.add(key(subject,resource)))return;
        JSONArray ids=groups.get(subject);
        if(ids==null){ids=new JSONArray();groups.put(subject,ids);}
        ids.put(resource);
    }

    Map<String,State> query(Set<String> names)throws Exception{
        return queryAll(names,Collections.<String>emptySet()).lights;
    }

    Snapshot queryAll(Set<String> lightNames,Set<String> blindNames)throws Exception{
        return queryAll(lightNames,blindNames,Collections.<String>emptySet());
    }

    Snapshot queryAll(Set<String> lightNames,Set<String> blindNames,Set<String> sensorNames)throws Exception{
        List<AqaraConfig.Sensor> selectedSensors=new ArrayList<AqaraConfig.Sensor>();
        Map<String,Map<String,Double>> climate=new LinkedHashMap<String,Map<String,Double>>();
        List<AqaraConfig.Light> selected=new ArrayList<AqaraConfig.Light>();
        List<AqaraConfig.Blind> selectedBlinds=new ArrayList<AqaraConfig.Blind>();
        Map<String,State> states=new LinkedHashMap<String,State>();
        Map<String,BlindState> blindStates=new LinkedHashMap<String,BlindState>();
        Map<String,PairReading> pairs=new LinkedHashMap<String,PairReading>();
        Map<String,JSONArray> groups=new LinkedHashMap<String,JSONArray>();
        Set<String> requested=new HashSet<String>();
        for(AqaraConfig.Light l:config.lights)if(lightNames.contains(l.name)){
            selected.add(l);states.put(l.name,State.UNKNOWN);
            addQueryResource(groups,requested,l.subjectId,l.resourceId);
        }
        for(AqaraConfig.Blind b:config.blinds)if(blindNames.contains(b.name)&&b.interlockConfirmed){
            selectedBlinds.add(b);blindStates.put(b.name,BlindState.UNKNOWN);
            addQueryResource(groups,requested,b.subjectId,b.upResourceId);
            addQueryResource(groups,requested,b.subjectId,b.downResourceId);
        }
        for(AqaraConfig.Sensor r:config.sensors)if(sensorNames.contains(r.name)){
            selectedSensors.add(r);
            if(!climate.containsKey(r.name))climate.put(r.name,new LinkedHashMap<String,Double>());
            addQueryResource(groups,requested,r.subjectId,r.resourceId);
        }
        if(groups.isEmpty())return new Snapshot(states,blindStates,pairs,climate);
        JSONArray resources=new JSONArray();
        for(Map.Entry<String,JSONArray> item:groups.entrySet())
            resources.put(new JSONObject().put("subjectId",item.getKey()).put("resourceIds",item.getValue()));
        JSONObject data=new JSONObject().put("resources",resources);
        ensureToken();
        JSONObject response;
        try{response=checked(QUERY,data,true);}
        catch(ApiError error){if(!error.tokenExpired())throw error; refresh();response=checked(QUERY,data,true);}
        JSONArray rows=response.getJSONArray("result");
        Set<String> seen=new HashSet<String>();
        Map<String,Reading> values=new LinkedHashMap<String,Reading>();
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.optJSONObject(i);
            if(item==null)continue;
            String k=key(item.optString("subjectId",""),item.optString("resourceId",""));
            if(!requested.contains(k))continue;
            if(!seen.add(k)){values.remove(k);continue;}
            long stamp=item.optLong("timeStamp",-1L);
            // Reject implausibly future timestamps; old stamps may be valid unchanged states.
            if(stamp>clock.now()+60_000L)stamp=-1L;
            values.put(k,new Reading(item.optString("value",""),stamp));
        }
        for(AqaraConfig.Light l:selected){
            Reading r=values.get(key(l.subjectId,l.resourceId));
            if(r!=null)states.put(l.name,l.onValue.equals(r.value)?State.ON:l.offValue.equals(r.value)?State.OFF:State.UNKNOWN);
        }
        for(AqaraConfig.Blind b:selectedBlinds){
            PairReading pair=new PairReading(values.get(key(b.subjectId,b.upResourceId)),
                    values.get(key(b.subjectId,b.downResourceId)));
            pairs.put(b.name,pair);blindStates.put(b.name,pair.state());
        }
        for(AqaraConfig.Sensor r:selectedSensors){
            Reading reading=values.get(key(r.subjectId,r.resourceId));
            if(reading==null)continue;
            try{
                double v=Double.parseDouble(reading.value)*r.scale;
                boolean valid=!Double.isNaN(v)&&!Double.isInfinite(v)&&
                        ("temperature".equals(r.kind)?v>=-80&&v<=100:
                         "humidity".equals(r.kind)?v>=0&&v<=100:v>=300&&v<=1200);
                if(valid)climate.get(r.name).put(r.kind,v);
            }catch(NumberFormatException ignored){}
        }
        return new Snapshot(states,blindStates,pairs,climate);
    }

    private JSONObject value(String id,String data)throws Exception {
        return new JSONObject().put("resourceId",id).put("value",data);
    }

    private void writeResources(String subject,JSONArray resources)throws Exception{
        writeResources(subject,resources,()->true);
    }

    private void writeResources(String subject,JSONArray resources,StartPermission guard)throws Exception{
        ensureToken();
        if(!guard.mayStart())throw new IOException("Movement cancelled.");
        JSONArray data=new JSONArray().put(new JSONObject().put("subjectId",subject).put("resources",resources));
        // Never replay a command automatically. On token rejection refresh only.
        try{checked(WRITE,data,true);}catch(ApiError e){if(e.tokenExpired())refresh();throw e;}
    }

    void write(String name,boolean turnOn,Set<String> visibleNames)throws Exception{
        AqaraConfig.Light l=config.light(name);
        if(l==null || !visibleNames.contains(name))throw new IOException("Lamp not mapped.");
        writeResources(l.subjectId,new JSONArray().put(value(l.writeResourceId,turnOn?l.onValue:l.offValue)));
    }

    /** A room classification is deliberately explicit: unknown/outdoor rooms never switch on. */
    static boolean lightAutomationTarget(AqaraConfig.Light light,boolean on){
        if(!on)return "light".equals(light.kind)||light.isFan();
        if(!"light".equals(light.kind))return false;
        String name=light.name.toLowerCase(Locale.ROOT);
        int separator=name.indexOf(" – ");
        if(separator<1)return false;
        String room=name.substring(0,separator);
        return new HashSet<String>(java.util.Arrays.asList("wohnzimmer","esszimmer","küche","wohnküche",
                "gästezimmer","ankleideraum","schlafzimmer","bad","badezimmer","wc","flur","gang","vorraum",
                "kinderzimmer","arbeitszimmer","büro","abstellraum","hauswirtschaftsraum")).contains(room);
    }

    /** Explicit group light action; only selected, visible binary mappings are addressed.
     * Always read first, skip already-correct states, abort unknown or failed mappings.
     */
    GroupOutcome switchLights(Set<String> names,boolean on,StartPermission permission)throws Exception{
        List<AqaraConfig.Light> selected=new ArrayList<AqaraConfig.Light>();
        for(AqaraConfig.Light l:config.lights)if(names.contains(l.name)&&lightAutomationTarget(l,on))selected.add(l);
        if(selected.size()!=names.size()||selected.isEmpty())throw new IOException("Invalid light automation mapping.");
        if(!permission.mayStart())return new GroupOutcome(selected.size(),0,true,null);
        Map<String,State> before=query(names);
        for(AqaraConfig.Light l:selected)if(before.get(l.name)==null||before.get(l.name)==State.UNKNOWN)
            return new GroupOutcome(selected.size(),0,false,new IOException("Light state unknown."));
        final State wanted=on?State.ON:State.OFF;
        int completed=0;Exception failure=null;boolean cancelled=false;
        for(AqaraConfig.Light l:selected){
            if(!permission.mayStart()){cancelled=true;break;}
            if(before.get(l.name)==wanted){completed++;continue;}
            try{
                writeResources(l.subjectId,new JSONArray().put(value(l.writeResourceId,on?l.onValue:l.offValue)),permission);
                completed++;
            }catch(Exception e){failure=e;break;}
        }
        return new GroupOutcome(selected.size(),completed,cancelled,failure);
    }

    static final class SpecialDevices{
        private final String heaterId,lockId;
        final boolean adjustable;
        private SpecialDevices(String h,String l,boolean a){heaterId=h;lockId=l;adjustable=a;}
        boolean hasHeater(){return heaterId!=null;}
        boolean hasLock(){return lockId!=null;}
    }
    static final class SpecialReading{
        final Double current,target;final Integer lock;final long lockTime;
        SpecialReading(Double c,Double t,Integer l,long time){current=c;target=t;lock=l;lockTime=time;}
    }

    private JSONObject readSpecialApi(String intent,JSONObject data)throws Exception{
        ensureToken();
        try{return checked(intent,data,true);}
        catch(ApiError error){if(!error.tokenExpired())throw error;refresh();return checked(intent,data,true);}
    }

    private static boolean deviceId(String id){return id!=null&&id.length()<=128&&id.matches("[A-Za-z0-9_.:-]+");}
    SpecialDevices discoverSpecial()throws Exception{
        Set<String> heaters=new HashSet<String>(),locks=new HashSet<String>();
        for(int page=1;page<=5;page++){
            JSONObject result=readSpecialApi(DEVICE_INFO,new JSONObject().put("pageNum",page).put("pageSize",50)).getJSONObject("result");
            JSONArray rows=result.getJSONArray("data");
            long total=result.getLong("totalCount");
            if(total<0||total>250||rows.length()>50)throw new IOException("Device discovery too large.");
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                String model=row.optString("model",""),id=row.optString("did","");
                if(!deviceId(id))continue;
                if(HEATER_MODEL.equals(model))heaters.add(id);
                else if(LOCK_MODEL.equals(model))locks.add(id);
            }
            if(page*50>=total)break;
            if(rows.length()==0)throw new IOException("Incomplete device discovery.");
        }
        String heater=heaters.size()==1?heaters.iterator().next():null;
        String lock=locks.size()==1?locks.iterator().next():null;
        boolean adjustable=false;
        if(heater!=null){
            try{
                JSONObject model=readSpecialApi(MODEL_INFO,new JSONObject().put("models",new JSONArray().put(HEATER_MODEL)))
                    .getJSONObject("result").getJSONObject("data").getJSONObject(HEATER_MODEL);
                JSONArray endpoints=model.getJSONArray("endpoints");
                for(int i=0;i<endpoints.length();i++){
                    JSONObject endpoint=endpoints.getJSONObject(i);
                    if(endpoint.getInt("endpointId")!=2)continue;
                    JSONArray functions=endpoint.getJSONArray("functions");
                    for(int j=0;j<functions.length();j++){
                        JSONObject function=functions.getJSONObject(j);
                        if(!HEATER.equals(function.optString("functionCode")))continue;
                        JSONArray traits=function.getJSONArray("traits");
                        for(int k=0;k<traits.length();k++){
                            JSONObject trait=traits.getJSONObject(k);
                            if(!TARGET.equals(trait.optString("traitCode")))continue;
                            JSONObject p=trait.getJSONObject("parameter");
                            adjustable=p.optBoolean("readable")&&p.optBoolean("writable")
                                && "Float".equals(p.optString("type"))&&p.getDouble("min")==5.0
                                &&p.getDouble("max")==35.0&&p.getDouble("step")==0.5;
                        }
                    }
                }
            }catch(Exception ignored){/* read-only remains available */}
        }
        return new SpecialDevices(heater,lock,adjustable);
    }

    private static JSONObject trait(String id,String function,String code)throws Exception{
        return new JSONObject().put("deviceId",id).put("endpointId",2).put("functionCode",function).put("traitCode",code);
    }
    private static boolean matchesTrait(JSONObject row,String id,String function,String code){
        return id!=null&&id.equals(row.optString("deviceId"))&&row.optInt("endpointId",-1)==2
            &&function.equals(row.optString("functionCode"))&&code.equals(row.optString("traitCode"));
    }
    static boolean validTarget(double value){
        return !Double.isNaN(value)&&!Double.isInfinite(value)&&value>=5&&value<=35&&Math.abs(value*2-Math.rint(value*2))<.00001;
    }
    private static Double temp(JSONObject row,boolean target){
        double value=row.optDouble("value",Double.NaN);
        return (target?validTarget(value):!Double.isNaN(value)&&value>=-20&&value<=60)?value:null;
    }
    SpecialReading readSpecial(SpecialDevices devices)throws Exception{
        JSONArray traits=new JSONArray();
        if(devices.heaterId!=null)traits.put(trait(devices.heaterId,HEATER,CURRENT)).put(trait(devices.heaterId,HEATER,TARGET));
        if(devices.lockId!=null)traits.put(trait(devices.lockId,LOCK,LOCK_STATE));
        if(traits.length()==0)return new SpecialReading(null,null,null,0);
        JSONArray rows=readSpecialApi(TRAIT_READ,new JSONObject().put("traits",traits)).getJSONObject("result").getJSONArray("data");
        Double current=null,target=null;Integer lock=null;long lockTime=0;
        int currents=0,targets=0,locks=0;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(matchesTrait(row,devices.heaterId,HEATER,CURRENT)){currents++;current=temp(row,false);}
            else if(matchesTrait(row,devices.heaterId,HEATER,TARGET)){targets++;target=temp(row,true);}
            else if(matchesTrait(row,devices.lockId,LOCK,LOCK_STATE)){
                locks++;int v=row.optInt("value",-1);long t=row.optLong("time",0);
                if(v>=0&&v<=3){lock=v;lockTime=t>0&&t<=clock.now()+60_000?t:0;}
            }
        }
        return new SpecialReading(currents==1?current:null,targets==1?target:null,locks==1?lock:null,locks==1?lockTime:0);
    }

    /** The sole trait write in the app: one half-degree change of the uniquely discovered W500 setpoint. */
    SpecialReading adjustHeater(SpecialDevices devices,double expected,int direction,StartPermission guard)throws Exception{
        if(!devices.adjustable||devices.heaterId==null||!validTarget(expected)||(direction!=1&&direction!=-1)||!guard.mayStart())
            throw new IOException("Heater adjustment not permitted.");
        SpecialReading before=readSpecial(devices);
        if(before.target==null||before.current==null||Math.abs(before.target-expected)>.00001)
            throw new IOException("Setpoint changed or unknown.");
        double target=before.target+0.5*direction;
        if(!validTarget(target)||!guard.mayStart())throw new IOException("Setpoint outside supported range.");
        ensureToken();
        if(!guard.mayStart())throw new IOException("View closed.");
        JSONObject request=new JSONObject().put("traits",new JSONArray().put(trait(devices.heaterId,HEATER,TARGET).put("value",target)));
        JSONObject response=checked(TRAIT_WRITE,request,true);
        JSONArray rows=response.getJSONObject("result").getJSONArray("data");
        if(rows.length()!=1||!matchesTrait(rows.getJSONObject(0),devices.heaterId,HEATER,TARGET)||rows.getJSONObject(0).optInt("code",-1)!=0)
            throw new IOException("Heater write rejected.");
        sleep.waitMs(800L);
        SpecialReading after=readSpecial(devices);
        for(int i=0;i<2&&after.target!=null&&Math.abs(after.target-target)>.00001&&guard.mayStart();i++){
            sleep.waitMs(500L);after=readSpecial(devices);
        }
        return after;
    }

    /** Transport-level fail closed protection: no arbitrary trait control and never any lock writes. */
    static boolean specialIntentAllowed(String intent,Object data){
        try{
            if(!(data instanceof JSONObject))return false;
            JSONObject obj=(JSONObject)data;
            if(DEVICE_INFO.equals(intent))return obj.length()==2&&obj.getInt("pageNum")>=1&&obj.getInt("pageNum")<=5&&obj.getInt("pageSize")==50;
            if(MODEL_INFO.equals(intent))return obj.length()==1&&obj.getJSONArray("models").length()==1&&HEATER_MODEL.equals(obj.getJSONArray("models").getString(0));
            if(!TRAIT_READ.equals(intent)&&!TRAIT_WRITE.equals(intent))return false;
            JSONArray traits=obj.getJSONArray("traits");
            if(obj.length()!=1||traits.length()<1||traits.length()>(TRAIT_WRITE.equals(intent)?1:3))return false;
            for(int i=0;i<traits.length();i++){
                JSONObject item=traits.getJSONObject(i);
                String function=item.getString("functionCode"),trait=item.getString("traitCode");
                if(!deviceId(item.getString("deviceId"))||item.getInt("endpointId")!=2)return false;
                if(TRAIT_WRITE.equals(intent)){
                    if(item.length()!=5||!HEATER.equals(function)||!TARGET.equals(trait)||!validTarget(item.getDouble("value")))return false;
                }else if(item.length()!=4||!(HEATER.equals(function)&&(CURRENT.equals(trait)||TARGET.equals(trait))||LOCK.equals(function)&&LOCK_STATE.equals(trait)))return false;
            }
            return true;
        }catch(Exception e){return false;}
    }

    private PairReading readPair(String name)throws Exception{
        return queryAll(Collections.<String>emptySet(),Collections.singleton(name)).relayPairs.get(name);
    }

    private void bothOff(AqaraConfig.Blind b)throws Exception{
        writeResources(b.subjectId,new JSONArray().put(value(b.upWriteResourceId,"0")).put(value(b.downWriteResourceId,"0")));
    }

    static final class GroupOutcome {
        final int total,completed;
        final boolean cancelled;
        final Exception failure;
        GroupOutcome(int total,int completed,boolean cancelled,Exception failure){
            this.total=total;this.completed=completed;this.cancelled=cancelled;this.failure=failure;
        }
    }

    /** Explicit group action, never an unattended automation. A movement stops at its first
     * unresolved failure; explicit STOP attempts both-off on each mapped pair even if another fails.
     */
    GroupOutcome moveGroup(Set<String> names,BlindCommand command,StartPermission permission)throws Exception{
        if(command==null || names.isEmpty())throw new IOException("No blinds mapped.");
        List<AqaraConfig.Blind> list=new ArrayList<AqaraConfig.Blind>();
        for(AqaraConfig.Blind b:config.blinds)if(names.contains(b.name)&&b.interlockConfirmed)list.add(b);
        if(list.size()!=names.size())throw new IOException("Group mapping changed.");
        int completed=0;Exception failure=null;boolean cancelled=false;
        for(AqaraConfig.Blind b:list){
            if(command!=BlindCommand.STOP && !permission.mayStart()){
                cancelled=true;break;
            }
            try{
                moveBlind(b.name,command,names,permission);
                completed++;
            }catch(Exception e){
                if(failure==null)failure=e;
                if(command!=BlindCommand.STOP)break;
            }
        }
        if(command!=BlindCommand.STOP && !permission.mayStart())cancelled=true;
        return new GroupOutcome(list.size(),completed,cancelled,failure);
    }

    /**
     * A confirmed hardware interlock is mandatory. Direction is never a toggle.
     * Always read both, stop both, confirm an off transition, wait, re-read both,
     * and only then energize exactly one direction. Explicit STOP may be used on unknown status.
     */
    void moveBlind(String name,BlindCommand command,Set<String> visibleNames,StartPermission permission)throws Exception{
        AqaraConfig.Blind b=config.blind(name);
        if(command==null || b==null || !b.interlockConfirmed || !visibleNames.contains(name))
            throw new IOException("Blind not mapped.");
        if(command==BlindCommand.STOP){bothOff(b);return;}
        if(!permission.mayStart())throw new IOException("View closed.");
        PairReading before=readPair(name);
        if(before==null || before.state()==BlindState.UNKNOWN || before.state()==BlindState.CONFLICT)
            throw new IOException("Relay status unconfirmed.");
        if(!permission.mayStart())throw new IOException("View closed.");
        if((command==BlindCommand.UP && before.state()==BlindState.UP_RELAY)
                || (command==BlindCommand.DOWN && before.state()==BlindState.DOWN_RELAY))return;
        bothOff(b);
        PairReading stopped=readPair(name);
        // The cloud can briefly return the pre-command relay value. Retry reads only,
        // never the write, and abort immediately on missing/conflicting readings.
        for(int attempt=0;attempt<2 && stopped!=null&&!stopped.offAfter(before)
                && stopped.state()!=BlindState.UNKNOWN&&stopped.state()!=BlindState.CONFLICT;attempt++){
            sleep.waitMs(500L);
            if(!permission.mayStart())throw new IOException("View closed.");
            stopped=readPair(name);
        }
        if(stopped==null || !stopped.offAfter(before))throw new IOException("Both relays off not confirmed.");
        sleep.waitMs(BLIND_DEAD_TIME_MS);
        if(!permission.mayStart())throw new IOException("View closed.");
        PairReading rechecked=readPair(name);
        if(rechecked==null || !rechecked.offAfter(stopped))
            throw new IOException("Both relays off not confirmed after interlock delay.");
        if(!permission.mayStart())throw new IOException("View closed.");
        String id=command==BlindCommand.UP?b.upWriteResourceId:b.downWriteResourceId;
        // Final command has exactly one field, always 1; inactive relay was explicitly stopped and rechecked.
        writeResources(b.subjectId,new JSONArray().put(value(id,"1")),permission);
    }
}
