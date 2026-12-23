package de.dennis.dennisos;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
public final class AqaraBundleQuotaTest {
    private static int checked;
    private static void require(boolean value){if(!value)throw new AssertionError("Check "+checked);checked++;}
    private interface Attempt{void run()throws Exception;}
    private static void rejects(Attempt a){boolean yes=false;try{a.run();}catch(Exception e){yes=true;}require(yes);}
    private static byte[] encode(JSONObject p){return p.toString().getBytes(StandardCharsets.UTF_8);}
    private static JSONObject marker(String name,String kind,double x,double y)throws Exception{
        return new JSONObject().put("name",name).put("kind",kind).put("x",x).put("y",y);
    }
    private static JSONObject plan()throws Exception{
        return new JSONObject().put("version",1).put("title","Synthetic").put("image","dGVzdA==")
            .put("lights",new JSONArray().put(marker("Lamp","light",.1,.2))
              .put(marker("Lamp","light",.3,.4)).put(marker("Blind","blind",.5,.6)));
    }
    private static JSONObject root()throws Exception{
        return new JSONObject().put("version",1).put("appId","test").put("keyId","k.test")
          .put("appKey","test-secret").put("accessToken","access-test").put("refreshToken","refresh-test")
          .put("expiresAt",1700000000000L)
          .put("lights",new JSONArray().put(new JSONObject().put("name","Lamp").put("subjectId","lumi.synthetic2").put("resourceId","4.1.85")))
          .put("blinds",new JSONArray().put(new JSONObject().put("name","Blind").put("subjectId","lumi.synthetic")
                   .put("upResourceId","4.2.85").put("downResourceId","4.1.85").put("interlockConfirmed",true)))
          .put("quotaUsedThisMonth",30).put("quotaMonth","2026-12");
    }
    private static long utc(int year,int month,int day,int hour,int minute){
        Calendar c=Calendar.getInstance(TimeZone.getTimeZone("UTC"));c.clear();c.set(year,month-1,day,hour,minute);return c.getTimeInMillis();
    }
    public static void main(String[] args)throws Exception{
        JSONObject packageDoc=root().put("plan",plan());
        byte[] plain=encode(packageDoc),key=AqaraPairing.random(16);
        AqaraBundle combined=AqaraBundle.parse(AqaraPairing.decrypt(AqaraPairing.encrypt(plain,key),key),null);
        require(combined.planBytes!=null && combined.plan.lights.size()==3 && combined.plan.lights.get(2).isBlind());
        require(combined.config.lights.size()==1 && combined.config.blinds.size()==1 && combined.quotaBaseline==30);
        require("2026-12".equals(combined.quotaMonth));
        AqaraBundle legacy=AqaraBundle.parse(encode(root()),combined.plan);
        require(legacy.planBytes==null && legacy.config.blinds.size()==1);
        rejects(()->AqaraBundle.parse(encode(root()),null));
        JSONObject wrong=plan();wrong.getJSONArray("lights").getJSONObject(2).put("kind","light");
        rejects(()->AqaraBundle.parse(encode(root().put("plan",wrong)),null));
        JSONObject ambiguous=plan();ambiguous.getJSONArray("lights").getJSONObject(2).put("name","Lamp");
        rejects(()->FloorPlanData.parse(encode(ambiguous)));
        rejects(()->AqaraBundle.parse(encode(root().put("plan",plan()).put("quotaUsedThisMonth",-1)),null));
        require("2026-12".equals(AqaraQuota.month(utc(2026,12,31,22,59))));
        require("2027-01".equals(AqaraQuota.month(utc(2026,12,31,23,0))));
        require("2027-07".equals(AqaraQuota.month(utc(2027,6,30,22,0))));
        require(AqaraQuota.used("2026-12",30,"2027-01")==0);
        require(AqaraQuota.used("2026-12",30,"2026-12")==30);
        require(AqaraQuota.seeded(200,30)==200 && AqaraQuota.seeded(0,30)==30);
        require(AqaraQuota.remaining(AqaraQuota.increment(30))==99969);
        require(AqaraQuota.remaining(100001)==0);
        // A combined plan may exceed the original 64-KiB config-only envelope.
        byte[] large=new byte[200000];Arrays.fill(large,(byte)7);
        require(Arrays.equals(large,AqaraPairing.decrypt(AqaraPairing.encrypt(large,key),key)));
        System.out.println("AqaraBundleQuotaTest: "+checked+" synthetic checks passed.");
    }
}
