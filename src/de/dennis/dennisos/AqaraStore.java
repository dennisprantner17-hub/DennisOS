package de.dennis.dennisos;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** App-private only; application backup and ordinary debugging are disabled.
 * Combined plan + account are written as one atomic state, so neither half can be committed alone.
 * Legacy separate files from earlier DennisOS versions are supported until combined import.
 */
final class AqaraStore {
    private final AtomicFile legacyConfig,legacyPlan,stateFile;
    AqaraStore(Context context){
        File dir=context.getFilesDir();
        legacyConfig=new AtomicFile(new File(dir,"aqara-lights-private.json"));
        legacyPlan=new AtomicFile(new File(dir,"home-floorplan.dplan"));
        stateFile=new AtomicFile(new File(dir,"home-private-state.json"));
    }

    private byte[] read(AtomicFile file)throws IOException{
        try(FileInputStream in=file.openRead()){return FloorPlanData.read(in);}
    }

    private JSONObject readState()throws Exception{
        try{
            JSONObject state=new JSONObject(new String(read(stateFile),StandardCharsets.UTF_8));
            if(state.getInt("version")!=1)throw new IOException("Unsupported state.");
            return state;
        }catch(FileNotFoundException absent){return null;}
    }

    private static byte[] encode(JSONObject value){return value.toString().getBytes(StandardCharsets.UTF_8);}

    private void write(AtomicFile file,byte[] bytes)throws IOException{
        FileOutputStream out=file.startWrite();
        try{out.write(bytes);file.finishWrite(out);}
        catch(IOException e){file.failWrite(out);throw e;}
    }

    AqaraConfig load()throws Exception{
        synchronized(AqaraStore.class){
            JSONObject state=readState();
            byte[] data=state==null?read(legacyConfig):encode(state.getJSONObject("aqara"));
            try{return AqaraConfig.parse(data);}
            finally{java.util.Arrays.fill(data,(byte)0);}
        }
    }

    byte[] loadPlan()throws Exception{
        synchronized(AqaraStore.class){
            JSONObject state=readState();
            return state==null?read(legacyPlan):encode(state.getJSONObject("plan"));
        }
    }

    void save(AqaraConfig config)throws Exception{
        byte[] bytes=config.serialize();
        try{
            synchronized(AqaraStore.class){
                JSONObject state=readState();
                if(state==null)write(legacyConfig,bytes);
                else write(stateFile,encode(state.put("aqara",new JSONObject(new String(bytes,StandardCharsets.UTF_8)))));
            }
        }finally{java.util.Arrays.fill(bytes,(byte)0);}
    }

    void savePlan(byte[] plan)throws Exception{
        synchronized(AqaraStore.class){
            JSONObject state=readState();
            if(state==null)write(legacyPlan,plan);
            else write(stateFile,encode(state.put("plan",new JSONObject(new String(plan,StandardCharsets.UTF_8)))));
        }
    }

    void saveCombined(AqaraConfig config,byte[] plan)throws Exception{
        byte[] bytes=config.serialize(), combined=null;
        try{
            JSONObject state=new JSONObject().put("version",1)
                    .put("plan",new JSONObject(new String(plan,StandardCharsets.UTF_8)))
                    .put("aqara",new JSONObject(new String(bytes,StandardCharsets.UTF_8)));
            combined=encode(state);
            synchronized(AqaraStore.class){
                write(stateFile,combined);
                // Only after the new atomic state is durable; remove redundant legacy copies.
                legacyConfig.delete();legacyPlan.delete();
            }
        }finally{
            java.util.Arrays.fill(bytes,(byte)0);
            if(combined!=null)java.util.Arrays.fill(combined,(byte)0);
        }
    }

    void clear()throws Exception{
        synchronized(AqaraStore.class){
            JSONObject state=readState();
            if(state!=null){
                state.remove("aqara");
                write(stateFile,encode(state));
            }
            legacyConfig.delete();
        }
    }
}
