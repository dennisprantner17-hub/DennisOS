package de.dennis.dennisos;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** Local CLI. Input/output must be stored outside the public repository. */
public final class AqaraPairingTool {
    public static void main(String[] args) {
        try {
            run(args);
        } catch(Exception e) {
            System.err.println("Pairing package creation failed. Check private file path and schema.");
            System.exit(1);
        }
    }

    private static void run(String[] args) throws Exception {
        if(args.length!=2)throw new IllegalArgumentException();
        byte[] plain=Files.readAllBytes(Paths.get(args[0])), key=AqaraPairing.random(16);
        try{
            AqaraConfig.parse(plain);
            if(new org.json.JSONObject(new String(plain,java.nio.charset.StandardCharsets.UTF_8)).has("plan"))
                AqaraBundle.parse(plain,null);
            byte[] envelope=AqaraPairing.encrypt(plain,key);
            Files.write(Paths.get(args[1]),envelope);
            String hex=AqaraPairing.hex(key);
            StringBuilder grouped=new StringBuilder();
            for(int i=0;i<hex.length();i+=4){if(i>0)grouped.append(' ');grouped.append(hex.substring(i,i+4));}
            System.out.println(grouped);
        }finally{Arrays.fill(plain,(byte)0);Arrays.fill(key,(byte)0);}
    }
}
