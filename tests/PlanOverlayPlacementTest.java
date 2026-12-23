package de.dennis.dennisos;
import java.nio.charset.StandardCharsets;
import org.json.*;
public final class PlanOverlayPlacementTest{
 private static int checked;
 private static void require(boolean v){if(!v)throw new AssertionError("Check "+checked);checked++;}
 private static JSONObject marker(String name,double x,double y)throws Exception{return new JSONObject().put("name",name).put("x",x).put("y",y);}
 private static FloorPlanData sample(boolean kitchen)throws Exception{
  return FloorPlanData.parse(new JSONObject().put("version",1).put("title","Synthetic").put("image","dGVzdA==")
    .put("lights",new JSONArray().put(marker(kitchen?"Küche – Licht":"Bad – Licht",.25,.4)).put(marker("Küche – Insel",.35,.45))).toString().getBytes(StandardCharsets.UTF_8));
 }
 public static void main(String[] args)throws Exception{
  FloorPlanData data=sample(true);
  PlanOverlayPlacement.Point point=PlanOverlayPlacement.kitchen(data,1000,800,130,54,23,(l,t,r,b)->true);
  require(point!=null);require(point.x>.18&&point.x<.42&&point.y>.3&&point.y<.56);
  for(FloorPlanData.Light light:data.lights)require(Math.abs(light.x-point.x)*1000>=65+26||Math.abs(light.y-point.y)*800>=27+26);
  require(PlanOverlayPlacement.kitchen(data,1000,800,130,54,23,(l,t,r,b)->false)==null);
  require(PlanOverlayPlacement.kitchen(data,0,800,130,54,23,(l,t,r,b)->true)==null);
  require(PlanOverlayPlacement.kitchen(data,1000,800,1000,800,23,(l,t,r,b)->true)==null);
  System.out.println("PlanOverlayPlacementTest: "+checked+" synthetic checks passed.");
 }
}
