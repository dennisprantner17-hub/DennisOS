package de.dennis.dennisos;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;

public abstract class AppBaseActivity extends Activity {

    protected LinearLayout content;
    private final Handler resetHandler = new Handler();
    private int requestGeneration=0;
    protected void invalidateRequests(){requestGeneration++;}

    protected abstract String appTitle();
    protected abstract void buildApp();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        DisplayPower.apply(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiStyle.PAPER);
        root.setPadding(12, 8, 12, 6);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,12,1));
        header.setPadding(6,5,6,5);

        boolean dashboard=this instanceof FloorPlanActivity;
        if(dashboard){
            FloorPlanActivity floor=(FloorPlanActivity)this;
            int width=getResources().getDisplayMetrics().widthPixels;
            DashboardLayout dimensions=new DashboardLayout(width);
            int icon=dimensions.icon,height=dimensions.rowHeight;
            DashboardText home=new DashboardText(this,"KALENDER",21,true);
            UiStyle.button(home,false);home.setPadding(4,2,4,2);home.setOnClickListener(v->HomeRouter.calendar(this));
            header.addView(home,UiStyle.spaced(dimensions.home,height,4,0));
            DashboardText apps=new DashboardText(this,"APPS",21,true);
            UiStyle.button(apps,false);apps.setPadding(4,2,4,2);apps.setOnClickListener(v->openApps());
            header.addView(apps,UiStyle.spaced(dimensions.apps,height,4,0));
            DashboardText title=new DashboardText(this,appTitle(),27,true);
            header.addView(title,new LinearLayout.LayoutParams(0,height,1));
            LinearLayout battery=floor.createBatteryBadge();
            header.addView(battery,UiStyle.spaced(dimensions.battery,height,4,0));
            DashboardIconButton frontlight=new DashboardIconButton(this,DashboardIconButton.LIGHT);
            floor.bindFrontlight(frontlight);header.addView(frontlight,UiStyle.spaced(icon,height,4,0));
            DashboardIconButton settings=new DashboardIconButton(this,DashboardIconButton.GEAR);
            settings.setContentDescription("DennisOS Einstellungen");settings.setOnClickListener(v->HomeRouter.settings(this));
            header.addView(settings,UiStyle.spaced(icon,height,4,0));
            DashboardIconButton refresh=new DashboardIconButton(this,DashboardIconButton.REFRESH);
            refresh.setContentDescription("Aktualisieren");refresh.setOnClickListener(v->refreshApp());
            header.addView(refresh,UiStyle.spaced(icon,height,4,0));
        }else{
            TextView home=actionButton("‹ HOME");home.setOnClickListener(v->openHome());
            header.addView(home,UiStyle.spaced(112,54,4,0));
            TextView apps=actionButton("APPS");apps.setOnClickListener(v->openApps());
            header.addView(apps,UiStyle.spaced(95,54,4,0));
            TextView title=UiStyle.text(this,appTitle(),27,UiStyle.INK,true);title.setGravity(Gravity.CENTER);
            header.addView(title,new LinearLayout.LayoutParams(0,54,1));
            TextView refresh=actionButton("↻");refresh.setOnClickListener(v->refreshApp());refresh.setContentDescription("Aktualisieren");
            header.addView(refresh,UiStyle.spaced(66,54,4,0));
        }
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(6,9,6,16);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        buildApp();
    }

    protected void refreshApp() {
        invalidateRequests();
        content.removeAllViews();
        buildApp();
    }

    protected TextView label(String value, float size, int color) {
        TextView view = UiStyle.text(this,value,size,color,false);
        view.setPadding(10, 8, 10, 8);
        return view;
    }

    protected TextView actionButton(String value) {
        TextView view = label(value, 18, Color.BLACK);
        view.setGravity(Gravity.CENTER);
        UiStyle.button(view,false);
        return view;
    }

    protected TextView sectionTitle(String value) {
        TextView view = label(value, 23, Color.BLACK);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTypeface(null,android.graphics.Typeface.BOLD);
        view.setBackground(UiStyle.panel(UiStyle.SOFT,UiStyle.LINE,9,1));
        view.setPadding(14,10,14,10);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 10, 0, 6);
        view.setLayoutParams(params);
        return view;
    }

    protected GradientDrawable border(int fill, int stroke, int width) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setStroke(width, stroke);
        drawable.setCornerRadius(10);
        return drawable;
    }

    protected void showLoading(String value) {
        content.addView(label(value, 18, Color.DKGRAY));
    }

    protected interface TextCallback {
        void finished(String text);
        void failed(Exception error);
    }

    protected void loadText(final String address, final TextCallback callback) {
        final int requestTag=requestGeneration;
        new AsyncTask<Void, Void, String>() {
            private Exception error;

            @Override protected String doInBackground(Void... ignored) {
                HttpURLConnection connection = null;
                BufferedReader reader = null;
                try {
                    connection = (HttpURLConnection) new URL(address).openConnection();
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(20000);
                    connection.setUseCaches(false);
                    connection.setRequestProperty("User-Agent", "DennisOS/4.0");

                    if (connection instanceof HttpsURLConnection
                            && android.os.Build.VERSION.SDK_INT < 21) {
                        SSLContext context = SSLContext.getInstance("TLSv1.2");
                        context.init(null, null, null);
                        ((HttpsURLConnection) connection).setSSLSocketFactory(
                                new Tls12SocketFactory(context.getSocketFactory()));
                    }

                    reader = new BufferedReader(new InputStreamReader(
                            connection.getInputStream(), "UTF-8"));
                    StringBuilder result = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        result.append(line).append('\n');
                    }
                    return result.toString();
                } catch (Exception exception) {
                    error = exception;
                    return null;
                } finally {
                    try { if (reader != null) reader.close(); } catch (Exception closeError) { }
                    if (connection != null) connection.disconnect();
                }
            }

            @Override protected void onPostExecute(String result) {
                if (isFinishing() || requestTag!=requestGeneration) return;
                if (result != null) callback.finished(result);
                else callback.failed(error);
            }
        }.execute();
    }

    private void openHome() { HomeRouter.home(this); }

    private void openApps() {
        if(this instanceof AppsActivity)return;
        Intent intent = new Intent(this, AppsActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        if (!(this instanceof AppsActivity)) finish();
    }

    private void scheduleReset() {
        resetHandler.removeCallbacksAndMessages(null);
        if(this instanceof FloorPlanActivity && HomeRouter.dashboardSelected(this))return;
        int minutes = getSharedPreferences("DennisOS_Settings", MODE_PRIVATE)
                .getInt("automatic_reset_minutes", 1);
        resetHandler.postDelayed(new Runnable() {
            @Override public void run() { openHome(); }
        }, Math.max(1, minutes) * 60L * 1000L);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) scheduleReset();
        return super.dispatchTouchEvent(event);
    }

    @Override protected void onResume(){super.onResume();DisplayPower.apply(this);scheduleReset();}
    @Override protected void onPause(){resetHandler.removeCallbacksAndMessages(null);super.onPause();}
    @Override protected void onDestroy() {
        invalidateRequests();
        resetHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
