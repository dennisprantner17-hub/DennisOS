package de.dennis.dennisos;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
public final class AqaraTest {
  private static int checked;
  private static void require(boolean value){if(!value)throw new AssertionError("Check "+checked);checked++;}
  private interface Attempt{void run()throws Exception;}
  private static void rejects(Attempt a){boolean yes=false;try{a.run();}catch(Exception e){yes=true;}require(yes);}
  private static final long NOW=1700000000000L;
  private static final Set<String> NAMES=new HashSet<String>(Arrays.asList("Lamp A","Lamp B"));
  private static byte[] doc(long expires)throws Exception{
    JSONArray lights=new JSONArray()
      .put(new JSONObject().put("name","Lamp A").put("subjectId","lumi.synthetic").put("resourceId","4.1.85").put("onValue","1").put("offValue","0"))
      .put(new JSONObject().put("name","Lamp B").put("subjectId","lumi.synthetic").put("resourceId","4.2.85").put("writeResourceId","4.2.86"))
      .put(new JSONObject().put("name","Excluded").put("subjectId","lumi.other").put("resourceId","4.1.85"));
    return new JSONObject().put("version",1).put("appId","test").put("keyId","k.test")
      .put("appKey","test-secret").put("accessToken","access-test").put("refreshToken","refresh-test")
      .put("expiresAt",expires).put("lights",lights).toString().getBytes(StandardCharsets.UTF_8);
  }
  private static JSONObject success(Object result)throws Exception{return new JSONObject().put("code",0).put("result",result);}
  private static JSONObject row(String sub,String res,String val)throws Exception{
    return new JSONObject().put("subjectId",sub).put("resourceId",res).put("value",val);
  }
  private static class Fake implements AqaraClient.Transport {
    List<String> intents=new ArrayList<String>(); List<Object> bodies=new ArrayList<Object>();
    boolean expireQuery,expireWrite,duplicate,missing,failWrite;
    @Override public JSONObject post(AqaraConfig c,String intent,Object data,boolean includeToken)throws Exception{
      intents.add(intent);bodies.add(data);
      require(includeToken != AqaraClient.REFRESH.equals(intent));
      if(AqaraClient.REFRESH.equals(intent))
        return success(new JSONObject().put("accessToken","access-new").put("refreshToken","refresh-new").put("expiresIn","86400"));
      if(AqaraClient.WRITE.equals(intent)){
        if(failWrite)throw new java.io.IOException();
        if(expireWrite)return new JSONObject().put("code",2005);
        return success("");
      }
      if(expireQuery){expireQuery=false;return new JSONObject().put("code",2005);}
      JSONArray rows=new JSONArray().put(row("lumi.synthetic","4.1.85","1"))
        .put(row("lumi.other","4.1.85","1"));
      if(!missing)rows.put(row("lumi.synthetic","4.2.85","0"));
      if(duplicate)rows.put(row("lumi.synthetic","4.1.85","0"));
      return success(rows);
    }
  }
  public static void main(String[] args)throws Exception{
    byte[] plain=doc(NOW+900000),key=AqaraPairing.random(16),wrapped=AqaraPairing.encrypt(plain,key);
    require(!new String(wrapped,StandardCharsets.ISO_8859_1).contains("access-test"));
    require(Arrays.equals(AqaraPairing.decrypt(wrapped,key),plain));
    require(!Arrays.equals(wrapped,AqaraPairing.encrypt(plain,key)));
    require(Arrays.equals(key,AqaraPairing.key(AqaraPairing.hex(key).toUpperCase(Locale.ROOT))));
    rejects(()->AqaraPairing.decrypt(wrapped,AqaraPairing.random(16)));
    for(int pos:new int[]{0,6,25,wrapped.length-1}){
      byte[] bad=wrapped.clone();bad[pos]^=1;rejects(()->AqaraPairing.decrypt(bad,key));
    }
    rejects(()->AqaraPairing.key("bad"));
    AqaraConfig c=AqaraConfig.parse(plain);
    require(AqaraConfig.parse(c.serialize()).lights.size()==3);
    rejects(()->AqaraConfig.parse(new String(plain,StandardCharsets.UTF_8).replace("\"onValue\":\"1\"","\"onValue\":\"open\"").getBytes(StandardCharsets.UTF_8)));
    require(AqaraClient.sign("token-test","app-test","k.test","Nonce01","1700000000000","Key-Test").equals("8adfb5ac4be8c08a1033908e3996a6fd"));
    List<AqaraConfig> saved=new ArrayList<AqaraConfig>();
    Fake fake=new Fake();
    AqaraClient client=new AqaraClient(c,fake,saved::add,()->NOW);
    Map<String,AqaraClient.State> state=client.query(NAMES);
    require(state.get("Lamp A")==AqaraClient.State.ON && state.get("Lamp B")==AqaraClient.State.OFF && !state.containsKey("Excluded"));
    JSONArray request=((JSONObject)fake.bodies.get(0)).getJSONArray("resources");
    require(request.length()==1 && request.getJSONObject(0).getJSONArray("resourceIds").length()==2);
    require(!request.toString().contains("lumi.other"));
    client.write("Lamp B",true,NAMES);
    JSONArray write=(JSONArray)fake.bodies.get(1);
    require(write.length()==1 && write.getJSONObject(0).getJSONArray("resources").length()==1);
    JSONObject resource=write.getJSONObject(0).getJSONArray("resources").getJSONObject(0);
    require("4.2.86".equals(resource.getString("resourceId")) && "1".equals(resource.getString("value")));
    int count=fake.intents.size();
    rejects(()->client.write("Excluded",true,NAMES));rejects(()->client.write("unknown",false,NAMES));
    require(fake.intents.size()==count);
    fake.missing=true;fake.duplicate=true; state=client.query(NAMES);
    require(state.get("Lamp A")==AqaraClient.State.UNKNOWN && state.get("Lamp B")==AqaraClient.State.UNKNOWN);
    fake.duplicate=false;fake.missing=false;
    fake.expireQuery=true;count=fake.intents.size();client.query(NAMES);
    require(fake.intents.subList(count,fake.intents.size()).equals(Arrays.asList(AqaraClient.QUERY,AqaraClient.REFRESH,AqaraClient.QUERY)));
    require(saved.size()==1 && "access-new".equals(saved.get(0).accessToken) && saved.get(0).expiresAt==NOW+86400000L);
    fake.expireWrite=true;count=fake.intents.size();rejects(()->client.write("Lamp B",false,NAMES));
    require(fake.intents.subList(count,fake.intents.size()).equals(Arrays.asList(AqaraClient.WRITE,AqaraClient.REFRESH)));
    fake.expireWrite=false;fake.failWrite=true;count=fake.intents.size();rejects(()->client.write("Lamp A",false,NAMES));
    require(fake.intents.size()==count+1);
    fake=new Fake();
    new AqaraClient(AqaraConfig.parse(doc(NOW+1000)),fake,saved::add,()->NOW).query(NAMES);
    require(fake.intents.equals(Arrays.asList(AqaraClient.REFRESH,AqaraClient.QUERY)));
    require(fake.intents.stream().allMatch(s->Arrays.asList(AqaraClient.QUERY,AqaraClient.WRITE,AqaraClient.REFRESH).contains(s)));
    System.out.println("AqaraTest: "+checked+" synthetic checks passed, no actual device requests.");
  }
}
