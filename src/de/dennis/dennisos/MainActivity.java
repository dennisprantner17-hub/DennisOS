package de.dennis.dennisos;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final float SAFE_LIGHT_OFF_BRIGHTNESS = 0.01f;

    private static final long SYNC_INTERVAL_MS =
            15L * 60L * 1000L;

    private static final long NIGHT_WAKE_TIME_MS =
            60L * 1000L;

    private static final String SETTINGS_PREFS =
            "DennisOS_Settings";


    private static final int DISPLAY_WEEKS = 5;
    private static final int NAVIGATION_STEP_WEEKS = 4;
    private static final int PREVIEW_EVENT_LIMIT = 3;

    private static final int VIEW_CALENDAR = 0;
    private static final int VIEW_AGENDA = 1;
    private static final int VIEW_YEAR = 2;

    private LinearLayout rootLayout;
    private LinearLayout weatherDaysRow;
    private LinearLayout contentContainer;
    private GridLayout calendarGrid;

    private TextView clockText;
    private TextView dateText;
    private TextView currentWeatherText;
    private TextView warningCard;
    private TextView syncText;
    private TextView countdownText;
    private TextView batteryText;
    private BatteryEstimator.Estimate batteryEstimate;
    private TextView currentViewButton;
    private TextView viewTitleText;
    private BulbButton lightButton;
    private TextView syncNowButton;
    private SettingsButton settingsButton;

    private AlertDialog dayDialog;
    private Dialog fullscreenDayDialog;
    private Dialog weatherDialog;
    private Dialog warningDialog;
    private Dialog settingsDialog;
    private Dialog screensaverDialog;

    private final Handler clockHandler = new Handler();
    private final Handler countdownHandler = new Handler();
    private final Handler syncHandler = new Handler();
    private final Handler batteryHandler = new Handler();
    private final Handler resetHandler = new Handler();
    private final Handler nightHandler = new Handler();
    private final Handler buttonAnimationHandler = new Handler();
    private final Handler screensaverHandler = new Handler();
    private final Handler lightIdleHandler = new Handler();

    private final String[] syncAnimationFrames = {
            "↻",
            "↺",
            "↻",
            "↺"
    };

    private int syncAnimationFrame = 0;

    private ArrayList<CalendarEvent> currentEvents =
            new ArrayList<CalendarEvent>();

    private ArrayList<WeatherForecastSync.ForecastDay> forecastDays =
            new ArrayList<WeatherForecastSync.ForecastDay>();

    private ArrayList<WarningSync.WeatherWarning> currentWarnings =
            new ArrayList<WarningSync.WeatherWarning>();

    private int navigationOffsetWeeks = 0;
    private int activeView = VIEW_CALENDAR;

    private boolean temporaryNightWakeActive = false;
    private boolean consumeWakeGesture = false;
    private Boolean manualLightOverride = null;
    private boolean lastNightState = false;
    private boolean lightCurrentlyOn = true;
    private final int[] nightStartHours = {
            22, 22, 22, 22, 22, 23, 23
    };
    private final int[] nightEndHours = {
            6, 6, 6, 6, 6, 8, 8
    };
    private int brightnessPercent = 100;
    private boolean screensaverEnabled = true;
    private int screensaverIdleMinutes = 10;
    private int screensaverChangeMinutes = 15;
    private boolean screensaverLightOn = false;
    private int screensaverLightStartHour = 7;
    private int screensaverLightEndHour = 22;
    private boolean autoLightOffEnabled = false;
    private int autoLightOffMinutes = 5;
    private boolean autoLightSleeping = false;
    private boolean syncRunning = false;
    private boolean updateCheckRequestedByUser = false;
    private boolean automaticUpdatesEnabled = false;
    private boolean deviceCharging = false;
    private int pluggedSyncSeconds = 10;
    private int batterySyncMinutes = 15;
    private long syncMonitoringStartedAt = 0L;
    private int automaticResetMinutes = 1;
    private long lastLightToggleAt = 0L;

    private GestureDetector gestureDetector;
    private final TextView[] modeTabs = new TextView[3];
    private boolean foreground = false;
    private boolean initialResume = true;
    private boolean swipeHandled = false;
    private boolean warningOffline = false;
    private boolean syncFailed = false;
    private boolean warningFinished = false;
    private long lastPublicWeatherCheck=0,lastAutomaticUpdateCheck=0;
    private int measuredContentWidth = -1, measuredContentHeight = -1;

    private boolean routeDashboardOnResume,saverFromDashboard,settingsFromDashboard,returnFromDashboardSettings;
    private void readHomeIntent(Intent intent){
        settingsFromDashboard=intent!=null&&intent.getBooleanExtra(HomeRouter.SETTINGS,false);
        saverFromDashboard=intent!=null&&intent.getBooleanExtra(HomeRouter.SAVER,false);
        routeDashboardOnResume=!saverFromDashboard&&(intent==null||!intent.getBooleanExtra(HomeRouter.CALENDAR,false));
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);readHomeIntent(intent);
        if(foreground)routeHomeIfNeeded();
    }
    private void routeHomeIfNeeded(){
        if(settingsFromDashboard){
            settingsFromDashboard=false;routeDashboardOnResume=false;
            returnFromDashboardSettings=true;
            rootLayout.post(()->{if(foreground)showSettingsFullscreen();});
        }else if(saverFromDashboard){
            saverFromDashboard=false;routeDashboardOnResume=false;
            rootLayout.post(()->{if(foreground)showScreensaver();});
        }else if(routeDashboardOnResume){
            routeDashboardOnResume=false;
            if(HomeRouter.preferDashboard(this))rootLayout.post(()->{if(foreground)HomeRouter.dashboard(this);});
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        readHomeIntent(getIntent());

        getWindow().addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );

        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );

        gestureDetector = new GestureDetector(
                this,
                new SwipeListener()
        );

        loadDisplaySettings();

        syncMonitoringStartedAt = System.currentTimeMillis();

        lastNightState = isNightTime();

        buildLayout();
        installTouchListener();

        try{String raw=StorageHelper.loadCalendar(this);if(raw!=null&&!raw.isEmpty())currentEvents=CalendarSync.parseCalendar(raw);}catch(Exception ignored){}
        try{String raw=StorageHelper.loadWeatherForecast(this);if(raw!=null&&!raw.isEmpty())forecastDays=WeatherForecastSync.parseForecast(raw);}catch(Exception ignored){}
        if(!forecastDays.isEmpty())drawWeatherForecast();
        showActiveView();
        String cachedWeather = StorageHelper.loadWeather(this);
        if (cachedWeather != null && !cachedWeather.isEmpty())
            currentWeatherText.setText("Graz · " + cachedWeather);

    }

    private void buildLayout() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(UiStyle.PAPER);
        rootLayout.setPadding(12, 8, 12, 6);
        buildHeaderArea();
        buildNavigationArea();
        buildWeatherArea();
        buildContentArea();
        buildFooter();
        setContentView(rootLayout);
    }

    private void buildHeaderArea() {
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(10,4,10,6);
        shell.setBackground(UiStyle.panel(UiStyle.SURFACE,UiStyle.LINE,12,1));
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int control = Math.max(50, getResources().getDisplayMetrics().widthPixels / 17);
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        TextView wordmark = UiStyle.text(this,"DENNIS OS",22,UiStyle.INK,true);
        brand.addView(wordmark);
        TextView subtitle = UiStyle.text(this,"KALENDER",10,UiStyle.MUTED,true);
        brand.addView(subtitle);
        batteryText = UiStyle.text(this,"Akku …",12,UiStyle.INK,false);
        batteryText.setPadding(0,3,0,0);
        batteryText.setMaxLines(2);batteryText.setOnClickListener(v->showBatterySettings());
        batteryText.setContentDescription("Akku und verbleibende Laufzeit");
        brand.addView(batteryText);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1.05f));

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);center.setGravity(Gravity.CENTER);
        clockText = UiStyle.text(this,"--:--",39,UiStyle.INK,true);
        clockText.setGravity(Gravity.CENTER);clockText.setIncludeFontPadding(false);
        dateText = UiStyle.text(this,"",14,UiStyle.MUTED,false);
        dateText.setGravity(Gravity.CENTER);dateText.setMaxLines(2);
        center.addView(clockText);center.addView(dateText);
        header.addView(center,new LinearLayout.LayoutParams(0,-2,1.2f));

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);quick.setGravity(Gravity.CENTER_VERTICAL);
        lightButton = new BulbButton(this);lightButton.setOnState(true);
        lightButton.setContentDescription("Licht ein oder aus");
        lightButton.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,10,1));
        lightButton.setOnClickListener(v -> toggleLight());
        quick.addView(lightButton,UiStyle.spaced(control,54,2,0));
        settingsButton = new SettingsButton(this);
        settingsButton.setContentDescription("Einstellungen");
        settingsButton.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,10,1));
        settingsButton.setOnClickListener(v -> showSettingsFullscreen());
        quick.addView(settingsButton,UiStyle.spaced(control,54,2,0));
        TextView apps = createIconButton("APPS");apps.setTextSize(15);
        UiStyle.button(apps,true);
        apps.setOnClickListener(v -> { startActivity(new Intent(MainActivity.this,AppsActivity.class)); });
        quick.addView(apps,UiStyle.spaced(control+22,54,2,0));
        TextView dashboard=createIconButton("DASHBOARD");dashboard.setTextSize(13);
        UiStyle.button(dashboard,true);
        dashboard.setOnClickListener(v->HomeRouter.dashboard(MainActivity.this));
        quick.addView(dashboard,UiStyle.spaced(control+42,54,2,0));
        syncNowButton = createIconButton("↻");syncNowButton.setTextSize(26);
        syncNowButton.setContentDescription("Jetzt synchronisieren");
        syncNowButton.setOnClickListener(v -> {updateCheckRequestedByUser=false;runSync();});
        quick.addView(syncNowButton,UiStyle.spaced(control,54,2,0));
        header.addView(quick,new LinearLayout.LayoutParams(-2,-2));
        shell.addView(header);

        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.HORIZONTAL);status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(0,4,0,0);
        currentWeatherText = createRightStatusText("Graz · Wetter folgt",13);
        currentWeatherText.setTypeface(null,Typeface.BOLD);
        syncText = createRightStatusText("Kalender wird synchronisiert …",12);
        countdownText = createRightStatusText("Nächste Synchronisierung",11);
        status.addView(currentWeatherText,new LinearLayout.LayoutParams(0,-2,1.08f));
        status.addView(syncText,new LinearLayout.LayoutParams(0,-2,1.22f));
        status.addView(countdownText,new LinearLayout.LayoutParams(0,-2,1.05f));
        warningCard = UiStyle.text(this,"",11,UiStyle.INK,true);
        warningCard.setGravity(Gravity.CENTER);warningCard.setPadding(6,4,6,4);
        warningCard.setVisibility(View.GONE);
        warningCard.setOnClickListener(v -> {if(currentWarnings.size()>0)showWarningFullscreen();else showTextDialog("Wetterwarnungen",warningOffline?"Warnungen konnten nicht aktualisiert werden. Bitte synchronisiere erneut.":"Derzeit keine Wetterwarnungen für den eingestellten Standort.");scheduleAutomaticReset();});
        status.addView(warningCard,new LinearLayout.LayoutParams(0,-2,1.3f));
        shell.addView(status);
        rootLayout.addView(shell,UiStyle.spaced(-1,-2,0,3));
    }

    private TextView createRightStatusText(String text,int size) {
        TextView view=UiStyle.text(this,text,size,UiStyle.MUTED,false);
        view.setGravity(Gravity.CENTER);
        view.setPadding(4,3,4,3);
        view.setMaxLines(2);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private TextView createIconButton(String symbol) {
        TextView button=UiStyle.text(this,symbol,22,UiStyle.INK,true);
        button.setPadding(8,3,8,3);UiStyle.button(button,false);return button;
    }

    private void buildNavigationArea() {
        LinearLayout navigation = new LinearLayout(this);
        navigation.setOrientation(LinearLayout.HORIZONTAL);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        navigation.setPadding(0,3,0,3);
        String[] names={"Kalender","Agenda","Jahr"};
        for(int i=0;i<names.length;i++){
            final int mode=i;
            TextView tab=UiStyle.text(this,names[i],14,UiStyle.INK,true);
            modeTabs[i]=tab;UiStyle.button(tab,i==VIEW_CALENDAR);
            tab.setOnClickListener(v->{activeView=mode;showActiveView();scheduleAutomaticReset();});
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,39,1);
            p.setMargins(2,0,2,0);navigation.addView(tab,p);
        }
        TextView previous=createNavigationButton("‹"),next=createNavigationButton("›");
        previous.setOnClickListener(v->{if(activeView==VIEW_CALENDAR){navigationOffsetWeeks-=NAVIGATION_STEP_WEEKS;showActiveView();}else showPreviousView();scheduleAutomaticReset();});
        next.setOnClickListener(v->{if(activeView==VIEW_CALENDAR){navigationOffsetWeeks+=NAVIGATION_STEP_WEEKS;showActiveView();}else showNextView();scheduleAutomaticReset();});
        navigation.addView(previous,UiStyle.spaced(52,39,3,0));
        viewTitleText=UiStyle.text(this,"",13,UiStyle.INK,true);
        viewTitleText.setGravity(Gravity.CENTER);viewTitleText.setMaxLines(2);
        navigation.addView(viewTitleText,new LinearLayout.LayoutParams(0,39,1.8f));
        navigation.addView(next,UiStyle.spaced(52,39,3,0));
        currentViewButton=UiStyle.text(this,"HEUTE",13,UiStyle.INK,true);
        UiStyle.button(currentViewButton,false);
        currentViewButton.setOnClickListener(v->{activeView=VIEW_CALENDAR;navigationOffsetWeeks=0;resetHandler.removeCallbacks(automaticReset);showActiveView();});
        navigation.addView(currentViewButton,UiStyle.spaced(82,39,3,0));
        rootLayout.addView(navigation);
    }

    private TextView createNavigationButton(String text) {
        TextView button=UiStyle.text(this,text,28,UiStyle.INK,true);
        button.setPadding(0,0,0,0);UiStyle.button(button,false);return button;
    }

    private void buildWeatherArea() {
        weatherDaysRow =
                new LinearLayout(this);

        weatherDaysRow.setOrientation(
                LinearLayout.HORIZONTAL
        );

        weatherDaysRow.setGravity(
                Gravity.CENTER_VERTICAL
        );

        weatherDaysRow.setPadding(
                0,
                4,
                0,
                5
        );

        TextView loading =
                new TextView(this);

        loading.setText(
                "7-Tage-Vorhersage wird geladen …"
        );
        loading.setTextSize(12);
        loading.setTextColor(
                Color.DKGRAY
        );
        loading.setGravity(
                Gravity.CENTER
        );

        loading.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                )
        );

        weatherDaysRow.addView(loading);
        rootLayout.addView(weatherDaysRow);
    }

    private void buildContentArea() {
        contentContainer=new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        contentContainer.setLayoutParams(new LinearLayout.LayoutParams(-1,0,1));
        contentContainer.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int w=r-l,h=b-t;
            if(w>0 && h>0 && (w!=measuredContentWidth||h!=measuredContentHeight)){
                measuredContentWidth=w;measuredContentHeight=h;
                if(activeView==VIEW_CALENDAR||activeView==VIEW_YEAR)
                    contentContainer.post(()->{if(!isFinishing()&&(activeView==VIEW_CALENDAR||activeView==VIEW_YEAR))showActiveView();});
            }
        });
        rootLayout.addView(contentContainer);
    }

    private void buildFooter() {
        TextView footer=UiStyle.text(this,"DENNIS OS  ·  Termine und Wetter antippen  ·  Wischen oder Ansicht wählen",10,UiStyle.MUTED,false);
        footer.setGravity(Gravity.CENTER);footer.setPadding(0,3,0,2);rootLayout.addView(footer);
    }

    @Override
    public boolean dispatchTouchEvent(
            MotionEvent event
    ) {
        int action =
                event.getActionMasked();

        // Manche ältere Tolino-Geräte liefern nach dem Aufwecken kein
        // ACTION_UP. Ein neuer Fingertipp muss deshalb einen eventuell
        // hängen gebliebenen Aufweck-Zustand immer freigeben.
        if (action == MotionEvent.ACTION_DOWN
                && consumeWakeGesture) {
            consumeWakeGesture = false;
        }

        if (action == MotionEvent.ACTION_DOWN
                && screensaverDialog != null
                && screensaverDialog.isShowing()) {
            consumeWakeGesture = false;
            autoLightSleeping = false;
            screensaverDialog.dismiss();
            scheduleScreensaver();
            scheduleAutomaticLightOff();
            return true;
        }

        if (action == MotionEvent.ACTION_DOWN) {
            swipeHandled=false;
            scheduleAutomaticReset();
            scheduleScreensaver();
            if (autoLightOffEnabled) {
                boolean wasSleeping = autoLightSleeping;
                autoLightSleeping = false;
                if (wasSleeping) {
                    setLightState(true);
                }
                scheduleAutomaticLightOff();
                if (wasSleeping) {
                    consumeWakeGesture = true;
                    return true;
                }
            }
        }

        if (consumeWakeGesture) {
            if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                consumeWakeGesture = false;
            }

            return true;
        }

        if (action == MotionEvent.ACTION_DOWN
                && isNightTime()
                && manualLightOverride == null
                && !lightCurrentlyOn) {

            wakeNightLightTemporarily();
            consumeWakeGesture = true;
            return true;
        }

        if (action == MotionEvent.ACTION_DOWN
                && isNightTime()
                && temporaryNightWakeActive
                && lightCurrentlyOn) {

            nightHandler.removeCallbacks(
                    turnNightLightOff
            );

            nightHandler.postDelayed(
                    turnNightLightOff,
                    NIGHT_WAKE_TIME_MS
            );
        }

        boolean gesture=gestureDetector!=null && gestureDetector.onTouchEvent(event);
        if(action==MotionEvent.ACTION_UP && gesture && swipeHandled){
            swipeHandled=false;
            MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);cancel.recycle();return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private void installTouchListener() {
        rootLayout.setOnTouchListener(null);
    }

    private class SwipeListener
            extends GestureDetector.SimpleOnGestureListener {

        private static final int MIN_DISTANCE = 120;
        private static final int MIN_VELOCITY = 100;

        @Override
        public boolean onDown(
                MotionEvent event
        ) {
            return true;
        }

        @Override
        public boolean onFling(
                MotionEvent first,
                MotionEvent second,
                float velocityX,
                float velocityY
        ) {
            if (first == null
                    || second == null) {
                return false;
            }

            float distanceX =
                    second.getX()
                            - first.getX();

            if (Math.abs(distanceX) < MIN_DISTANCE || Math.abs(velocityX) < MIN_VELOCITY
                    || Math.abs(distanceX) <= Math.abs(second.getY() - first.getY()) * 1.4f) {

                return false;
            }

            swipeHandled=true;
            if (distanceX < 0) {
                showNextView();
            } else {
                showPreviousView();
            }

            scheduleAutomaticReset();
            return true;
        }
    }

    private void showNextView() {
        activeView++;

        if (activeView > VIEW_YEAR) {
            activeView =
                    VIEW_CALENDAR;
        }

        showActiveView();
    }

    private void showPreviousView() {
        activeView--;

        if (activeView < VIEW_CALENDAR) {
            activeView =
                    VIEW_YEAR;
        }

        showActiveView();
    }

    private void showActiveView() {
        if(contentContainer==null)return;
        contentContainer.removeAllViews();
        for(int i=0;i<modeTabs.length;i++) if(modeTabs[i]!=null)UiStyle.button(modeTabs[i],activeView==i);
        if(currentViewButton!=null){currentViewButton.setVisibility(View.VISIBLE);UiStyle.button(currentViewButton,activeView==VIEW_CALENDAR&&navigationOffsetWeeks==0);}
        if(activeView==VIEW_AGENDA){viewTitleText.setText("Nächste Termine");buildAgendaView();}
        else if(activeView==VIEW_YEAR){viewTitleText.setText(String.valueOf(Calendar.getInstance().get(Calendar.YEAR)));buildYearView();}
        else{
            Calendar start=getVisibleRangeStart();Calendar end=(Calendar)start.clone();end.add(Calendar.DAY_OF_MONTH,DISPLAY_WEEKS*7-1);
            SimpleDateFormat fmt=new SimpleDateFormat("dd.MM.",Locale.GERMAN);
            viewTitleText.setText(fmt.format(start.getTime())+" – "+fmt.format(end.getTime()));
            drawCalendar(currentEvents);
        }
    }

    private void buildAgendaView() {
        ScrollView scrollView =
                new ScrollView(this);

        LinearLayout list =
                new LinearLayout(this);

        list.setOrientation(
                LinearLayout.VERTICAL
        );

        ArrayList<CalendarEvent> sorted =
                new ArrayList<CalendarEvent>(
                        currentEvents
                );

        Collections.sort(
                sorted,
                new Comparator<CalendarEvent>() {
                    @Override
                    public int compare(
                            CalendarEvent first,
                            CalendarEvent second
                    ) {
                        return first.getStartDate()
                                .compareTo(
                                        second.getStartDate()
                                );
                    }
                }
        );

        String todayKey =
                new SimpleDateFormat(
                        "yyyyMMdd",
                        Locale.US
                ).format(
                        new Date()
                );

        int shown = 0;

        for (final CalendarEvent event
                : sorted) {

            if (event.getEndDateExclusive()
                    .compareTo(todayKey)
                    <= 0) {

                continue;
            }

            TextView row =
                    new TextView(this);

            row.setText(
                    event.getDisplayDateRange()
                            + "\n"
                            + event.getTitle()
            );

            row.setTextSize(18);
            row.setTextColor(
                    Color.BLACK
            );
            row.setPadding(
                    12,
                    8,
                    12,
                    8
            );

            row.setBackground(
                    createBorderDrawable(
                            Color.WHITE,
                            Color.rgb(
                                    175,
                                    175,
                                    175
                            ),
                            1
                    )
            );

            row.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(
                                View view
                        ) {
                            showEventDetails(
                                    event
                            );
                        }
                    }
            );

            list.addView(row,UiStyle.spaced(-1,-2,0,4));
            shown++;

            if (shown >= 30) {
                break;
            }
        }

        if (shown == 0) {
            TextView empty =
                    new TextView(this);

            empty.setText(
                    "Keine zukünftigen Termine gefunden."
            );
            empty.setTextSize(14);
            empty.setTextColor(
                    Color.DKGRAY
            );
            empty.setGravity(
                    Gravity.CENTER
            );
            empty.setPadding(
                    10,
                    30,
                    10,
                    30
            );

            list.addView(empty);
        }

        scrollView.addView(list);
        contentContainer.addView(
                scrollView
        );
    }

    private void buildYearView() {
        Calendar now =
                Calendar.getInstance();

        int year =
                now.get(
                        Calendar.YEAR
                );

        GridLayout yearGrid =
                new GridLayout(this);

        yearGrid.setColumnCount(4);

        int width =
                (measuredContentWidth>0?measuredContentWidth:getResources().getDisplayMetrics().widthPixels-24)/4-4;

        for (int monthIndex = 0;
             monthIndex < 12;
             monthIndex++) {

            final int selectedMonth =
                    monthIndex;

            TextView month =
                    new TextView(this);

            month.setText(
                    buildMiniMonth(
                            year,
                            monthIndex
                    )
            );

            month.setTextSize(11);
            month.setTypeface(Typeface.MONOSPACE);
            month.setTextColor(
                    Color.BLACK
            );
            month.setGravity(
                    Gravity.TOP
                            | Gravity.CENTER_HORIZONTAL
            );
            month.setPadding(
                    4,
                    4,
                    4,
                    4
            );

            month.setBackground(
                    createBorderDrawable(
                            Color.WHITE,
                            Color.rgb(
                                    170,
                                    170,
                                    170
                            ),
                            1
                    )
            );

            GridLayout.LayoutParams params =
                    new GridLayout.LayoutParams();

            params.width = width;
            params.height = Math.max(130,(measuredContentHeight>0?measuredContentHeight:510)/3-4);
            params.setMargins(
                    2,
                    2,
                    2,
                    2
            );

            month.setLayoutParams(
                    params
            );

            month.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(
                                View view
                        ) {
                            jumpToMonth(
                                    selectedMonth
                            );
                        }
                    }
            );

            yearGrid.addView(month);
        }

        ScrollView years=new ScrollView(this);years.addView(yearGrid);
        contentContainer.addView(years,new LinearLayout.LayoutParams(-1,-1));
    }

    private String buildMiniMonth(
            int year,
            int monthIndex
    ) {
        Calendar month =
                Calendar.getInstance();

        month.set(
                year,
                monthIndex,
                1
        );

        StringBuilder text =
                new StringBuilder();

        text.append(
                new SimpleDateFormat(
                        "MMMM",
                        Locale.GERMAN
                ).format(
                        month.getTime()
                )
        );

        text.append(
                "\nMo Di Mi Do Fr Sa So\n"
        );

        int firstDay =
                month.get(
                        Calendar.DAY_OF_WEEK
                );

        int empty =
                firstDay
                        == Calendar.SUNDAY
                        ? 6
                        : firstDay - 2;

        for (int i = 0;
             i < empty;
             i++) {

            text.append("   ");
        }

        int days =
                month.getActualMaximum(
                        Calendar.DAY_OF_MONTH
                );

        for (int day = 1;
             day <= days;
             day++) {

            text.append(
                    String.format(
                            Locale.GERMAN,
                            "%2d ",
                            day
                    )
            );

            if ((empty + day) % 7
                    == 0) {

                text.append("\n");
            }
        }

        return text.toString();
    }

    private void jumpToMonth(
            int monthIndex
    ) {
        Calendar now =
                Calendar.getInstance();

        Calendar target =
                Calendar.getInstance();

        target.set(
                now.get(
                        Calendar.YEAR
                ),
                monthIndex,
                1
        );

        int weeks =
                weeksBetween(
                        getCurrentWeekMonday(),
                        target
                );

        navigationOffsetWeeks =
                weeks;

        activeView =
                VIEW_CALENDAR;

        currentViewButton.setVisibility(
                View.VISIBLE
        );

        showActiveView();
        scheduleAutomaticReset();
    }

    private Calendar getCurrentWeekMonday() {
        Calendar monday = Calendar.getInstance(Locale.GERMAN);
        monday.setFirstDayOfWeek(Calendar.MONDAY);monday.setMinimalDaysInFirstWeek(4);

        int dayOfWeek =
                monday.get(
                        Calendar.DAY_OF_WEEK
                );

        int daysSinceMonday =
                dayOfWeek
                        == Calendar.SUNDAY
                        ? 6
                        : dayOfWeek - 2;

        monday.add(
                Calendar.DAY_OF_MONTH,
                -daysSinceMonday
        );

        clearTime(monday);

        return monday;
    }

    private int weeksBetween(Calendar start,Calendar end){
        return (int)Math.round((end.getTimeInMillis()-start.getTimeInMillis())/(7d*24d*60d*60d*1000d));
    }

    private void startNightModeController() {
        nightModeUpdater.run();
    }

    private final Runnable nightModeUpdater =
            new Runnable() {
                @Override
                public void run() {
                    boolean nightNow =
                            isNightTime();

                    if (nightNow
                            != lastNightState) {

                        manualLightOverride =
                                null;
                        DisplayPower.clearManual();

                        temporaryNightWakeActive =
                                false;

                        lastNightState =
                                nightNow;
                    }

                    applyNightBrightness();

                    nightHandler.postDelayed(
                            this,
                            60L * 1000L
                    );
                }
            };

    private boolean isNightTime() {
        Calendar now = Calendar.getInstance();
        int hour = now.get(Calendar.HOUR_OF_DAY);
        int today = scheduleIndexForCalendarDay(
                now.get(Calendar.DAY_OF_WEEK)
        );
        int previous = (today + 6) % 7;

        int todayStart = nightStartHours[today];
        int todayEnd = nightEndHours[today];

        if (todayStart < todayEnd
                && hour >= todayStart
                && hour < todayEnd) {
            return true;
        }

        if (todayStart > todayEnd
                && hour >= todayStart) {
            return true;
        }

        int previousStart = nightStartHours[previous];
        int previousEnd = nightEndHours[previous];

        return previousStart > previousEnd
                && hour < previousEnd;
    }

    private int scheduleIndexForCalendarDay(
            int calendarDay
    ) {
        return (calendarDay + 5) % 7;
    }

    private void applyNightBrightness() {
        if (autoLightSleeping) {
            setLightState(false);
            return;
        }

        if (manualLightOverride
                != null) {

            setLightState(
                    manualLightOverride
            );

            return;
        }

        if (isNightTime()) {
            setLightState(
                    temporaryNightWakeActive
            );
        } else {
            temporaryNightWakeActive =
                    false;

            nightHandler.removeCallbacks(
                    turnNightLightOff
            );

            setLightState(true);
        }
    }

    private void toggleLight() {
        long now = System.currentTimeMillis();

        // Die alte Tolino-Frontlichtsteuerung benötigt nach einer Änderung
        // kurz Zeit. Zu schnelle Window-Helligkeitswechsel können sonst die
        // Touch-Eingabe des Geräts blockieren.
        if (now - lastLightToggleAt < 1200L) {
            return;
        }

        lastLightToggleAt = now;
        consumeWakeGesture = false;
        autoLightSleeping = false;

        final boolean newState =
                !lightCurrentlyOn;

        manualLightOverride =
                newState;
        DisplayPower.rememberManual(newState);

        temporaryNightWakeActive =
                false;

        nightHandler.removeCallbacks(
                turnNightLightOff
        );

        setLightState(newState);
        scheduleAutomaticLightOff();

        if (lightButton != null) {
            lightButton.setEnabled(false);
            lightButton.postDelayed(new Runnable() {
                @Override
                public void run() {
                    consumeWakeGesture = false;
                    if (lightButton != null) {
                        lightButton.setEnabled(true);
                        lightButton.setClickable(true);
                    }
                }
            }, 1200L);
        }
    }

    private void wakeNightLightTemporarily() {
        if (manualLightOverride
                != null
                && !manualLightOverride) {

            return;
        }

        temporaryNightWakeActive =
                true;

        setLightState(true);

        nightHandler.removeCallbacks(
                turnNightLightOff
        );

        nightHandler.postDelayed(
                turnNightLightOff,
                NIGHT_WAKE_TIME_MS
        );
    }

    private final Runnable turnNightLightOff =
            new Runnable() {
                @Override
                public void run() {
                    temporaryNightWakeActive =
                            false;

                    applyNightBrightness();
                }
            };

    private void setLightState(
            boolean on
    ) {
        if(!DisplayPower.setState(this,on,brightnessPercent))return;
        lightCurrentlyOn = on;
        if(batteryText!=null)updateBatteryEstimate();
        if (lightButton != null) {
            lightButton.setOnState(on);
        }
    }

    private static class WeatherIconView
            extends View {

        private final Paint paint =
                new Paint(Paint.ANTI_ALIAS_FLAG);

        private final int weatherCode;
        private final boolean night;

        public WeatherIconView(
                android.content.Context context,
                int weatherCode
        ) {
            this(
                    context,
                    weatherCode,
                    false
            );
        }

        public WeatherIconView(
                android.content.Context context,
                int weatherCode,
                boolean night
        ) {
            super(context);

            this.weatherCode =
                    weatherCode;

            this.night =
                    night;

            setBackgroundColor(
                    Color.TRANSPARENT
            );
        }

        @Override
        protected void onDraw(
                Canvas canvas
        ) {
            super.onDraw(canvas);

            float width =
                    getWidth();

            float height =
                    getHeight();

            float stroke =
                    Math.max(
                            2.4f,
                            Math.min(
                                    width,
                                    height
                            ) / 22f
                    );

            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(
                    Paint.Cap.ROUND
            );
            paint.setStrokeJoin(
                    Paint.Join.ROUND
            );
            paint.setColor(
                    Color.BLACK
            );

            if (night
                    && weatherCode <= 2) {

                drawMoon(canvas);

                if (weatherCode == 2) {
                    drawCloud(canvas);
                }

                return;
            }

            if (weatherCode == 0) {
                drawSun(
                        canvas,
                        0.50f,
                        0.50f,
                        0.21f
                );

            } else if (weatherCode == 1
                    || weatherCode == 2) {

                drawSun(
                        canvas,
                        0.67f,
                        0.34f,
                        0.13f
                );

                drawCloud(canvas);

            } else if (weatherCode == 3) {
                drawCloud(canvas);

            } else if (weatherCode == 45
                    || weatherCode == 48) {

                drawCloud(canvas);
                drawFog(canvas);

            } else if ((weatherCode >= 51
                    && weatherCode <= 67)
                    || (weatherCode >= 80
                    && weatherCode <= 82)) {

                drawCloud(canvas);
                drawRain(canvas);

            } else if ((weatherCode >= 71
                    && weatherCode <= 77)
                    || weatherCode == 85
                    || weatherCode == 86) {

                drawCloud(canvas);
                drawSnow(canvas);

            } else if (weatherCode >= 95) {
                drawCloud(canvas);
                drawThunder(canvas);

            } else {
                drawCloud(canvas);
            }
        }

        private void drawSun(
                Canvas canvas,
                float centerXFraction,
                float centerYFraction,
                float radiusFraction
        ) {
            float width =
                    getWidth();

            float height =
                    getHeight();

            float centerX =
                    width
                            * centerXFraction;

            float centerY =
                    height
                            * centerYFraction;

            float radius =
                    Math.min(
                            width,
                            height
                    ) * radiusFraction;

            paint.setStyle(
                    Paint.Style.STROKE
            );

            paint.setColor(
                    Color.BLACK
            );

            canvas.drawCircle(
                    centerX,
                    centerY,
                    radius,
                    paint
            );

            for (int index = 0;
                 index < 8;
                 index++) {

                double angle =
                        Math.PI * 2.0
                                * index / 8.0;

                float startRadius =
                        radius * 1.42f;

                float endRadius =
                        radius * 1.88f;

                canvas.drawLine(
                        centerX
                                + (float) Math.cos(angle)
                                * startRadius,
                        centerY
                                + (float) Math.sin(angle)
                                * startRadius,
                        centerX
                                + (float) Math.cos(angle)
                                * endRadius,
                        centerY
                                + (float) Math.sin(angle)
                                * endRadius,
                        paint
                );
            }
        }

        private void drawMoon(
                Canvas canvas
        ) {
            float width =
                    getWidth();

            float height =
                    getHeight();

            float centerX =
                    width * 0.50f;

            float centerY =
                    height * 0.48f;

            float radius =
                    Math.min(
                            width,
                            height
                    ) * 0.26f;

            Path moon =
                    new Path();

            moon.moveTo(
                    centerX
                            + radius * 0.35f,
                    centerY
                            - radius
            );

            moon.cubicTo(
                    centerX
                            - radius * 0.70f,
                    centerY
                            - radius * 0.80f,
                    centerX
                            - radius * 0.85f,
                    centerY
                            + radius * 0.55f,
                    centerX
                            + radius * 0.10f,
                    centerY
                            + radius
            );

            moon.cubicTo(
                    centerX
                            - radius * 0.10f,
                    centerY
                            + radius * 0.42f,
                    centerX
                            + radius * 0.12f,
                    centerY
                            - radius * 0.28f,
                    centerX
                            + radius * 0.35f,
                    centerY
                            - radius
            );

            moon.close();

            paint.setStyle(
                    Paint.Style.FILL
            );

            paint.setColor(
                    Color.WHITE
            );

            canvas.drawPath(
                    moon,
                    paint
            );

            paint.setStyle(
                    Paint.Style.STROKE
            );

            paint.setColor(
                    Color.BLACK
            );

            canvas.drawPath(
                    moon,
                    paint
            );

            float starRadius =
                    radius * 0.08f;

            canvas.drawCircle(
                    centerX
                            + radius * 0.95f,
                    centerY
                            - radius * 0.40f,
                    starRadius,
                    paint
            );

            canvas.drawCircle(
                    centerX
                            + radius * 0.72f,
                    centerY
                            - radius * 0.85f,
                    starRadius * 0.72f,
                    paint
            );
        }

        private void drawCloud(
                Canvas canvas
        ) {
            float width =
                    getWidth();

            float height =
                    getHeight();

            Path cloud =
                    new Path();

            cloud.moveTo(
                    width * 0.20f,
                    height * 0.68f
            );

            cloud.cubicTo(
                    width * 0.10f,
                    height * 0.65f,
                    width * 0.12f,
                    height * 0.48f,
                    width * 0.27f,
                    height * 0.46f
            );

            cloud.cubicTo(
                    width * 0.29f,
                    height * 0.30f,
                    width * 0.44f,
                    height * 0.24f,
                    width * 0.56f,
                    height * 0.36f
            );

            cloud.cubicTo(
                    width * 0.66f,
                    height * 0.31f,
                    width * 0.78f,
                    height * 0.38f,
                    width * 0.79f,
                    height * 0.50f
            );

            cloud.cubicTo(
                    width * 0.94f,
                    height * 0.51f,
                    width * 0.95f,
                    height * 0.69f,
                    width * 0.81f,
                    height * 0.73f
            );

            cloud.lineTo(
                    width * 0.27f,
                    height * 0.73f
            );

            cloud.cubicTo(
                    width * 0.23f,
                    height * 0.73f,
                    width * 0.21f,
                    height * 0.71f,
                    width * 0.20f,
                    height * 0.68f
            );

            cloud.close();

            paint.setStyle(
                    Paint.Style.FILL
            );

            paint.setColor(
                    Color.WHITE
            );

            canvas.drawPath(
                    cloud,
                    paint
            );

            paint.setStyle(
                    Paint.Style.STROKE
            );

            paint.setColor(
                    Color.BLACK
            );

            canvas.drawPath(
                    cloud,
                    paint
            );
        }

        private void drawRain(
                Canvas canvas
        ) {
            float width =
                    getWidth();

            float height =
                    getHeight();

            for (int index = 0;
                 index < 3;
                 index++) {

                float x =
                        width
                                * (0.34f
                                + index * 0.16f);

                canvas.drawLine(
                        x,
                        height * 0.79f,
                        x - width * 0.035f,
                        height * 0.94f,
                        paint
                );
            }
        }

        private void drawSnow(
                Canvas canvas
        ) {
            float width =
                    getWidth();

            float height =
                    getHeight();

            for (int index = 0;
                 index < 3;
                 index++) {

                float centerX =
                        width
                                * (0.33f
                                + index * 0.17f);

                float centerY =
                        height * 0.86f;

                float radius =
                        Math.min(
                                width,
                                height
                        ) * 0.045f;

                canvas.drawLine(
                        centerX - radius,
                        centerY,
                        centerX + radius,
                        centerY,
                        paint
                );

                canvas.drawLine(
                        centerX,
                        centerY - radius,
                        centerX,
                        centerY + radius,
                        paint
                );

                canvas.drawLine(
                        centerX - radius * 0.70f,
                        centerY - radius * 0.70f,
                        centerX + radius * 0.70f,
                        centerY + radius * 0.70f,
                        paint
                );

                canvas.drawLine(
                        centerX + radius * 0.70f,
                        centerY - radius * 0.70f,
                        centerX - radius * 0.70f,
                        centerY + radius * 0.70f,
                        paint
                );
            }
        }

        private void drawThunder(
                Canvas canvas
        ) {
            float width =
                    getWidth();

            float height =
                    getHeight();

            Path bolt =
                    new Path();

            bolt.moveTo(
                    width * 0.55f,
                    height * 0.71f
            );

            bolt.lineTo(
                    width * 0.43f,
                    height * 0.84f
            );

            bolt.lineTo(
                    width * 0.54f,
                    height * 0.83f
            );

            bolt.lineTo(
                    width * 0.45f,
                    height * 0.98f
            );

            paint.setStyle(
                    Paint.Style.STROKE
            );

            paint.setColor(
                    Color.BLACK
            );

            canvas.drawPath(
                    bolt,
                    paint
            );
        }

        private void drawFog(
                Canvas canvas
        ) {
            float width =
                    getWidth();

            float height =
                    getHeight();

            canvas.drawLine(
                    width * 0.20f,
                    height * 0.82f,
                    width * 0.80f,
                    height * 0.82f,
                    paint
            );

            canvas.drawLine(
                    width * 0.29f,
                    height * 0.91f,
                    width * 0.71f,
                    height * 0.91f,
                    paint
            );
        }
    }

    private static class SettingsButton
            extends View {

        private final Paint paint =
                new Paint(Paint.ANTI_ALIAS_FLAG);

        public SettingsButton(
                android.content.Context context
        ) {
            super(context);
            setClickable(true);
            setBackgroundColor(
                    Color.TRANSPARENT
            );
        }

        @Override
        protected void onDraw(
                Canvas canvas
        ) {
            super.onDraw(canvas);

            paint.setColor(Color.BLACK);
            paint.setStrokeWidth(3f);
            paint.setStrokeCap(
                    Paint.Cap.ROUND
            );

            float width = getWidth();
            float height = getHeight();

            float[] rows = {
                    height * 0.30f,
                    height * 0.50f,
                    height * 0.70f
            };

            float[] knobs = {
                    width * 0.38f,
                    width * 0.67f,
                    width * 0.48f
            };

            for (int index = 0;
                 index < rows.length;
                 index++) {

                canvas.drawLine(
                        width * 0.18f,
                        rows[index],
                        width * 0.82f,
                        rows[index],
                        paint
                );

                paint.setStyle(
                        Paint.Style.FILL
                );

                canvas.drawCircle(
                        knobs[index],
                        rows[index],
                        5.5f,
                        paint
                );

                paint.setStyle(
                        Paint.Style.STROKE
                );
            }
        }
    }

    private static class BulbButton extends View {

        private final Paint paint =
                new Paint(Paint.ANTI_ALIAS_FLAG);

        private boolean onState = true;

        public BulbButton(
                android.content.Context context
        ) {
            super(context);
            setClickable(true);
            setFocusable(true);
            setBackgroundColor(
                    Color.TRANSPARENT
            );
        }

        public void setOnState(
                boolean on
        ) {
            onState = on;
            invalidate();
        }

        @Override
        protected void onDraw(
                Canvas canvas
        ) {
            super.onDraw(canvas);

            float width = getWidth();
            float height = getHeight();

            float centerX = width / 2f;
            float bulbCenterY = height * 0.40f;
            float radius = Math.min(
                    width,
                    height
            ) * 0.22f;

            paint.setStrokeWidth(3.2f);
            paint.setStrokeCap(
                    Paint.Cap.ROUND
            );
            paint.setStrokeJoin(
                    Paint.Join.ROUND
            );
            paint.setColor(
                    Color.BLACK
            );

            if (onState) {
                paint.setStyle(
                        Paint.Style.FILL
                );
                paint.setColor(
                        Color.rgb(
                                225,
                                225,
                                225
                        )
                );

                canvas.drawCircle(
                        centerX,
                        bulbCenterY,
                        radius,
                        paint
                );

                paint.setStyle(
                        Paint.Style.STROKE
                );
                paint.setColor(
                        Color.BLACK
                );

                canvas.drawCircle(
                        centerX,
                        bulbCenterY,
                        radius,
                        paint
                );
            } else {
                paint.setStyle(
                        Paint.Style.STROKE
                );

                canvas.drawCircle(
                        centerX,
                        bulbCenterY,
                        radius,
                        paint
                );
            }

            float neckTop =
                    bulbCenterY + radius * 0.72f;

            float neckBottom =
                    bulbCenterY + radius * 1.32f;

            RectF neck =
                    new RectF(
                            centerX - radius * 0.48f,
                            neckTop,
                            centerX + radius * 0.48f,
                            neckBottom
                    );

            paint.setStyle(
                    Paint.Style.STROKE
            );
            paint.setColor(
                    Color.BLACK
            );

            canvas.drawRoundRect(
                    neck,
                    4f,
                    4f,
                    paint
            );

            float baseY =
                    neckBottom + 4f;

            canvas.drawLine(
                    centerX - radius * 0.38f,
                    baseY,
                    centerX + radius * 0.38f,
                    baseY,
                    paint
            );

            canvas.drawLine(
                    centerX - radius * 0.28f,
                    baseY + 6f,
                    centerX + radius * 0.28f,
                    baseY + 6f,
                    paint
            );

            if (onState) {
                drawRay(
                        canvas,
                        centerX,
                        bulbCenterY,
                        radius,
                        -90f
                );

                drawRay(
                        canvas,
                        centerX,
                        bulbCenterY,
                        radius,
                        -45f
                );

                drawRay(
                        canvas,
                        centerX,
                        bulbCenterY,
                        radius,
                        0f
                );

                drawRay(
                        canvas,
                        centerX,
                        bulbCenterY,
                        radius,
                        45f
                );

                drawRay(
                        canvas,
                        centerX,
                        bulbCenterY,
                        radius,
                        180f
                );

                drawRay(
                        canvas,
                        centerX,
                        bulbCenterY,
                        radius,
                        225f
                );

                drawRay(
                        canvas,
                        centerX,
                        bulbCenterY,
                        radius,
                        270f
                );

                drawRay(
                        canvas,
                        centerX,
                        bulbCenterY,
                        radius,
                        315f
                );
            } else {
                paint.setStrokeWidth(2.4f);

                canvas.drawLine(
                        centerX - radius * 0.54f,
                        bulbCenterY - radius * 0.54f,
                        centerX + radius * 0.54f,
                        bulbCenterY + radius * 0.54f,
                        paint
                );
            }
        }

        private void drawRay(
                Canvas canvas,
                float centerX,
                float centerY,
                float radius,
                float degrees
        ) {
            double radians =
                    Math.toRadians(
                            degrees
                    );

            float startRadius =
                    radius * 1.42f;

            float endRadius =
                    radius * 1.82f;

            float startX =
                    centerX
                            + (float) Math.cos(
                            radians
                    ) * startRadius;

            float startY =
                    centerY
                            + (float) Math.sin(
                            radians
                    ) * startRadius;

            float endX =
                    centerX
                            + (float) Math.cos(
                            radians
                    ) * endRadius;

            float endY =
                    centerY
                            + (float) Math.sin(
                            radians
                    ) * endRadius;

            canvas.drawLine(
                    startX,
                    startY,
                    endX,
                    endY,
                    paint
            );
        }
    }

    private void loadDisplaySettings() {
        SharedPreferences preferences =
                getSharedPreferences(
                        SETTINGS_PREFS,
                        MODE_PRIVATE
                );

        int oldStart = preferences.getInt(
                "night_start_hour",
                22
        );
        int oldEnd = preferences.getInt(
                "night_end_hour",
                6
        );

        for (int index = 0;
             index < 7;
             index++) {
            nightStartHours[index] = preferences.getInt(
                    "night_start_" + index,
                    index < 5 ? oldStart : 23
            );
            nightEndHours[index] = preferences.getInt(
                    "night_end_" + index,
                    index < 5 ? oldEnd : 8
            );
        }

        brightnessPercent =
                preferences.getInt(
                        "brightness_percent",
                        100
                );

        screensaverEnabled = preferences.getBoolean(
                "screensaver_enabled", true
        );
        screensaverIdleMinutes = preferences.getInt(
                "screensaver_idle_minutes", 10
        );
        screensaverChangeMinutes = preferences.getInt(
                "screensaver_change_minutes", 15
        );
        screensaverLightOn = preferences.getBoolean(
                "screensaver_light_on", false
        );
        screensaverLightStartHour = preferences.getInt(
                "screensaver_light_start", 7
        );
        screensaverLightEndHour = preferences.getInt(
                "screensaver_light_end", 22
        );
        autoLightOffEnabled = preferences.getBoolean(
                "auto_light_off_enabled", false
        );
        autoLightOffMinutes = preferences.getInt(
                "auto_light_off_minutes", 5
        );
        automaticUpdatesEnabled = preferences.getBoolean(
                "automatic_updates_enabled", false
        );
        pluggedSyncSeconds = preferences.getInt(
                "plugged_sync_seconds", 10
        );
        batterySyncMinutes = preferences.getInt(
                "battery_sync_minutes", 15
        );
        automaticResetMinutes = preferences.getInt(
                "automatic_reset_minutes", 1
        );
    }

    private void saveDisplaySettings() {
        SharedPreferences.Editor editor = getSharedPreferences(
                SETTINGS_PREFS,
                MODE_PRIVATE
        ).edit();

        editor.putInt(
                "brightness_percent",
                brightnessPercent
        );

        editor.putBoolean("screensaver_enabled", screensaverEnabled);
        editor.putInt("screensaver_idle_minutes", screensaverIdleMinutes);
        editor.putInt("screensaver_change_minutes", screensaverChangeMinutes);
        editor.putBoolean("screensaver_light_on", screensaverLightOn);
        editor.putInt("screensaver_light_start", screensaverLightStartHour);
        editor.putInt("screensaver_light_end", screensaverLightEndHour);
        editor.putBoolean("auto_light_off_enabled", autoLightOffEnabled);
        editor.putInt("auto_light_off_minutes", autoLightOffMinutes);
        editor.putBoolean("automatic_updates_enabled", automaticUpdatesEnabled);
        editor.putInt("plugged_sync_seconds", pluggedSyncSeconds);
        editor.putInt("battery_sync_minutes", batterySyncMinutes);
        editor.putInt("automatic_reset_minutes", automaticResetMinutes);

        for (int index = 0;
             index < 7;
             index++) {
            editor.putInt(
                    "night_start_" + index,
                    nightStartHours[index]
            );
            editor.putInt(
                    "night_end_" + index,
                    nightEndHours[index]
            );
        }

        editor.apply();
    }

    private void scheduleScreensaver() {
        screensaverHandler.removeCallbacks(startScreensaver);
        if(!foreground)return;
        screensaverHandler.removeCallbacks(changeScreensaverImage);

        if (!screensaverEnabled) {
            return;
        }

        screensaverHandler.postDelayed(
                startScreensaver,
                Math.max(1, screensaverIdleMinutes) * 60L * 1000L
        );
    }

    private void scheduleAutomaticLightOff() {
        lightIdleHandler.removeCallbacks(turnLightOffAfterInactivity);
        if(!foreground)return;
        if (!autoLightOffEnabled) {
            autoLightSleeping = false;
            return;
        }
        lightIdleHandler.postDelayed(
                turnLightOffAfterInactivity,
                Math.max(1, autoLightOffMinutes) * 60L * 1000L
        );
    }

    private final Runnable turnLightOffAfterInactivity = new Runnable() {
        @Override
        public void run() {
            if (!autoLightOffEnabled) {
                return;
            }
            autoLightSleeping = true;
            setLightState(false);
        }
    };

    private final Runnable startScreensaver = new Runnable() {
        @Override
        public void run() {
            screensaverEnabled = getSharedPreferences(
                    SETTINGS_PREFS,
                    MODE_PRIVATE
            ).getBoolean("screensaver_enabled", screensaverEnabled);
            if (!screensaverEnabled) {
                screensaverHandler.removeCallbacks(changeScreensaverImage);
                return;
            }
            showScreensaver();
        }
    };

    private final Runnable changeScreensaverImage = new Runnable() {
        @Override
        public void run() {
            if (screensaverDialog != null
                    && screensaverDialog.isShowing()) {
                loadScreensaverImage();
                screensaverHandler.postDelayed(
                        this,
                        Math.max(1, screensaverChangeMinutes) * 60L * 1000L
                );
            }
        }
    };

    private ImageView screensaverImage;
    private TextView screensaverStatus;

    private void showScreensaver() {
        if (!foreground || !screensaverEnabled
                || isFinishing()
                || (settingsDialog != null && settingsDialog.isShowing())
                || (weatherDialog != null && weatherDialog.isShowing())
                || (warningDialog != null && warningDialog.isShowing())) {
            scheduleScreensaver();
            return;
        }

        screensaverDialog = new Dialog(
                this,
                android.R.style.Theme_Holo_Light_NoActionBar_Fullscreen
        );

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setBackgroundColor(Color.BLACK);

        screensaverImage = new ImageView(this);
        screensaverImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        screensaverImage.setBackgroundColor(Color.BLACK);
        page.addView(
                screensaverImage,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        0,
                        1
                )
        );

        screensaverStatus = new TextView(this);
        screensaverStatus.setText("Bild wird geladen …");
        screensaverStatus.setTextSize(13);
        screensaverStatus.setTextColor(Color.WHITE);
        screensaverStatus.setGravity(Gravity.CENTER);
        screensaverStatus.setPadding(0, 4, 0, 6);
        page.addView(screensaverStatus);

        page.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                if (event.getActionMasked() != MotionEvent.ACTION_UP) {
                    return true;
                }
                float third = Math.max(1, view.getWidth()) / 3.0f;
                if (event.getX() < third) {
                    loadScreensaverRelative(-1);
                } else if (event.getX() >= third * 2.0f) {
                    loadScreensaverRelative(1);
                } else {
                    view.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (screensaverDialog != null
                                    && screensaverDialog.isShowing()) {
                                screensaverDialog.dismiss();
                            }
                        }
                    }, 150L);
                }
                return true;
            }
        });

        screensaverDialog.setContentView(page);
        screensaverDialog.setOnDismissListener(
                new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        screensaverHandler.removeCallbacks(changeScreensaverImage);
                        consumeWakeGesture = false;
                        autoLightSleeping = false;
                        screensaverDialog = null;
                        applyNightBrightness();
                        scheduleScreensaver();
                        scheduleAutomaticLightOff();
                        restoreTouchInteraction.run();
                        rootLayout.postDelayed(restoreTouchInteraction, 120L);
                        rootLayout.postDelayed(restoreTouchInteraction, 500L);
                        if(HomeRouter.preferDashboard(MainActivity.this))rootLayout.postDelayed(()->{
                            if(foreground)HomeRouter.dashboard(MainActivity.this);
                        },150L);
                    }
                }
        );
        screensaverDialog.show();
        applyScreensaverLight();
        loadScreensaverImage();
        screensaverHandler.postDelayed(
                changeScreensaverImage,
                Math.max(1, screensaverChangeMinutes) * 60L * 1000L
        );
    }

    private final Runnable restoreTouchInteraction = new Runnable() {
        @Override
        public void run() {
            consumeWakeGesture = false;

            if (rootLayout != null) {
                rootLayout.setEnabled(true);
                rootLayout.setClickable(true);
                rootLayout.clearFocus();
            }

            if (lightButton != null) {
                lightButton.setEnabled(true);
                lightButton.setClickable(true);
            }

            View decor = getWindow().getDecorView();
            decor.setEnabled(true);
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            );
        }
    };

    private void loadScreensaverImage() {
        ScreensaverSync.loadRandom(new ScreensaverSync.Callback() {
            @Override
            public void onFinished(android.graphics.Bitmap bitmap) {
                if (screensaverDialog != null
                        && screensaverDialog.isShowing()
                        && screensaverImage != null) {
                    screensaverImage.setImageBitmap(bitmap);
                    screensaverStatus.setText(
                            "Links: zurück · Mitte: Startseite · Rechts: weiter"
                    );
                }
            }

            @Override
            public void onError(Exception exception) {
                if (screensaverStatus != null) {
                    screensaverStatus.setText("Fotoalbum momentan nicht verfügbar");
                }
            }
        });
    }

    private void loadScreensaverRelative(int direction) {
        if (screensaverStatus != null) {
            screensaverStatus.setText("Bild wird geladen …");
        }
        ScreensaverSync.loadRelative(direction, new ScreensaverSync.Callback() {
            @Override
            public void onFinished(android.graphics.Bitmap bitmap) {
                if (screensaverDialog != null
                        && screensaverDialog.isShowing()
                        && screensaverImage != null) {
                    screensaverImage.setImageBitmap(bitmap);
                    screensaverStatus.setText(
                            "Links: zurück · Mitte: Startseite · Rechts: weiter"
                    );
                }
            }

            @Override
            public void onError(Exception exception) {
                if (screensaverStatus != null) {
                    screensaverStatus.setText("Fotoalbum momentan nicht verfügbar");
                }
            }
        });
    }

    private void applyScreensaverLight() {
        if (!screensaverLightOn) {
            setScreensaverLightState(false);
            return;
        }

        Calendar now = Calendar.getInstance();
        int hour = now.get(Calendar.HOUR_OF_DAY);
        boolean inside;
        if (screensaverLightStartHour == screensaverLightEndHour) {
            inside = true;
        } else if (screensaverLightStartHour < screensaverLightEndHour) {
            inside = hour >= screensaverLightStartHour
                    && hour < screensaverLightEndHour;
        } else {
            inside = hour >= screensaverLightStartHour
                    || hour < screensaverLightEndHour;
        }

        if (inside) {
            setScreensaverLightState(true);
        } else {
            applyNightBrightness();
            setScreensaverDialogBrightness(lightCurrentlyOn);
        }
    }

    private void setScreensaverLightState(boolean on) {
        setLightState(on);
        setScreensaverDialogBrightness(on);
    }

    private void setScreensaverDialogBrightness(boolean on) {
        if (screensaverDialog == null
                || screensaverDialog.getWindow() == null) {
            return;
        }
        WindowManager.LayoutParams params =
                screensaverDialog.getWindow().getAttributes();
        params.screenBrightness = on
                ? Math.max(SAFE_LIGHT_OFF_BRIGHTNESS,
                        brightnessPercent / 100.0f)
                : SAFE_LIGHT_OFF_BRIGHTNESS;
        screensaverDialog.getWindow().setAttributes(params);
    }

    private class SettingsDialog extends Dialog{
        SettingsDialog(){super(MainActivity.this,android.R.style.Theme_Holo_Light_NoActionBar_Fullscreen);}
        @Override public boolean dispatchTouchEvent(MotionEvent event){if(event.getActionMasked()==MotionEvent.ACTION_DOWN){scheduleAutomaticReset();scheduleAutomaticLightOff();}return super.dispatchTouchEvent(event);}
    }

    private void showSettingsFullscreen() {
        if(settingsDialog!=null&&settingsDialog.isShowing())settingsDialog.dismiss();
        settingsDialog=new SettingsDialog();
        updateBatteryEstimate();
        LinearLayout page=createSettingsPage("Einstellungen");
        TextView intro=UiStyle.text(this,"DEIN DENNIS OS  /  KONTROLLZENTRALE",14,UiStyle.MUTED,true);intro.setPadding(4,12,4,0);page.addView(intro);
        TextView section=UiStyle.text(this,"ANZEIGE & ENERGIE",18,UiStyle.INK,true);section.setPadding(4,15,4,6);page.addView(section);
        LinearLayout appearance=new LinearLayout(this);appearance.setOrientation(LinearLayout.HORIZONTAL);appearance.setGravity(Gravity.TOP);
        addSettingsCard(appearance,0,"Licht & Nachtmodus",brightnessPercent+" % Helligkeit","Zeitplan · Lichtautomatik",()->showLightSettings());
        addSettingsCard(appearance,1,"Bildschirmschoner",screensaverEnabled?"Ein · nach "+screensaverIdleMinutes+" Min.":"Aus","Fotoalbum · Licht · Wechsel",()->showScreensaverSettings());
        addSettingsCard(appearance,2,"Akku & Laufzeit",batteryEstimate==null?"Wird ermittelt":batteryEstimate.shortLabel(),"Tatsächlichen Verbrauch ansehen",()->showBatterySettings());
        page.addView(appearance);
        TextView system=UiStyle.text(this,"SYSTEM & VERBINDUNG",18,UiStyle.INK,true);system.setPadding(4,15,4,6);page.addView(system);
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.TOP);
        addSettingsCard(row,3,"Synchronisierung",pluggedSyncSeconds+" Sek. / "+batterySyncMinutes+" Min.","Kalender · Wetter · Warnungen",()->showSyncSettings());
        addSettingsCard(row,4,"Updates",automaticUpdatesEnabled?"Automatik ein":"Manuell","DennisOS online aktualisieren",()->showUpdateSettings());
        addSettingsCard(row,5,"Start-/Normalansicht",(HomeRouter.dashboardSelected(this)?"Dashboard":"Kalender")+" · "+automaticResetMinutes+" Min.","Ansicht und Rückkehr",()->showAutomaticResetSettings());
        page.addView(row);
        TextView footer=UiStyle.text(this,installedVersionLabel()+"  ·  Einstellungen werden automatisch gespeichert",12,UiStyle.MUTED,false);footer.setGravity(Gravity.CENTER);footer.setPadding(0,16,0,6);page.addView(footer);
        openSettingsPage(page);
    }
    private void addSettingsCard(LinearLayout row,int kind,String title,String status,String detail,Runnable action){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(12,11,12,11);card.setMinimumHeight(155);card.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,14,1));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(new SettingsGlyph(this,kind),new LinearLayout.LayoutParams(51,51));
        TextView arrow=UiStyle.text(this,"›",26,UiStyle.INK,true);arrow.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);top.addView(arrow,new LinearLayout.LayoutParams(0,51,1));
        card.addView(top);
        TextView heading=UiStyle.text(this,title,20,UiStyle.INK,true);heading.setPadding(0,8,0,2);card.addView(heading);
        TextView current=UiStyle.text(this,status,13,UiStyle.INK,true);card.addView(current);
        TextView summary=UiStyle.text(this,detail,12,UiStyle.MUTED,false);summary.setPadding(0,3,0,0);card.addView(summary);
        card.setContentDescription(title+", "+status);card.setOnClickListener(v->action.run());card.setFocusable(true);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(4,4,4,4);row.addView(card,lp);
    }
    private void openSettingsPage(LinearLayout page){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(page);
        UiStyle.styleSettingsTree(page);settingsDialog.setContentView(scroll);settingsDialog.show();applyDialogBrightness(settingsDialog);scheduleAutomaticReset();
    }
    private void showBatterySettings(){
        if(settingsDialog!=null&&settingsDialog.isShowing())settingsDialog.dismiss();
        settingsDialog=new SettingsDialog();updateBatteryEstimate();
        LinearLayout page=createSettingsPage("Akku & Laufzeit");
        BatteryEstimator.Estimate e=batteryEstimate;
        LinearLayout hero=new LinearLayout(this);hero.setOrientation(LinearLayout.VERTICAL);hero.setPadding(24,18,24,18);hero.setBackground(UiStyle.panel(UiStyle.INK,UiStyle.INK,14,1));
        TextView percent=UiStyle.text(this,e==null||e.percent<0?"—":e.percent+" %",48,Color.WHITE,true);hero.addView(percent);
        String time=e==null||e.percent<0?"Akku nicht verfügbar":e.plugged?"Am Strom angeschlossen":e.available()?"Voraussichtlich noch "+e.duration():"Laufzeit wird ermittelt";
        hero.addView(UiStyle.text(this,time,23,Color.WHITE,true));
        String mode=e!=null&&e.available()?(e.historical?"Schätzung aus früherem Verbrauch bei ähnlicher Helligkeit":"Schätzung aus der aktuellen Entladung"):"Mindestens 30 Minuten und 2 % Verbrauch werden benötigt.";
        hero.addView(UiStyle.text(this,mode,14,0xffdddddd,false));page.addView(hero,UiStyle.spaced(-1,-2,0,12));
        if(e!=null&&e.available()){
            TextView rate=UiStyle.text(this,"Verbrauch: "+String.format(Locale.GERMAN,"%.2f",e.rate)+" % pro Stunde",20,UiStyle.INK,true);rate.setPadding(14,12,14,12);UiStyle.card(rate);page.addView(rate,UiStyle.spaced(-1,-2,0,5));
            if(!e.historical){TextView observed=UiStyle.text(this,"Gemessen: "+e.drop+" % in "+BatteryEstimator.formatDuration(e.observedHours),18,UiStyle.INK,false);observed.setPadding(14,12,14,12);UiStyle.card(observed);page.addView(observed,UiStyle.spaced(-1,-2,0,5));}
        }
        TextView info=UiStyle.text(this,"Die verbleibende Zeit wird anhand deines Tolino-Verbrauchs ermittelt, nicht anhand einer festen Herstellerangabe. Helligkeit, WLAN und Spiele verändern den Verbrauch. Deshalb wird die Schätzung bei einer größeren Lichtänderung und nach dem Laden neu gelernt.",14,UiStyle.MUTED,false);info.setPadding(8,12,8,12);page.addView(info);
        TextView refresh=createSettingsMenuButtonText("Jetzt aktualisieren");refresh.setOnClickListener(v->showBatterySettings());page.addView(refresh);
        openSettingsPage(page);
    }

    private LinearLayout createSettingsPage(String titleText) {
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(UiStyle.PAPER);page.setPadding(22,12,22,12);
        LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.HORIZONTAL);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(8,7,8,7);header.setBackground(UiStyle.panel(UiStyle.INK,UiStyle.INK,14,1));
        TextView back=UiStyle.text(this,"Einstellungen".equals(titleText)?"✕":"‹",27,UiStyle.INK,true);UiStyle.button(back,false);header.addView(back,UiStyle.spaced(62,50,2,0));
        back.setOnClickListener(v->{settingsDialog.dismiss();if(!"Einstellungen".equals(titleText))showSettingsFullscreen();
            else if(returnFromDashboardSettings){returnFromDashboardSettings=false;HomeRouter.dashboard(this);}
        });
        TextView title=UiStyle.text(this,titleText,28,Color.WHITE,true);title.setGravity(Gravity.CENTER);header.addView(title,new LinearLayout.LayoutParams(0,54,1));
        TextView brand=UiStyle.text(this,"DENNIS OS",12,Color.WHITE,true);brand.setGravity(Gravity.CENTER);header.addView(brand,new LinearLayout.LayoutParams(96,54));
        page.addView(header,UiStyle.spaced(-1,-2,0,4));return page;
    }

    private View createSettingsMenuButton(
            String title,
            String description,
            View.OnClickListener listener
    ) {
        LinearLayout button = new LinearLayout(this);
        button.setOrientation(LinearLayout.VERTICAL);
        button.setPadding(22, 16, 22, 16);
        button.setBackground(createBorderDrawable(
                Color.WHITE, Color.rgb(140, 140, 140), 2
        ));
        button.setOnClickListener(listener);

        TextView heading = createWeatherText(title + "  ›", 21, Color.BLACK);
        heading.setTypeface(null,Typeface.BOLD);
        TextView detail = createWeatherText(description, 14, Color.DKGRAY);
        detail.setPadding(0, 4, 0, 0);
        button.addView(heading);
        button.addView(detail);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(45, 10, 45, 0);
        button.setLayoutParams(params);
        return button;
    }

    private void showScreensaverSettings() {
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        }
        settingsDialog = new SettingsDialog();
        final LinearLayout page = createSettingsPage("Bildschirmschoner");

        final TextView enabled = createSettingsMenuButtonText(
                "Bildschirmschoner: " + (screensaverEnabled ? "EIN" : "AUS")
        );
        enabled.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                screensaverEnabled = !screensaverEnabled;
                enabled.setText("Bildschirmschoner: "
                        + (screensaverEnabled ? "EIN" : "AUS"));
                saveDisplaySettings();
                if (!screensaverEnabled
                        && screensaverDialog != null
                        && screensaverDialog.isShowing()) {
                    screensaverDialog.dismiss();
                }
                scheduleScreensaver();
            }
        });
        page.addView(enabled);

        page.addView(createSettingTitle("Start nach Inaktivität"));
        final TextView idleValue = createSettingValue(
                screensaverIdleMinutes + " Minuten"
        );
        page.addView(idleValue);
        SeekBar idle = new SeekBar(this);
        idle.setMax(59);
        idle.setProgress(Math.max(0, screensaverIdleMinutes - 1));
        idle.setPadding(50, 2, 50, 10);
        idle.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override public void changed(int progress) {
                screensaverIdleMinutes = progress + 1;
                idleValue.setText(screensaverIdleMinutes + " Minuten");
                saveDisplaySettings();
                scheduleScreensaver();
            }
        });
        page.addView(idle);

        page.addView(createSettingTitle("Neues Bild nach"));
        final TextView changeValue = createSettingValue(
                screensaverChangeMinutes + " Minuten"
        );
        page.addView(changeValue);
        SeekBar change = new SeekBar(this);
        change.setMax(59);
        change.setProgress(Math.max(0, screensaverChangeMinutes - 1));
        change.setPadding(50, 2, 50, 10);
        change.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override public void changed(int progress) {
                screensaverChangeMinutes = progress + 1;
                changeValue.setText(screensaverChangeMinutes + " Minuten");
                saveDisplaySettings();
            }
        });
        page.addView(change);

        final TextView light = createSettingsMenuButtonText(
                "Licht im Bildschirmschoner: "
                        + (screensaverLightOn ? "EIN" : "AUS")
        );
        light.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                screensaverLightOn = !screensaverLightOn;
                light.setText("Licht im Bildschirmschoner: "
                        + (screensaverLightOn ? "EIN" : "AUS"));
                saveDisplaySettings();
            }
        });
        page.addView(light);

        final TextView lightTimes = createSettingValue(
                formatHour(screensaverLightStartHour) + " bis "
                        + formatHour(screensaverLightEndHour)
        );
        page.addView(createSettingTitle("Licht-Einstellung gilt von"));
        page.addView(lightTimes);
        page.addView(createSettingLabel("Beginn"));
        SeekBar lightStart = new SeekBar(this);
        lightStart.setMax(23);
        lightStart.setProgress(screensaverLightStartHour);
        lightStart.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override public void changed(int progress) {
                screensaverLightStartHour = progress;
                lightTimes.setText(formatHour(screensaverLightStartHour)
                        + " bis " + formatHour(screensaverLightEndHour));
                saveDisplaySettings();
            }
        });
        page.addView(lightStart);
        page.addView(createSettingLabel("Ende"));
        SeekBar lightEnd = new SeekBar(this);
        lightEnd.setMax(23);
        lightEnd.setProgress(screensaverLightEndHour);
        lightEnd.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override public void changed(int progress) {
                screensaverLightEndHour = progress;
                lightTimes.setText(formatHour(screensaverLightStartHour)
                        + " bis " + formatHour(screensaverLightEndHour));
                saveDisplaySettings();
            }
        });
        page.addView(lightEnd);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        UiStyle.styleSettingsTree(page);settingsDialog.setContentView(scroll);
        settingsDialog.show();
        applyDialogBrightness(settingsDialog);
        scheduleAutomaticReset();
    }

    private TextView createSettingsMenuButtonText(String text) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextSize(18);
        button.setTextColor(Color.BLACK);
        button.setGravity(Gravity.CENTER);
        button.setPadding(18, 14, 18, 14);
        UiStyle.button(button,false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(45, 10, 45, 4);
        button.setLayoutParams(params);
        return button;
    }

    private void showUpdateSettings() {
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        }
        settingsDialog = new SettingsDialog();
        LinearLayout page = createSettingsPage("Updates");

        TextView installed = createSettingValue(installedVersionLabel());
        installed.setTextSize(18);
        installed.setGravity(Gravity.CENTER);
        installed.setPadding(10, 16, 10, 16);
        page.addView(installed);
        page.addView(createHorizontalLine());

        final TextView automatic = createSettingsMenuButtonText(
                "Automatische Updates: "
                        + (automaticUpdatesEnabled ? "EIN" : "AUS")
        );
        automatic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                automaticUpdatesEnabled = !automaticUpdatesEnabled;
                automatic.setText("Automatische Updates: "
                        + (automaticUpdatesEnabled ? "EIN" : "AUS"));
                saveDisplaySettings();
            }
        });
        page.addView(automatic);

        TextView manual = createSettingsMenuButtonText(
                "Jetzt nach Update suchen"
        );
        manual.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                UpdateManager.checkForUpdate(MainActivity.this, true, false);
            }
        });
        page.addView(manual);

        TextView info = createSettingLabel(
                "Bei EIN wird ein neues Update automatisch geladen und der "
                        + "Android-Installer geöffnet. Die Installation muss "
                        + "aus Sicherheitsgründen noch bestätigt werden."
        );
        info.setGravity(Gravity.CENTER);
        info.setPadding(30, 22, 30, 0);
        page.addView(info);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        UiStyle.styleSettingsTree(page);settingsDialog.setContentView(scroll);
        settingsDialog.show();
        applyDialogBrightness(settingsDialog);
        scheduleAutomaticReset();
    }

    private String installedVersionLabel() {
        try {
            android.content.pm.PackageInfo info = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            return "Installiert: DennisOS " + info.versionName
                    + " (" + info.versionCode + ")";
        } catch (Exception exception) {
            return "Installierte Version konnte nicht gelesen werden";
        }
    }

    private void showSyncSettings() {
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        }
        settingsDialog = new SettingsDialog();
        LinearLayout page = createSettingsPage("Synchronisierung");

        page.addView(createSettingTitle("Wenn das Tolino angesteckt ist"));
        final TextView pluggedValue = createSettingValue(
                pluggedSyncSeconds + " Sekunden"
        );
        page.addView(pluggedValue);
        SeekBar pluggedDelay = new SeekBar(this);
        pluggedDelay.setMax(55);
        pluggedDelay.setProgress(Math.max(0, pluggedSyncSeconds - 5));
        pluggedDelay.setPadding(50, 2, 50, 10);
        pluggedDelay.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override public void changed(int progress) {
                pluggedSyncSeconds = progress + 5;
                pluggedValue.setText(pluggedSyncSeconds + " Sekunden");
                saveDisplaySettings();
                rescheduleAutomaticSync();
            }
        });
        page.addView(pluggedDelay);

        page.addView(createSettingTitle("Im Akkubetrieb"));
        final TextView batteryValue = createSettingValue(
                batterySyncMinutes + " Minuten"
        );
        page.addView(batteryValue);
        SeekBar batteryDelay = new SeekBar(this);
        batteryDelay.setMax(59);
        batteryDelay.setProgress(Math.max(0, batterySyncMinutes - 1));
        batteryDelay.setPadding(50, 2, 50, 10);
        batteryDelay.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override public void changed(int progress) {
                batterySyncMinutes = progress + 1;
                batteryValue.setText(batterySyncMinutes + " Minuten");
                saveDisplaySettings();
                rescheduleAutomaticSync();
            }
        });
        page.addView(batteryDelay);

        TextView now = createSettingsMenuButtonText("Jetzt synchronisieren");
        now.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                settingsDialog.dismiss();
                runSync();
                rescheduleAutomaticSync();
            }
        });
        page.addView(now);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        UiStyle.styleSettingsTree(page);settingsDialog.setContentView(scroll);
        settingsDialog.show();
        applyDialogBrightness(settingsDialog);
        scheduleAutomaticReset();
    }

    private void showAutomaticResetSettings() {
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        }

        settingsDialog = new SettingsDialog();

        LinearLayout page = createSettingsPage(
                "Start-/Normalansicht"
        );
        page.addView(createSettingTitle("Normale Ansicht auswählen"));
        LinearLayout choice=new LinearLayout(this);
        choice.setOrientation(LinearLayout.HORIZONTAL);
        TextView dashboard=createIconButton("DASHBOARD"),calendar=createIconButton("KALENDER");
        dashboard.setTextSize(20);calendar.setTextSize(20);
        UiStyle.button(dashboard,HomeRouter.dashboardSelected(this));
        UiStyle.button(calendar,!HomeRouter.dashboardSelected(this));
        choice.addView(dashboard,new LinearLayout.LayoutParams(0,70,1));
        choice.addView(calendar,new LinearLayout.LayoutParams(0,70,1));
        dashboard.setOnClickListener(v->{
            HomeRouter.setDashboard(this,true);UiStyle.button(dashboard,true);UiStyle.button(calendar,false);scheduleAutomaticReset();
        });
        calendar.setOnClickListener(v->{
            HomeRouter.setDashboard(this,false);UiStyle.button(dashboard,false);UiStyle.button(calendar,true);scheduleAutomaticReset();
        });
        page.addView(choice);

        page.addView(createSettingTitle(
                "Rückkehr zur Normalansicht nach Inaktivität"
        ));

        final TextView value = createSettingValue(
                automaticResetMinutes + " Minuten"
        );
        page.addView(value);

        SeekBar delay = new SeekBar(this);
        delay.setMax(29);
        delay.setProgress(Math.max(0, automaticResetMinutes - 1));
        delay.setPadding(50, 2, 50, 10);
        delay.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override public void changed(int progress) {
                automaticResetMinutes = progress + 1;
                value.setText(automaticResetMinutes + " Minuten");
                saveDisplaySettings();
                scheduleAutomaticReset();
            }
        });
        page.addView(delay);

        TextView info = createSettingLabel(
                "Die Normalansicht gilt beim Start, bei HOME und nach Inaktivität. Jede Bedienung startet den Zeitraum neu. Die direkte Kalender-/Dashboard-Taste bleibt verfügbar. Ohne privaten Wohnungsplan öffnet sich der Kalender."
        );
        info.setGravity(Gravity.CENTER);
        info.setPadding(30, 22, 30, 0);
        page.addView(info);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        UiStyle.styleSettingsTree(page);settingsDialog.setContentView(scroll);
        settingsDialog.show();
        applyDialogBrightness(settingsDialog);
        scheduleAutomaticReset();
    }

    private void showLightSettings() {
        if (settingsDialog != null
                && settingsDialog.isShowing()) {

            settingsDialog.dismiss();
        }

        settingsDialog = new SettingsDialog();

        LinearLayout page=createSettingsPage("Licht und Nachtmodus");

        final TextView brightnessValue =
                createSettingValue(
                        brightnessPercent
                                + " %"
                );

        page.addView(
                createSettingTitle(
                        "Bildschirmhelligkeit"
                )
        );

        page.addView(brightnessValue);

        SeekBar brightness =
                new SeekBar(this);

        brightness.setMax(100);
        brightness.setProgress(
                brightnessPercent
        );

        brightness.setPadding(
                50,
                4,
                50,
                14
        );

        brightness.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(
                            SeekBar seekBar,
                            int progress,
                            boolean fromUser
                    ) {
                        brightnessPercent =
                                Math.max(
                                        1,
                                        progress
                                );

                        brightnessValue.setText(
                                brightnessPercent
                                        + " %"
                        );

                        setLightState(true);

                        if (settingsDialog != null
                                && settingsDialog.isShowing()) {
                            applyDialogBrightness(
                                    settingsDialog
                            );
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(
                            SeekBar seekBar
                    ) {
                    }

                    @Override
                    public void onStopTrackingTouch(
                            SeekBar seekBar
                    ) {
                        saveDisplaySettings();
                    }
                }
        );

        page.addView(brightness);
        page.addView(createHorizontalLine());

        final TextView autoLightToggle = createSettingsMenuButtonText(
                "Licht automatisch aus: " + (autoLightOffEnabled ? "EIN" : "AUS")
        );
        autoLightToggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                autoLightOffEnabled = !autoLightOffEnabled;
                autoLightToggle.setText("Licht automatisch aus: "
                        + (autoLightOffEnabled ? "EIN" : "AUS"));
                if (!autoLightOffEnabled) {
                    autoLightSleeping = false;
                    applyNightBrightness();
                }
                saveDisplaySettings();
                scheduleAutomaticLightOff();
            }
        });
        page.addView(autoLightToggle);

        page.addView(createSettingTitle("Licht aus nach Inaktivität"));
        final TextView autoLightValue = createSettingValue(
                autoLightOffMinutes + " Minuten"
        );
        page.addView(autoLightValue);
        SeekBar autoLightDelay = new SeekBar(this);
        autoLightDelay.setMax(59);
        autoLightDelay.setProgress(Math.max(0, autoLightOffMinutes - 1));
        autoLightDelay.setPadding(50, 2, 50, 10);
        autoLightDelay.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override public void changed(int progress) {
                autoLightOffMinutes = progress + 1;
                autoLightValue.setText(autoLightOffMinutes + " Minuten");
                saveDisplaySettings();
                scheduleAutomaticLightOff();
            }
        });
        page.addView(autoLightDelay);
        page.addView(createHorizontalLine());

        page.addView(
                createSettingTitle(
                        "Automatische Nachtabschaltung"
                )
        );

        String[] scheduleDays = {
                "Montag", "Dienstag", "Mittwoch",
                "Donnerstag", "Freitag", "Samstag",
                "Sonntag"
        };

        for (int dayIndex = 0;
             dayIndex < scheduleDays.length;
             dayIndex++) {
            final int selectedDay = dayIndex;

            page.addView(
                    createSettingTitle(
                            scheduleDays[dayIndex]
                    )
            );

            final TextView dayTimes = createSettingValue(
                    formatHour(nightStartHours[dayIndex])
                            + " bis "
                            + formatHour(nightEndHours[dayIndex])
            );
            page.addView(dayTimes);

            page.addView(createSettingLabel(
                    "Licht aus ab"
            ));

            SeekBar dayStartSlider = new SeekBar(this);
            dayStartSlider.setMax(23);
            dayStartSlider.setProgress(
                    nightStartHours[dayIndex]
            );
            dayStartSlider.setPadding(50, 0, 50, 6);
            dayStartSlider.setOnSeekBarChangeListener(
                    new SimpleSeekListener() {
                        @Override
                        public void changed(int progress) {
                            nightStartHours[selectedDay] = progress;
                            dayTimes.setText(
                                    formatHour(progress)
                                            + " bis "
                                            + formatHour(
                                            nightEndHours[selectedDay]
                                    )
                            );
                            saveDisplaySettings();
                        }
                    }
            );
            page.addView(dayStartSlider);

            page.addView(createSettingLabel(
                    "Licht an ab"
            ));

            SeekBar dayEndSlider = new SeekBar(this);
            dayEndSlider.setMax(23);
            dayEndSlider.setProgress(
                    nightEndHours[dayIndex]
            );
            dayEndSlider.setPadding(50, 0, 50, 10);
            dayEndSlider.setOnSeekBarChangeListener(
                    new SimpleSeekListener() {
                        @Override
                        public void changed(int progress) {
                            nightEndHours[selectedDay] = progress;
                            dayTimes.setText(
                                    formatHour(
                                            nightStartHours[selectedDay]
                                    )
                                            + " bis "
                                            + formatHour(progress)
                            );
                            saveDisplaySettings();
                        }
                    }
            );
            page.addView(dayEndSlider);
            page.addView(createHorizontalLine());
        }
        page.addView(createHorizontalLine());

        TextView updateButton =
                new TextView(this);

        updateButton.setText(
                "Nach DennisOS-Update suchen"
        );

        updateButton.setTextSize(18);
        updateButton.setTextColor(Color.BLACK);
        updateButton.setGravity(Gravity.CENTER);
        updateButton.setPadding(
                18,
                16,
                18,
                16
        );

        updateButton.setBackground(
                createBorderDrawable(
                        Color.WHITE,
                        Color.rgb(
                                120,
                                120,
                                120
                        ),
                        2
                )
        );

        updateButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(
                            View view
                    ) {
                        UpdateManager.checkForUpdate(
                                MainActivity.this,
                                true
                        );
                    }
                }
        );

        LinearLayout.LayoutParams updateParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        updateParams.setMargins(
                100,
                18,
                100,
                0
        );

        updateButton.setLayoutParams(
                updateParams
        );

        page.addView(updateButton);

        TextView note =
                createSettingLabel(
                        "Änderungen werden sofort gespeichert."
                );

        note.setGravity(Gravity.CENTER);
        note.setPadding(
                0,
                18,
                0,
                0
        );

        page.addView(note);

        ScrollView settingsScroll = new ScrollView(this);
        settingsScroll.setFillViewport(true);
        settingsScroll.addView(page);
        UiStyle.styleSettingsTree(page);settingsDialog.setContentView(settingsScroll);

        settingsDialog.setOnDismissListener(
                new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(
                            DialogInterface dialog
                    ) {
                        saveDisplaySettings();
                        applyNightBrightness();
                    }
                }
        );

        settingsDialog.show();
        applyDialogBrightness(
                settingsDialog
        );
        scheduleAutomaticReset();
    }

    private TextView createSettingTitle(
            String text
    ) {
        TextView view =
                new TextView(this);

        view.setText(text);
        view.setTextSize(18);
        view.setTypeface(null,Typeface.BOLD);
        view.setTextColor(Color.BLACK);
        view.setPadding(
                10,
                12,
                10,
                4
        );

        return view;
    }

    private TextView createSettingLabel(
            String text
    ) {
        TextView view =
                new TextView(this);

        view.setText(text);
        view.setTextSize(13);
        view.setTextColor(Color.DKGRAY);
        view.setPadding(
                50,
                5,
                50,
                0
        );

        return view;
    }

    private TextView createSettingValue(
            String text
    ) {
        TextView view =
                new TextView(this);

        view.setText(text);
        view.setTextSize(18);
        view.setTextColor(Color.BLACK);
        view.setGravity(Gravity.CENTER);
        view.setPadding(
                0,
                0,
                0,
                2
        );

        return view;
    }

    private String formatHour(
            int hour
    ) {
        return String.format(
                Locale.GERMAN,
                "%02d:00 Uhr",
                hour
        );
    }

    private abstract static class SimpleSeekListener
            implements SeekBar.OnSeekBarChangeListener {

        public abstract void changed(
                int progress
        );

        @Override
        public void onProgressChanged(
                SeekBar seekBar,
                int progress,
                boolean fromUser
        ) {
            changed(progress);
        }

        @Override
        public void onStartTrackingTouch(
                SeekBar seekBar
        ) {
        }

        @Override
        public void onStopTrackingTouch(
                SeekBar seekBar
        ) {
        }
    }

    private void startClock() {
        clockUpdater.run();
    }

    private final Runnable clockUpdater =
            new Runnable() {
                @Override
                public void run() {
                    Date now =
                            new Date();

                    clockText.setText(
                            new SimpleDateFormat(
                                    "HH:mm",
                                    Locale.GERMAN
                            ).format(now)
                    );

                    dateText.setText(
                            new SimpleDateFormat(
                                    "EEEE, dd. MMMM yyyy",
                                    Locale.GERMAN
                            ).format(now)
                    );

                    clockHandler.postDelayed(
                            this,
                            30000L
                    );
                }
            };

    private void startCountdown() {
        countdownUpdater.run();
    }

    private final Runnable countdownUpdater =
            new Runnable() {
                @Override
                public void run() {
                    long lastSync =
                            StorageHelper.loadSyncTime(
                                    MainActivity.this
                            );

                    if (deviceCharging) {
                        updateChargingSyncStatus(lastSync);

                        countdownHandler.postDelayed(
                                this,
                                1000L
                        );

                        return;
                    }

                    syncText.setVisibility(View.VISIBLE);
                    countdownText.setVisibility(View.VISIBLE);
                    syncNowButton.setVisibility(View.VISIBLE);

                    long nextSync =
                            lastSync
                                    + currentSyncIntervalMs();

                    long remaining =
                            nextSync
                                    - System.currentTimeMillis();

                    if (lastSync == 0
                            || remaining <= 0) {

                        countdownText.setText(
                                "Synchronisierung läuft …"
                        );

                    } else {
                        if (remaining < 60000L) {
                            long seconds = (remaining + 999L) / 1000L;
                            countdownText.setText(
                                    "Nächste Synchronisierung in "
                                            + seconds + " Sek."
                            );
                        } else {
                            long minutes = (remaining + 59999L) / 60000L;
                            countdownText.setText(
                                    "Nächste Synchronisierung in "
                                            + minutes + " Min."
                            );
                        }
                    }

                    countdownHandler.postDelayed(
                            this,
                            1000L
                    );
                }
            };

    private void updateChargingSyncStatus(long lastSync) {
        if (!deviceCharging) {
            syncText.setVisibility(View.VISIBLE);
            countdownText.setVisibility(View.VISIBLE);
            syncNowButton.setVisibility(View.VISIBLE);
            return;
        }

        countdownText.setVisibility(View.GONE);
        syncNowButton.setVisibility(View.VISIBLE);

        long now = System.currentTimeMillis();
        long referenceTime = lastSync > 0
                ? lastSync
                : syncMonitoringStartedAt;

        if (now - referenceTime < 120000L) {
            syncText.setVisibility(View.GONE);
            return;
        }

        syncText.setVisibility(View.VISIBLE);

        if (lastSync > 0) {
            String formattedTime =
                    new SimpleDateFormat(
                            "dd.MM. 'um' HH:mm",
                            Locale.GERMAN
                    ).format(new Date(lastSync));

            syncText.setText(
                    "Keine aktuelle Sync · letzte am "
                            + formattedTime
            );
        } else {
            syncText.setText(
                    "Seit über 2 Min. keine Synchronisierung"
            );
        }
    }

    private void startBatteryUpdates() {
        batteryUpdater.run();
    }

    private final Runnable batteryUpdater =
            new Runnable() {
                @Override
                public void run() {
                    updateBatteryText();

                    batteryHandler.postDelayed(
                            this,
                            60000L
                    );
                }
            };

    private void updateBatteryEstimate(){
        batteryEstimate=BatteryMonitor.get(this).refresh();
        if(batteryText!=null)batteryText.setText(batteryEstimate.shortLabel());
    }
    private void updateBatteryText(){
        updateBatteryEstimate();
        boolean charging=batteryEstimate.plugged;
        if(deviceCharging!=charging){deviceCharging=charging;rescheduleAutomaticSync();}
        updateChargingSyncStatus(StorageHelper.loadSyncTime(this));
    }

    private final Runnable automaticSync =
            new Runnable() {
                @Override
                public void run() {
                    runSync(false);

                    syncHandler.postDelayed(
                            this,
                            currentSyncIntervalMs()
                    );
                }
            };

    private long currentSyncIntervalMs() {
        return deviceCharging
                ? Math.max(5, pluggedSyncSeconds) * 1000L
                : Math.max(1, batterySyncMinutes) * 60L * 1000L;
    }

    private void rescheduleAutomaticSync() {
        syncHandler.removeCallbacks(automaticSync);
        syncHandler.postDelayed(automaticSync, currentSyncIntervalMs());
    }

    private void runSync(){runSync(true);}
    private void runSync(boolean forcePublic){
        if(syncRunning||!foreground)return;
        boolean refreshPublic=forcePublic||lastPublicWeatherCheck==0||System.currentTimeMillis()-lastPublicWeatherCheck>=5*60*1000L;
        if(refreshPublic)lastPublicWeatherCheck=System.currentTimeMillis();
        syncRunning = true;
        syncFailed=false;warningFinished=!refreshPublic;
        final long previousCalendarSync=StorageHelper.loadSyncTime(this);
        final long previousWeatherSync=StorageHelper.loadForecastSyncTime(this);

        syncText.setText(
                "Synchronisierung läuft …"
        );

        startSyncButtonAnimation();

        updateBatteryText();

        final boolean[] weatherFinished = {!refreshPublic};

        final boolean[] forecastFinished = {!refreshPublic};

        final boolean[] calendarFinished = {
                false
        };

        if(refreshPublic) WeatherSync.sync(
                this,
                new WeatherSync.Callback() {
                    @Override
                    public void onFinished(
                            String weather
                    ) {
                        currentWeatherText.setText(
                                "Graz · "
                                        + weather
                        );

                        weatherFinished[0] =
                                true;

                        finishManualSyncIfReady(
                                weatherFinished[0],
                                forecastFinished[0],
                                calendarFinished[0]
                        );
                    }

                    @Override
                    public void onError(
                            Exception exception
                    ) {
                        syncFailed=true;
                        String cached=StorageHelper.loadWeather(MainActivity.this);
                        currentWeatherText.setText(cached.endsWith("°C")?"Graz · "+cached+" (alt)":"Graz · Wetter nicht verfügbar");

                        weatherFinished[0] =
                                true;

                        finishManualSyncIfReady(
                                weatherFinished[0],
                                forecastFinished[0],
                                calendarFinished[0]
                        );
                    }
                }
        );

        if(refreshPublic) WeatherForecastSync.sync(
                this,
                new WeatherForecastSync.Callback() {
                    @Override
                    public void onFinished(
                            ArrayList<WeatherForecastSync.ForecastDay> days
                    ) {
                        forecastDays = days;
                        if(StorageHelper.loadForecastSyncTime(MainActivity.this)==previousWeatherSync)syncFailed=true;
                        drawWeatherForecast();

                        forecastFinished[0] =
                                true;

                        finishManualSyncIfReady(
                                weatherFinished[0],
                                forecastFinished[0],
                                calendarFinished[0]
                        );
                    }

                    @Override
                    public void onError(
                            Exception exception
                    ) {
                        syncFailed=true;
                        if (forecastDays.size() == 0) {

                            weatherDaysRow.removeAllViews();

                            TextView error =
                                    new TextView(
                                            MainActivity.this
                                    );

                            error.setText(
                                    "7-Tage-Vorhersage momentan nicht verfügbar"
                            );

                            error.setTextSize(12);
                            error.setTextColor(
                                    Color.DKGRAY
                            );
                            error.setGravity(
                                    Gravity.CENTER
                            );

                            error.setLayoutParams(
                                    new LinearLayout.LayoutParams(
                                            LinearLayout.LayoutParams.MATCH_PARENT,
                                            LinearLayout.LayoutParams.WRAP_CONTENT
                                    )
                            );

                            weatherDaysRow.addView(
                                    error
                            );
                        }

                        forecastFinished[0] =
                                true;

                        finishManualSyncIfReady(
                                weatherFinished[0],
                                forecastFinished[0],
                                calendarFinished[0]
                        );
                    }
                }
        );

        if(refreshPublic) WarningSync.sync(
                new WarningSync.Callback() {
                    @Override
                    public void onFinished(
                            ArrayList<WarningSync.WeatherWarning> warnings
                    ) {
                        currentWarnings = warnings;warningOffline=false;warningFinished=true;
                        updateWarningCard();
                        finishManualSyncIfReady(weatherFinished[0],forecastFinished[0],calendarFinished[0]);
                    }

                    @Override
                    public void onError(
                            Exception exception
                    ) {
                        warningOffline=true;warningFinished=true;syncFailed=true;
                        updateWarningCard();
                        finishManualSyncIfReady(weatherFinished[0],forecastFinished[0],calendarFinished[0]);
                    }
                }
        );

        CalendarSync.sync(
                this,
                new CalendarSync.Callback() {
                    @Override
                    public void onFinished(
                            ArrayList<CalendarEvent> events
                    ) {
                        currentEvents = events;

                        long syncTime =
                                StorageHelper.loadSyncTime(
                                        MainActivity.this
                                );

                        String formattedTime =
                                new SimpleDateFormat(
                                        "HH:mm",
                                        Locale.GERMAN
                                ).format(
                                        new Date(
                                                syncTime
                                        )
                                );

                        if(syncTime==previousCalendarSync){syncFailed=true;syncText.setText(syncTime>0?"Kalender · letzter Stand "+formattedTime:"Kalender · keine aktuelle Sync");}else syncText.setText("Synchronisiert: "+formattedTime);

                        showActiveView();

                        calendarFinished[0] =
                                true;

                        finishManualSyncIfReady(
                                weatherFinished[0],
                                forecastFinished[0],
                                calendarFinished[0]
                        );
                    }

                    @Override
                    public void onError(
                            Exception exception
                    ) {
                        syncFailed=true;
                        syncText.setText(
                                "Kalender nicht aktualisiert"
                        );

                        showActiveView();

                        calendarFinished[0] =
                                true;

                        finishManualSyncIfReady(
                                weatherFinished[0],
                                forecastFinished[0],
                                calendarFinished[0]
                        );
                    }
                }
        );
    }

    private void finishManualSyncIfReady(
            boolean weatherFinished,
            boolean forecastFinished,
            boolean calendarFinished
    ) {
        if (!weatherFinished
                || !forecastFinished
                || !calendarFinished || !warningFinished) {

            return;
        }

        syncRunning = false;
        stopSyncButtonAnimation(!syncFailed);
        if(!foreground){updateCheckRequestedByUser=false;return;}
        if(updateCheckRequestedByUser||(automaticUpdatesEnabled&&(lastAutomaticUpdateCheck==0||System.currentTimeMillis()-lastAutomaticUpdateCheck>=15*60*1000L))){
            lastAutomaticUpdateCheck=System.currentTimeMillis();
            UpdateManager.checkForUpdate(this,updateCheckRequestedByUser,automaticUpdatesEnabled&&!updateCheckRequestedByUser);
        }

        updateCheckRequestedByUser = false;
    }

    private void startSyncButtonAnimation(){
        buttonAnimationHandler.removeCallbacksAndMessages(null);
        if(syncNowButton!=null){syncNowButton.setText("…");syncNowButton.setEnabled(false);}
    }

    private final Runnable syncButtonAnimation =
            new Runnable() {
                @Override
                public void run() {
                    if (!syncRunning) {
                        return;
                    }

                    syncAnimationFrame =
                            (syncAnimationFrame + 1)
                                    % syncAnimationFrames.length;

                    if (syncNowButton != null) {
                        syncNowButton.setText(
                                syncAnimationFrames[
                                        syncAnimationFrame
                                ]
                        );
                    }

                    buttonAnimationHandler.postDelayed(
                            this,
                            350L
                    );
                }
            };

    private void stopSyncButtonAnimation(boolean successful){
        buttonAnimationHandler.removeCallbacksAndMessages(null);
        if(syncNowButton!=null){syncNowButton.setText(successful?"✓":"!");syncNowButton.setEnabled(true);}
        buttonAnimationHandler.postDelayed(()->{if(!syncRunning&&syncNowButton!=null)syncNowButton.setText("↻");},1800L);
    }

    private void updateWarningCard() {
        if (warningCard == null) {
            return;
        }

        if (currentWarnings == null
                || currentWarnings.size() == 0) {
            warningCard.setText(warningOffline?"WARNUNGEN OFFLINE":"Keine Warnungen");
            warningCard.setBackground(UiStyle.panel(warningOffline?UiStyle.SOFT:Color.WHITE,UiStyle.LINE,8,1));
            warningCard.setVisibility(View.VISIBLE);
            return;
        }

        WarningSync.WeatherWarning warning =
                highestWarning();

        String period = formatWarningTime(
                warning.getStartSeconds()
        ) + " – " + formatWarningTime(
                warning.getEndSeconds()
        );

        String more = currentWarnings.size() > 1
                ? "  (+" + (currentWarnings.size() - 1) + ")"
                : "";

        warningCard.setText(
                WarningSync.levelName(warning.getLevel())
                        + " · "
                        + WarningSync.typeName(warning.getType())
                        + more
                        + "\n"
                        + period + (warningOffline ? " · Stand älter" : "")
        );

        warningCard.setBackground(
                createBorderDrawable(
                        warningBackgroundColor(warning.getLevel()),
                        Color.DKGRAY,
                        2
                )
        );
        warningCard.setVisibility(View.VISIBLE);
    }

    private WarningSync.WeatherWarning highestWarning() {
        WarningSync.WeatherWarning selected =
                currentWarnings.get(0);

        for (WarningSync.WeatherWarning warning : currentWarnings) {
            if (warning.getLevel() > selected.getLevel()
                    || (warning.getLevel() == selected.getLevel()
                    && warning.getStartSeconds()
                    < selected.getStartSeconds())) {
                selected = warning;
            }
        }

        return selected;
    }

    private int warningBackgroundColor(int level){return level>=3?0xffb0b0b0:level==2?0xffd5d5d5:0xffe8e8e8;}

    private String formatWarningTime(long seconds) {
        if (seconds <= 0L) {
            return "?";
        }

        return new SimpleDateFormat(
                "dd.MM. HH:mm",
                Locale.GERMAN
        ).format(new Date(seconds * 1000L));
    }

    private void showWarningFullscreen() {
        if (currentWarnings == null
                || currentWarnings.size() == 0) {
            return;
        }

        if (warningDialog != null
                && warningDialog.isShowing()) {
            warningDialog.dismiss();
        }

        warningDialog = new Dialog(
                this,
                android.R.style.Theme_Holo_Light_NoActionBar_Fullscreen
        );

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.WHITE);
        page.setPadding(18, 10, 18, 12);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(36);
        close.setTextColor(Color.BLACK);
        close.setGravity(Gravity.CENTER);
        close.setLayoutParams(new LinearLayout.LayoutParams(64, 64));
        close.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        warningDialog.dismiss();
                    }
                }
        );

        TextView title = new TextView(this);
        title.setText("Wetterwarnungen · Am Katzelbach 21");
        title.setTextSize(25);
        title.setTextColor(Color.BLACK);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(12, 0, 0, 0);
        title.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        64,
                        1
                )
        );

        header.addView(close);
        header.addView(title);
        page.addView(header);
        page.addView(createHorizontalLine());

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 10, 0, 20);

        for (WarningSync.WeatherWarning warning : currentWarnings) {
            list.addView(createWarningSummary(warning));
        }

        scroll.addView(list);
        page.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        0,
                        1
                )
        );

        warningDialog.setContentView(page);
        warningDialog.setOnDismissListener(
                new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        applyNightBrightness();
                        scheduleAutomaticReset();
                    }
                }
        );
        warningDialog.show();
        applyDialogBrightness(warningDialog);
    }

    private View createWarningSummary(
            final WarningSync.WeatherWarning warning
    ) {
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(createBorderDrawable(
                warningBackgroundColor(warning.getLevel()),
                Color.DKGRAY,
                2
        ));

        TextView summary = new TextView(this);
        summary.setText(
                formatWarningDay(warning.getStartSeconds())
                        + "  ·  "
                        + WarningSync.levelName(warning.getLevel())
                        + "  ·  "
                        + WarningSync.typeName(warning.getType())
                        + "\n"
                        + formatWarningTime(warning.getStartSeconds())
                        + " – "
                        + formatWarningTime(warning.getEndSeconds())
                        + "     Details ›"
        );
        summary.setTextSize(17);
        summary.setTextColor(Color.BLACK);
        summary.setPadding(18, 12, 18, 12);

        final View details = createWarningDetail(warning);
        details.setVisibility(View.GONE);
        card.addView(summary);
        card.addView(details);

        summary.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                boolean open = details.getVisibility() == View.VISIBLE;
                details.setVisibility(open ? View.GONE : View.VISIBLE);
                ((TextView) view).setText(
                        formatWarningDay(warning.getStartSeconds())
                                + "  ·  "
                                + WarningSync.levelName(warning.getLevel())
                                + "  ·  "
                                + WarningSync.typeName(warning.getType())
                                + "\n"
                                + formatWarningTime(warning.getStartSeconds())
                                + " – "
                                + formatWarningTime(warning.getEndSeconds())
                                + (open ? "     Details ›" : "     Details ⌄")
                );
            }
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(0, 0, 0, 12);
        card.setLayoutParams(params);
        return card;
    }

    private String formatWarningDay(long seconds) {
        if (seconds <= 0L) {
            return "Warnung";
        }
        return new SimpleDateFormat(
                "EEE, dd.MM.",
                Locale.GERMAN
        ).format(new Date(seconds * 1000L));
    }

    private View createWarningDetail(
            WarningSync.WeatherWarning warning
    ) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(18, 12, 18, 16);
        card.setBackground(
                createBorderDrawable(
                        warningBackgroundColor(warning.getLevel()),
                        Color.DKGRAY,
                        2
                )
        );

        TextView heading = createWeatherText(
                WarningSync.levelName(warning.getLevel())
                        + " · "
                        + WarningSync.typeName(warning.getType()),
                23,
                Color.BLACK
        );
        heading.setPadding(0, 0, 0, 5);
        card.addView(heading);

        TextView period = createWeatherText(
                "Von " + formatWarningTime(warning.getStartSeconds())
                        + " bis " + formatWarningTime(warning.getEndSeconds()),
                16,
                Color.BLACK
        );
        period.setPadding(0, 0, 0, 8);
        card.addView(period);

        addWarningSection(card, "Meldung", warning.getText());
        addWarningSection(card, "Meteorologische Details", warning.getMeteorologicalText());
        addWarningSection(card, "Mögliche Auswirkungen", warning.getEffects());
        addWarningSection(card, "Empfehlungen", warning.getRecommendations());

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
        params.setMargins(0, 0, 0, 14);
        card.setLayoutParams(params);
        return card;
    }

    private void addWarningSection(
            LinearLayout card,
            String heading,
            String value
    ) {
        if (value == null || value.length() == 0) {
            return;
        }

        TextView view = createWeatherText(
                heading + "\n" + value,
                15,
                Color.BLACK
        );
        view.setPadding(0, 4, 0, 7);
        card.addView(view);
    }

    private void drawWeatherForecast() {
        weatherDaysRow.removeAllViews();

        int dayCount =
                Math.min(
                        7,
                        forecastDays.size()
                );

        for (int index = 0;
             index < dayCount;
             index++) {

            final WeatherForecastSync.ForecastDay day =
                    forecastDays.get(index);

            LinearLayout dayCell =
                    new LinearLayout(this);

            dayCell.setOrientation(
                    LinearLayout.VERTICAL
            );

            dayCell.setGravity(
                    Gravity.CENTER
            );

            dayCell.setPadding(
                    2,
                    2,
                    2,
                    2
            );

            dayCell.setBackground(UiStyle.panel(index==0?UiStyle.SOFT:UiStyle.SURFACE,index==0?UiStyle.INK:UiStyle.LINE,9,index==0?2:1));

            LinearLayout.LayoutParams cardParams=new LinearLayout.LayoutParams(0,104,1);cardParams.setMargins(2,0,2,0);dayCell.setLayoutParams(cardParams);

            TextView heading =
                    new TextView(this);

            heading.setText(
                    day.getWeekday()
                            + " "
                            + day.getDateShort()
            );

            heading.setTextSize(11);heading.setTypeface(null,Typeface.BOLD);
            heading.setTextColor(Color.BLACK);
            heading.setGravity(Gravity.CENTER);

            WeatherIconView icon =
                    new WeatherIconView(
                            this,
                            day.getWeatherCode()
                    );

            icon.setLayoutParams(
                    new LinearLayout.LayoutParams(
                            51,
                            38
                    )
            );

            TextView temperature =
                    new TextView(this);

            temperature.setText(
                    day.getMaxTempC()
                            + "° / "
                            + day.getMinTempC()
                            + "°"
            );

            temperature.setTextSize(13);temperature.setTypeface(null,Typeface.BOLD);
            temperature.setTextColor(Color.BLACK);
            temperature.setGravity(Gravity.CENTER);

            TextView rain =
                    new TextView(this);

            rain.setText(
                    "Regen "
                            + day.getRainChance()
                            + " %"
            );

            rain.setTextSize(10);
            rain.setTextColor(Color.DKGRAY);
            rain.setGravity(Gravity.CENTER);

            dayCell.addView(heading);
            dayCell.addView(icon);
            dayCell.addView(temperature);
            dayCell.addView(rain);

            dayCell.setOnClickListener(
                    new View.OnClickListener() {
                        @Override
                        public void onClick(
                                View view
                        ) {
                            showHourlyWeather(day);
                            scheduleAutomaticReset();
                        }
                    }
            );

            weatherDaysRow.addView(dayCell);


        }
    }

    private void showHourlyWeather(
            final WeatherForecastSync.ForecastDay day
    ) {
        if (weatherDialog != null
                && weatherDialog.isShowing()) {

            weatherDialog.dismiss();
        }

        weatherDialog =
                new Dialog(
                        this,
                        android.R.style.Theme_Holo_Light_NoActionBar_Fullscreen
                );

        LinearLayout page =
                new LinearLayout(this);

        page.setOrientation(
                LinearLayout.VERTICAL
        );

        page.setBackgroundColor(UiStyle.PAPER);

        page.setPadding(
                14,
                8,
                14,
                8
        );

        page.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.MATCH_PARENT
                )
        );

        LinearLayout top =
                new LinearLayout(this);

        top.setOrientation(
                LinearLayout.HORIZONTAL
        );

        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,12,1));

        TextView close =
                new TextView(this);

        close.setText("×");
        close.setTextSize(36);
        close.setTextColor(Color.BLACK);
        close.setGravity(Gravity.CENTER);UiStyle.button(close,false);

        close.setLayoutParams(
                new LinearLayout.LayoutParams(
                        58,
                        220
                )
        );

        close.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(
                            View view
                    ) {
                        weatherDialog.dismiss();
                    }
                }
        );

        LinearLayout hero =
                new LinearLayout(this);

        hero.setOrientation(
                LinearLayout.HORIZONTAL
        );

        hero.setGravity(
                Gravity.CENTER_VERTICAL
        );

        hero.setPadding(
                4,
                0,
                12,
                0
        );

        hero.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        220,
                        1.20f
                )
        );

        WeatherIconView largeIcon =
                new WeatherIconView(
                        this,
                        day.getWeatherCode()
                );

        largeIcon.setLayoutParams(
                new LinearLayout.LayoutParams(
                        132,
                        112
                )
        );

        LinearLayout heroText =
                new LinearLayout(this);

        heroText.setOrientation(
                LinearLayout.VERTICAL
        );

        heroText.setGravity(
                Gravity.CENTER_VERTICAL
        );

        TextView heroDate =
                createWeatherText(
                        day.getWeekday()
                                + ", "
                                + day.getDateLabel(),
                        13,
                        Color.DKGRAY
                );

        TextView heroTemperature =
                createWeatherText(
                        day.getMaxTempC()
                                + "° / "
                                + day.getMinTempC()
                                + "°",
                        32,
                        Color.BLACK
                );

        TextView heroDescription =
                createWeatherText(
                        day.getDescription()
                                + "\nGefühlt: "
                                + day.getApparentMaxC()
                                + "° / "
                                + day.getApparentMinC()
                                + "°",
                        14,
                        Color.DKGRAY
                );

        heroDate.setTypeface(null,Typeface.BOLD);
        heroTemperature.setTypeface(null,Typeface.BOLD);
        heroText.addView(heroDate);
        heroText.addView(heroTemperature);
        heroText.addView(heroDescription);

        hero.addView(largeIcon);
        hero.addView(heroText);

        GridLayout metrics =
                new GridLayout(this);

        metrics.setColumnCount(2);
        metrics.setRowCount(3);
        metrics.setPadding(
                12,
                4,
                4,
                4
        );

        metrics.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        220,
                        1
                )
        );

        addTopWeatherMetric(
                metrics,
                "Regen",
                day.getRainChance() + " %"
        );

        addTopWeatherMetric(
                metrics,
                "Niederschlag",
                formatDecimal(
                        day.getPrecipitationMm()
                ) + " mm"
        );

        addTopWeatherMetric(
                metrics,
                "Wind",
                day.getWindKmph()
                        + " km/h "
                        + day.getWindDirectionText()
        );

        addTopWeatherMetric(
                metrics,
                "Böen",
                day.getWindGustKmph()
                        + " km/h"
        );

        addTopWeatherMetric(
                metrics,
                "Luftfeuchtigkeit",
                day.getHumidity() + " %"
        );

        addTopWeatherMetric(
                metrics,
                "Luftdruck",
                day.getPressureHpa()
                        + " hPa"
        );

        top.addView(close);
        top.addView(hero);
        top.addView(
                createVerticalLine(210)
        );
        top.addView(metrics);

        page.addView(top);

        LinearLayout featureRow =
                new LinearLayout(this);

        featureRow.setOrientation(
                LinearLayout.HORIZONTAL
        );

        featureRow.addView(
                createFeatureCard(
                        "Sonnenaufgang",
                        day.getSunrise()
                )
        );

        featureRow.addView(
                createFeatureCard(
                        "Sonnenuntergang",
                        day.getSunset()
                )
        );

        featureRow.addView(
                createFeatureCard(
                        "Sonnenstunden",
                        formatDecimal(
                                day.getSunshineHours()
                        ) + " h"
                )
        );

        featureRow.addView(
                createFeatureCard(
                        "Sichtweite",
                        day.getVisibilityKm() + " km"
                )
        );

        featureRow.addView(
                createFeatureCard(
                        "Höchsttemperatur",
                        day.getMaxTempC() + "°"
                )
        );

        featureRow.addView(
                createFeatureCard(
                        "Tiefsttemperatur",
                        day.getMinTempC() + "°"
                )
        );

        featureRow.addView(
                createFeatureCard(
                        "Taupunkt",
                        day.getDewPointC() + "°"
                )
        );

        page.addView(
                featureRow,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        80
                )
        );

        page.addView(
                createSectionTitle(
                        "Stündliche Vorhersage"
                )
        );

        LinearLayout hourlyRow =
                new LinearLayout(this);

        hourlyRow.setOrientation(
                LinearLayout.HORIZONTAL
        );

        ArrayList<WeatherForecastSync.ForecastHour> visibleHours =
                selectVisibleHours(day);

        for (WeatherForecastSync.ForecastHour hour
                : visibleHours) {

            hourlyRow.addView(
                    createHourlyCell(hour)
            );
        }

        page.addView(
                hourlyRow,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        180
                )
        );

        page.addView(
                createHorizontalLine()
        );

        LinearLayout lower =
                new LinearLayout(this);

        lower.setOrientation(
                LinearLayout.HORIZONTAL
        );

        lower.setPadding(
                0,
                6,
                0,
                0
        );

        lower.addView(
                createDetailColumn(
                        "Details",
                        new String[]{
                                "Höchsttemperatur",
                                "Tiefsttemperatur",
                                "Gefühlt (max.)",
                                "Gefühlt (min.)"
                        },
                        new String[]{
                                day.getMaxTempC() + "°",
                                day.getMinTempC() + "°",
                                day.getApparentMaxC() + "°",
                                day.getApparentMinC() + "°"
                        }
                )
        );

        lower.addView(
                createVerticalLine(124)
        );

        lower.addView(
                createDetailColumn(
                        "Weitere Informationen",
                        new String[]{
                                "Sonnenstunden",
                                "UV-Index",
                                "Luftfeuchtigkeit",
                                "Niederschlag"
                        },
                        new String[]{
                                formatDecimal(
                                        day.getSunshineHours()
                                ) + " h",
                                formatDecimal(
                                        day.getUvIndex()
                                ),
                                day.getHumidity() + " %",
                                formatDecimal(
                                        day.getPrecipitationMm()
                                ) + " mm"
                        }
                )
        );

        lower.addView(
                createVerticalLine(124)
        );

        lower.addView(
                createDetailColumn(
                        "Wind",
                        new String[]{
                                "Wind",
                                "Böen",
                                "Windrichtung",
                                "Luftdruck"
                        },
                        new String[]{
                                day.getWindKmph()
                                        + " km/h",
                                day.getWindGustKmph()
                                        + " km/h",
                                day.getWindDirectionText(),
                                day.getPressureHpa()
                                        + " hPa"
                        }
                )
        );

        page.addView(
                lower,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        360
                )
        );

        weatherDialog.setContentView(page);

        weatherDialog.setOnDismissListener(
                new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(
                            DialogInterface dialog
                    ) {
                        applyNightBrightness();
                        scheduleAutomaticReset();
                    }
                }
        );

        weatherDialog.show();
        applyDialogBrightness(
                weatherDialog
        );
    }

    private TextView createWeatherText(
            String text,
            int size,
            int color
    ) {
        TextView view =
                new TextView(this);

        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);

        return view;
    }

    private void addTopWeatherMetric(
            GridLayout grid,
            String label,
            String value
    ) {
        LinearLayout cell =
                new LinearLayout(this);

        cell.setOrientation(
                LinearLayout.VERTICAL
        );

        cell.setPadding(
                10,
                5,
                10,
                5
        );

        TextView labelView =
                createWeatherText(
                        label,
                        11,
                        Color.DKGRAY
                );

        TextView valueView =
                createWeatherText(
                        value,
                        14,
                        Color.BLACK
                );

        cell.addView(labelView);
        valueView.setTypeface(null,Typeface.BOLD);
        cell.addView(valueView);

        GridLayout.LayoutParams params =
                new GridLayout.LayoutParams();

        params.width = Math.max(90,(int)((getResources().getDisplayMetrics().widthPixels-90)/2.2f-18)/2);
        params.height = 68;

        cell.setLayoutParams(params);
        grid.addView(cell);
    }

    private int parseHourNumber(
            String time
    ) {
        if (time == null
                || time.length() < 2) {
            return -1;
        }

        try {
            return Integer.parseInt(
                    time.substring(
                            0,
                            2
                    )
            );
        } catch (Exception ignored) {
            return -1;
        }
    }

    private ArrayList<WeatherForecastSync.ForecastHour>
            selectVisibleHours(
                    WeatherForecastSync.ForecastDay day
            ) {

        ArrayList<WeatherForecastSync.ForecastHour> candidates =
                new ArrayList<WeatherForecastSync.ForecastHour>();

        boolean today =
                forecastDays.size() > 0
                        && forecastDays.get(0) == day;

        int currentHour =
                Calendar.getInstance().get(
                        Calendar.HOUR_OF_DAY
                );

        for (WeatherForecastSync.ForecastHour hour
                : day.getHours()) {

            int hourNumber =
                    parseHourNumber(
                            hour.getTime()
                    );

            if (today
                    && hourNumber <= currentHour) {

                continue;
            }

            candidates.add(hour);
        }

        ArrayList<WeatherForecastSync.ForecastHour> result =
                new ArrayList<WeatherForecastSync.ForecastHour>();

        if (candidates.size() <= 8) {
            result.addAll(candidates);
            return result;
        }

        double step =
                (candidates.size() - 1)
                        / 7.0;

        int lastIndex = -1;

        for (int index = 0;
             index < 8;
             index++) {

            int candidateIndex =
                    (int) Math.round(
                            index * step
                    );

            if (candidateIndex == lastIndex) {
                continue;
            }

            result.add(
                    candidates.get(
                            candidateIndex
                    )
            );

            lastIndex = candidateIndex;
        }

        return result;
    }

    private void applyDialogBrightness(
            Dialog dialog
    ) {
        Window window =
                dialog.getWindow();

        if (window == null) {
            return;
        }

        window.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
        );

        window.setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(
                        Color.WHITE
                )
        );

        WindowManager.LayoutParams attributes =
                window.getAttributes();

        attributes.screenBrightness =
                lightCurrentlyOn
                        ? Math.max(
                                SAFE_LIGHT_OFF_BRIGHTNESS,
                                brightnessPercent / 100.0f
                        )
                        : SAFE_LIGHT_OFF_BRIGHTNESS;

        window.setAttributes(
                attributes
        );
    }

    private void addCompactMetric(
            GridLayout grid,
            String label,
            String value
    ) {
        LinearLayout cell =
                new LinearLayout(this);

        cell.setOrientation(
                LinearLayout.VERTICAL
        );

        cell.setPadding(
                12,
                5,
                12,
                5
        );

        TextView labelView =
                new TextView(this);

        labelView.setText(label);
        labelView.setTextSize(11);
        labelView.setTextColor(Color.DKGRAY);

        TextView valueView =
                new TextView(this);

        valueView.setText(value);
        valueView.setTextSize(16);
        valueView.setTypeface(null,Typeface.BOLD);
        valueView.setTextColor(Color.BLACK);

        cell.addView(labelView);
        cell.addView(valueView);

        GridLayout.LayoutParams params =
                new GridLayout.LayoutParams();

        params.width = 188;
        params.height = 43;

        cell.setLayoutParams(params);
        grid.addView(cell);
    }

    private LinearLayout createFeatureCard(
            String label,
            String value
    ) {
        LinearLayout card =
                new LinearLayout(this);

        card.setOrientation(
                LinearLayout.VERTICAL
        );

        card.setGravity(
                Gravity.CENTER
        );

        card.setPadding(
                5,
                6,
                5,
                6
        );

        card.setBackground(
                createBorderDrawable(
                        Color.rgb(
                                250,
                                250,
                                250
                        ),
                        Color.rgb(
                                215,
                                215,
                                215
                        ),
                        1
                )
        );

        card.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        76,
                        1
                )
        );

        TextView labelView =
                new TextView(this);

        labelView.setText(label);
        labelView.setTextSize(10);
        labelView.setTextColor(Color.DKGRAY);
        labelView.setGravity(Gravity.CENTER);

        TextView valueView =
                new TextView(this);

        valueView.setText(value);
        valueView.setTextSize(17);
        valueView.setTypeface(null,Typeface.BOLD);
        valueView.setTextColor(Color.BLACK);
        valueView.setGravity(Gravity.CENTER);

        card.addView(labelView);
        card.addView(valueView);

        return card;
    }

    private LinearLayout createHourlyCell(
            WeatherForecastSync.ForecastHour hour
    ) {
        LinearLayout cell =
                new LinearLayout(this);

        cell.setOrientation(
                LinearLayout.VERTICAL
        );

        cell.setGravity(
                Gravity.CENTER
        );

        cell.setPadding(
                6,
                2,
                6,
                2
        );

        cell.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        170,
                        1
                )
        );

        TextView time =
                new TextView(this);

        time.setText(
                hour.getTime()
        );

        time.setTextSize(12);
        time.setTextColor(Color.DKGRAY);
        time.setGravity(Gravity.CENTER);

        WeatherIconView icon =
                new WeatherIconView(
                        this,
                        hour.getWeatherCode(),
                        isNightHour(
                                hour.getTime()
                        )
                );

        icon.setLayoutParams(
                new LinearLayout.LayoutParams(
                        64,
                        54
                )
        );

        TextView temperature =
                new TextView(this);

        temperature.setText(
                hour.getTempC() + "°"
        );

        temperature.setTextSize(17);
        temperature.setTextColor(Color.BLACK);
        temperature.setGravity(Gravity.CENTER);

        TextView rain =
                new TextView(this);

        rain.setText(
                hour.getRainChance() + " %"
        );

        rain.setTextSize(10);
        rain.setTextColor(Color.DKGRAY);
        rain.setGravity(Gravity.CENTER);

        cell.addView(time);
        cell.addView(icon);
        cell.addView(temperature);
        cell.addView(rain);

        return cell;
    }

    private boolean isNightHour(
            String time
    ) {
        try {
            int hour =
                    Integer.parseInt(
                            time.substring(
                                    0,
                                    2
                            )
                    );

            return hour < 6
                    || hour >= 21;

        } catch (Exception ignored) {
            return false;
        }
    }

    private LinearLayout createDetailColumn(
            String title,
            String[] labels,
            String[] values
    ) {
        LinearLayout column =
                new LinearLayout(this);

        column.setOrientation(
                LinearLayout.VERTICAL
        );

        column.setPadding(
                10,
                0,
                10,
                0
        );

        column.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        1
                )
        );

        TextView titleView =
                new TextView(this);

        titleView.setText(title);
        titleView.setTextSize(12);
        titleView.setTextColor(Color.BLACK);
        titleView.setPadding(
                0,
                0,
                0,
                7
        );

        column.addView(titleView);

        for (int index = 0;
             index < labels.length;
             index++) {

            LinearLayout row =
                    new LinearLayout(this);

            row.setOrientation(
                    LinearLayout.HORIZONTAL
            );

            row.setPadding(
                    0,
                    1,
                    0,
                    1
            );

            TextView labelView =
                    new TextView(this);

            labelView.setText(
                    labels[index]
            );

            labelView.setTextSize(10);
            labelView.setTextColor(Color.DKGRAY);

            labelView.setLayoutParams(
                    new LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1
                    )
            );

            TextView valueView =
                    new TextView(this);

            valueView.setText(
                    values[index]
            );

            valueView.setTextSize(11);
            valueView.setTextColor(Color.BLACK);

            row.addView(labelView);
            row.addView(valueView);

            column.addView(row);
        }

        return column;
    }

    private View createVerticalLine(
            int height
    ) {
        View line =
                new View(this);

        line.setBackgroundColor(
                Color.rgb(
                        215,
                        215,
                        215
                )
        );

        line.setLayoutParams(
                new LinearLayout.LayoutParams(
                        1,
                        height
                )
        );

        return line;
    }

    private TextView createSectionTitle(
            String text
    ) {
        TextView title =
                new TextView(this);

        title.setText(text);
        title.setTextSize(15);title.setTypeface(null,Typeface.BOLD);
        title.setTextColor(Color.BLACK);
        title.setPadding(
                4,
                4,
                4,
                4
        );

        return title;
    }

    private View createHorizontalLine() {
        View line =
                new View(this);

        line.setBackgroundColor(
                Color.rgb(
                        185,
                        185,
                        185
                )
        );

        line.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        1
                )
        );

        return line;
    }

    private String formatDecimal(
            double value
    ) {
        return String.format(
                Locale.GERMAN,
                "%.1f",
                value
        );
    }

    private void drawCalendar(
            ArrayList<CalendarEvent> events
    ) {
        contentContainer.removeAllViews();

        calendarGrid =
                new GridLayout(this);

        calendarGrid.setColumnCount(8);

        addWeekdayHeadings();

        Calendar today =
                Calendar.getInstance();

        Calendar weekStart =
                getVisibleRangeStart();

        int dayCellHeight =
                calculateDayCellHeight();

        int dayCellWidth =
                calculateCellWidth();

        int weekNumberWidth =
                calculateWeekNumberWidth();

        for (int week = 0;
             week < DISPLAY_WEEKS;
             week++) {

            calendarGrid.addView(
                    createWeekNumberCell(
                            weekStart,
                            weekNumberWidth,
                            dayCellHeight
                    )
            );

            Calendar day =
                    (Calendar)
                            weekStart.clone();

            for (int dayIndex = 0;
                 dayIndex < 7;
                 dayIndex++) {

                final Calendar cellDate =
                        (Calendar)
                                day.clone();

                LinearLayout cell =
                        createDayCell(
                                cellDate,
                                today,
                                events
                        );

                cell.setLayoutParams(
                        createGridParams(
                                dayCellWidth,
                                dayCellHeight,
                                0
                        )
                );

                cell.setOnClickListener(
                        new View.OnClickListener() {
                            @Override
                            public void onClick(
                                    View view
                            ) {
                                showDayDetails(
                                        cellDate,
                                        currentEvents
                                );

                                scheduleAutomaticReset();
                            }
                        }
                );

                cell.setOnLongClickListener(
                        new View.OnLongClickListener() {
                            @Override
                            public boolean onLongClick(
                                    View view
                            ) {
                                showDayExtendedDetails(
                                        cellDate,
                                        currentEvents
                                );

                                return true;
                            }
                        }
                );

                calendarGrid.addView(
                        cell
                );

                day.add(
                        Calendar.DAY_OF_MONTH,
                        1
                );
            }

            weekStart.add(
                    Calendar.WEEK_OF_YEAR,
                    1
            );
        }

        ScrollView gridScroll=new ScrollView(this);
        gridScroll.setFillViewport(false);gridScroll.setVerticalScrollBarEnabled(false);
        gridScroll.addView(calendarGrid);
        contentContainer.addView(gridScroll,new LinearLayout.LayoutParams(-1,-1));
    }

    private void addWeekdayHeadings() {
        String[] weekdays = {
                "Mo",
                "Di",
                "Mi",
                "Do",
                "Fr",
                "Sa",
                "So"
        };

        int dayWidth =
                calculateCellWidth();

        int weekNumberWidth =
                calculateWeekNumberWidth();

        calendarGrid.addView(
                createHeadingCell(
                        "KW",
                        weekNumberWidth
                )
        );

        for (String weekday
                : weekdays) {

            calendarGrid.addView(
                    createHeadingCell(
                            weekday,
                            dayWidth
                    )
            );
        }
    }

    private TextView createHeadingCell(
            String text,
            int width
    ) {
        TextView heading =
                new TextView(this);

        heading.setText(text);
        heading.setTextSize(13);
        heading.setTypeface(null,Typeface.BOLD);
        heading.setTextColor(Color.WHITE);
        heading.setGravity(
                Gravity.CENTER
        );

        heading.setBackground(
                createBorderDrawable(
                        UiStyle.INK, UiStyle.PAPER, 1
                )
        );

        heading.setLayoutParams(
                createGridParams(
                        width,
                        34,
                        0
                )
        );

        return heading;
    }

    private TextView createWeekNumberCell(
            Calendar weekStart,
            int width,
            int height
    ) {
        TextView weekNumber =
                new TextView(this);

        weekNumber.setText(
                String.valueOf(
                        weekStart.get(
                                Calendar.WEEK_OF_YEAR
                        )
                )
        );

        weekNumber.setTextSize(13);
        weekNumber.setTypeface(null,Typeface.BOLD);
        weekNumber.setTextColor(
                Color.BLACK
        );
        weekNumber.setGravity(
                Gravity.CENTER
        );

        weekNumber.setBackground(
                createBorderDrawable(
                        Color.rgb(
                                225,
                                225,
                                225
                        ),
                        Color.rgb(
                                105,
                                105,
                                105
                        ),
                        2
                )
        );

        weekNumber.setLayoutParams(
                createGridParams(
                        width,
                        height,
                        0
                )
        );

        return weekNumber;
    }

    private Calendar getVisibleRangeStart() {
        Calendar start =
                getCurrentWeekMonday();

        start.add(
                Calendar.WEEK_OF_YEAR,
                navigationOffsetWeeks - 1
        );

        return start;
    }

    private void clearTime(
            Calendar calendar
    ) {
        calendar.set(
                Calendar.HOUR_OF_DAY,
                0
        );

        calendar.set(
                Calendar.MINUTE,
                0
        );

        calendar.set(
                Calendar.SECOND,
                0
        );

        calendar.set(
                Calendar.MILLISECOND,
                0
        );
    }

    private LinearLayout createDayCell(
            Calendar day,
            Calendar today,
            ArrayList<CalendarEvent> events
    ) {
        LinearLayout cell =
                new LinearLayout(this);

        cell.setOrientation(
                LinearLayout.VERTICAL
        );

        boolean currentDay =
                isSameDay(
                        day,
                        today
                );

        boolean weekend =
                day.get(
                        Calendar.DAY_OF_WEEK
                ) == Calendar.SATURDAY
                        || day.get(
                        Calendar.DAY_OF_WEEK
                ) == Calendar.SUNDAY;

        int bodyColor;

        if (currentDay) {
            bodyColor =
                    Color.rgb(
                            236,
                            236,
                            236
                    );
        } else if (weekend) {
            bodyColor =
                    Color.rgb(
                            242,
                            242,
                            242
                    );
        } else {
            bodyColor =
                    Color.WHITE;
        }

        cell.setBackground(
                createBorderDrawable(
                        bodyColor,
                        Color.rgb(
                                165,
                                165,
                                165
                        ),
                        currentDay ? 2 : 1
                )
        );

        TextView dateStrip =
                new TextView(this);

        dateStrip.setText(
                new SimpleDateFormat(
                        "d. MMM",
                        Locale.GERMAN
                ).format(
                        day.getTime()
                )
        );

        dateStrip.setTextSize(13);
        dateStrip.setTypeface(null,Typeface.BOLD);
        dateStrip.setTextColor(
                Color.BLACK
        );
        dateStrip.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);
        dateStrip.setPadding(
                6,
                2,
                4,
                2
        );

        boolean monthStart =
                day.get(
                        Calendar.DAY_OF_MONTH
                ) == 1;

        if (currentDay) {
            dateStrip.setBackgroundColor(UiStyle.INK);dateStrip.setTextColor(Color.WHITE);

        } else if (monthStart) {
            dateStrip.setBackgroundColor(
                    Color.rgb(
                            213,
                            213,
                            213
                    )
            );

        } else {
            dateStrip.setBackgroundColor(
                    Color.rgb(
                            244,
                            244,
                            244
                    )
            );
        }

        EventPreview preview =
                buildEventPreview(
                        day,
                        events
                );

        TextView eventsText =
                new TextView(this);

        eventsText.setText(
                preview.text
        );
        eventsText.setTextSize(10);
        eventsText.setTextColor(
                Color.BLACK
        );
        eventsText.setMaxLines(5);
        eventsText.setEllipsize(
                TextUtils.TruncateAt.END
        );
        eventsText.setLineSpacing(
                0f,
                0.92f
        );
        eventsText.setGravity(
                Gravity.TOP | Gravity.LEFT
        );
        eventsText.setPadding(
                4,
                4,
                4,
                2
        );
        eventsText.setBackgroundColor(
                bodyColor
        );

        eventsText.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        0,
                        1
                )
        );

        cell.addView(dateStrip);
        cell.addView(eventsText);

        if (preview.moreCount > 0) {
            TextView more =
                    new TextView(this);

            more.setText(
                    "+ "
                            + preview.moreCount
                            + " weitere"
            );

            more.setTextSize(9);
            more.setTextColor(
                    Color.DKGRAY
            );
            more.setGravity(
                    Gravity.CENTER
            );
            more.setPadding(
                    2,
                    1,
                    2,
                    2
            );
            more.setBackgroundColor(
                    bodyColor
            );

            cell.addView(more);
        }

        return cell;
    }

    private EventPreview buildEventPreview(
            Calendar day,
            ArrayList<CalendarEvent> events
    ) {
        String dateKey =
                new SimpleDateFormat(
                        "yyyyMMdd",
                        Locale.US
                ).format(
                        day.getTime()
                );

        StringBuilder preview =
                new StringBuilder();

        int totalEvents = 0;
        int shownEvents = 0;

        for (CalendarEvent event
                : events) {

            if (event.occursOn(
                    dateKey
            )) {
                totalEvents++;

                if (shownEvents
                        < PREVIEW_EVENT_LIMIT) {

                    if (preview.length()
                            > 0) {

                        preview.append(
                                "\n"
                        );
                    }

                    preview.append(
                            shortenTitle(
                                    event.getTitle(),
                                    24
                            )
                    );

                    shownEvents++;
                }
            }
        }

        return new EventPreview(
                preview.toString(),
                Math.max(
                        0,
                        totalEvents
                                - shownEvents
                )
        );
    }

    private void showDayDetails(
            Calendar day,
            ArrayList<CalendarEvent> events
    ) {
        showDayDetailsFullscreen(
                (Calendar) day.clone()
        );
    }

    private void showDayDetailsFullscreen(
            final Calendar selectedDay
    ) {
        if (dayDialog != null
                && dayDialog.isShowing()) {

            dayDialog.dismiss();
        }

        final Dialog dialog =
                new Dialog(
                        this,
                        android.R.style.Theme_Holo_Light_NoActionBar_Fullscreen
                );

        fullscreenDayDialog =
                dialog;

        LinearLayout page =
                new LinearLayout(this);

        page.setOrientation(
                LinearLayout.VERTICAL
        );

        page.setBackgroundColor(UiStyle.PAPER);

        page.setPadding(
                18,
                10,
                18,
                10
        );

        LinearLayout header =
                new LinearLayout(this);

        header.setOrientation(
                LinearLayout.HORIZONTAL
        );

        header.setGravity(Gravity.CENTER_VERTICAL);header.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,12,1));

        TextView close =
                new TextView(this);

        close.setText("×");
        close.setTextSize(38);
        close.setTextColor(Color.BLACK);
        close.setGravity(Gravity.CENTER);UiStyle.button(close,false);
        close.setPadding(
                8,
                0,
                20,
                0
        );

        close.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(
                            View view
                    ) {
                        dialog.dismiss();
                    }
                }
        );

        LinearLayout titleArea =
                new LinearLayout(this);

        titleArea.setOrientation(
                LinearLayout.VERTICAL
        );

        titleArea.setGravity(
                Gravity.CENTER
        );

        titleArea.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1
                )
        );

        TextView dateTitle =
                new TextView(this);

        dateTitle.setText(
                new SimpleDateFormat(
                        "EEEE, dd. MMMM yyyy",
                        Locale.GERMAN
                ).format(
                        selectedDay.getTime()
                )
        );

        dateTitle.setTextSize(28);dateTitle.setTypeface(null,Typeface.BOLD);
        dateTitle.setTextColor(Color.BLACK);
        dateTitle.setGravity(Gravity.CENTER);

        TextView weekTitle =
                new TextView(this);

        weekTitle.setText(
                "Kalenderwoche "
                        + selectedDay.get(
                        Calendar.WEEK_OF_YEAR
                )
        );

        weekTitle.setTextSize(15);
        weekTitle.setTextColor(Color.DKGRAY);
        weekTitle.setGravity(Gravity.CENTER);

        titleArea.addView(dateTitle);
        titleArea.addView(weekTitle);

        TextView rightSpacer =
                new TextView(this);

        rightSpacer.setText("");
        rightSpacer.setLayoutParams(
                new LinearLayout.LayoutParams(
                        70,
                        1
                )
        );

        header.addView(close);
        header.addView(titleArea);
        header.addView(rightSpacer);

        page.addView(header);

        ArrayList<CalendarEvent> dayEvents =
                eventsForDay(
                        selectedDay
                );

        LinearLayout summaryRow =
                new LinearLayout(this);

        summaryRow.setOrientation(
                LinearLayout.HORIZONTAL
        );

        summaryRow.setPadding(
                100,
                8,
                100,
                10
        );

        summaryRow.addView(
                createDaySummaryCard(
                        "Termine",
                        String.valueOf(
                                dayEvents.size()
                        )
                )
        );

        summaryRow.addView(
                createDaySummaryCard(
                        "Datum",
                        new SimpleDateFormat(
                                "dd.MM.yyyy",
                                Locale.GERMAN
                        ).format(
                                selectedDay.getTime()
                        )
                )
        );

        summaryRow.addView(
                createDaySummaryCard(
                        "Kalenderwoche",
                        String.valueOf(
                                selectedDay.get(
                                        Calendar.WEEK_OF_YEAR
                                )
                        )
                )
        );

        page.addView(summaryRow);

        ScrollView scroll =
                new ScrollView(this);

        LinearLayout eventList =
                new LinearLayout(this);

        eventList.setOrientation(
                LinearLayout.VERTICAL
        );

        eventList.setPadding(
                90,
                0,
                90,
                0
        );

        if (dayEvents.size() == 0) {
            TextView empty =
                    new TextView(this);

            empty.setText(
                    "Keine Termine an diesem Tag."
            );

            empty.setTextSize(18);
            empty.setTextColor(Color.DKGRAY);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(
                    20,
                    50,
                    20,
                    50
            );

            eventList.addView(empty);

        } else {
            for (CalendarEvent event
                    : dayEvents) {

                eventList.addView(
                        createDayEventCard(
                                event
                        )
                );
            }
        }

        scroll.addView(eventList);

        page.addView(
                scroll,
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        0,
                        1
                )
        );

        LinearLayout navigation =
                new LinearLayout(this);

        navigation.setOrientation(
                LinearLayout.HORIZONTAL
        );

        navigation.setGravity(
                Gravity.CENTER
        );

        navigation.setPadding(
                0,
                8,
                0,
                0
        );

        TextView previous =
                createNavigationButton("‹");

        TextView previousLabel =
                new TextView(this);

        Calendar previousDay =
                (Calendar)
                        selectedDay.clone();

        previousDay.add(
                Calendar.DAY_OF_MONTH,
                -1
        );

        previousLabel.setText(
                new SimpleDateFormat(
                        "EEEE, dd. MMMM",
                        Locale.GERMAN
                ).format(
                        previousDay.getTime()
                )
        );

        previousLabel.setTextSize(14);
        previousLabel.setTextColor(Color.DKGRAY);
        previousLabel.setGravity(Gravity.CENTER);

        previousLabel.setLayoutParams(
                new LinearLayout.LayoutParams(
                        300,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                )
        );

        TextView nextLabel =
                new TextView(this);

        Calendar nextDay =
                (Calendar)
                        selectedDay.clone();

        nextDay.add(
                Calendar.DAY_OF_MONTH,
                1
        );

        nextLabel.setText(
                new SimpleDateFormat(
                        "EEEE, dd. MMMM",
                        Locale.GERMAN
                ).format(
                        nextDay.getTime()
                )
        );

        nextLabel.setTextSize(14);
        nextLabel.setTextColor(Color.DKGRAY);
        nextLabel.setGravity(Gravity.CENTER);

        nextLabel.setLayoutParams(
                new LinearLayout.LayoutParams(
                        300,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                )
        );

        TextView next =
                createNavigationButton("›");

        previous.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(
                            View view
                    ) {
                        dialog.dismiss();

                        selectedDay.add(
                                Calendar.DAY_OF_MONTH,
                                -1
                        );

                        showDayDetailsFullscreen(
                                selectedDay
                        );
                    }
                }
        );

        next.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(
                            View view
                    ) {
                        dialog.dismiss();

                        selectedDay.add(
                                Calendar.DAY_OF_MONTH,
                                1
                        );

                        showDayDetailsFullscreen(
                                selectedDay
                        );
                    }
                }
        );

        navigation.addView(previous);
        navigation.addView(previousLabel);
        navigation.addView(nextLabel);
        navigation.addView(next);

        page.addView(navigation);

        dialog.setContentView(page);

        dialog.setOnDismissListener(
                new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(
                            DialogInterface ignored
                    ) {
                        scheduleAutomaticReset();
                    }
                }
        );

        dialog.show();

        Window window =
                dialog.getWindow();

        if (window != null) {
            window.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
            );

            window.setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(
                            Color.WHITE
                    )
            );

            WindowManager.LayoutParams attributes =
                    window.getAttributes();

            attributes.screenBrightness =
                    lightCurrentlyOn
                            ? Math.max(
                                    SAFE_LIGHT_OFF_BRIGHTNESS,
                                    brightnessPercent / 100.0f
                            )
                            : SAFE_LIGHT_OFF_BRIGHTNESS;

            window.setAttributes(
                    attributes
            );
        }

        dayDialog = null;
    }

    private ArrayList<CalendarEvent> eventsForDay(
            Calendar day
    ) {
        ArrayList<CalendarEvent> result =
                new ArrayList<CalendarEvent>();

        String dateKey =
                new SimpleDateFormat(
                        "yyyyMMdd",
                        Locale.US
                ).format(
                        day.getTime()
                );

        for (CalendarEvent event
                : currentEvents) {

            if (event.occursOn(
                    dateKey
            )) {
                result.add(event);
            }
        }

        return result;
    }

    private LinearLayout createDaySummaryCard(
            String label,
            String value
    ) {
        LinearLayout card =
                new LinearLayout(this);

        card.setOrientation(
                LinearLayout.VERTICAL
        );

        card.setGravity(
                Gravity.CENTER
        );

        card.setPadding(
                8,
                7,
                8,
                7
        );

        card.setBackground(
                createBorderDrawable(
                        Color.rgb(
                                250,
                                250,
                                250
                        ),
                        Color.rgb(
                                205,
                                205,
                                205
                        ),
                        1
                )
        );

        card.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        62,
                        1
                )
        );

        TextView labelView =
                new TextView(this);

        labelView.setText(label);
        labelView.setTextSize(10);
        labelView.setTextColor(Color.DKGRAY);
        labelView.setGravity(Gravity.CENTER);

        TextView valueView =
                new TextView(this);

        valueView.setText(value);
        valueView.setTextSize(15);
        valueView.setTextColor(Color.BLACK);
        valueView.setGravity(Gravity.CENTER);

        card.addView(labelView);
        card.addView(valueView);

        return card;
    }

    private LinearLayout createDayEventCard(
            CalendarEvent event
    ) {
        LinearLayout card =
                new LinearLayout(this);

        card.setOrientation(
                LinearLayout.HORIZONTAL
        );

        card.setPadding(
                14,
                10,
                14,
                10
        );

        card.setBackground(
                createBorderDrawable(
                        Color.WHITE,
                        Color.rgb(
                                190,
                                190,
                                190
                        ),
                        1
                )
        );

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        cardParams.setMargins(
                0,
                0,
                0,
                8
        );

        card.setLayoutParams(cardParams);

        TextView dateRange =
                new TextView(this);

        dateRange.setText(
                event.getDisplayDateRange()
        );

        dateRange.setTextSize(12);
        dateRange.setTextColor(Color.BLACK);dateRange.setTypeface(null,Typeface.BOLD);dateRange.setBackground(UiStyle.panel(UiStyle.SOFT,UiStyle.LINE,9,1));
        dateRange.setGravity(
                Gravity.CENTER
        );

        dateRange.setLayoutParams(
                new LinearLayout.LayoutParams(
                        180,
                        LinearLayout.LayoutParams.MATCH_PARENT
                )
        );

        LinearLayout content =
                new LinearLayout(this);

        content.setOrientation(
                LinearLayout.VERTICAL
        );

        content.setPadding(
                18,
                0,
                8,
                0
        );

        content.setLayoutParams(
                new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1
                )
        );

        TextView title =
                new TextView(this);

        title.setText(
                event.getTitle()
        );

        title.setTextSize(19);title.setTypeface(null,Typeface.BOLD);
        title.setTextColor(Color.BLACK);
        title.setSingleLine(false);

        content.addView(title);

        if (event.getLocation()
                .length() > 0) {

            TextView location =
                    new TextView(this);

            location.setText(
                    "Ort: "
                            + event.getLocation()
            );

            location.setTextSize(12);
            location.setTextColor(Color.DKGRAY);
            location.setPadding(
                    0,
                    3,
                    0,
                    0
            );

            content.addView(location);
        }

        if (event.getDescription()
                .length() > 0) {

            TextView description =
                    new TextView(this);

            description.setText(
                    event.getDescription()
            );

            description.setTextSize(12);
            description.setTextColor(Color.DKGRAY);
            description.setPadding(
                    0,
                    4,
                    0,
                    0
            );

            content.addView(description);
        }

        card.addView(dateRange);
        card.addView(
                createVerticalLine(58)
        );
        card.addView(content);

        return card;
    }

    private void showDayExtendedDetails(
            Calendar day,
            ArrayList<CalendarEvent> events
    ) {
        String dateKey =
                new SimpleDateFormat(
                        "yyyyMMdd",
                        Locale.US
                ).format(
                        day.getTime()
                );

        StringBuilder details =
                new StringBuilder();

        for (CalendarEvent event
                : events) {

            if (!event.occursOn(
                    dateKey
            )) {
                continue;
            }

            if (details.length()
                    > 0) {

                details.append(
                        "\n\n────────────\n\n"
                );
            }

            details.append(
                    event.getTitle()
            );
            details.append("\n");
            details.append(
                    event.getDisplayDateRange()
            );

            if (event.getLocation()
                    .length() > 0) {

                details.append(
                        "\nOrt: "
                );
                details.append(
                        event.getLocation()
                );
            }

            if (event.getDescription()
                    .length() > 0) {

                details.append("\n\n");
                details.append(
                        event.getDescription()
                );
            }

            if (event.getAttendees()
                    .length() > 0) {

                details.append(
                        "\n\nTeilnehmer: "
                );
                details.append(
                        event.getAttendees()
                );
            }
        }

        if (details.length()
                == 0) {

            details.append(
                    "Keine erweiterten Termindaten vorhanden."
            );
        }

        showTextDialog(
                "Termindetails",
                details.toString()
        );
    }

    private void showEventDetails(
            CalendarEvent event
    ) {
        StringBuilder details =
                new StringBuilder();

        details.append(
                event.getDisplayDateRange()
        );

        if (event.getLocation()
                .length() > 0) {

            details.append(
                    "\nOrt: "
            );

            details.append(
                    event.getLocation()
            );
        }

        if (event.getDescription()
                .length() > 0) {

            details.append("\n\n");
            details.append(
                    event.getDescription()
            );
        }

        if (event.getAttendees()
                .length() > 0) {

            details.append(
                    "\n\nTeilnehmer: "
            );

            details.append(
                    event.getAttendees()
            );
        }

        showTextDialog(
                event.getTitle(),
                details.toString()
        );
    }

    private void showTextDialog(
            String title,
            String message
    ) {
        if (dayDialog != null
                && dayDialog.isShowing()) {

            dayDialog.dismiss();
        }

        dayDialog =
                new AlertDialog.Builder(this)
                        .setTitle(title)
                        .setMessage(message)
                        .setPositiveButton(
                                "Schließen",
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(
                                            DialogInterface dialog,
                                            int which
                                    ) {
                                        dialog.dismiss();

                                        scheduleAutomaticReset();
                                    }
                                }
                        )
                        .create();

        dayDialog.show();
    }

    private void scheduleAutomaticReset() {
        resetHandler.removeCallbacks(
                automaticReset
        );

        if(!foreground)return;
        resetHandler.postDelayed(
                automaticReset,
                Math.max(1, automaticResetMinutes)
                        * 60L * 1000L
        );
    }

    private final Runnable automaticReset =
            new Runnable() {
                @Override
                public void run() {
                    navigationOffsetWeeks = 0;
                    activeView =
                            VIEW_CALENDAR;

                    if (currentViewButton
                            != null) {

                        currentViewButton.setVisibility(
                                View.GONE
                        );
                    }

                    if (dayDialog != null
                            && dayDialog.isShowing()) {

                        dayDialog.dismiss();
                    }

                    if (weatherDialog != null
                            && weatherDialog.isShowing()) {

                        weatherDialog.dismiss();
                    }

                    if (warningDialog != null
                            && warningDialog.isShowing()) {

                        warningDialog.dismiss();
                    }

                    if (settingsDialog != null
                            && settingsDialog.isShowing()) {

                        settingsDialog.dismiss();
                    }

                    if (fullscreenDayDialog != null
                            && fullscreenDayDialog.isShowing()) {

                        fullscreenDayDialog.dismiss();
                    }

                    showActiveView();
                    if(foreground && (screensaverDialog==null||!screensaverDialog.isShowing())
                            && HomeRouter.preferDashboard(MainActivity.this))HomeRouter.dashboard(MainActivity.this);
                }
            };

    private boolean isSameDay(
            Calendar first,
            Calendar second
    ) {
        return first.get(
                Calendar.YEAR
        ) == second.get(
                Calendar.YEAR
        ) && first.get(
                Calendar.DAY_OF_YEAR
        ) == second.get(
                Calendar.DAY_OF_YEAR
        );
    }

    private int calculateWeekNumberWidth(){int w=measuredContentWidth>0?measuredContentWidth:getResources().getDisplayMetrics().widthPixels-24;return Math.max(40,w/18);}

    private int calculateCellWidth(){int w=measuredContentWidth>0?measuredContentWidth:getResources().getDisplayMetrics().widthPixels-24;return Math.max(22,(w-calculateWeekNumberWidth())/7);}

    private int calculateDayCellHeight(){int h=measuredContentHeight>0?measuredContentHeight:getResources().getDisplayMetrics().heightPixels-310;return Math.max(58,(h-34)/DISPLAY_WEEKS);}

    private GridLayout.LayoutParams createGridParams(
            int width,
            int height,
            int margin
    ) {
        GridLayout.LayoutParams params =
                new GridLayout.LayoutParams();

        params.width =
                Math.max(
                        1,
                        width
                                - margin * 2
                );

        params.height =
                height;

        params.setMargins(
                margin,
                margin,
                margin,
                margin
        );

        return params;
    }

    private GradientDrawable createBorderDrawable(int fillColor,int strokeColor,int strokeWidth){
        return UiStyle.panel(fillColor,strokeColor,6,strokeWidth);
    }

    private String formatCalendarPreviewTitle(
            String title
    ) {
        if (title == null) {
            return "";
        }

        String clean =
                title.trim()
                        .replace(
                                "\n",
                                " "
                        );

        if (clean.length() <= 15) {
            return clean;
        }

        int breakPosition =
                clean.lastIndexOf(
                        ' ',
                        15
                );

        if (breakPosition < 6) {
            breakPosition = 15;
        }

        String firstLine =
                clean.substring(
                        0,
                        breakPosition
                ).trim();

        String secondLine =
                clean.substring(
                        breakPosition
                ).trim();

        if (secondLine.length() > 16) {
            secondLine =
                    secondLine.substring(
                            0,
                            15
                    ).trim()
                            + "…";
        }

        return firstLine
                + "\n"
                + secondLine;
    }

    private String shortenTitle(
            String title,
            int maxLength
    ) {
        if (title == null) {
            return "";
        }

        if (title.length()
                > maxLength) {

            return title.substring(
                    0,
                    maxLength
            ) + "…";
        }

        return title;
    }

    private static class EventPreview {

        private final String text;
        private final int moreCount;

        private EventPreview(
                String text,
                int moreCount
        ) {
            this.text = text;
            this.moreCount =
                    moreCount;
        }
    }

    @Override protected void onResume(){
        super.onResume();foreground=true;
        if(DisplayPower.manualOverride()!=null){manualLightOverride=DisplayPower.manualOverride();autoLightSleeping=false;temporaryNightWakeActive=false;}
        clockHandler.removeCallbacksAndMessages(null);countdownHandler.removeCallbacksAndMessages(null);batteryHandler.removeCallbacksAndMessages(null);nightHandler.removeCallbacksAndMessages(null);
        startClock();startCountdown();startBatteryUpdates();startNightModeController();scheduleScreensaver();scheduleAutomaticLightOff();rescheduleAutomaticSync();scheduleAutomaticReset();
        if(!initialResume){
            try{String raw=StorageHelper.loadCalendar(this);if(raw!=null&&!raw.isEmpty())currentEvents=CalendarSync.parseCalendar(raw);}catch(Exception ignored){}
            try{String raw=StorageHelper.loadWeatherForecast(this);if(raw!=null&&!raw.isEmpty())forecastDays=WeatherForecastSync.parseForecast(raw);}catch(Exception ignored){}
            if(!forecastDays.isEmpty())drawWeatherForecast();showActiveView();
        }
        if(initialResume||StorageHelper.loadSyncTime(this)==0||System.currentTimeMillis()-StorageHelper.loadSyncTime(this)>=currentSyncIntervalMs())runSync(false);initialResume=false;
        routeHomeIfNeeded();
    }
    @Override protected void onPause(){
        foreground=false;
        clockHandler.removeCallbacksAndMessages(null);countdownHandler.removeCallbacksAndMessages(null);
        batteryHandler.removeCallbacksAndMessages(null);nightHandler.removeCallbacksAndMessages(null);
        screensaverHandler.removeCallbacksAndMessages(null);lightIdleHandler.removeCallbacksAndMessages(null);
        syncHandler.removeCallbacksAndMessages(null);resetHandler.removeCallbacksAndMessages(null);
        buttonAnimationHandler.removeCallbacksAndMessages(null);
        super.onPause();
    }
    @Override
    protected void onDestroy() {
        super.onDestroy();

        clockHandler.removeCallbacksAndMessages(
                null
        );

        countdownHandler.removeCallbacksAndMessages(
                null
        );

        syncHandler.removeCallbacksAndMessages(
                null
        );

        batteryHandler.removeCallbacksAndMessages(
                null
        );

        resetHandler.removeCallbacksAndMessages(
                null
        );

        nightHandler.removeCallbacksAndMessages(
                null
        );

        buttonAnimationHandler.removeCallbacksAndMessages(
                null
        );

        lightIdleHandler.removeCallbacksAndMessages(null);
        screensaverHandler.removeCallbacksAndMessages(null);

        if (dayDialog != null
                && dayDialog.isShowing()) {

            dayDialog.dismiss();
        }

        if (weatherDialog != null
                && weatherDialog.isShowing()) {

            weatherDialog.dismiss();
        }

        if (fullscreenDayDialog != null
                && fullscreenDayDialog.isShowing()) {

            fullscreenDayDialog.dismiss();
        }

        if (settingsDialog != null
                && settingsDialog.isShowing()) {

            settingsDialog.dismiss();
        }
    }
}
