package de.dennis.doomtolino;

/** Eight-way drag control and deterministic black/white E-Ink conversion. */
public final class TouchLogic {
 public static final int UP=1,DOWN=2,LEFT=4,RIGHT=8;
 private static final int[] BAYER={0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5};
 private TouchLogic(){}
 public static int direction(float x,float y){
  float m=Math.max(Math.abs(x),Math.abs(y));if(m<0.24f)return 0;
  int result=0;float cutoff=m*0.42f;
  if(Math.abs(x)>=cutoff)result|=x<0?LEFT:RIGHT;
  if(Math.abs(y)>=cutoff)result|=y<0?UP:DOWN;
  return result;
 }
 public static void monochrome(int[] in,int[] out,int width,boolean dither){
  for(int n=0;n<in.length;n++){
   int gray=in[n]&255;
   int t=dither?42+BAYER[((n/width)&3)*4+((n%width)&3)]*8:88;
   out[n]=gray>=t?0xffffffff:0xff000000;
  }
 }
}
