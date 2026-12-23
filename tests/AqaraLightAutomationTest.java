package de.dennis.dennisos;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
public final class AqaraLightAutomationTest{
 private static int checked;
 private static void require(boolean v){if(!v)throw new AssertionError("Check "+checked);checked++;}
 private static final long NOW=1700000000000L;
 private static JSONObject lamp(String name,String id,String res,String kind)throws Exception{
  return new JSONObject().put("name",name).put("subjectId",id).put("resourceId",res).put("kind",kind);
 }
 private static AqaraConfig config()throws Exception{
  return AqaraConfig.parse(new JSONObject().put("version",1).put("appId","test").put("keyId","k.test")
   .put("appKey","test-secret").put("accessToken","access-test").put("refreshToken","refresh-test")
   .put("expiresAt",NOW+86400000L).put("lights",new JSONArray()
    .put(lamp("Wohnzimmer – Licht","lumi.in","4.1.85","light"))
    .put(lamp("Garten – Licht","lumi.out","4.2.85","light"))
    .put(lamp("Bad – Lüfter","lumi.fan","4.1.85","fan"))
    .put(lamp("Unbekannt – Licht","lumi.unknown","4.1.85","light"))
    .put(lamp("WC – Licht","lumi.wc","4.1.85","light"))
    .put(lamp("WC – Lüfter","lumi.wc","4.2.85","fan")))
   .put("blinds",new JSONArray().put(new JSONObject().put("name","Blind").put("subjectId","lumi.blind")
       .put("upResourceId","4.2.85").put("downResourceId","4.1.85").put("interlockConfirmed",true)))
   .toString().getBytes(StandardCharsets.UTF_8));
 }
 private static class Fake implements AqaraClient.Transport{
  final Map<String,String> states=new HashMap<>();
  final List<String> writes=new ArrayList<>();boolean missing,fail;int queries;
  Fake()throws Exception{for(AqaraConfig.Light l:config().lights)states.put(l.subjectId+"|"+l.resourceId,"0");}
  public JSONObject post(AqaraConfig c,String intent,Object data,boolean includeToken)throws Exception{
   if(AqaraClient.QUERY.equals(intent)){
    queries++;JSONArray rows=new JSONArray(),q=((JSONObject)data).getJSONArray("resources");
    for(int i=0;i<q.length();i++){JSONObject sub=q.getJSONObject(i);String id=sub.getString("subjectId");
     JSONArray rs=sub.getJSONArray("resourceIds");
     for(int j=0;j<rs.length();j++){String r=rs.getString(j);String key=id+"|"+r;
      require(states.containsKey(key));
      if(!missing||!id.equals("lumi.in"))rows.put(new JSONObject().put("subjectId",id).put("resourceId",r).put("value",states.get(key)).put("timeStamp",NOW));
     }
    }
    return new JSONObject().put("code",0).put("result",rows);
   }
   require(AqaraClient.WRITE.equals(intent));
   JSONObject target=((JSONArray)data).getJSONObject(0);String id=target.getString("subjectId");
   JSONArray rs=target.getJSONArray("resources");require(rs.length()==1);
   JSONObject r=rs.getJSONObject(0);String key=id+"|"+r.getString("resourceId");
   require(states.containsKey(key));writes.add(key);
   if(fail)throw new java.io.IOException();
   states.put(key,r.getString("value"));return new JSONObject().put("code",0).put("result","");
  }
  AqaraClient client()throws Exception{return new AqaraClient(config(),this,c->{},()->NOW,ms->{});}
 }
 public static void main(String[] args)throws Exception{
  AqaraConfig c=config();Set<String> on=new HashSet<>(),off=new HashSet<>();
  for(AqaraConfig.Light l:c.lights){if(AqaraClient.lightAutomationTarget(l,true))on.add(l.name);if(AqaraClient.lightAutomationTarget(l,false))off.add(l.name);}
  require(on.equals(new HashSet<>(Arrays.asList("Wohnzimmer – Licht","WC – Licht"))));require(off.size()==6);
  Fake f=new Fake();AqaraClient.GroupOutcome outcome=f.client().switchLights(on,true,()->true);
  require(outcome.completed==2&&outcome.failure==null&&f.queries==1&&f.writes.size()==2);
  require(f.states.get("lumi.out|4.2.85").equals("0")&&f.states.get("lumi.fan|4.1.85").equals("0")&&f.states.get("lumi.wc|4.2.85").equals("0"));
  f.writes.clear();f.states.replaceAll((k,v)->"1");
  outcome=f.client().switchLights(off,false,()->true);
  require(outcome.completed==6&&outcome.failure==null&&f.writes.size()==6);
  for(String value:f.states.values())require("0".equals(value));
  f.writes.clear();outcome=f.client().switchLights(off,false,()->true);require(outcome.completed==6&&f.writes.isEmpty());
  f.missing=true;outcome=f.client().switchLights(on,true,()->true);require(outcome.completed==0&&outcome.failure!=null&&f.writes.isEmpty());
  f.missing=false;f.fail=true;outcome=f.client().switchLights(on,true,()->true);require(outcome.completed==0&&outcome.failure!=null&&f.writes.size()==1);
  f.writes.clear();outcome=f.client().switchLights(on,true,()->false);require(outcome.cancelled&&f.writes.isEmpty());
  for(String excluded:new String[]{"Garten – Licht","Bad – Lüfter","Unbekannt – Licht","Blind"}){boolean rejected=false;try{f.client().switchLights(Collections.singleton(excluded),true,()->true);}catch(Exception e){rejected=true;}require(rejected&&f.writes.isEmpty());}
  System.out.println("AqaraLightAutomationTest: "+checked+" synthetic checks passed, no real device requests.");
 }
}
