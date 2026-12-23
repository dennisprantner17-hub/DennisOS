package de.dennis.dennisos;
public class BatteryTest {
 static int n=0;
 static void check(boolean value,String msg){if(!value)throw new AssertionError(msg);n++;}
 public static void main(String[] args){
  long w=1700000000000L,h=3600000;
  BatteryEstimator b=new BatteryEstimator();
  check(!b.observe(h,w,100,false,3).available(),"must learn first");
  check(!b.observe(h+15*60000,w+15*60000,99,false,3).available(),"insufficient time/drop");
  BatteryEstimator.Estimate a=b.observe(h+h/2,w+h/2,95,false,3);
  check(a.available()&&!a.historical&&Math.abs(a.rate-10)<.01,"5% in half hour = 10%/h");
  check(Math.abs(a.hours-9.5)<.01,"real current discharge projection");
  BatteryEstimator copy=new BatteryEstimator(b.encode());
  check(copy.observe(h+3*h/4,w+3*h/4,92,false,3).available(),"persists in same boot");
  check(!b.observe(2*h,w+h,96,true,3).available(),"charging must not show remaining runtime");
  check(b.observe(2*h+60000,w+h+60000,96,false,3).historical,"prior observation labeled");
  check(!b.observe(2*h+120000,w+h+120000,95,false,1).available(),"different brightness must relearn");
  BatteryEstimator slow=new BatteryEstimator();
  slow.observe(h,w,100,false,0);
  a=slow.observe(5*h,w+4*h,98,false,0);
  check(a.available()&&Math.abs(a.rate-.5)<.01,"slow E-Ink drain");
  check(a.duration().contains("T"),"multi-day formatting");
  check(!new BatteryEstimator().observe(h,w,-1,false,0).available(),"unknown percentage");
  System.out.println("PASS: "+n+" battery-estimate checks");
 }
}
