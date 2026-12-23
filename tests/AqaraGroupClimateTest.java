package de.dennis.dennisos;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
public final class AqaraGroupClimateTest {
    private static int checked;
    private static void require(boolean value){if(!value)throw new AssertionError("Check "+checked);checked++;}
    private static final long NOW=1700000000000L;
    private static final Set<String> BLINDS=new HashSet<String>(Arrays.asList("Blind A","Blind B"));
    private static AqaraConfig config()throws Exception{
        JSONArray b=new JSONArray(),s=new JSONArray();
        for(String suffix:new String[]{"A","B"})b.put(new JSONObject().put("name","Blind "+suffix)
                .put("subjectId","lumi.b"+suffix).put("upResourceId","4.2.85").put("downResourceId","4.1.85").put("interlockConfirmed",true));
        s.put(new JSONObject().put("name","Climate").put("subjectId","lumi.sensor").put("resourceId","0.1.85")
                .put("kind","temperature").put("unit","°C").put("scale",.01));
        s.put(new JSONObject().put("name","Climate").put("subjectId","lumi.sensor").put("resourceId","0.2.85")
                .put("kind","humidity").put("unit","%").put("scale",.01));
        s.put(new JSONObject().put("name","Climate").put("subjectId","lumi.sensor").put("resourceId","0.3.85")
                .put("kind","pressure").put("unit","hPa").put("scale",.01));
        return AqaraConfig.parse(new JSONObject().put("version",1).put("appId","test").put("keyId","k.test")
                .put("appKey","test-secret").put("accessToken","access-test").put("refreshToken","refresh-test")
                .put("expiresAt",NOW+86400000L).put("lights",new JSONArray()).put("blinds",b).put("sensors",s)
                .toString().getBytes(StandardCharsets.UTF_8));
    }
    private static JSONObject success(Object result)throws Exception{return new JSONObject().put("code",0).put("result",result);}
    private static class Fake implements AqaraClient.Transport{
        final Map<String,String> values=new HashMap<String,String>();
        final Map<String,Long> stamps=new HashMap<String,Long>();
        final List<String> writes=new ArrayList<String>();int queries;
        boolean failA,cancel;
        long clock=NOW;
        Fake(){for(String b:new String[]{"lumi.bA","lumi.bB"})for(String r:new String[]{"4.1.85","4.2.85"}){
            String key=b+"|"+r;values.put(key,"0");stamps.put(key,NOW-10);
        }}
        @Override public JSONObject post(AqaraConfig c,String intent,Object data,boolean includeToken)throws Exception{
            if(AqaraClient.QUERY.equals(intent)){
                queries++;
                JSONArray rows=new JSONArray(),req=((JSONObject)data).getJSONArray("resources");
                for(int i=0;i<req.length();i++){
                    JSONObject r=req.getJSONObject(i);
                    String sub=r.getString("subjectId");JSONArray ids=r.getJSONArray("resourceIds");
                    for(int j=0;j<ids.length();j++){
                        String id=ids.getString(j),key=sub+"|"+id;
                        String value=values.get(key);Long stamp=stamps.get(key);
                        if(sub.equals("lumi.sensor")){
                            value=id.equals("0.1.85")?"2348":id.equals("0.2.85")?"6219":"97970";stamp=clock;
                        }
                        if(value!=null)rows.put(new JSONObject().put("subjectId",sub).put("resourceId",id).put("value",value).put("timeStamp",stamp));
                    }
                }
                return success(rows);
            }
            if(AqaraClient.WRITE.equals(intent)){
                JSONObject group=((JSONArray)data).getJSONObject(0);
                String sub=group.getString("subjectId");
                require(!sub.equals("lumi.sensor"));writes.add(sub);
                if(failA&&sub.equals("lumi.bA"))throw new java.io.IOException();
                JSONArray resources=group.getJSONArray("resources");
                for(int i=0;i<resources.length();i++){
                    JSONObject r=resources.getJSONObject(i);String id=r.getString("resourceId"),v=r.getString("value");
                    if("1".equals(v)){require("0".equals(values.get(sub+"|4.1.85")) && "0".equals(values.get(sub+"|4.2.85")));}
                    String k=sub+"|"+id;
                    if(!v.equals(values.get(k)))stamps.put(k,++clock);values.put(k,v);
                }
                return success("");
            }
            throw new java.io.IOException();
        }
        AqaraClient client()throws Exception{return new AqaraClient(config(),this,c->{},()->clock,ms->clock+=ms);}
    }
    public static void main(String[] args)throws Exception{
        Fake success=new Fake();
        AqaraClient.Snapshot data=success.client().queryAll(Collections.<String>emptySet(),BLINDS,Collections.singleton("Climate"));
        Map<String,Double> values=data.climate.get("Climate");
        require(Math.abs(values.get("temperature")-23.48)<.001 && Math.abs(values.get("humidity")-62.19)<.001
                && Math.abs(values.get("pressure")-979.7)<.001 && success.queries==1);
        require(success.writes.isEmpty());
        AqaraClient.GroupOutcome ok=success.client().moveGroup(BLINDS,AqaraClient.BlindCommand.UP,()->true);
        require(ok.completed==2 && ok.failure==null && success.writes.equals(Arrays.asList("lumi.bA","lumi.bA","lumi.bB","lumi.bB")));
        Fake fail=new Fake();fail.failA=true;
        AqaraClient.GroupOutcome blocked=fail.client().moveGroup(BLINDS,AqaraClient.BlindCommand.DOWN,()->true);
        require(blocked.completed==0 && blocked.failure!=null && fail.writes.equals(Collections.singletonList("lumi.bA")));
        fail.writes.clear();
        AqaraClient.GroupOutcome stop=fail.client().moveGroup(BLINDS,AqaraClient.BlindCommand.STOP,()->false);
        require(stop.completed==1 && stop.failure!=null && fail.writes.equals(Arrays.asList("lumi.bA","lumi.bB")));
        Fake cancelled=new Fake();
        AqaraClient.GroupOutcome interrupted=cancelled.client().moveGroup(BLINDS,AqaraClient.BlindCommand.UP,()->false);
        require(interrupted.cancelled&&interrupted.completed==0&&cancelled.writes.isEmpty());
        System.out.println("AqaraGroupClimateTest: "+checked+" synthetic checks passed.");
    }
}
