package de.dennis.dennisos;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import org.json.*;
public final class AqaraBlindTest {
    private static int checked;
    private static void require(boolean value){if(!value)throw new AssertionError("Check "+checked);checked++;}
    private interface Attempt{void run()throws Exception;}
    private static void rejects(Attempt a){boolean yes=false;try{a.run();}catch(Exception e){yes=true;}require(yes);}
    private static final long NOW=1700000000000L;
    private static final Set<String> BLINDS=Collections.singleton("Blind A");
    private static AqaraConfig config()throws Exception{
        return AqaraConfig.parse(doc().toString().getBytes(StandardCharsets.UTF_8));
    }
    private static JSONObject doc()throws Exception{
        return new JSONObject().put("version",1).put("appId","test").put("keyId","k.test")
          .put("appKey","test-secret").put("accessToken","access-test").put("refreshToken","refresh-test")
          .put("expiresAt",NOW+86400000L)
          .put("lights",new JSONArray().put(new JSONObject().put("name","Light A").put("subjectId","lumi.synthetic2")
                   .put("resourceId","4.1.85").put("onValue","1").put("offValue","0")))
          .put("blinds",new JSONArray().put(new JSONObject().put("name","Blind A").put("subjectId","lumi.synthetic")
                   .put("upResourceId","4.2.85").put("downResourceId","4.1.85").put("interlockConfirmed",true)));
    }
    private static JSONObject success(Object result)throws Exception{return new JSONObject().put("code",0).put("result",result);}
    private static JSONObject row(String sub,String res,String val,long stamp)throws Exception{
        return new JSONObject().put("subjectId",sub).put("resourceId",res).put("value",val).put("timeStamp",stamp);
    }
    private static class Fake implements AqaraClient.Transport{
        List<String> intents=new ArrayList<String>(); List<JSONArray> writes=new ArrayList<JSONArray>();
        int up,down,queries,onAttempts; long upStamp=NOW-1000,downStamp=NOW-1000,clock=NOW;
        boolean missing,ignoreOff,staleChange,externalOnAfterDelay,failOn,expireOn,duplicate;
        boolean cancelled;
        long waited;
        @Override public JSONObject post(AqaraConfig c,String intent,Object data,boolean includeToken)throws Exception{
            intents.add(intent);
            require(includeToken != AqaraClient.REFRESH.equals(intent));
            if(AqaraClient.REFRESH.equals(intent))
                return success(new JSONObject().put("accessToken","access-new").put("refreshToken","refresh-new").put("expiresIn","86400"));
            if(AqaraClient.QUERY.equals(intent)){
                queries++;
                JSONArray requested=((JSONObject)data).getJSONArray("resources");
                JSONArray rows=new JSONArray();
                for(int i=0;i<requested.length();i++){
                    JSONObject r=requested.getJSONObject(i);
                    JSONArray ids=r.getJSONArray("resourceIds");
                    require(ids.length()>0);
                    for(int j=0;j<ids.length();j++){
                        String id=ids.getString(j),sub=r.getString("subjectId");
                        if(sub.equals("lumi.synthetic2"))rows.put(row(sub,id,"1",clock));
                        else if(id.equals("4.2.85"))rows.put(row(sub,id,Integer.toString(up),upStamp));
                        else if(!missing)rows.put(row(sub,id,Integer.toString(down),downStamp));
                    }
                }
                if(duplicate)rows.put(row("lumi.synthetic","4.2.85","1",upStamp));
                return success(rows);
            }
            JSONArray resources=((JSONArray)data).getJSONObject(0).getJSONArray("resources");
            require(((JSONArray)data).length()==1 && resources.length()<=2);
            require("lumi.synthetic".equals(((JSONArray)data).getJSONObject(0).getString("subjectId")));
            writes.add(resources);
            int ons=0;
            for(int i=0;i<resources.length();i++){
                JSONObject r=resources.getJSONObject(i);
                String id=r.getString("resourceId"); int value=Integer.parseInt(r.getString("value"));
                require(id.equals("4.2.85")||id.equals("4.1.85"));
                if(value==1){ons++;onAttempts++;require(resources.length()==1 && up==0 && down==0 && waited>=1200L);}
            }
            require(ons<=1);
            if(ons>0&&expireOn)return new JSONObject().put("code",2005);
            if(ons>0&&failOn)throw new IOException("Synthetic timeout.");
            if(!ignoreOff||ons>0)for(int i=0;i<resources.length();i++){
                JSONObject r=resources.getJSONObject(i);String id=r.getString("resourceId");int v=Integer.parseInt(r.getString("value"));
                if(id.equals("4.2.85")){if(up!=v&&!staleChange)upStamp=++clock;up=v;}
                else {if(down!=v&&!staleChange)downStamp=++clock;down=v;}
            }
            return success("");
        }
        void waitMs(long ms){waited+=ms;clock+=ms;if(externalOnAfterDelay){down=1;downStamp=++clock;}}
        AqaraClient client()throws Exception{return new AqaraClient(config(),this,c->{},()->clock,this::waitMs);}
        boolean permit(){return !cancelled;}
    }
    private static void assertOffWrite(JSONArray write)throws Exception{
        require(write.length()==2);
        Set<String> ids=new HashSet<String>();
        for(int i=0;i<write.length();i++){JSONObject r=write.getJSONObject(i);ids.add(r.getString("resourceId"));require("0".equals(r.getString("value")));}
        require(ids.equals(new HashSet<String>(Arrays.asList("4.1.85","4.2.85"))));
    }
    public static void main(String[] args)throws Exception{
        require(!AqaraClient.canStartBlind(true,true,true,AqaraClient.BlindState.BOTH_OFF));
        require(!AqaraClient.canStartBlind(true,false,false,AqaraClient.BlindState.BOTH_OFF));
        require(!AqaraClient.canStartBlind(true,false,true,AqaraClient.BlindState.UNKNOWN));
        require(!AqaraClient.canStartBlind(true,false,true,AqaraClient.BlindState.CONFLICT));
        require(!AqaraClient.canStartBlind(false,false,true,AqaraClient.BlindState.BOTH_OFF));
        require(AqaraClient.canStartBlind(true,false,true,AqaraClient.BlindState.BOTH_OFF));
        require(AqaraClient.canStartBlind(true,false,true,AqaraClient.BlindState.DOWN_RELAY));

        AqaraConfig c=config();require(c.blinds.size()==1 && c.blinds.get(0).interlockConfirmed);
        require(AqaraConfig.parse(c.serialize()).blinds.size()==1);
        JSONObject disabled=doc();disabled.getJSONArray("blinds").getJSONObject(0).put("interlockConfirmed",false);
        rejects(()->AqaraConfig.parse(disabled.toString().getBytes(StandardCharsets.UTF_8)));
        JSONObject same=doc();same.getJSONArray("blinds").getJSONObject(0).put("downResourceId","4.2.85");
        rejects(()->AqaraConfig.parse(same.toString().getBytes(StandardCharsets.UTF_8)));
        JSONObject overlap=doc();overlap.getJSONArray("lights").getJSONObject(0).put("subjectId","lumi.synthetic");
        rejects(()->AqaraConfig.parse(overlap.toString().getBytes(StandardCharsets.UTF_8)));
        Fake f=new Fake();f.down=1;
        AqaraClient client=f.client();
        AqaraClient.Snapshot snap=client.queryAll(Collections.singleton("Light A"),BLINDS);
        require(snap.lights.get("Light A")==AqaraClient.State.ON && snap.blinds.get("Blind A")==AqaraClient.BlindState.DOWN_RELAY);
        f.intents.clear();
        client.moveBlind("Blind A",AqaraClient.BlindCommand.UP,BLINDS,f::permit);
        require(f.intents.equals(Arrays.asList(AqaraClient.QUERY,AqaraClient.WRITE,AqaraClient.QUERY,AqaraClient.QUERY,AqaraClient.WRITE)));
        require(f.up==1 && f.down==0 && f.waited>=1200L && f.onAttempts==1);
        assertOffWrite(f.writes.get(0));
        require(f.writes.get(1).length()==1 && f.writes.get(1).getJSONObject(0).getString("resourceId").equals("4.2.85"));
        // Already active requested direction: fresh status only, no command.
        int writes=f.writes.size();
        client.moveBlind("Blind A",AqaraClient.BlindCommand.UP,BLINDS,f::permit);require(f.writes.size()==writes);
        final Fake missing=new Fake();missing.missing=true;
        rejects(()->missing.client().moveBlind("Blind A",AqaraClient.BlindCommand.UP,BLINDS,missing::permit));
        require(missing.writes.isEmpty());
        missing.client().moveBlind("Blind A",AqaraClient.BlindCommand.STOP,BLINDS,()->false);
        assertOffWrite(missing.writes.get(0));require(missing.onAttempts==0);
        final Fake conflict=new Fake();conflict.up=1;conflict.down=1;
        rejects(()->conflict.client().moveBlind("Blind A",AqaraClient.BlindCommand.UP,BLINDS,conflict::permit));
        require(conflict.writes.isEmpty());conflict.client().moveBlind("Blind A",AqaraClient.BlindCommand.STOP,BLINDS,()->false);
        require(conflict.up==0&&conflict.down==0);
        final Fake failedStop=new Fake();failedStop.down=1;failedStop.ignoreOff=true;
        rejects(()->failedStop.client().moveBlind("Blind A",AqaraClient.BlindCommand.UP,BLINDS,failedStop::permit));
        require(failedStop.onAttempts==0);
        final Fake stale=new Fake();stale.down=1;stale.staleChange=true;
        rejects(()->stale.client().moveBlind("Blind A",AqaraClient.BlindCommand.UP,BLINDS,stale::permit));require(stale.onAttempts==0);
        final Fake external=new Fake();external.externalOnAfterDelay=true;
        rejects(()->external.client().moveBlind("Blind A",AqaraClient.BlindCommand.UP,BLINDS,external::permit));require(external.onAttempts==0);
        final Fake cancelled=new Fake();
        AqaraClient cancelClient=new AqaraClient(config(),cancelled,x->{},()->cancelled.clock,ms->{cancelled.waitMs(ms);cancelled.cancelled=true;});
        rejects(()->cancelClient.moveBlind("Blind A",AqaraClient.BlindCommand.DOWN,BLINDS,cancelled::permit));require(cancelled.onAttempts==0);
        final Fake unknown=new Fake();unknown.duplicate=true;
        rejects(()->unknown.client().moveBlind("Blind A",AqaraClient.BlindCommand.UP,BLINDS,unknown::permit));require(unknown.writes.isEmpty());
        final Fake timeout=new Fake();timeout.failOn=true;
        rejects(()->timeout.client().moveBlind("Blind A",AqaraClient.BlindCommand.DOWN,BLINDS,timeout::permit));require(timeout.onAttempts==1);
        final Fake expired=new Fake();expired.expireOn=true;
        rejects(()->expired.client().moveBlind("Blind A",AqaraClient.BlindCommand.DOWN,BLINDS,expired::permit));require(expired.onAttempts==1);
        final Fake denied=new Fake();
        rejects(()->denied.client().moveBlind("Blind A",AqaraClient.BlindCommand.UP,Collections.<String>emptySet(),denied::permit));require(denied.intents.isEmpty());
        rejects(()->denied.client().moveBlind("Blind A",null,BLINDS,denied::permit));require(denied.intents.isEmpty());
        System.out.println("AqaraBlindTest: "+checked+" synthetic checks passed. No real device requests.");
    }
}
