package de.dennis.dennisos;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
public final class AqaraSpecialTest{
 private static int checks;
 private static void require(boolean v){if(!v)throw new AssertionError("Check "+checks);checks++;}
 private static final long NOW=1700000000000L;
 private static AqaraConfig config()throws Exception{
 return AqaraConfig.parse(new JSONObject().put("version",1).put("appId","test").put("keyId","test")
 .put("appKey","test-secret").put("accessToken","access-test").put("refreshToken","refresh-test")
 .put("expiresAt",NOW+86400000L).put("lights",new JSONArray().put(new JSONObject().put("name","Test light").put("subjectId","lumi.testlight").put("resourceId","4.1.85")))
 .toString().getBytes(StandardCharsets.UTF_8));}
 private static JSONObject success(Object data)throws Exception{return new JSONObject().put("code",0).put("result",new JSONObject().put("data",data));}
 private static JSONObject record(String id,String model)throws Exception{return new JSONObject().put("did",id).put("model",model);}
 private static JSONObject metadata(boolean writable)throws Exception{
 JSONObject target=new JSONObject().put("traitCode","HeatingTemperature").put("parameter",new JSONObject()
   .put("readable",true).put("writable",writable).put("type","Float").put("min",5.0).put("max",35.0).put("step",.5));
 return new JSONObject().put("lumi.airrtc.aeu001",new JSONObject().put("endpoints",new JSONArray().put(new JSONObject()
   .put("endpointId",2).put("functions",new JSONArray().put(new JSONObject().put("functionCode","HeaterCooler").put("traits",new JSONArray().put(target)))))));
 }
 private static class Fake implements AqaraClient.Transport{
  double current=23.35,target=22.5;int writes,queries;boolean duplicate,readonly,omitCurrent,stale,failWrite,duplicateTarget;
  public JSONObject post(AqaraConfig c,String intent,Object data,boolean includeToken)throws Exception{
   require(includeToken&&AqaraClient.specialIntentAllowed(intent,data));
   if(AqaraClient.DEVICE_INFO.equals(intent)){
    JSONArray r=new JSONArray().put(record("lumi.syntheticheater","lumi.airrtc.aeu001")).put(record("matter.syntheticlock","aqara.matter.4957_177"))
      .put(record("lumi.notallowed","other.model"));
    if(duplicate)r.put(record("lumi.secondheater","lumi.airrtc.aeu001"));
    return new JSONObject().put("code",0).put("result",new JSONObject().put("data",r).put("totalCount",r.length()));
   }
   if(AqaraClient.MODEL_INFO.equals(intent))return success(metadata(!readonly));
   JSONArray req=((JSONObject)data).getJSONArray("traits");
   if(AqaraClient.TRAIT_READ.equals(intent)){
    queries++;JSONArray rows=new JSONArray();
    for(int i=0;i<req.length();i++){
     JSONObject q=req.getJSONObject(i);
     String fun=q.getString("functionCode"),trait=q.getString("traitCode"),id=q.getString("deviceId");
     require(q.getInt("endpointId")==2);require(id.equals("lumi.syntheticheater")||id.equals("matter.syntheticlock"));
     if(trait.equals("CurrentTemperature")&&omitCurrent)continue;
     Object v=trait.equals("LockState")?"2":trait.equals("HeatingTemperature")?target:current;
     JSONObject row=new JSONObject(q.toString()).put("value",v).put("time",NOW-1000);
     rows.put(row);if(trait.equals("HeatingTemperature")&&duplicateTarget)rows.put(row);
    }
    return success(rows);
   }
   require(AqaraClient.TRAIT_WRITE.equals(intent));writes++;
   require(req.length()==1);JSONObject q=req.getJSONObject(0);
   require(q.getString("deviceId").equals("lumi.syntheticheater")&&q.getString("functionCode").equals("HeaterCooler")&&q.getString("traitCode").equals("HeatingTemperature"));
   if(!stale&&!failWrite)target=q.getDouble("value");
   return success(new JSONArray().put(new JSONObject(q.toString()).put("code",failWrite?1:0)));
  }
  AqaraClient client()throws Exception{return new AqaraClient(config(),this,c->{},()->NOW,ms->{});}
 }
 private interface Attempt{void run()throws Exception;}
 private static void rejects(Attempt a){boolean refused=false;try{a.run();}catch(Exception e){refused=true;}require(refused);}
 public static void main(String[] args)throws Exception{
  Fake f=new Fake();AqaraClient c=f.client();AqaraClient.SpecialDevices d=c.discoverSpecial();
  require(d.adjustable&&d.hasHeater()&&d.hasLock());
  AqaraClient.SpecialReading r=c.readSpecial(d);require(r.current==23.35&&r.target==22.5&&r.lock==2&&r.lockTime==NOW-1000&&f.writes==0);
  r=c.adjustHeater(d,22.5,1,()->true);require(r.target==23&&f.writes==1);
  r=c.adjustHeater(d,23,-1,()->true);require(r.target==22.5&&f.writes==2);
  rejects(()->c.adjustHeater(d,22,1,()->true));require(f.writes==2);
  rejects(()->c.adjustHeater(d,22.5,1,()->false));require(f.writes==2);
  f.target=35;rejects(()->c.adjustHeater(d,35,1,()->true));require(f.writes==2);
  f.target=5;rejects(()->c.adjustHeater(d,5,-1,()->true));require(f.writes==2);
  f.target=22.5;f.omitCurrent=true;rejects(()->c.adjustHeater(d,22.5,1,()->true));require(f.writes==2);f.omitCurrent=false;
  f.duplicateTarget=true;rejects(()->c.adjustHeater(d,22.5,1,()->true));require(f.writes==2);f.duplicateTarget=false;
  f.failWrite=true;rejects(()->c.adjustHeater(d,22.5,1,()->true));require(f.writes==3);f.failWrite=false;
  f.stale=true;r=c.adjustHeater(d,22.5,1,()->true);require(r.target==22.5&&f.writes==4);f.stale=false;
  f.duplicate=true;AqaraClient.SpecialDevices dup=c.discoverSpecial();require(!dup.hasHeater()&&!dup.adjustable&&dup.hasLock());rejects(()->c.adjustHeater(dup,22.5,1,()->true));f.duplicate=false;
  f.readonly=true;AqaraClient.SpecialDevices ro=c.discoverSpecial();require(ro.hasHeater()&&!ro.adjustable);rejects(()->c.adjustHeater(ro,22.5,1,()->true));
  JSONObject lock=new JSONObject().put("deviceId","matter.syntheticlock").put("endpointId",2).put("functionCode","DoorLock").put("traitCode","LockState").put("value",1);
  require(!AqaraClient.specialIntentAllowed(AqaraClient.TRAIT_WRITE,new JSONObject().put("traits",new JSONArray().put(lock))));
  lock.put("traitCode","LockOperation");require(!AqaraClient.specialIntentAllowed(AqaraClient.TRAIT_WRITE,new JSONObject().put("traits",new JSONArray().put(lock))));
  for(double invalid:new double[]{4.5,35.5,22.1,Double.NaN})require(!AqaraClient.validTarget(invalid));
  System.out.println("AqaraSpecialTest: "+checks+" synthetic checks passed, no actual device requests.");
 }
}
