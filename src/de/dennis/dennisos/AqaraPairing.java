package de.dennis.dennisos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** One-time pairing envelope: authenticate before decryption; no credentials on LAN in plaintext. */
final class AqaraPairing {
    private static final byte[] MAGIC = "DAQ1".getBytes(StandardCharsets.US_ASCII);
    static final int MAX_BYTES = 512 * 1024;
    private static final SecureRandom RANDOM = new SecureRandom();

    static byte[] random(int size) { byte[] b=new byte[size]; RANDOM.nextBytes(b); return b; }

    static String hex(byte[] bytes) {
        final char[] chars="0123456789abcdef".toCharArray();
        char[] out=new char[bytes.length*2];
        for(int i=0;i<bytes.length;i++){int b=bytes[i]&255;out[i*2]=chars[b>>>4];out[i*2+1]=chars[b&15];}
        return new String(out);
    }

    static byte[] key(String input) throws IOException {
        String s=input.replaceAll("[\\s-]","");
        if(!s.matches("[0-9a-fA-F]{32}")) throw new IOException("Ungültiger Kopplungscode.");
        byte[] key=new byte[16];
        for(int i=0;i<key.length;i++)key[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16);
        return key;
    }

    private static byte[] hmac(byte[] key,byte[] input) throws Exception {
        Mac mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key,"HmacSHA256"));
        return mac.doFinal(input);
    }

    private static byte[] derive(byte[] key,String context) throws Exception {
        return hmac(key,("DennisOS Aqara "+context+" v1").getBytes(StandardCharsets.US_ASCII));
    }

    static byte[] encrypt(byte[] plain,byte[] key) throws Exception {
        if(key.length!=16 || plain.length==0 || plain.length>MAX_BYTES-128)
            throw new IOException("Ungültige Kopplungsdaten.");
        byte[] iv=random(16), enc=derive(key,"encryption"), auth=derive(key,"authentication");
        try {
            Cipher c=Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(enc,"AES"),new IvParameterSpec(iv));
            byte[] encrypted=c.doFinal(plain);
            byte[] prefix=new byte[MAGIC.length+iv.length+encrypted.length];
            System.arraycopy(MAGIC,0,prefix,0,MAGIC.length);
            System.arraycopy(iv,0,prefix,4,16);
            System.arraycopy(encrypted,0,prefix,20,encrypted.length);
            byte[] mac=hmac(auth,prefix);
            byte[] envelope=Arrays.copyOf(prefix,prefix.length+mac.length);
            System.arraycopy(mac,0,envelope,prefix.length,mac.length);
            return envelope;
        } finally {Arrays.fill(enc,(byte)0);Arrays.fill(auth,(byte)0);}
    }

    static byte[] decrypt(byte[] data,byte[] key) throws Exception {
        if(key.length!=16 || data.length<68 || data.length>MAX_BYTES
                || (data.length-52)%16!=0
                || !Arrays.equals(MAGIC,Arrays.copyOfRange(data,0,4)))
            throw new IOException("Ungültiges Kopplungspaket.");
        byte[] enc=derive(key,"encryption"),auth=derive(key,"authentication");
        try {
            int end=data.length-32;
            byte[] prefix=Arrays.copyOf(data,end);
            if(!MessageDigest.isEqual(hmac(auth,prefix),Arrays.copyOfRange(data,end,data.length)))
                throw new IOException("Kopplungscode oder Paket ungültig.");
            Cipher c=Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(enc,"AES"),
                    new IvParameterSpec(data,4,16));
            return c.doFinal(data,20,end-20);
        } finally {Arrays.fill(enc,(byte)0);Arrays.fill(auth,(byte)0);}
    }
}
