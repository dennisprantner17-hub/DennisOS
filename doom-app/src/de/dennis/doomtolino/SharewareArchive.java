package de.dennis.doomtolino;
import java.io.*;
import java.util.zip.*;
import java.security.*;
import java.util.Locale;

/** Original, unmodified id Software v1.9 shareware extraction, including
 * Android KitKat's limitation on self-extracting (MZ-prefixed) ZIP files.
 * GPL-2.0-or-later frontend; the original shareware terms apply to data. */
public final class SharewareArchive {
    public static final String WAD_SHA="1d7d43be501e67d927e415e0b8f3e29c3bf33075e859721816f652a526cac771";
    private static final String ARCHIVE_SHA="cacf0142b31ca1af00796b4a0339e07992ac5f21bc3f81e7532fe1b5e1b486e6";
    private static final int WAD_LEN=4196020;
    private static final int WAD_HEADER=175792;
    private SharewareArchive(){}
    private static String hash(File file)throws Exception{
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)sha.update(b,0,n);}
        StringBuilder h=new StringBuilder();for(byte v:sha.digest())h.append(String.format(Locale.US,"%02x",v&255));return h.toString();
    }
    public static boolean validWad(File file)throws Exception{return file.isFile()&&file.length()==WAD_LEN&&WAD_SHA.equals(hash(file));}
    static void copy(InputStream in,OutputStream out,long limit)throws IOException{
        byte[] b=new byte[32768];int n;long written=0;while((n=in.read(b))!=-1){written+=n;if(written>limit)throw new IOException("Archiv zu groß");out.write(b,0,n);}
    }
    static int u16(byte[] b,int at){return(b[at]&255)|((b[at+1]&255)<<8);}
    static long u32(byte[] b,int at){return ((long)u16(b,at))|((long)u16(b,at+2)<<16);}
    static void skipFully(InputStream in,long bytes)throws IOException{while(bytes>0){long n=in.skip(bytes);if(n==0){if(in.read()<0)throw new EOFException("Archiv unvollständig");n=1;}bytes-=n;}}
    public static void extract(InputStream source,File cache,File output)throws Exception{
        File archive=new File(cache,"doom19s.zip"),joined=new File(cache,"dooms19.parts"),tmp=new File(output.getParentFile(),"doom1.tmp");
        try{
            try(InputStream in=source;OutputStream out=new FileOutputStream(archive)){copy(in,out,2450688);}
            if(!ARCHIVE_SHA.equals(hash(archive)))throw new IOException("Prüfsumme Originalarchiv");
            // The outer ZIP is conventional. Stream the two DOS installer parts
            // in their original order, without executing the installer.
            int parts=0;
            try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)));OutputStream out=new FileOutputStream(joined)){
                ZipEntry e;while((e=in.getNextEntry())!=null){
                    if(e.getName().equals("DOOMS_19.1")&&parts==0){copy(in,out,1439232);parts++;}
                    else if(e.getName().equals("DOOMS_19.2")&&parts==1){copy(in,out,994588);parts++;}
                    in.closeEntry();
                }
            }
            if(parts!=2||joined.length()!=2433820)throw new IOException("Originalarchiv unvollständig");
            // The embedded archive begins with DOS executable code. KitKat's
            // ZipFile refuses that. The verified original WAD local ZIP header
            // is at a fixed offset; read its raw DEFLATE member instead.
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(joined)))){
                skipFully(in,WAD_HEADER);byte[] hdr=new byte[30];in.readFully(hdr);
                if(u32(hdr,0)!=0x04034b50L||u16(hdr,8)!=8||(u16(hdr,6)&9)!=0||u32(hdr,22)!=WAD_LEN)throw new IOException("Shareware-Header ungültig");
                int nameLen=u16(hdr,26),extraLen=u16(hdr,28);if(nameLen!=9)throw new IOException("Spieldateiname ungültig");
                byte[] name=new byte[nameLen];in.readFully(name);if(!"DOOM1.WAD".equals(new String(name,"US-ASCII")))throw new IOException("Spieldatei fehlt");
                skipFully(in,extraLen);long compressed=u32(hdr,18);if(compressed<1||compressed>2433820)throw new IOException("Komprimierte Spieldatei ungültig");
                byte[] raw=new byte[(int)compressed];in.readFully(raw);
                Inflater inflater=new Inflater(true);
                try(InflaterInputStream zin=new InflaterInputStream(new ByteArrayInputStream(raw),inflater,32768);OutputStream out=new FileOutputStream(tmp)){copy(zin,out,WAD_LEN);}finally{inflater.end();}
            }
            if(!validWad(tmp))throw new IOException("Prüfsumme Spieldatei");
            if(output.exists()&&!output.delete())throw new IOException("Alte Spieldatei konnte nicht ersetzt werden");
            if(!tmp.renameTo(output))throw new IOException("Spieldatei konnte nicht gespeichert werden");
        }finally{archive.delete();joined.delete();tmp.delete();}
    }
}
