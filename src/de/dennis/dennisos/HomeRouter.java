package de.dennis.dennisos;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;

/** Default home becomes the local smart dashboard only when a valid private plan is present. */
final class HomeRouter {
    static final String CALENDAR="dennisos_explicit_calendar";
    static final String SETTINGS="dennisos_dashboard_settings";
    static final String SAVER="dennisos_dashboard_screensaver";
    static boolean hasPlan(Context c){
        try{FloorPlanData.parse(new AqaraStore(c).loadPlan());return true;}
        catch(Exception e){return false;}
    }
    static boolean dashboardSelected(Context c){
        return c.getSharedPreferences("DennisOS_Settings",Context.MODE_PRIVATE).getBoolean("home_view_dashboard",true);
    }
    static boolean preferDashboard(Context c){return dashboardSelected(c)&&hasPlan(c);}
    static void setDashboard(Context c,boolean dashboard){
        c.getSharedPreferences("DennisOS_Settings",Context.MODE_PRIVATE).edit().putBoolean("home_view_dashboard",dashboard).apply();
    }
    static void dashboard(Activity a){
        if(a instanceof FloorPlanActivity)return;
        Intent intent=new Intent(a,FloorPlanActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        a.startActivity(intent);
    }
    static void home(Activity a){
        if(preferDashboard(a)){dashboard(a);if(!(a instanceof MainActivity)&&!(a instanceof FloorPlanActivity))a.finish();}
        else calendar(a);
    }
    static void calendar(Activity a){
        Intent i=new Intent(a,MainActivity.class).putExtra(CALENDAR,true);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        a.startActivity(i);
        if(!(a instanceof MainActivity))a.finish();
    }
    static void settings(Activity a){
        Intent i=new Intent(a,MainActivity.class).putExtra(SETTINGS,true).putExtra(CALENDAR,true);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        a.startActivity(i);
    }
    static void saver(Activity a){
        Intent i=new Intent(a,MainActivity.class).putExtra(SAVER,true);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        a.startActivity(i);
    }
}
