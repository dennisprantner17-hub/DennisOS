import java.io.*;import java.util.zip.*;import java.security.*;
public class ArchiveTest {
 public static void main(String[] args)throws Exception{
 File joined=File.createTempFile("doomjoin",".zip");try{
 try(ZipFile z=new ZipFile(args[0]);OutputStream o=new FileOutputStream(joined)){for(String n:new String[]{"DOOMS_19.1","DOOMS_19.2"})try(InputStream i=z.getInputStream(z.getEntry(n))){i.transferTo(o);}}
 try(ZipFile z=new ZipFile(joined);InputStream i=z.getInputStream(z.getEntry("DOOM1.WAD"))){byte[] b=i.readAllBytes();StringBuilder h=new StringBuilder();for(byte v:MessageDigest.getInstance("SHA-256").digest(b))h.append(String.format("%02x",v&255));if(b.length!=4196020||!h.toString().equals("1d7d43be501e67d927e415e0b8f3e29c3bf33075e859721816f652a526cac771"))throw new AssertionError(h);System.out.println("Original shareware ZIP extraction verified: "+b.length+" bytes "+h);}
 }finally{joined.delete();}
 }
}
