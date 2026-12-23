package de.dennis.dennisos;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Handler;
import java.util.ArrayList;

/** Keep OTA/background cache refresh and the existing photo screensaver available from smart home. */
final class DashboardSupport {
    private static long lastUpdateCheck;
    private static long lastWeatherCheck;
    private Activity a;
    private final Handler h=new Handler();
    private boolean foreground,syncing;
    DashboardSupport(Activity a){this.a=a;}
    private SharedPreferences settings(){return a.getSharedPreferences("DennisOS_Settings",Activity.MODE_PRIVATE);}
    private final Runnable saver=()->{
        if(foreground && settings().getBoolean("screensaver_enabled",true))HomeRouter.saver(a);
    };
    private final Runnable updates=new Runnable(){
        @Override public void run(){
            if(!foreground)return;
            long now=System.currentTimeMillis();
            if(settings().getBoolean("automatic_updates_enabled",false)&&now-lastUpdateCheck>=15*60*1000L){
                lastUpdateCheck=now;UpdateManager.checkForUpdate(a,false,true);
            }
            h.postDelayed(this,15*60*1000L);
        }
    };
    private final Runnable cache=new Runnable(){
        @Override public void run(){
            if(!foreground)return;
            // Keep the existing calendar cache warm without blocking frequent smart-home actions.
            long now=System.currentTimeMillis();
            long interval=Math.max(1,settings().getInt("battery_sync_minutes",15))*60_000L;
            if(!syncing && now-StorageHelper.loadSyncTime(a)>=interval){
                syncing=true;
                CalendarSync.sync(a.getApplicationContext(),new CalendarSync.Callback(){
                    @Override public void onFinished(ArrayList<CalendarEvent> events){syncing=false;}
                    @Override public void onError(Exception e){syncing=false;}
                });
            }
            if(now-lastWeatherCheck>=5*60_000L && now-StorageHelper.loadForecastSyncTime(a)>=5*60_000L){
                lastWeatherCheck=now;
                WeatherSync.sync(a.getApplicationContext(),new WeatherSync.Callback(){
                    @Override public void onFinished(String weather){}
                    @Override public void onError(Exception e){}
                });
                WeatherForecastSync.sync(a.getApplicationContext(),new WeatherForecastSync.Callback(){
                    @Override public void onFinished(ArrayList<WeatherForecastSync.ForecastDay> days){}
                    @Override public void onError(Exception e){}
                });
            }
            BatteryMonitor.get(a).refresh();
            h.postDelayed(this,60_000L);
        }
    };
    void resume(){
        foreground=true;
        h.removeCallbacksAndMessages(null);touch();
        h.postDelayed(updates,1500L);
        h.postDelayed(cache,5000L);
    }
    void touch(){
        h.removeCallbacks(saver);
        if(foreground && settings().getBoolean("screensaver_enabled",true))
            h.postDelayed(saver,Math.max(1,settings().getInt("screensaver_idle_minutes",10))*60_000L);
    }
    void pause(){foreground=false;h.removeCallbacksAndMessages(null);}
}
