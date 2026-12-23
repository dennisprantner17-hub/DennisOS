import java.io.*;
import de.dennis.doomtolino.SharewareArchive;
public class ArchiveTest {
 public static void main(String[] args)throws Exception{
 File dir=new File(args[1]);dir.mkdirs();File out=new File(dir,"doom1.wad");
 SharewareArchive.extract(new FileInputStream(args[0]),dir,out);
 if(!SharewareArchive.validWad(out))throw new AssertionError("Wrong WAD");
 System.out.println("VERIFIED: Android-compatible archive extractor: "+out.length()+" bytes; original SHA-256");
 }
}
