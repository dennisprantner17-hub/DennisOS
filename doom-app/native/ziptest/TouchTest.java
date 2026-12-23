import de.dennis.doomtolino.TouchLogic;
public class TouchTest {
 static void check(int a,int b){if(a!=b)throw new AssertionError(a+" != "+b);}
 public static void main(String[] args){
  check(TouchLogic.direction(0,0),0);check(TouchLogic.direction(.1f,.12f),0);
  check(TouchLogic.direction(0,-1),1);check(TouchLogic.direction(0,1),2);check(TouchLogic.direction(-1,0),4);check(TouchLogic.direction(1,0),8);
  check(TouchLogic.direction(-1,-1),5);check(TouchLogic.direction(1,-1),9);check(TouchLogic.direction(-1,1),6);check(TouchLogic.direction(1,1),10);
  int[] a={0xff000000,0xffffffff,0xff444444,0xffcccccc},b=new int[4];TouchLogic.monochrome(a,b,4,true);
  check(b[0],0xff000000);check(b[1],0xffffffff);for(int x:b)if(x!=0xff000000&&x!=0xffffffff)throw new AssertionError();
  System.out.println("Verified: eight-way direction, dead zone, monochrome output.");
 }
}
