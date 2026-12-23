package de.dennis.dennisos;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;
import org.json.JSONArray;

/** Authenticated private plan-only OTA. No account keys, credentials or plaintext geometry in the APK. */
final class PlanUpdate {
    static final int CODE=91;
    static final int LIMIT=2*1024*1024;
    private static final byte[] MAGIC="DPU1".getBytes(StandardCharsets.US_ASCII);
    private static void string(MessageDigest digest,String value){
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());digest.update(bytes);
    }
    static String fingerprint(FloorPlanData data)throws Exception{
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        string(sha,"DennisOS plan semantic fingerprint v1");string(sha,data.title);string(sha,data.image);
        sha.update(ByteBuffer.allocate(4).putInt(data.lights.size()).array());
        for(FloorPlanData.Light l:data.lights){
            string(sha,l.name);string(sha,l.kind);
            sha.update(ByteBuffer.allocate(16).putLong(Double.doubleToLongBits(l.x)).putLong(Double.doubleToLongBits(l.y)).array());
        }
        return AqaraPairing.hex(sha.digest());
    }

    private static Map<String,Integer> markerCounts(FloorPlanData data){
        Map<String,Integer> m=new HashMap<String,Integer>();
        for(FloorPlanData.Light l:data.lights){
            String key=l.kind+"|"+l.name;
            Integer previous=m.get(key);m.put(key,previous==null?1:previous+1);
        }
        return m;
    }
    private static boolean existingMarkersUnchanged(FloorPlanData old,FloorPlanData next){
        Map<String,Integer> before=markerCounts(old),after=markerCounts(next);
        for(Map.Entry<String,Integer> e:before.entrySet())if(!e.getValue().equals(after.get(e.getKey())))return false;
        for(String key:after.keySet())if(!before.containsKey(key)&&!key.startsWith("fan|")&&!key.startsWith("sensor|")&&!key.startsWith("light|"))return false;
        return true;
    }

    static byte[] payload(byte[] oldPlan,byte[] newPlan,AqaraConfig newConfig,byte[]... otherPlans)throws Exception{
        FloorPlanData old=FloorPlanData.parse(oldPlan),next=FloorPlanData.parse(newPlan);
        if(!existingMarkersUnchanged(old,next))throw new IOException("Existing marker set changed.");
        AqaraBundle.validateMappings(newConfig,next);
        JSONArray fingerprints=new JSONArray().put(fingerprint(old));
        for(byte[] bytes:otherPlans){FloorPlanData prior=FloorPlanData.parse(bytes);if(!existingMarkersUnchanged(prior,next))throw new IOException("Existing marker set changed.");fingerprints.put(fingerprint(prior));}
        return new JSONObject().put("version",1).put("updateCode",CODE)
                .put("fromFingerprints",fingerprints)
                .put("plan",new JSONObject(new String(newPlan,StandardCharsets.UTF_8)))
                .put("mapping",newConfig.mapping())
                .toString().getBytes(StandardCharsets.UTF_8);
    }

    static final class Update {
        final byte[] plan;
        final JSONObject mapping;
        Update(byte[] plan,JSONObject mapping){this.plan=plan;this.mapping=mapping;}
    }

    static Update updatedPlan(byte[] plain,FloorPlanData current,int appliedCode)throws Exception{
        if(appliedCode>=CODE)return null;
        JSONObject doc=new JSONObject(new String(plain,StandardCharsets.UTF_8));
        if(doc.getInt("version")!=1 || doc.getInt("updateCode")!=CODE
                )return null;
        String actual=fingerprint(current);boolean matches=false;JSONArray allowed=doc.getJSONArray("fromFingerprints");
        for(int i=0;i<allowed.length();i++)if(actual.equals(allowed.getString(i)))matches=true;
        if(!matches)return null;
        byte[] plan=doc.getJSONObject("plan").toString().getBytes(StandardCharsets.UTF_8);
        FloorPlanData next=FloorPlanData.parse(plan);
        if(!existingMarkersUnchanged(current,next))throw new IOException("Existing marker set changed.");
        return new Update(plan,doc.getJSONObject("mapping"));
    }

    private static byte[] hmac(byte[] key,byte[] input)throws Exception{
        Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key,"HmacSHA256"));return mac.doFinal(input);
    }

    private static byte[] derive(String appKey,String label)throws Exception{
        if(appKey==null || appKey.length()<24)throw new IOException("Insufficient pairing key.");
        byte[] secret=appKey.getBytes(StandardCharsets.UTF_8);
        try{return hmac(secret,("DennisOS private plan OTA v1 "+label).getBytes(StandardCharsets.US_ASCII));}
        finally{Arrays.fill(secret,(byte)0);}
    }

    static byte[] encrypt(byte[] plain,String key)throws Exception{
        if(plain.length==0 || plain.length>LIMIT-128)throw new IOException("Plan update too large.");
        byte[] iv=AqaraPairing.random(16),enc=derive(key,"encryption"),auth=derive(key,"authentication");
        try{
            Cipher c=Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(enc,"AES"),new IvParameterSpec(iv));
            byte[] ciphertext=c.doFinal(plain);
            byte[] prefix=new byte[20+ciphertext.length];
            System.arraycopy(MAGIC,0,prefix,0,4);System.arraycopy(iv,0,prefix,4,16);
            System.arraycopy(ciphertext,0,prefix,20,ciphertext.length);
            byte[] output=Arrays.copyOf(prefix,prefix.length+32);
            System.arraycopy(hmac(auth,prefix),0,output,prefix.length,32);
            return output;
        }finally{Arrays.fill(enc,(byte)0);Arrays.fill(auth,(byte)0);}
    }

    static byte[] decrypt(byte[] data,String key)throws Exception{
        if(data.length<68 || data.length>LIMIT || (data.length-52)%16!=0
                || !Arrays.equals(MAGIC,Arrays.copyOfRange(data,0,4)))throw new IOException("Invalid envelope.");
        byte[] enc=derive(key,"encryption"),auth=derive(key,"authentication");
        try{
            int end=data.length-32;
            if(!MessageDigest.isEqual(hmac(auth,Arrays.copyOf(data,end)),Arrays.copyOfRange(data,end,data.length)))
                throw new IOException("Unauthenticated plan update.");
            Cipher c=Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(enc,"AES"),new IvParameterSpec(data,4,16));
            return c.doFinal(data,20,end-20);
        }finally{Arrays.fill(enc,(byte)0);Arrays.fill(auth,(byte)0);}
    }
}
