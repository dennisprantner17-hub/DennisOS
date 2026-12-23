package de.dennis.dennisos;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
public final class PlanUpdateTest {
    private static int checked;
    private static void require(boolean value){if(!value)throw new AssertionError("Check "+checked);checked++;}
    private interface Attempt{void run()throws Exception;}
    private static void rejects(Attempt a){boolean yes=false;try{a.run();}catch(Exception e){yes=true;}require(yes);}
    private static byte[] encode(JSONObject p){return p.toString().getBytes(StandardCharsets.UTF_8);}
    private static JSONObject marker(String name,String kind,double x,double y)throws Exception{
        return new JSONObject().put("name",name).put("kind",kind).put("x",x).put("y",y);
    }
    private static JSONObject plan(boolean latest)throws Exception{
        JSONArray marks=new JSONArray().put(marker("Lamp","light",latest?.2:.1,.25))
                .put(marker("Blind","blind",.4,.5));
        if(latest)marks.put(marker("Fan","fan",.6,.7)).put(marker("Climate","sensor",.8,.85));
        return new JSONObject().put("version",1).put("title","Synthetic").put("image",latest?"dGVzdDI=":"dGVzdA==").put("lights",marks);
    }
    private static final String KEY="synthetic-key-for-plan-OTA-123456";
    private static JSONObject config(boolean latest)throws Exception{
        JSONArray lights=new JSONArray().put(new JSONObject().put("name","Lamp").put("subjectId","lumi.testlight")
                          .put("resourceId","4.1.85").put("kind","light"));
        if(latest)lights.put(new JSONObject().put("name","Fan").put("subjectId","lumi.testfan").put("resourceId","4.2.85").put("kind","fan"));
        JSONArray sensors=new JSONArray();
        if(latest)sensors.put(new JSONObject().put("name","Climate").put("subjectId","lumi.testsensor")
                .put("resourceId","0.1.85").put("kind","temperature").put("unit","°C").put("scale",.01));
        return new JSONObject().put("version",1).put("appId","test").put("keyId","k.test")
                .put("appKey",KEY).put("accessToken","access-test").put("refreshToken","refresh-test")
                .put("expiresAt",1700000000000L).put("lights",lights)
                .put("blinds",new JSONArray().put(new JSONObject().put("name","Blind").put("subjectId","lumi.testblind")
                        .put("upResourceId","4.2.85").put("downResourceId","4.1.85").put("interlockConfirmed",true)))
                .put("sensors",sensors);
    }
    public static void main(String[] args)throws Exception{
        byte[] old=encode(plan(false)),next=encode(plan(true));
        AqaraConfig oldConfig=AqaraConfig.parse(encode(config(false)));
        AqaraConfig newConfig=AqaraConfig.parse(encode(config(true)));
        byte[] payload=PlanUpdate.payload(old,next,newConfig);
        String p=new String(payload,StandardCharsets.UTF_8);
        require(!p.contains("accessToken")&&!p.contains("refreshToken")&&!p.contains("appKey")&&!p.contains(KEY));
        byte[] encrypted=PlanUpdate.encrypt(payload,KEY);
        require(!new String(encrypted,StandardCharsets.ISO_8859_1).contains("lumi.test"));
        require(!Arrays.equals(encrypted,PlanUpdate.encrypt(payload,KEY)));
        PlanUpdate.Update update=PlanUpdate.updatedPlan(PlanUpdate.decrypt(encrypted,KEY),FloorPlanData.parse(old),0);
        require(update!=null && FloorPlanData.parse(update.plan).lights.size()==4);
        AqaraConfig merged=oldConfig.withMapping(update.mapping);
        require(merged.lights.size()==2 && merged.sensors.size()==1 && merged.blinds.size()==1);
        require(merged.accessToken.equals(oldConfig.accessToken)&&merged.refreshToken.equals(oldConfig.refreshToken)&&merged.expiresAt==oldConfig.expiresAt);
        require(PlanUpdate.updatedPlan(payload,FloorPlanData.parse(old),PlanUpdate.CODE)==null);
        require(PlanUpdate.updatedPlan(payload,FloorPlanData.parse(next),0)==null);
        rejects(()->PlanUpdate.decrypt(encrypted,"different-key-that-is-long-enough"));
        for(int i:new int[]{0,5,21,encrypted.length-1}){
            byte[] tampered=encrypted.clone();tampered[i]^=7;rejects(()->PlanUpdate.decrypt(tampered,KEY));
        }
        JSONObject wrong=update.mapping;
        wrong.getJSONArray("lights").getJSONObject(0).put("resourceId","4.2.85");
        rejects(()->oldConfig.withMapping(wrong));
        JSONObject badPlan=plan(true);badPlan.getJSONArray("lights").getJSONObject(0).put("name","Other lamp");
        rejects(()->PlanUpdate.payload(old,encode(badPlan),newConfig));
        System.out.println("PlanUpdateTest: "+checked+" synthetic checks passed.");
    }
}
