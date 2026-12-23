package de.dennis.dennisos;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/** App-private only; application backup is disabled. Never writes to shared storage or logs. */
final class AqaraStore {
    private final AtomicFile file;
    AqaraStore(Context context){file=new AtomicFile(new File(context.getFilesDir(),"aqara-lights-private.json"));}
    AqaraConfig load()throws Exception{
        synchronized(AqaraStore.class){
            try(FileInputStream in=file.openRead()){return AqaraConfig.parse(FloorPlanData.read(in));}
        }
    }
    void save(AqaraConfig config)throws Exception{
        byte[] bytes=config.serialize();
        try{
            synchronized(AqaraStore.class){
                FileOutputStream out=file.startWrite();
                try{out.write(bytes);file.finishWrite(out);}
                catch(IOException e){file.failWrite(out);throw e;}
            }
        }finally{java.util.Arrays.fill(bytes,(byte)0);}
    }
    void clear(){synchronized(AqaraStore.class){file.delete();}}
}
