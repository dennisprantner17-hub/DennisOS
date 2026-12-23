package de.dennis.dennisos;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Environment;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputType;
import android.util.AtomicFile;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Private floor plan with optional explicitly mapped Aqara lamps. */
public class FloorPlanActivity extends AppBaseActivity {
    private static final String FILE = "home-floorplan.dplan";
    private static final int REQUEST_PLAN = 90;
    private Plan loaded;
    private TextView status;
    private DashboardText quotaUsedText,quotaRestText,batteryPercentText,batteryTimeText;
    private boolean importing;
    private int selected = -1;
    private PlanView currentMap;
    private volatile boolean visible;
    private boolean querying;
    private boolean paired;
    private AlertDialog blindDialog;
    private String blindDialogName;
    private TextView blindUp,blindDown;
    private TextView lockTile,heatMinus,heatPlus;
    private DashboardIconButton frontlightButton;
    private AlertDialog heaterDialog;
    private AqaraClient.SpecialDevices specialDevices;
    private AqaraClient.SpecialReading specialReading;
    private long specialReadElapsed;


    private Map<String,AqaraConfig.Light> mapped=Collections.emptyMap();
    private Map<String,AqaraClient.State> live=Collections.emptyMap();
    private Map<String,AqaraConfig.Blind> mappedBlinds=Collections.emptyMap();
    private Map<String,AqaraClient.BlindState> liveBlinds=Collections.emptyMap();
    private Map<String,Set<String>> mappedSensors=Collections.emptyMap();
    private Map<String,Map<String,Double>> liveClimate=Collections.emptyMap();
    private long lastReadElapsed;
    private volatile boolean startCancelled;
    private AqaraConfig.Blind pendingStop;
    private boolean pendingGroupStop;
    private final Handler aqaraHandler=new Handler();
    private DashboardSupport dashboardSupport;
    private final Runnable periodicRefresh=()->queryLights();


    private static final class Plan {
        final FloorPlanData data;
        final Bitmap picture;
        Plan(FloorPlanData data, Bitmap picture) { this.data = data; this.picture = picture; }
    }

    void bindFrontlight(DashboardIconButton button){
        frontlightButton=button;
        updateFrontlightButton();
        button.setOnClickListener(v->{
            if(!DisplayPower.toggleManual(this)){
                if(status!=null)status.setText("Tolino-Frontlicht: Änderung nicht bestätigt.");
                return;
            }
            updateFrontlightButton();updateBatteryBadge();button.setEnabled(false);
            button.postDelayed(()->{if(!isDestroyed()){button.setEnabled(true);updateFrontlightButton();}},1200L);
        });
    }
    private void updateFrontlightButton(){
        if(frontlightButton!=null){
            boolean on=DisplayPower.isOn(this);
            frontlightButton.setOnState(on);
            frontlightButton.setContentDescription("Tolino Frontlicht "+(on?"ausschalten":"einschalten"));
        }
    }

