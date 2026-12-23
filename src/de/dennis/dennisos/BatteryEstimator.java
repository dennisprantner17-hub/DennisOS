package de.dennis.dennisos;
import java.util.ArrayList;
import java.util.Locale;

/** Empirical discharge estimator: no nominal capacity, no invented precision.
 * Samples use monotonic elapsed realtime, reset on charge, boot, gauge jump or
 * major frontlight change. A prior rate only appears explicitly as historical. */
public final class BatteryEstimator {
 static final long MINUTE=60000L,HOUR=60*MINUTE,WINDOW=8*HOUR,MAX_GAP=12*HOUR;
 static final class Sample {final long t;final int p;Sample(long t,int p){this.t=t;this.p=p;}}
 public static final class Estimate {
  public final int percent,drop;public final boolean plugged,historical;public final double rate,hours,observedHours;
  Estimate(int p,boolean plugged,double rate,double hours,double duration,int drop,boolean historical){percent=p;this.plugged=plugged;this.rate=rate;this.hours=hours;observedHours=duration;this.drop=drop;this.historical=historical;}
  public boolean available(){return !plugged && rate>0 && hours>=0;}
  public String duration(){return available()?formatDuration(hours):"wird ermittelt";}
  public String shortLabel(){if(percent<0)return "Akku nicht verfügbar";if(plugged)return "Akku "+percent+" % · am Strom";return "Akku "+percent+" % · "+(available()?"ca. "+duration()+(historical?" · gelernt":""):"Laufzeit wird ermittelt");}
 }
 private final ArrayList<Sample> samples=new ArrayList<>();
 private long lastElapsed=-1,bootWall=-1,learnedWall=0;
 private int lastPercent=-1,lastBand=-1,learnedBand=-1;
 private boolean lastPlugged=true;
 private double learnedRate=Double.NaN;
 public BatteryEstimator(){}
 public BatteryEstimator(String raw){
  try{
   String[] blocks=raw.split("\\|",-1);String[] h=blocks[0].split(",");
   if(h.length!=8)return;
   lastElapsed=Long.parseLong(h[0]);bootWall=Long.parseLong(h[1]);lastPercent=Integer.parseInt(h[2]);lastBand=Integer.parseInt(h[3]);lastPlugged="1".equals(h[4]);learnedRate=Double.parseDouble(h[5]);learnedWall=Long.parseLong(h[6]);learnedBand=Integer.parseInt(h[7]);
   if(blocks.length>1&&!blocks[1].isEmpty())for(String entry:blocks[1].split(";")){String[] a=entry.split(",");if(a.length==2)samples.add(new Sample(Long.parseLong(a[0]),Integer.parseInt(a[1])));}
  }catch(Exception e){samples.clear();lastElapsed=-1;learnedRate=Double.NaN;}
 }
 public String encode(){
  StringBuilder b=new StringBuilder();b.append(lastElapsed).append(',').append(bootWall).append(',').append(lastPercent).append(',').append(lastBand).append(',').append(lastPlugged?1:0).append(',').append(learnedRate).append(',').append(learnedWall).append(',').append(learnedBand).append('|');
  for(Sample s:samples)b.append(s.t).append(',').append(s.p).append(';');
  return b.toString();
 }
 public Estimate observe(long elapsed,long wall,int percent,boolean plugged,int band){
  if(percent<0||percent>100)return new Estimate(-1,plugged,Double.NaN,-1,0,0,false);
  long newBoot=wall-elapsed;
  boolean restarted=lastElapsed>=0&&(elapsed<lastElapsed||Math.abs(bootWall-newBoot)>5*MINUTE||elapsed-lastElapsed>MAX_GAP);
  if(restarted||plugged||lastPlugged||band!=lastBand||percent>lastPercent){samples.clear();}
  lastElapsed=elapsed;bootWall=newBoot;lastPercent=percent;lastBand=band;lastPlugged=plugged;
  if(plugged)return new Estimate(percent,true,Double.NaN,-1,0,0,false);
  while(samples.size()>0&&elapsed-samples.get(0).t>WINDOW)samples.remove(0);
  Sample last=samples.isEmpty()?null:samples.get(samples.size()-1);
  if(last==null||last.p!=percent||elapsed-last.t>=10*MINUTE)samples.add(new Sample(elapsed,percent));
  while(samples.size()>120)samples.remove(0);
  Sample longAnchor=null,recentAnchor=null;
  for(Sample s:samples){
   long age=elapsed-s.t;int d=s.p-percent;
   if(age>=30*MINUTE&&d>=2){if(longAnchor==null)longAnchor=s;if(recentAnchor==null&&age<=2*HOUR)recentAnchor=s;}
  }
  if(longAnchor!=null){
   double hours=(elapsed-longAnchor.t)/(double)HOUR;double rate=(longAnchor.p-percent)/hours;
   if(recentAnchor!=null&&recentAnchor!=longAnchor){double r=(recentAnchor.p-percent)/((elapsed-recentAnchor.t)/(double)HOUR);rate=.65*r+.35*rate;}
   if(rate>=.01&&rate<=100){
    learnedRate=rate;learnedWall=wall;learnedBand=band;
    return new Estimate(percent,false,rate,percent/rate,hours,longAnchor.p-percent,false);
   }
  }
  if(learnedBand==band&&learnedRate>=.01&&learnedRate<=100&&wall>=learnedWall&&wall-learnedWall<=72*HOUR)
   return new Estimate(percent,false,learnedRate,percent/learnedRate,0,0,true);
  return new Estimate(percent,false,Double.NaN,-1,0,0,false);
 }
 static String formatDuration(double hours){
  if(Double.isNaN(hours)||Double.isInfinite(hours)||hours<0)return "unbekannt";
  if(hours<1){int m=Math.max(5,(int)Math.round(hours*60/5)*5);return m+" Min.";}
  if(hours<6){int minutes=(int)Math.round(hours*4)*15;return (minutes/60)+" h"+(minutes%60==0?"":" "+(minutes%60)+" min");}
  if(hours<48)return Math.round(hours)+" h";
  long h=Math.round(hours/3)*3;return h/24+" T"+(h%24==0?"":" "+h%24+" h");
 }
}
