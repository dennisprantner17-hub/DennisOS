package de.dennis.dennisos;
import android.content.*;
import android.os.BatteryManager;
import android.os.SystemClock;

/** Observes the system's actual battery percentage locally across activities. */
public final class BatteryMonitor {
 private static BatteryMonitor instance;
 private final Context context;
 private final SharedPreferences prefs;
 private final BatteryEstimator estimator;
 private BatteryEstimator.Estimate current;
 private long lastSave=0;
 private int savedPercent=-1,savedBand=-1;private boolean savedPlugged=true;
 private BatteryMonitor(Context c){
  context=c.getApplicationContext();prefs=context.getSharedPreferences("DennisOS_BatteryRuntime",Context.MODE_PRIVATE);
  estimator=new BatteryEstimator(prefs.getString("history",""));
  Intent sticky=context.registerReceiver(new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){record(i);}},new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
  if(sticky!=null)record(sticky);
 }
 public static synchronized BatteryMonitor get(Context c){if(instance==null)instance=new BatteryMonitor(c);return instance;}
 public synchronized BatteryEstimator.Estimate refresh(){
  Intent i=context.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(i!=null)record(i);
  if(current==null)current=estimator.observe(SystemClock.elapsedRealtime(),System.currentTimeMillis(),-1,false,DisplayPower.band(DisplayPower.level(context)));
  return current;
 }
 private synchronized void record(Intent i){
  int level=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=i.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
  int percent=level<0||scale<=0?-1:Math.round(level*100f/scale);
  int status=i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
  boolean plugged=i.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0||status==BatteryManager.BATTERY_STATUS_CHARGING||status==BatteryManager.BATTERY_STATUS_FULL;
  int band=DisplayPower.band(DisplayPower.level(context));long now=SystemClock.elapsedRealtime();
  current=estimator.observe(now,System.currentTimeMillis(),percent,plugged,band);
  if(percent>=0&&(percent!=savedPercent||band!=savedBand||plugged!=savedPlugged||now-lastSave>=60000L)){
   prefs.edit().putString("history",estimator.encode()).apply();lastSave=now;savedPercent=percent;savedBand=band;savedPlugged=plugged;
  }
 }
}