    private final Runnable updateBatteryTimer=new Runnable(){
        @Override public void run(){if(visible){updateBatteryBadge();aqaraHandler.postDelayed(this,60_000L);}}
    };
    LinearLayout createBatteryBadge(){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,10,1));card.setPadding(3,3,3,3);
        batteryPercentText=new DashboardText(this,"AKKU —",23,true);
        batteryTimeText=new DashboardText(this,"Wird ermittelt",18,false);
        card.addView(batteryPercentText,new LinearLayout.LayoutParams(-1,0,1));
        card.addView(batteryTimeText,new LinearLayout.LayoutParams(-1,0,1));
        card.setContentDescription("Akku und geschätzte Laufzeit");
        card.setFocusable(true);card.setOnClickListener(v->showBatteryBadge());updateBatteryBadge();return card;
    }
    private void updateBatteryBadge(){
        if(batteryPercentText==null||batteryTimeText==null)return;
        BatteryEstimator.Estimate e=BatteryMonitor.get(this).refresh();
        batteryPercentText.setValue(e.percent<0?"AKKU —":"AKKU "+e.percent+" %");
        batteryTimeText.setValue(e.percent<0?"Nicht verfügbar":e.plugged?"Am Strom":
                e.available()?"ca. "+e.duration():"Laufzeit wird ermittelt");
    }
    private void showBatteryBadge(){
        BatteryEstimator.Estimate e=BatteryMonitor.get(this).refresh();
        String details=e.percent<0?"Akku nicht verfügbar":e.plugged?"Am Strom angeschlossen":
                e.available()?"Voraussichtlich noch "+e.duration()+(e.historical?" (aus früheren Messungen)":" (gemessener Verbrauch)"):
                "Laufzeit wird ermittelt: mindestens 30 Minuten und 2 % Entladung erforderlich.";
        new AlertDialog.Builder(this).setTitle(e.percent<0?"Akku":("Akku "+e.percent+" %"))
                .setMessage(details+"\n\nDie Laufzeit ist eine Schätzung anhand des tatsächlichen Verbrauchs und verändert sich bei Licht, WLAN und Nutzung.")
                .setPositiveButton("OK",null).show();
    }

    @Override protected String appTitle() { return "Wohnungsplan"; }

    @Override protected void buildApp() {
        loaded = readSaved();
        currentMap=null;
        refreshMappings();
        live=Collections.emptyMap();
        liveBlinds=Collections.emptyMap();liveClimate=Collections.emptyMap();
        lastReadElapsed=0;specialDevices=null;specialReading=null;specialReadElapsed=0;
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        int displayWidth=getResources().getDisplayMetrics().widthPixels;
        DashboardLayout dimensions=new DashboardLayout(displayWidth);
        int toolbarHeight=dimensions.rowHeight;
        DashboardText tag=new DashboardText(this,loaded==null?"DEIN ZUHAUSE":loaded.data.title+" / SMART HOME",22,true);
        tag.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);toolbar.addView(tag,new LinearLayout.LayoutParams(0,toolbarHeight,1));
        LinearLayout quotaCard=new LinearLayout(this);quotaCard.setOrientation(LinearLayout.VERTICAL);
        quotaCard.setPadding(3,3,3,3);quotaCard.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,10,1));
        quotaUsedText=new DashboardText(this,"API lokal",20,true);
        quotaRestText=new DashboardText(this,"Rest —",18,false);
        quotaCard.addView(quotaUsedText,new LinearLayout.LayoutParams(-1,0,1));
        quotaCard.addView(quotaRestText,new LinearLayout.LayoutParams(-1,0,1));
        quotaCard.setContentDescription("Lokales API-Kontingent und Monatswechsel");quotaCard.setFocusable(true);quotaCard.setOnClickListener(v->showQuota());
        toolbar.addView(quotaCard,UiStyle.spaced(dimensions.quota,toolbarHeight,5,0));
        updateQuota();
        DashboardText wifi=new DashboardText(this,"WLAN-IMPORT",20,true);UiStyle.button(wifi,false);wifi.setPadding(4,2,4,2);
        wifi.setContentDescription("Grundriss aus dem eigenen WLAN importieren");wifi.setOnClickListener(v->showWifiImport());
        toolbar.addView(wifi,UiStyle.spaced(dimensions.wifi,toolbarHeight,5,0));
        DashboardText file=new DashboardText(this,"DATEI",20,true);UiStyle.button(file,false);file.setPadding(4,2,4,2);
        file.setContentDescription("Grundriss aus einer Datei importieren");file.setOnClickListener(v->openFile());
        toolbar.addView(file,UiStyle.spaced(dimensions.file,toolbarHeight,5,0));
        DashboardText aqara=new DashboardText(this,"AQARA",20,true);UiStyle.button(aqara,false);aqara.setPadding(4,2,4,2);
        aqara.setContentDescription("Aqara Lampen und Rollos verbinden");aqara.setOnClickListener(v->showAqaraSettings());
        toolbar.addView(aqara,UiStyle.spaced(dimensions.aqara,toolbarHeight,5,0));
        content.addView(toolbar);
        status = label(importing ? "Plan wird importiert …" : summary(),
                17, Color.DKGRAY);
        content.addView(status);
        if (loaded == null) {
            content.addView(sectionTitle("Grundriss hinzufügen"));
            content.addView(label("Importiere die private Datei Wohnungsplan.dplan "
                    + "aus dem Download-Ordner oder vorübergehend aus deinem eigenen WLAN. "
                    + "Der Plan wird nur auf diesem Gerät gespeichert. Mit AQARA kannst du den Plan zusammen mit den Geräten verschlüsselt importieren.", 20, Color.BLACK));
            content.addView(label("Die Symbole zeigen deine Lampen und Rollos. "
                    + "Bis Aqara verbunden ist, wird kein Gerät geschaltet.", 18, Color.DKGRAY));
            return;
        }

        final Plan current = loaded;
        final PlanView map = new PlanView(this, current);
        int height = Math.max(300, getResources().getDisplayMetrics().heightPixels - 236);
        currentMap=map;
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(map,new LinearLayout.LayoutParams(0,height,1));
        int sideWidth=Math.max(210,Math.min(310,(int)(getResources().getDisplayMetrics().widthPixels*.23f)));
        row.addView(automationPanel(),UiStyle.spaced(sideWidth,height,8,0));
        content.addView(row,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,height));
        content.addView(label(paired
                ? "Licht/Lüfter direkt antippen · Schwarz = Ein, Weiß = Aus. Rollo: ↑/↓ Relais aktiv, – beide aus. ? unbekannt."
                : "Antippen = Gerätename anzeigen. Aqara noch nicht verbunden.",
                16, Color.DKGRAY));
    }

    private LinearLayout automationPanel(){
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(10,8,10,8);
        panel.setBackground(UiStyle.panel(Color.WHITE,UiStyle.LINE,12,1));
        TextView heading=label("AUTOMATIONEN",19,Color.BLACK);
        heading.setGravity(Gravity.CENTER);
        heading.setTypeface(null,android.graphics.Typeface.BOLD);
        panel.addView(heading,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,52));
        groupTile(panel,"↓\nALLE RUNTER",()->requestGroup(AqaraClient.BlindCommand.DOWN));
        groupTile(panel,"↑\nALLE RAUF",()->requestGroup(AqaraClient.BlindCommand.UP));
        groupTile(panel,"○\nALLES AUS",()->requestLightGroup(false));
        groupTile(panel,"●\nALLES EIN",()->requestLightGroup(true));
        lockTile=label("NUKI · TÜRSTATUS\n—",15,Color.BLACK);
        lockTile.setGravity(Gravity.CENTER);lockTile.setBackground(UiStyle.panel(UiStyle.SOFT,UiStyle.LINE,10,1));
        LinearLayout.LayoutParams lock=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,86);
        lock.setMargins(0,5,0,5);panel.addView(lockTile,lock);
        updateSpecialTiles();
        TextView stop=actionButton("■  ALLE STOPP");
        stop.setTextSize(18);stop.setOnClickListener(v->requestAllStop());
        panel.addView(stop,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,64));
        return panel;
    }

    private void groupTile(LinearLayout panel,String text,Runnable command){
        TextView b=actionButton(text);b.setTextSize(21);
        b.setTypeface(null,android.graphics.Typeface.BOLD);
        b.setOnClickListener(v->command.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,0,1);
        lp.setMargins(0,5,0,5);panel.addView(b,lp);
    }

    @Override protected void onResume(){
        super.onResume();visible=true;DisplayPower.apply(this);updateFrontlightButton();updateQuota();aqaraHandler.removeCallbacks(updateBatteryTimer);updateBatteryTimer.run();queryLights();
        if(loaded!=null){
            if(dashboardSupport==null)dashboardSupport=new DashboardSupport(this);
            dashboardSupport.resume();
        }
    }

    @Override protected void onPause(){
        visible=false;startCancelled=true;updateBlindDialog();updateHeaterDialog();aqaraHandler.removeCallbacks(periodicRefresh);aqaraHandler.removeCallbacks(updateBatteryTimer);
        if(dashboardSupport!=null)dashboardSupport.pause();
        super.onPause();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event){
        if(dashboardSupport!=null && event.getActionMasked()==MotionEvent.ACTION_DOWN)dashboardSupport.touch();
        return super.dispatchTouchEvent(event);
    }

    @Override protected void onDestroy(){
        aqaraHandler.removeCallbacks(periodicRefresh);aqaraHandler.removeCallbacks(updateBatteryTimer);
        super.onDestroy();
    }

    @Override protected void refreshApp(){
        if(querying || importing)return;
        super.refreshApp();
        if(visible)queryLights();
    }

    private Set<String> planNames(boolean blind){
        Set<String> names=new HashSet<String>();
        if(loaded!=null)for(FloorPlanData.Light l:loaded.data.lights)
            if(blind?l.isBlind():l.isBinary())names.add(l.name);
        return names;
    }

    private Set<String> planNames(){return planNames(false);}
    private Set<String> planSensors(){
        Set<String> names=new HashSet<String>();
        if(loaded!=null)for(FloorPlanData.Light l:loaded.data.lights)if(l.isSensor())names.add(l.name);
        return names;
    }

    private void refreshMappings(){
        LinkedHashMap<String,AqaraConfig.Light> next=new LinkedHashMap<String,AqaraConfig.Light>();
        LinkedHashMap<String,AqaraConfig.Blind> nextBlinds=new LinkedHashMap<String,AqaraConfig.Blind>();
        LinkedHashMap<String,Set<String>> nextSensors=new LinkedHashMap<String,Set<String>>();
        paired=false;
        if(loaded!=null)try{
            synchronized(AqaraStore.class){
                AqaraConfig config=new AqaraStore(this).load();
                Set<String> names=planNames();
                for(AqaraConfig.Light l:config.lights)if(names.contains(l.name))next.put(l.name,l);
                Set<String> blinds=planNames(true);
                for(AqaraConfig.Blind b:config.blinds)if(blinds.contains(b.name)&&b.interlockConfirmed)nextBlinds.put(b.name,b);
                Set<String> sensors=planSensors();
                for(AqaraConfig.Sensor r:config.sensors)if(sensors.contains(r.name)){
                    Set<String> kinds=nextSensors.get(r.name);
                    if(kinds==null){kinds=new HashSet<String>();nextSensors.put(r.name,kinds);}
                    kinds.add(r.kind);
                }
                paired=true;
            }
        }catch(Exception ignored){}
        mapped=next;
        mappedBlinds=nextBlinds;mappedSensors=nextSensors;
    }

    private static String quotaNumber(int value){return java.text.NumberFormat.getIntegerInstance(java.util.Locale.GERMANY).format(value);}
    private void updateQuota(){
        if(quotaUsedText!=null&&quotaRestText!=null){
            AqaraQuota.Status q=new AqaraQuotaStore(this).status();
            quotaUsedText.setValue("API lokal · "+quotaNumber(q.used)+" / "+quotaNumber(AqaraQuota.MONTH_LIMIT));
            quotaRestText.setValue("Rest "+quotaNumber(q.remaining)+" · "+q.daysUntilReset+" T. bis "+q.resetDate);
        }
    }
    private void showQuota(){
        AqaraQuota.Status q=new AqaraQuotaStore(this).status();
        new AlertDialog.Builder(this).setTitle("API-Kontingent · lokale Schätzung")
                .setMessage("Monatslimit: "+quotaNumber(AqaraQuota.MONTH_LIMIT)+"\nVerwendet: "+quotaNumber(q.used)
                    +"\nVerbleibend: "+quotaNumber(q.remaining)+"\nNeuer Monat: "+q.resetDate+" · noch "+q.daysUntilReset+" Kalendertag(e)"
                    +"\n\nEigene API-Anfragen werden bei jedem tatsächlichen Sendeversuch gezählt: Status, Schalten, Rücklesen, Gerätesuche, Token-Erneuerung und Fehler. Zähler bleibt bei Neustart und Update erhalten; Monatswechsel nach Ortszeit Wien."
                    +"\n\nGeschätzter lokaler Stand inklusive des beim Verbinden hinterlegten Ausgangswerts. Anfragen anderer Apps, Website und Push-Nachrichten fehlen; kein offizieller Aqara-Kontostand.")
                .setPositiveButton("OK",null).show();
    }

    private boolean hasMappings(){return !mapped.isEmpty() || !mappedBlinds.isEmpty() || !mappedSensors.isEmpty();}

    private String summary(){
        if(loaded==null)return "Noch kein privater Grundriss importiert.";
        if(!paired)return loaded.data.lights.size()+" Gerätesymbole · Aqara noch nicht verbunden";
        if(!hasMappings())return "Aqara verbunden · Keine Geräte dieses Plans zugeordnet";
        int on=0,off=0,fanOn=0,fanOff=0,fanCount=0,knownBlinds=0;
        for(AqaraConfig.Light l:mapped.values()){
            AqaraClient.State state=lightState(l.name);
            if(l.isFan()){fanCount++;if(state==AqaraClient.State.ON)fanOn++;if(state==AqaraClient.State.OFF)fanOff++;}
            else{if(state==AqaraClient.State.ON)on++;if(state==AqaraClient.State.OFF)off++;}
        }
        for(AqaraClient.BlindState state:liveBlinds.values())
            if(state!=AqaraClient.BlindState.UNKNOWN && state!=AqaraClient.BlindState.CONFLICT)knownBlinds++;
        return "Licht: "+on+" Ein · "+off+" Aus · "+(mapped.size()-fanCount-on-off)+" ?"
                +(fanCount==0?"":" / Lüfter: "+fanOn+" Ein · "+fanOff+" Aus")
                +(mappedBlinds.isEmpty()?"":" / Rollos: "+knownBlinds+"/"+mappedBlinds.size());
    }

    private AqaraClient.State lightState(String name){
        AqaraClient.State value=live.get(name);
        return value==null?AqaraClient.State.UNKNOWN:value;
    }

    private AqaraClient.BlindState blindState(String name){
        AqaraClient.BlindState value=liveBlinds.get(name);
        return value==null?AqaraClient.BlindState.UNKNOWN:value;
    }

    private void applySnapshot(AqaraClient.Snapshot result){
        live=result==null?Collections.emptyMap():result.lights;
        liveBlinds=result==null?Collections.emptyMap():result.blinds;
        liveClimate=result==null?Collections.emptyMap():result.climate;
        lastReadElapsed=result==null?0:SystemClock.elapsedRealtime();
        updateQuota();updateMap();updateBlindDialog();
    }

    private boolean freshRead(){return lastReadElapsed>0 && SystemClock.elapsedRealtime()-lastReadElapsed<=75_000L;}

    private void scheduleQuery(){
        aqaraHandler.removeCallbacks(periodicRefresh);
        if(visible && hasMappings())aqaraHandler.postDelayed(periodicRefresh,60_000L);
    }

    private void updateMap(){
        if(currentMap!=null)currentMap.invalidate();
    }

    private void finishedOperation(){
        // A STOP may be requested while a cloud query or direction change is pending.
        // It cancels any not-yet-started movement and is dispatched as the next operation.
        if(pendingGroupStop){
            pendingGroupStop=false;pendingStop=null;
            writeGroup(AqaraClient.BlindCommand.STOP);
        }else if(pendingStop!=null){
            AqaraConfig.Blind stop=pendingStop;pendingStop=null;
            writeBlind(stop,AqaraClient.BlindCommand.STOP);
        }else scheduleQuery();
    }

    private void queryLights(){
        if(!visible || querying || importing || !hasMappings() || loaded==null)return;
        aqaraHandler.removeCallbacks(periodicRefresh);
        final Set<String> names=planNames(),blinds=planNames(true),sensors=planSensors();
        querying=true;updateBlindDialog();updateHeaterDialog();
        final boolean refreshSpecial=specialReadElapsed==0||SystemClock.elapsedRealtime()-specialReadElapsed>=120_000L;
        final AqaraClient.SpecialDevices knownDevices=specialDevices;
        status.setText("Aqara wird aktualisiert …");
        new AsyncTask<Void,Void,AqaraClient.Snapshot>(){
            private Exception failure;
            private AqaraClient.SpecialDevices discovered;
            private AqaraClient.SpecialReading extra;
            @Override protected AqaraClient.Snapshot doInBackground(Void... unused){
                try{
                    if(!visible)return null;
                    synchronized(AqaraClient.class){
                        if(!visible)return null;
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                        AqaraClient client=new AqaraClient(store.load(),new AqaraHttps(FloorPlanActivity.this),store::save,System::currentTimeMillis);
                        AqaraClient.Snapshot basic=client.queryAll(names,blinds,sensors);
                        if(refreshSpecial&&visible){
                            try{
                                discovered=knownDevices==null?client.discoverSpecial():knownDevices;
                                extra=client.readSpecial(discovered);
                            }catch(Exception ignored){}
                        }
                        return basic;
                    }
                }catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(AqaraClient.Snapshot result){
                querying=false;
                if(isDestroyed()){finishedOperation();return;}
                if(refreshSpecial){specialDevices=discovered;specialReading=extra;specialReadElapsed=SystemClock.elapsedRealtime();}
                applySnapshot(result);updateSpecialTiles();updateHeaterDialog();
                if(!isFinishing())status.setText(result==null?errorText(failure):summary());
                finishedOperation();
            }
        }.execute();
    }

    private static String degree(Double value){
        return value==null?"—":String.format(java.util.Locale.GERMANY,"%.1f°C",value);
    }
    private static String lockState(AqaraClient.SpecialReading reading){
        if(reading==null||reading.lock==null)return "Status unbekannt";
        switch(reading.lock){case 0:return "Nicht ganz verriegelt";case 1:return "Verriegelt";
            case 2:return "Entriegelt";case 3:return "Falle zurückgezogen";default:return "Unbekannt";}
    }
    private void updateSpecialTiles(){
        updateMap();
        if(lockTile!=null){
            String stamp=specialReading==null||specialReading.lockTime<=0?"Zeit unbekannt":
                new java.text.SimpleDateFormat("dd.MM. HH:mm",java.util.Locale.GERMANY).format(new java.util.Date(specialReading.lockTime));
            lockTile.setText("NUKI · NUR STATUS\n"+lockState(specialReading)+"\nStand: "+stamp);
        }
    }

    private boolean heaterReady(){
        return visible&&!querying&&!importing&&specialDevices!=null&&specialDevices.adjustable&&specialReading!=null
            &&specialReading.current!=null&&specialReading.target!=null&&specialReadElapsed>0
            &&SystemClock.elapsedRealtime()-specialReadElapsed<=150_000L;
    }
    private void updateHeaterDialog(){
        if(heaterDialog==null||!heaterDialog.isShowing())return;
        Double actual=specialReading==null?null:specialReading.current,target=specialReading==null?null:specialReading.target;
        boolean ready=heaterReady();
        heatMinus.setEnabled(ready&&target>5);heatPlus.setEnabled(ready&&target<35);
        heatMinus.setTextColor(heatMinus.isEnabled()?Color.BLACK:Color.GRAY);
        heatPlus.setTextColor(heatPlus.isEnabled()?Color.BLACK:Color.GRAY);
        heaterDialog.setMessage("Ist: "+degree(actual)+"    Soll: "+degree(target)
                +"\n"+(querying?"Aqara wird aktualisiert …":ready?"Solltemperatur in 0,5°C-Schritten (5–35°C).":"Status oder Einstellmöglichkeit nicht bestätigt."));
    }
    private void selectHeater(){
        if(importing)return;
        LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.HORIZONTAL);controls.setPadding(12,8,12,6);
        heatMinus=actionButton("− 0,5°C");heatPlus=actionButton("+ 0,5°C");
        for(TextView b:new TextView[]{heatMinus,heatPlus}){
            b.setTextSize(26);b.setTypeface(null,android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,100,1);lp.setMargins(4,4,4,4);controls.addView(b,lp);
        }
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Küche · W500 Fußbodenheizung")
                .setMessage("Status wird gelesen …").setView(controls).setNegativeButton("Schließen",null)
                .setNeutralButton("Aktualisieren",null).create();
        heaterDialog=dialog;
        dialog.setOnDismissListener(d->{if(heaterDialog==dialog){heaterDialog=null;heatMinus=null;heatPlus=null;}});
        heatMinus.setOnClickListener(v->adjustHeater(-1));heatPlus.setOnClickListener(v->adjustHeater(1));
        dialog.show();dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            if(!querying){specialReadElapsed=0;queryLights();}
        });
        updateHeaterDialog();
        if(!heaterReady()&&!querying){specialReadElapsed=0;queryLights();}
    }
    private void adjustHeater(final int direction){
        if(!heaterReady()||heaterDialog==null||!heaterDialog.isShowing())return;
        final double expected=specialReading.target,wanted=expected+0.5*direction;
        if(!AqaraClient.validTarget(wanted))return;
        final AqaraClient.SpecialDevices devices=specialDevices;
        aqaraHandler.removeCallbacks(periodicRefresh);querying=true;startCancelled=false;
        updateHeaterDialog();status.setText("Küche · Solltemperatur wird geprüft …");
        new AsyncTask<Void,Void,AqaraClient.SpecialReading>(){
            private Exception failure;
            @Override protected AqaraClient.SpecialReading doInBackground(Void... unused){
                try{synchronized(AqaraClient.class){
                    if(!visible||startCancelled)return null;
                    AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                    AqaraClient client=new AqaraClient(store.load(),new AqaraHttps(FloorPlanActivity.this),store::save,System::currentTimeMillis);
                    return client.adjustHeater(devices,expected,direction,()->visible&&!startCancelled);
                }}catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(AqaraClient.SpecialReading result){
                querying=false;if(isDestroyed()){finishedOperation();return;}
                specialReading=result;specialReadElapsed=result==null?0:SystemClock.elapsedRealtime();
                updateQuota();updateSpecialTiles();updateHeaterDialog();
                boolean confirmed=result!=null&&result.target!=null&&Math.abs(result.target-wanted)<.00001;
                status.setText(confirmed?"Küche · Soll "+degree(result.target)+" bestätigt":"Küche · Sollwert nicht bestätigt. Bitte aktualisieren.");
                finishedOperation();
            }
        }.execute();
    }

    private String errorText(Exception failure){
        if(failure instanceof AqaraClient.ApiError && ((AqaraClient.ApiError)failure).needsPairing())
            return "Aqara-Zugang nicht mehr gültig · bitte neu verbinden";
        return "Aqara-Status unbekannt · Verbindung prüfen oder ↻";
    }

    private void showAqaraSettings(){
        if(querying || importing){status.setText("Bitte warte, bis der Vorgang abgeschlossen ist.");return;}
        if(!paired){showPairing();return;}
        new AlertDialog.Builder(this).setTitle("Aqara · Licht & Rollos")
                .setItems(new String[]{"Status aktualisieren","Küche · Heizung","Neu verbinden","Verbindung auf diesem Gerät trennen"},
                        (d,i)->{
                            if(i==0){queryLights();return;}
                            if(i==1){selectHeater();return;}
                            if(i==2){showPairing();return;}
                            new AlertDialog.Builder(this).setTitle("Lokale Verbindung trennen?")
                                    .setMessage("Die lokalen Zugangsdaten werden entfernt. Dein Aqara-Konto bleibt bestehen.")
                                    .setNegativeButton("Abbrechen",null)
                                    .setPositiveButton("Trennen",(dlg,w)->{
                                        disconnectAqara();
                                    }).show();
                        }).setNegativeButton("Schließen",null).show();
    }

    private void disconnectAqara(){
        if(querying || importing)return;
        importing=true;
        aqaraHandler.removeCallbacks(periodicRefresh);
        status.setText("Lokale Aqara-Verbindung wird getrennt …");
        new AsyncTask<Void,Void,Boolean>(){
            @Override protected Boolean doInBackground(Void... unused){
                try{synchronized(AqaraClient.class){new AqaraStore(FloorPlanActivity.this).clear();}return true;}
                catch(Exception e){return false;}
            }
            @Override protected void onPostExecute(Boolean success){
                importing=false;
                if(isFinishing()||isDestroyed())return;
                if(success){live=Collections.emptyMap();refreshApp();}
                else status.setText("Lokale Verbindung konnte nicht getrennt werden.");
            }
        }.execute();
    }

    private void showPairing(){
        final EditText address=new EditText(this);
        address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        address.setSingleLine(true);address.setHint("192.168.x.x:8766/…");
        final EditText code=new EditText(this);
        code.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        code.setSingleLine(true);code.setHint("32-stelliger Kopplungscode");
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(18,6,18,4);
        form.addView(address);form.addView(code);
        new AlertDialog.Builder(this).setTitle("Aqara privat verbinden")
                .setMessage("Adresse und einmaligen Kopplungscode eingeben. Der verschlüsselte Import kann auch deinen privaten Grundriss enthalten. Nur zugeordnete Lampen und verriegelte Rollos werden verwendet.")
                .setView(form).setNegativeButton("Abbrechen",null)
                .setPositiveButton("Verbinden",(d,w)->{
                    try{
                        URI uri=FloorPlanData.lanAddress(address.getText().toString());
                        byte[] key=AqaraPairing.key(code.getText().toString());
                        code.setText("");
                        pair(uri,key);
                    }catch(Exception e){status.setText("Adresse oder Kopplungscode ungültig.");}
                }).show();
    }

    private void pair(final URI uri,final byte[] key){
        if(importing || querying){Arrays.fill(key,(byte)0);return;}
        importing=true;
        aqaraHandler.removeCallbacks(periodicRefresh);
        status.setText("Verschlüsselte Kopplung wird importiert …");
        final FloorPlanData existing=loaded==null?null:loaded.data;
        new AsyncTask<Void,Void,Boolean>(){
            @Override protected Boolean doInBackground(Void... unused){
                byte[] plain=null;
                try{
                    plain=AqaraPairing.decrypt(download(uri),key);
                    AqaraBundle bundle=AqaraBundle.parse(plain,existing);
                    if(bundle.planBytes!=null)decode(bundle.planBytes); // validate PNG before any write
                    synchronized(AqaraClient.class){
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                        if(bundle.planBytes!=null)store.saveCombined(bundle.config,bundle.planBytes);
                        else store.save(bundle.config);
                        new AqaraQuotaStore(FloorPlanActivity.this).seed(bundle.quotaBaseline,bundle.quotaMonth);
                    }
                    return true;
                }catch(Exception e){return false;}
                finally{Arrays.fill(key,(byte)0);if(plain!=null)Arrays.fill(plain,(byte)0);}
            }
            @Override protected void onPostExecute(Boolean success){
                importing=false;
                if(isFinishing() || isDestroyed())return;
                if(success){live=Collections.emptyMap();refreshApp();}
                else{status.setText("Kopplung fehlgeschlagen · Adresse, Code und WLAN prüfen.");scheduleQuery();}
            }
        }.execute();
    }

    private void selectLamp(String name){
        if(!mapped.containsKey(name)){
            status.setText(name+(paired?" · Noch nicht zugeordnet":" · Aqara noch nicht verbunden"));
            return;
        }
        if(querying || importing){status.setText("Bitte warte auf Aqara …");return;}
        AqaraClient.State state=lightState(name);
        if(state==AqaraClient.State.UNKNOWN || !freshRead()){
            status.setText(name+" · Aktualisiere Status; anschließend erneut antippen.");
            queryLights();return;
        }
        writeLamp(mapped.get(name),state==AqaraClient.State.OFF);
    }

    private static String stateLabel(AqaraClient.State state){
        return state==AqaraClient.State.ON?"Ein":state==AqaraClient.State.OFF?"Aus":"Unbekannt";
    }

    private static boolean sameMapping(AqaraConfig.Light a,AqaraConfig.Light b){
        return a!=null && b!=null && a.subjectId.equals(b.subjectId)
                && a.resourceId.equals(b.resourceId) && a.writeResourceId.equals(b.writeResourceId)
                && a.onValue.equals(b.onValue)&&a.offValue.equals(b.offValue)&&a.kind.equals(b.kind);
    }

    private void writeLamp(final AqaraConfig.Light mapping,final boolean on){
        if(!visible || querying || importing || !sameMapping(mapping,mapped.get(mapping.name)))return;
        if(!freshRead() || lightState(mapping.name)!=(on?AqaraClient.State.OFF:AqaraClient.State.ON)){
            status.setText("Status hat sich geändert. Bitte erneut antippen.");return;
        }
        aqaraHandler.removeCallbacks(periodicRefresh);
        final Set<String> names=planNames(),blinds=planNames(true),sensors=planSensors();
        querying=true;
        Map<String,AqaraClient.State> pending=new LinkedHashMap<String,AqaraClient.State>(live);
        pending.put(mapping.name,AqaraClient.State.UNKNOWN);live=pending;updateMap();
        status.setText(mapping.name+" · Schaltbefehl wird gesendet …");
        new AsyncTask<Void,Void,AqaraClient.Snapshot>(){
            private Exception failure;
            @Override protected AqaraClient.Snapshot doInBackground(Void... unused){
                try{
                    if(!visible)return null;
                    synchronized(AqaraClient.class){
                        if(!visible)return null;
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                        AqaraConfig config=store.load();
                        if(!sameMapping(mapping,config.light(mapping.name)))throw new IOException("Mapping changed.");
                        AqaraClient client=new AqaraClient(config,new AqaraHttps(FloorPlanActivity.this),store::save,System::currentTimeMillis);
                        client.write(mapping.name,on,names);
                        Thread.sleep(800);
                        return client.queryAll(names,blinds,sensors);
                    }
                }catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(AqaraClient.Snapshot result){
                querying=false;
                if(isDestroyed()){finishedOperation();return;}
                applySnapshot(result);
                if(result==null)status.setText(mapping.name+" · Schalten nicht bestätigt. "+errorText(failure));
                else{
                    AqaraClient.State state=lightState(mapping.name);
                    boolean confirmed=state==(on?AqaraClient.State.ON:AqaraClient.State.OFF);
                    status.setText(mapping.name+" · "+(confirmed?"Status bestätigt: ":"Aqara meldet: ")+stateLabel(state));
                }
                finishedOperation();
            }
        }.execute();
    }

    private static String blindLabel(AqaraClient.BlindState state){
        switch(state){
            case UP_RELAY: return "Auf-Relais aktiv";
            case DOWN_RELAY: return "Ab-Relais aktiv";
            case BOTH_OFF: return "Beide Relais aus";
            case CONFLICT: return "Relais-Konflikt";
            default: return "Status unbekannt";
        }
    }

    private void selectBlind(String name){
        final AqaraConfig.Blind mapping=mappedBlinds.get(name);
        if(mapping==null){status.setText(name+(paired?" · Noch nicht zugeordnet":" · Aqara noch nicht verbunden"));return;}
        AqaraClient.BlindState state=blindState(name);
        status.setText(name+" · "+blindLabel(state));
        if(importing){status.setText("Bitte warte auf den Import …");return;}
        if(blindDialog!=null)blindDialog.dismiss();
        LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setPadding(12,8,12,6);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(name+" · Rollo")
                .setMessage("Aqara meldet: "+blindLabel(state)+". Kein Positionswert verfügbar.")
                .setView(controls).setNegativeButton("Schließen",null)
                .setNeutralButton("Aktualisieren",(d,w)->queryLights()).create();
        TextView up=actionButton("↑\nRAUF"),stop=actionButton("■\nSTOPP"),down=actionButton("↓\nRUNTER");
        for(TextView b:new TextView[]{up,stop,down}){
            b.setTextSize(23);b.setTypeface(null,android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,110,1);
            lp.setMargins(4,4,4,4);controls.addView(b,lp);
        }
        up.setOnClickListener(v->chooseBlindDirection(dialog,mapping,AqaraClient.BlindCommand.UP));
        stop.setOnClickListener(v->{dialog.dismiss();requestStop(mapping);});
        down.setOnClickListener(v->chooseBlindDirection(dialog,mapping,AqaraClient.BlindCommand.DOWN));
        blindDialog=dialog;blindDialogName=name;blindUp=up;blindDown=down;
        dialog.setOnDismissListener(d->{if(blindDialog==dialog){blindDialog=null;blindDialogName=null;blindUp=null;blindDown=null;}});
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->queryLights());
        updateBlindDialog();
        if(!blindCanStart(name)&&!querying)queryLights();
    }

    private boolean blindCanStart(String name){
        return AqaraClient.canStartBlind(visible,querying||importing,freshRead(),blindState(name));
    }

    private void updateBlindDialog(){
        if(blindDialog==null||!blindDialog.isShowing()||blindDialogName==null)return;
        boolean ready=blindCanStart(blindDialogName);
        for(TextView control:new TextView[]{blindUp,blindDown}){
            control.setEnabled(ready);control.setTextColor(ready?Color.BLACK:Color.GRAY);
        }
        String info=querying?" Status wird aktualisiert …":ready?" Richtung wählen.":" Status nicht bestätigt. Aktualisieren oder Stopp wählen.";
        blindDialog.setMessage("Aqara meldet: "+blindLabel(blindState(blindDialogName))+". Kein Positionswert verfügbar."+info);
    }

    private void chooseBlindDirection(AlertDialog dialog,AqaraConfig.Blind mapping,AqaraClient.BlindCommand command){
        // Re-evaluate the live state, never rely on the state at dialog creation.
        // Refresh alone cannot cause a movement: an explicit new button tap is required.
        if(!blindCanStart(mapping.name)){
            updateBlindDialog();if(!querying)queryLights();return;
        }
        dialog.dismiss();writeBlind(mapping,command);
    }

    private static boolean sameBlind(AqaraConfig.Blind a,AqaraConfig.Blind b){
        return a!=null && b!=null && a.interlockConfirmed && b.interlockConfirmed
                && a.subjectId.equals(b.subjectId) && a.upResourceId.equals(b.upResourceId)
                && a.downResourceId.equals(b.downResourceId) && a.upWriteResourceId.equals(b.upWriteResourceId)
                && a.downWriteResourceId.equals(b.downWriteResourceId);
    }

    private void requestStop(AqaraConfig.Blind mapping){
        if(importing || !sameBlind(mapping,mappedBlinds.get(mapping.name)))return;
        if(querying){
            startCancelled=true;
            if(pendingStop==null || pendingStop.name.equals(mapping.name)){
                pendingStop=mapping;
                status.setText(mapping.name+" · Stopp folgt nach laufender Anfrage");
            }else status.setText("Ein Stopp wartet bereits. Bitte danach erneut stoppen.");
            return;
        }
        writeBlind(mapping,AqaraClient.BlindCommand.STOP);
    }

    private void writeBlind(final AqaraConfig.Blind mapping,final AqaraClient.BlindCommand command){
        final boolean stop=command==AqaraClient.BlindCommand.STOP;
        if((!visible&&!stop) || querying || importing || !sameBlind(mapping,mappedBlinds.get(mapping.name)))return;
        if(!stop && (!freshRead() || blindState(mapping.name)==AqaraClient.BlindState.UNKNOWN
                || blindState(mapping.name)==AqaraClient.BlindState.CONFLICT)){
            status.setText("Rollo-Status nicht bestätigt. Bitte aktualisieren oder Stopp wählen.");return;
        }
        aqaraHandler.removeCallbacks(periodicRefresh);
        final Set<String> lights=planNames(),blinds=planNames(true),sensors=planSensors();
        querying=true;
        startCancelled=stop;
        Map<String,AqaraClient.BlindState> pending=new LinkedHashMap<String,AqaraClient.BlindState>(liveBlinds);
        pending.put(mapping.name,AqaraClient.BlindState.UNKNOWN);liveBlinds=pending;updateMap();
        status.setText(mapping.name+(stop?" · Stopp wird gesendet …":" · Relais-Sicherheit wird geprüft …"));
        new AsyncTask<Void,Void,AqaraClient.Snapshot>(){
            private Exception failure;
            @Override protected AqaraClient.Snapshot doInBackground(Void... unused){
                try{
                    if(!visible&&!stop)return null;
                    synchronized(AqaraClient.class){
                        if(!visible&&!stop)return null;
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                        AqaraConfig config=store.load();
                        if(!sameBlind(mapping,config.blind(mapping.name)))throw new IOException("Mapping changed.");
                        AqaraClient client=new AqaraClient(config,new AqaraHttps(FloorPlanActivity.this),store::save,System::currentTimeMillis);
                        client.moveBlind(mapping.name,command,blinds,()->visible&&!startCancelled);
                        // If STOP was pressed during an operation, dispatch it before a routine confirmation query.
                        if(startCancelled&&!stop)return null;
                        Thread.sleep(800);
                        return client.queryAll(lights,blinds,sensors);
                    }
                }catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(AqaraClient.Snapshot result){
                querying=false;
                if(isDestroyed()){finishedOperation();return;}
                applySnapshot(result);
                if(!isFinishing())status.setText(result==null
                        ? mapping.name+" · Befehl nicht bestätigt. "+errorText(failure)
                        : mapping.name+" · "+blindLabel(blindState(mapping.name)));
                finishedOperation();
            }
        }.execute();
    }

    private void requestGroup(final AqaraClient.BlindCommand command){
        if(importing||querying){status.setText("Bitte laufenden Vorgang abwarten, dann erneut antippen.");return;}
        if(mappedBlinds.isEmpty()){status.setText("Keine Rollos zugeordnet.");return;}
        if(!visible)return;
        // A direct tap is explicit authorization for this action. The background
        // operation performs a fresh preflight read before any movement.
        writeGroup(command);
    }

    private void requestLightGroup(final boolean on){
        if(importing||querying){status.setText("Bitte laufenden Vorgang abwarten, dann erneut antippen.");return;}
        if(!visible)return;
        final Map<String,AqaraConfig.Light> selected=new LinkedHashMap<String,AqaraConfig.Light>();
        for(AqaraConfig.Light l:mapped.values())if(AqaraClient.lightAutomationTarget(l,on))selected.put(l.name,l);
        if(selected.isEmpty()){status.setText("Keine passenden Lichtkreise zugeordnet.");return;}
        final Set<String> names=new HashSet<String>(selected.keySet()),lights=planNames(),blinds=planNames(true),sensors=planSensors();
        aqaraHandler.removeCallbacks(periodicRefresh);
        querying=true;startCancelled=false;
        final String action=on?"ALLES EIN":"ALLES AUS";
        status.setText(action+" · Status wird geprüft …");
        new AsyncTask<Void,Void,AqaraClient.Snapshot>(){
            private AqaraClient.GroupOutcome outcome;
            private Exception failure;
            @Override protected AqaraClient.Snapshot doInBackground(Void... unused){
                try{
                    synchronized(AqaraClient.class){
                        if(!visible||startCancelled)return null;
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);AqaraConfig config=store.load();
                        for(AqaraConfig.Light l:selected.values())if(!sameMapping(l,config.light(l.name)))throw new IOException("Mapping changed.");
                        AqaraClient client=new AqaraClient(config,new AqaraHttps(FloorPlanActivity.this),store::save,System::currentTimeMillis);
                        outcome=client.switchLights(names,on,()->visible&&!startCancelled);
                        if(startCancelled||!visible)return null;
                        Thread.sleep(800);
                        return client.queryAll(lights,blinds,sensors);
                    }
                }catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(AqaraClient.Snapshot result){
                querying=false;if(isDestroyed()){finishedOperation();return;}
                applySnapshot(result);
                int confirmed=0;
                for(String name:names)if(lightState(name)==(on?AqaraClient.State.ON:AqaraClient.State.OFF))confirmed++;
                status.setText(action+" · "+confirmed+"/"+names.size()+" bestätigt"
                        +(result==null?" · "+errorText(failure):outcome!=null&&outcome.failure!=null?" · Teilweise abgebrochen":""));
                finishedOperation();
            }
        }.execute();
    }

    private void requestAllStop(){
        if(importing || mappedBlinds.isEmpty()){status.setText("Keine Rollos verfügbar.");return;}
        if(querying){
            startCancelled=true;pendingGroupStop=true;pendingStop=null;
            status.setText("ALLE STOPP folgt nach laufender Anfrage.");return;
        }
        writeGroup(AqaraClient.BlindCommand.STOP);
    }

    private String groupRelays(Set<String> names){
        int up=0,down=0,off=0,unknown=0;
        for(String name:names){
            switch(blindState(name)){
                case UP_RELAY: up++;break;case DOWN_RELAY:down++;break;
                case BOTH_OFF:off++;break;default:unknown++;
            }
        }
        return "Relais: "+up+" ↑ · "+down+" ↓ · "+off+" aus · "+unknown+" ?";
    }

    private void writeGroup(final AqaraClient.BlindCommand command){
        final boolean stop=command==AqaraClient.BlindCommand.STOP;
        if(querying||importing||mappedBlinds.isEmpty()||(!stop&&!visible))return;
        aqaraHandler.removeCallbacks(periodicRefresh);
        final Map<String,AqaraConfig.Blind> captured=new LinkedHashMap<String,AqaraConfig.Blind>(mappedBlinds);
        final Set<String> names=new HashSet<String>(captured.keySet()),lights=planNames(),blinds=planNames(true),sensors=planSensors();
        querying=true;startCancelled=stop;
        Map<String,AqaraClient.BlindState> pending=new LinkedHashMap<String,AqaraClient.BlindState>(liveBlinds);
        for(String name:names)pending.put(name,AqaraClient.BlindState.UNKNOWN);
        liveBlinds=pending;updateMap();
        status.setText(stop?"ALLE STOPP wird gesendet …":"Gruppe wird nacheinander sicher geprüft …");
        new AsyncTask<Void,Void,AqaraClient.Snapshot>(){
            private AqaraClient.GroupOutcome outcome;
            private Exception failure;
            @Override protected AqaraClient.Snapshot doInBackground(Void... unused){
                try{
                    if(!visible&&!stop)return null;
                    synchronized(AqaraClient.class){
                        if(!visible&&!stop)return null;
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                        AqaraConfig config=store.load();
                        for(AqaraConfig.Blind b:captured.values())if(!sameBlind(b,config.blind(b.name)))throw new IOException("Mapping changed.");
                        AqaraClient client=new AqaraClient(config,new AqaraHttps(FloorPlanActivity.this),store::save,System::currentTimeMillis);
                        if(!stop){
                            AqaraClient.Snapshot preflight=client.queryAll(Collections.<String>emptySet(),names);
                            for(String name:names){
                                AqaraClient.BlindState state=preflight.blinds.get(name);
                                if(state==null||state==AqaraClient.BlindState.UNKNOWN||state==AqaraClient.BlindState.CONFLICT)
                                    throw new IOException("Group relay status unconfirmed.");
                            }
                        }
                        outcome=client.moveGroup(names,command,()->visible&&!startCancelled);
                        // Explicit pending stop must run before any routine status query.
                        if(startCancelled&&!stop)return null;
                        return visible||stop?client.queryAll(lights,blinds,sensors):null;
                    }
                }catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(AqaraClient.Snapshot result){
                querying=false;
                if(isDestroyed()){finishedOperation();return;}
                applySnapshot(result);
                if(!isFinishing()){
                    String progress=outcome==null?"Gruppe nicht bestätigt":
                            (outcome.completed==outcome.total && outcome.failure==null && !outcome.cancelled
                             ? "Gruppe geprüft: "+outcome.completed+"/"+outcome.total
                             : "Gruppe teilw./abgebrochen: "+outcome.completed+"/"+outcome.total);
                    status.setText(progress+" · "+(result==null?errorText(failure):groupRelays(names)));
                }
                finishedOperation();
            }
        }.execute();
    }

    private Plan readSaved() {
        try{
            AqaraStore store=new AqaraStore(this);
            byte[] old=store.loadPlan();
            Plan current=decode(old);
            byte[] decrypted=null;
            try{
                if(store.appliedPlanCode()>=PlanUpdate.CODE)return current;
                AqaraConfig config=store.load();
                try(InputStream in=getAssets().open("floorplan-private-update.dpu")){
                    decrypted=PlanUpdate.decrypt(FloorPlanData.read(in),config.appKey);
                }
                PlanUpdate.Update next=PlanUpdate.updatedPlan(decrypted,current.data,store.appliedPlanCode());
                if(next!=null){
                    Plan verified=decode(next.plan);
                    if(store.savePlanUpdate(next,PlanUpdate.fingerprint(current.data),PlanUpdate.CODE))return verified;
                }
            }catch(Exception ignored){}
            finally{if(decrypted!=null)Arrays.fill(decrypted,(byte)0);}
            return current;
        }catch(Exception e){return null;}
    }

    private Plan decode(byte[] bytes) throws Exception {
        FloorPlanData data = FloorPlanData.parse(bytes);
        byte[] png = Base64.decode(data.image, Base64.NO_WRAP);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(png, 0, png.length, bounds);
        if (!"image/png".equals(bounds.outMimeType) || bounds.outWidth < 100
                || bounds.outHeight < 100 || bounds.outWidth > 2500 || bounds.outHeight > 2500
                || (long) bounds.outWidth * bounds.outHeight > 4_000_000L)
            throw new IOException("Ungültiges Grundrissbild.");
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap bitmap = BitmapFactory.decodeByteArray(png, 0, png.length, opts);
        if (bitmap == null) throw new IOException("Grundrissbild konnte nicht gelesen werden.");
        return new Plan(data, bitmap);
    }

    private void savePrivate(byte[] bytes)throws Exception{
        new AqaraStore(this).savePlan(bytes);
    }

    private interface Source { byte[] read() throws Exception; }

    private void load(final Source source) {
        if (importing || querying) return;
        importing = true;
        status.setText("Plan wird importiert …");
        new AsyncTask<Void, Void, Plan>() {
            private Exception failure;
            @Override protected Plan doInBackground(Void... unused) {
                try {
                    byte[] bytes = source.read();
                    Plan plan = decode(bytes);
                    savePrivate(bytes);
                    return plan;
                } catch (Exception e) {
                    failure = e;
                    return null;
                }
            }
            @Override protected void onPostExecute(Plan plan) {
                importing = false;
                if (isFinishing() || isDestroyed()) return;
                if (plan != null) {
                    selected = -1;
                    refreshApp();
                    if(!paired)status.setText("Import abgeschlossen · "+plan.data.lights.size()+" Lampensymbole · Offline");
                } else {
                    status.setText("Import nicht möglich. Vorhandener Plan bleibt unverändert.");
                    new AlertDialog.Builder(FloorPlanActivity.this)
                            .setTitle("Import fehlgeschlagen")
                            .setMessage(failure instanceof IOException
                                    ? "Datei oder Verbindung prüfen und erneut versuchen."
                                    : "Das Grundrissformat ist ungültig.")
                            .setPositiveButton("OK", null).show();
                }
            }
        }.execute();
    }

    private void showWifiImport() {
        if (importing || querying) return;
        final EditText address = new EditText(this);
        address.setSingleLine(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("192.168.x.x:8765/…");
        new AlertDialog.Builder(this).setTitle("Privater WLAN-Import")
                .setMessage("Gib die einmalige Adresse vom Mac ein. "
                        + "Beide Geräte müssen im eigenen WLAN sein.")
                .setView(address).setNegativeButton("Abbrechen", null)
                .setPositiveButton("Importieren", (dialog, which) -> {
                    final String value = address.getText().toString();
                    try {
                        final URI uri = FloorPlanData.lanAddress(value);
                        load(() -> download(uri));
                    } catch (Exception ex) {
                        status.setText("Ungültige lokale WLAN-Adresse. Bitte erneut eingeben.");
                    }
                }).show();
    }

    private byte[] download(URI uri) throws Exception {
        HttpURLConnection conn = (HttpURLConnection)uri.toURL().openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(12_000);
            conn.setReadTimeout(20_000);
            if (conn.getResponseCode() != 200) throw new IOException("Nicht erreichbar.");
            if (conn.getContentLength() > FloorPlanData.MAX_BYTES) throw new IOException("Zu groß.");
            try (InputStream in = conn.getInputStream()) {
                return FloorPlanData.read(in);
            }
        } finally { conn.disconnect(); }
    }

    private void openFile() {
        if (importing || querying) return;
        final File downloaded = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Wohnungsplan.dplan");
        if (downloaded.isFile()) {
            new AlertDialog.Builder(this).setTitle("Privaten Plan importieren?")
                    .setMessage("Wohnungsplan.dplan aus Downloads verwenden?")
                    .setNegativeButton("Abbrechen", null)
                    .setPositiveButton("Importieren", (d, w) -> load(() -> {
                        try (FileInputStream in = new FileInputStream(downloaded)) {
                            return FloorPlanData.read(in);
                        }
                    })).show();
        } else {
            try {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.setType("*/*");
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(intent, REQUEST_PLAN);
            } catch (Exception e) {
                status.setText("Datei Wohnungsplan.dplan in Downloads ablegen oder WLAN-IMPORT verwenden.");
            }
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode == REQUEST_PLAN && resultCode == RESULT_OK && result != null
                && result.getData() != null) {
            final Uri uri = result.getData();
            load(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IOException("Datei fehlt.");
                    return FloorPlanData.read(in);
                }
            });
        }
    }

    private final class PlanView extends View {
        private final Plan plan;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF rect = new RectF(),heaterRect=new RectF();
        private PlanOverlayPlacement.Point heaterAnchor;
        private float anchorWidth,anchorHeight,anchorBoxWidth,anchorBoxHeight;
        private float radius;

        PlanView(Context context, Plan plan) {
            super(context);
            this.plan = plan;
            setFocusable(true);
            setClickable(true);
            setContentDescription("Grundriss mit Lampen- und Rollo-Symbolen. Durch Antippen wird das Gerät angezeigt.");
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            c.drawColor(Color.WHITE);
            float scale = Math.min((getWidth() - 12f) / plan.picture.getWidth(),
                    (getHeight() - 12f) / plan.picture.getHeight());
            if (scale <= 0) return;
            float w = plan.picture.getWidth() * scale, h = plan.picture.getHeight() * scale;
            rect.set((getWidth()-w)/2, (getHeight()-h)/2,
                    (getWidth()+w)/2, (getHeight()+h)/2);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.BLACK);
            c.drawBitmap(plan.picture, null, rect, p);
            radius = Math.max(12f, Math.min(24f, Math.min(w,h)*.027f));
            for (int i = 0; i < plan.data.lights.size(); i++) {
                FloorPlanData.Light light = plan.data.lights.get(i);
                float x = rect.left + (float)light.x * rect.width();
                float y = rect.top + (float)light.y * rect.height();
                if(light.isBlind()||light.isFan()){
                    float fullRadius=radius;radius*=.82f;
                    if(light.isBlind())drawBlind(c,x,y,light.name,i==selected);
                    else drawFan(c,x,y,light.name,i==selected);
                    radius=fullRadius;
                }
                else if(light.isSensor())drawClimate(c,x,y,light.name);
                else {
                    float fullRadius=radius;
                    // Close marked lamps keep a small visual gap; distant lamps use full size.
                    for(int j=0;j<plan.data.lights.size();j++)if(j!=i){
                        FloorPlanData.Light other=plan.data.lights.get(j);
                        if(!other.isBinary())continue;
                        float dx=(float)(other.x-light.x)*rect.width();
                        float dy=(float)(other.y-light.y)*rect.height();
                        radius=Math.min(radius,Math.max(12f,(float)Math.hypot(dx,dy)/2f-2f));
                    }
                    drawLamp(c,x,y,light.name,i==selected);
                    radius=fullRadius;
                }
            }
            drawHeaterOverlay(c);
        }

        private boolean planClear(double left,double top,double right,double bottom){
            Bitmap image=plan.picture;
            int x0=Math.max(0,(int)(left*image.getWidth())-2),x1=Math.min(image.getWidth()-1,(int)(right*image.getWidth())+2);
            int y0=Math.max(0,(int)(top*image.getHeight())-2),y1=Math.min(image.getHeight()-1,(int)(bottom*image.getHeight())+2);
            // Dense enough to reject room captions and wall lines without processing the whole bitmap.
            for(int y=y0;y<=y1;y+=2)for(int x=x0;x<=x1;x+=2){
                int pixel=image.getPixel(x,y);
                if(Color.alpha(pixel)>127&&(Color.red(pixel)<175||Color.green(pixel)<175||Color.blue(pixel)<175))return false;
            }
            return true;
        }

        private void drawHeaterOverlay(Canvas c){
            heaterRect.setEmpty();
            if(specialDevices==null||!specialDevices.hasHeater())return;
            float font=Math.max(17f,radius*.94f);
            String top="Ist "+degree(specialReading==null?null:specialReading.current),
                lower="Soll "+degree(specialReading==null?null:specialReading.target);
            p.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD));
            p.setTextSize(font);p.setTextAlign(Paint.Align.CENTER);
            // Reserve stable space for every possible formatted value, so the badge never shifts with changes.
            float bw=Math.max(p.measureText("Ist −20,0°C"),p.measureText("Soll 35,0°C"))+18;
            float bh=font*2+10;
            if(heaterAnchor==null||Math.abs(anchorWidth-rect.width())>.5f||Math.abs(anchorHeight-rect.height())>.5f
                    ||Math.abs(anchorBoxWidth-bw)>.5f||Math.abs(anchorBoxHeight-bh)>.5f){
                heaterAnchor=PlanOverlayPlacement.kitchen(plan.data,rect.width(),rect.height(),bw,bh,radius,this::planClear);
                anchorWidth=rect.width();anchorHeight=rect.height();anchorBoxWidth=bw;anchorBoxHeight=bh;
            }
            if(heaterAnchor==null){p.setTypeface(android.graphics.Typeface.DEFAULT);return;}
            float x=rect.left+(float)heaterAnchor.x*rect.width(),y=rect.top+(float)heaterAnchor.y*rect.height();
            heaterRect.set(x-bw/2,y-bh/2,x+bw/2,y+bh/2);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);c.drawRoundRect(heaterRect,6,6,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setColor(Color.BLACK);c.drawRoundRect(heaterRect,6,6,p);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.BLACK);
            c.drawText(top,x,y-2,p);p.setTextSize(font*.94f);p.setTypeface(android.graphics.Typeface.DEFAULT);c.drawText(lower,x,y+font,p);
        }

        private String climateValue(String name,String kind,String unit,int decimals){
            Map<String,Double> values=liveClimate.get(name);
            Double value=values==null?null:values.get(kind);
            if(value==null)return "—";
            return String.format(java.util.Locale.GERMANY,"%."+decimals+"f",value)+unit;
        }

        private void drawClimate(Canvas c,float x,float y,String name){
            Set<String> kinds=mappedSensors.get(name);
            if(kinds==null)return;
            String top="";
            if(name.toLowerCase(java.util.Locale.ROOT).startsWith("garten"))top="Außen ";
            if(kinds.contains("temperature"))top+=climateValue(name,"temperature","°C",1);
            if(kinds.contains("humidity"))top+=(top.isEmpty()?"":" · ")+climateValue(name,"humidity","%",0);
            String second=kinds.contains("pressure")?climateValue(name,"pressure"," hPa",1):"";
            float font=Math.max(17f,radius*.94f);
            p.setTextSize(font);p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD));
            float width=Math.max(p.measureText(top),p.measureText(second))+14;
            float height=second.isEmpty()?font+10:font*2+10;
            RectF badge=new RectF(x-width/2,y-height/2,x+width/2,y+height/2);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);
            c.drawRoundRect(badge,6,6,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.3f);p.setColor(Color.DKGRAY);
            c.drawRoundRect(badge,6,6,p);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.BLACK);
            c.drawText(top,x,second.isEmpty()?y+font*.36f:y-2,p);
            if(!second.isEmpty()){
                p.setTypeface(android.graphics.Typeface.DEFAULT);p.setTextSize(font*.94f);c.drawText(second,x,y+font,p);
            }
            p.setTypeface(android.graphics.Typeface.DEFAULT);
        }

        private void drawFan(Canvas c,float x,float y,String name,boolean selected){
            AqaraClient.State state=lightState(name);
            boolean on=state==AqaraClient.State.ON,unknown=state==AqaraClient.State.UNKNOWN;
            p.setStyle(Paint.Style.FILL);p.setColor(on?Color.BLACK:Color.WHITE);c.drawCircle(x,y,radius,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2f);p.setColor(Color.BLACK);
            c.drawCircle(x,y,radius*.94f,p);if(selected)c.drawCircle(x,y,radius*1.17f,p);
            p.setStyle(Paint.Style.FILL);p.setColor(on?Color.WHITE:Color.BLACK);
            if(unknown){p.setTextSize(radius*1.35f);p.setTextAlign(Paint.Align.CENTER);c.drawText("?",x,y+radius*.48f,p);}
            else{
                for(int i=0;i<3;i++){c.save();c.rotate(i*120,x,y);
                    android.graphics.Path blade=new android.graphics.Path();
                    blade.moveTo(x,y);blade.cubicTo(x-radius*.50f,y-radius*.82f,x+radius*.70f,y-radius*.88f,x+radius*.28f,y-radius*.28f);
                    blade.close();c.drawPath(blade,p);c.restore();
                }
                c.drawCircle(x,y,radius*.13f,p);
            }
        }

        private void drawBlind(Canvas c,float x,float y,String name,boolean selected){
            AqaraClient.BlindState state=blindState(name);
            float r=radius*1.04f;
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);
            c.drawRect(x-r,y-r,x+r,y+r,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1.6f,r*.13f));p.setColor(Color.BLACK);
            c.drawRect(x-r,y-r,x+r,y+r,p);
            if(selected)c.drawRect(x-r*1.17f,y-r*1.17f,x+r*1.17f,y+r*1.17f,p);
            for(int i=1;i<=3;i++)c.drawLine(x-r*.82f,y-r+i*r*.43f,x+r*.82f,y-r+i*r*.43f,p);
            String symbol=state==AqaraClient.BlindState.UP_RELAY?"↑":
                    state==AqaraClient.BlindState.DOWN_RELAY?"↓":
                    state==AqaraClient.BlindState.BOTH_OFF?"–":
                    state==AqaraClient.BlindState.CONFLICT?"!":"?";
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);
            c.drawRect(x-r*.45f,y-r*.62f,x+r*.45f,y+r*.77f,p);
            p.setColor(Color.BLACK);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(r*1.4f);
            c.drawText(symbol,x,y+r*.5f,p);
        }

        private void drawLamp(Canvas c, float x, float y, String name, boolean selected) {
            AqaraClient.State state=lightState(name);
            boolean on=mapped.containsKey(name) && state==AqaraClient.State.ON;
            boolean unknown=paired && state==AqaraClient.State.UNKNOWN;
            p.setStyle(Paint.Style.FILL);
            p.setColor(on?Color.BLACK:Color.WHITE);
            c.drawCircle(x,y,radius,p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.4f, radius*.11f));
            p.setColor(Color.BLACK);
            c.drawCircle(x,y,radius*.92f,p);
            if(selected){
                p.setStrokeWidth(Math.max(2.0f,radius*.15f));c.drawCircle(x,y,radius*1.17f,p);
            }
            p.setColor(on?Color.WHITE:Color.BLACK);
            if(unknown){
                p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(radius*1.35f);c.drawText("?",x,y+radius*.48f,p);
            }else{
                p.setStrokeWidth(Math.max(1.4f,radius*.11f));
                c.drawCircle(x,y-radius*.13f,radius*.36f,p);
                c.drawLine(x-radius*.20f,y+radius*.31f,x+radius*.20f,y+radius*.31f,p);
                c.drawLine(x-radius*.13f,y+radius*.48f,x+radius*.13f,y+radius*.48f,p);
                for (int i=0;i<5;i++){
                    double a=Math.PI+(i*.25*Math.PI);
                    c.drawLine(x+(float)Math.cos(a)*radius*.50f,
                            y-radius*.13f+(float)Math.sin(a)*radius*.50f,
                            x+(float)Math.cos(a)*radius*.66f,
                            y-radius*.13f+(float)Math.sin(a)*radius*.66f,p);
                }
            }
            p.setStyle(Paint.Style.FILL);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if(event.getActionMasked() == MotionEvent.ACTION_UP) {
                if(!heaterRect.isEmpty()&&heaterRect.contains(event.getX(),event.getY())){
                    selectHeater();performClick();return true;
                }
                float best = Math.max(radius*1.65f, 20f); int nearest=-1;
                for(int i=0;i<plan.data.lights.size();i++){
                    FloorPlanData.Light light = plan.data.lights.get(i);
                    float dx = event.getX()-(rect.left+(float)light.x*rect.width());
                    float dy = event.getY()-(rect.top+(float)light.y*rect.height());
                    float distance = (float)Math.sqrt(dx*dx+dy*dy);
                    if(distance < best){best=distance;nearest=i;}
                }
                if(nearest>=0){
                    selected=nearest;
                    FloorPlanData.Light picked=plan.data.lights.get(nearest);
                    if(picked.isBlind())selectBlind(picked.name);
                    else if(picked.isSensor())status.setText(picked.name+" · Nur Anzeige, keine Steuerung.");
                    else selectLamp(picked.name);
                    invalidate();
                    performClick();
                }
            }
            return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
