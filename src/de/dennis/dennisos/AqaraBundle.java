package de.dennis.dennisos;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONObject;

/** Validates the optional simultaneous plan and credentials before any private state is written. */
final class AqaraBundle {
    final AqaraConfig config;
    final byte[] planBytes;
    final FloorPlanData plan;
    final int quotaBaseline;
    final String quotaMonth;
    private AqaraBundle(AqaraConfig c,byte[] b,FloorPlanData p,int baseline,String month){
        config=c;planBytes=b;plan=p;quotaBaseline=baseline;quotaMonth=month;
    }
    static void validateMappings(AqaraConfig config,FloorPlanData plan)throws Exception{
        Set<String> typed=new HashSet<String>();
        for(FloorPlanData.Light l:plan.lights)typed.add(l.kind+"|"+l.name);
        for(AqaraConfig.Light l:config.lights)if(!typed.contains(l.kind+"|"+l.name))throw new IOException("Binary control not present on map.");
        for(AqaraConfig.Blind b:config.blinds)if(!typed.contains("blind|"+b.name))throw new IOException("Blind not present on map.");
        for(AqaraConfig.Sensor r:config.sensors)if(!typed.contains("sensor|"+r.name))throw new IOException("Sensor not present on map.");
    }
    static AqaraBundle parse(byte[] decrypted,FloorPlanData existing)throws Exception{
        AqaraConfig config=AqaraConfig.parse(decrypted);
        JSONObject root=new JSONObject(new String(decrypted,StandardCharsets.UTF_8));
        byte[] bytes=null;
        FloorPlanData plan=existing;
        if(root.has("plan")){
            JSONObject proposed=root.getJSONObject("plan");
            bytes=proposed.toString().getBytes(StandardCharsets.UTF_8);
            plan=FloorPlanData.parse(bytes);
        }
        if(plan==null)throw new IOException("No floor plan.");
        validateMappings(config,plan);
        int baseline=root.optInt("quotaUsedThisMonth",0);
        String month=root.optString("quotaMonth","");
        if(baseline<0 || baseline>AqaraQuota.MONTH_LIMIT || (!month.isEmpty()&&!month.matches("[0-9]{4}-(0[1-9]|1[0-2])")))
            throw new IOException("Invalid quota baseline.");
        return new AqaraBundle(config,bytes,plan,baseline,month);
    }
}
