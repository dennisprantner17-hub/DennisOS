package de.dennis.dennisos;
import android.app.Activity;
import android.content.Context;
import android.view.Window;
import android.view.WindowManager;

/** Carry the current frontlight setting to every DennisOS activity/window. */
public final class DisplayPower {
 public static final String EXTRA_BRIGHTNESS="dennisos_brightness";
 private static volatile float current=Float.NaN;
 private DisplayPower(){}
 public static float level(Context c){
  if(!Float.isNaN(current))return current;
  int p=c.getSharedPreferences("DennisOS_Settings",Context.MODE_PRIVATE).getInt("brightness_percent",100);
  return Math.max(.01f,Math.min(1f,p/100f));
 }
 public static void set(Activity activity,float value){current=Math.max(.01f,Math.min(1f,value));apply(activity);}
 public static void apply(Activity activity){apply(activity.getWindow(),level(activity));}
 public static void apply(Window window,float value){
  if(window==null)return;WindowManager.LayoutParams p=window.getAttributes();
  float target=Math.max(.01f,Math.min(1f,value));
  if(Math.abs(p.screenBrightness-target)>.0005f){p.screenBrightness=target;window.setAttributes(p);}
 }
 public static int band(float v){return v<=.015f?0:v<=.25f?1:v<=.60f?2:3;}
}
