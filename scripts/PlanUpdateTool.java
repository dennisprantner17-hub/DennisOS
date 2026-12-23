package de.dennis.dennisos;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
/** Local-only utility. Takes private inputs and emits only authenticated ciphertext. */
public final class PlanUpdateTool {
    public static void main(String[] args){
        byte[] account=null,old=null,next=null,plain=null;
        try{
            if(args.length<4||args.length>5)throw new IllegalArgumentException();
            account=Files.readAllBytes(Paths.get(args[0]));
            old=Files.readAllBytes(Paths.get(args[1]));
            next=Files.readAllBytes(Paths.get(args[2]));
            AqaraConfig config=AqaraConfig.parse(account);
            if(config.appKey.chars().distinct().count()<12)throw new IllegalArgumentException();
            plain=args.length==5?PlanUpdate.payload(old,next,config,Files.readAllBytes(Paths.get(args[4]))):PlanUpdate.payload(old,next,config);
            byte[] ciphertext=PlanUpdate.encrypt(plain,config.appKey);
            PlanUpdate.Update checked=PlanUpdate.updatedPlan(PlanUpdate.decrypt(ciphertext,config.appKey),FloorPlanData.parse(old),0);
            if(checked==null || !PlanUpdate.fingerprint(FloorPlanData.parse(checked.plan)).equals(PlanUpdate.fingerprint(FloorPlanData.parse(next))))
                throw new IllegalStateException();
            Files.write(Paths.get(args[3]),ciphertext);
            System.out.println("Authenticated plan-only payload created and verified.");
        }catch(Exception e){System.err.println("Private plan update generation failed.");System.exit(1);}
        finally{
            for(byte[] b:new byte[][]{account,old,next,plain})if(b!=null)Arrays.fill(b,(byte)0);
        }
    }
}
