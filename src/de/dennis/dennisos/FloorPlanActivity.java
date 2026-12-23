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
    private TextView status,quotaText;
    private boolean importing;
    private int selected = -1;
    private PlanView currentMap;
    private volatile boolean visible;
    private boolean querying;
    private boolean paired;
    private Map<String,AqaraConfig.Light> mapped=Collections.emptyMap();
    private Map<String,AqaraClient.State> live=Collections.emptyMap();
    private Map<String,AqaraConfig.Blind> mappedBlinds=Collections.emptyMap();
    private Map<String,AqaraClient.BlindState> liveBlinds=Collections.emptyMap();
    private long lastReadElapsed;
    private volatile boolean startCancelled;
    private AqaraConfig.Blind pendingStop;
    private final Handler aqaraHandler=new Handler();
    private final Runnable periodicRefresh=()->queryLights();


    private static final class Plan {
        final FloorPlanData data;
        final Bitmap picture;
        Plan(FloorPlanData data, Bitmap picture) { this.data = data; this.picture = picture; }
    }

    @Override protected String appTitle() { return "Wohnungsplan"; }

    @Override protected void buildApp() {
        loaded = readSaved();
        currentMap=null;
        refreshMappings();
        live=Collections.emptyMap();
        liveBlinds=Collections.emptyMap();
        lastReadElapsed=0;
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        TextView tag = label(loaded == null ? "DEIN ZUHAUSE" : loaded.data.title + "  /  LICHT & ROLLOS",
                19, Color.BLACK);
        toolbar.addView(tag, new LinearLayout.LayoutParams(0, 52, 1));
        quotaText=actionButton("");
        quotaText.setTextSize(15);
        quotaText.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Geschätztes API-Kontingent")
                .setMessage("100.000 Anfragen pro Kalendermonat. DennisOS zählt eigene Versuche inklusive Status, Schalten und Token-Erneuerung. Andere Apps, Website und Nachrichten-Push fehlen. Monatswechsel nach Ortszeit Wien. Kein offizieller Aqara-Kontostand.")
                .setPositiveButton("OK",null).show());
        toolbar.addView(quotaText,UiStyle.spaced(235,52,5,0));
        updateQuota();
        TextView wifi = actionButton("WLAN-IMPORT");
        wifi.setContentDescription("Grundriss aus dem eigenen WLAN importieren");
        wifi.setOnClickListener(v -> showWifiImport());
        toolbar.addView(wifi, UiStyle.spaced(170, 52, 5, 0));
        TextView file = actionButton("DATEI");
        file.setContentDescription("Grundriss aus einer Datei importieren");
        file.setOnClickListener(v -> openFile());
        toolbar.addView(file, UiStyle.spaced(100, 52, 5, 0));
        TextView aqara=actionButton("AQARA");
        aqara.setContentDescription("Aqara Lampen und Rollos verbinden");
        aqara.setOnClickListener(v -> showAqaraSettings());
        toolbar.addView(aqara, UiStyle.spaced(140,52,5,0));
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
        int height = Math.max(300, getResources().getDisplayMetrics().heightPixels - 214);
        currentMap=map;
        content.addView(map, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height));
        content.addView(label(paired
                ? "Licht: Schwarz = Ein · Weiß = Aus. Rollo: ↑/↓ = Relais aktiv, – = beide aus. ? = unbekannt. Antippen zum Steuern."
                : "Antippen = Gerätename anzeigen. Aqara noch nicht verbunden.",
                16, Color.DKGRAY));
    }

    @Override protected void onResume(){
        super.onResume();visible=true;queryLights();
    }

    @Override protected void onPause(){
        visible=false;startCancelled=true;aqaraHandler.removeCallbacks(periodicRefresh);
        super.onPause();
    }

    @Override protected void onDestroy(){
        aqaraHandler.removeCallbacks(periodicRefresh);
        super.onDestroy();
    }

    @Override protected void refreshApp(){
        if(querying || importing)return;
        super.refreshApp();
        if(visible)queryLights();
    }

    private Set<String> planNames(boolean blind){
        Set<String> names=new HashSet<String>();
        if(loaded!=null)for(FloorPlanData.Light l:loaded.data.lights)if(l.isBlind()==blind)names.add(l.name);
        return names;
    }

    private Set<String> planNames(){return planNames(false);}

    private void refreshMappings(){
        LinkedHashMap<String,AqaraConfig.Light> next=new LinkedHashMap<String,AqaraConfig.Light>();
        LinkedHashMap<String,AqaraConfig.Blind> nextBlinds=new LinkedHashMap<String,AqaraConfig.Blind>();
        paired=false;
        if(loaded!=null)try{
            synchronized(AqaraStore.class){
                AqaraConfig config=new AqaraStore(this).load();
                Set<String> names=planNames();
                for(AqaraConfig.Light l:config.lights)if(names.contains(l.name))next.put(l.name,l);
                Set<String> blinds=planNames(true);
                for(AqaraConfig.Blind b:config.blinds)if(blinds.contains(b.name)&&b.interlockConfirmed)nextBlinds.put(b.name,b);
                paired=true;
            }
        }catch(Exception ignored){}
        mapped=next;
        mappedBlinds=nextBlinds;
    }

    private void updateQuota(){
        if(quotaText!=null){
            int remaining=new AqaraQuotaStore(this).remaining();
            quotaText.setText("API Rest (geschätzt)\n"+java.text.NumberFormat.getIntegerInstance(java.util.Locale.GERMANY).format(remaining));
        }
    }

    private boolean hasMappings(){return !mapped.isEmpty() || !mappedBlinds.isEmpty();}

    private String summary(){
        if(loaded==null)return "Noch kein privater Grundriss importiert.";
        if(!paired)return loaded.data.lights.size()+" Gerätesymbole · Aqara noch nicht verbunden";
        if(!hasMappings())return "Aqara verbunden · Keine Geräte dieses Plans zugeordnet";
        int on=0,off=0,knownBlinds=0;
        for(AqaraClient.State state:live.values()){
            if(state==AqaraClient.State.ON)on++;
            if(state==AqaraClient.State.OFF)off++;
        }
        for(AqaraClient.BlindState state:liveBlinds.values())
            if(state!=AqaraClient.BlindState.UNKNOWN && state!=AqaraClient.BlindState.CONFLICT)knownBlinds++;
        return "Licht: "+on+" Ein · "+off+" Aus · "+(mapped.size()-on-off)+" ?"
                +(mappedBlinds.isEmpty()?"":"  /  Rollos: "+knownBlinds+"/"+mappedBlinds.size()+" Status");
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
        lastReadElapsed=result==null?0:SystemClock.elapsedRealtime();
        updateQuota();updateMap();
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
        if(pendingStop!=null){
            AqaraConfig.Blind stop=pendingStop;pendingStop=null;
            writeBlind(stop,AqaraClient.BlindCommand.STOP);
        }else scheduleQuery();
    }

    private void queryLights(){
        if(!visible || querying || importing || !hasMappings() || loaded==null)return;
        aqaraHandler.removeCallbacks(periodicRefresh);
        final Set<String> names=planNames(),blinds=planNames(true);
        querying=true;
        status.setText("Aqara wird aktualisiert …");
        new AsyncTask<Void,Void,AqaraClient.Snapshot>(){
            private Exception failure;
            @Override protected AqaraClient.Snapshot doInBackground(Void... unused){
                try{
                    if(!visible)return null;
                    synchronized(AqaraClient.class){
                        if(!visible)return null;
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                        AqaraClient client=new AqaraClient(store.load(),new AqaraHttps(FloorPlanActivity.this),store::save,System::currentTimeMillis);
                        return client.queryAll(names,blinds);
                    }
                }catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(AqaraClient.Snapshot result){
                querying=false;
                if(isDestroyed()){finishedOperation();return;}
                applySnapshot(result);
                if(!isFinishing())status.setText(result==null?errorText(failure):summary());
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
                .setItems(new String[]{"Status aktualisieren","Neu verbinden","Verbindung auf diesem Gerät trennen"},
                        (d,i)->{
                            if(i==0){queryLights();return;}
                            if(i==1){showPairing();return;}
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
        status.setText(name+" · "+stateLabel(state));
        if(state==AqaraClient.State.UNKNOWN){
            new AlertDialog.Builder(this).setTitle(name)
                    .setMessage("Der aktuelle Lampenstatus ist unbekannt. Bitte zuerst aktualisieren.")
                    .setNegativeButton("Schließen",null)
                    .setPositiveButton("Aktualisieren",(d,w)->queryLights()).show();
            return;
        }
        final boolean on=state==AqaraClient.State.OFF;
        final AqaraConfig.Light mapping=mapped.get(name);
        new AlertDialog.Builder(this).setTitle(name)
                .setMessage("Aqara meldet: "+stateLabel(state))
                .setNegativeButton("Abbrechen",null)
                .setPositiveButton(on?"Einschalten":"Ausschalten",(d,w)->writeLamp(mapping,on))
                .show();
    }

    private static String stateLabel(AqaraClient.State state){
        return state==AqaraClient.State.ON?"Ein":state==AqaraClient.State.OFF?"Aus":"Unbekannt";
    }

    private static boolean sameMapping(AqaraConfig.Light a,AqaraConfig.Light b){
        return a!=null && b!=null && a.subjectId.equals(b.subjectId)
                && a.resourceId.equals(b.resourceId) && a.writeResourceId.equals(b.writeResourceId)
                && a.onValue.equals(b.onValue)&&a.offValue.equals(b.offValue);
    }

    private void writeLamp(final AqaraConfig.Light mapping,final boolean on){
        if(!visible || querying || importing || !sameMapping(mapping,mapped.get(mapping.name)))return;
        aqaraHandler.removeCallbacks(periodicRefresh);
        final Set<String> names=planNames(),blinds=planNames(true);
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
                        return client.queryAll(names,blinds);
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
        // STOP remains available on unknown/conflicting or currently queried states.
        boolean canStart=!querying && freshRead() && state!=AqaraClient.BlindState.UNKNOWN && state!=AqaraClient.BlindState.CONFLICT;
        final String[] items=canStart?new String[]{"Auf","Stopp","Ab"}:
                (querying?new String[]{"Stopp"}:new String[]{"Stopp","Status aktualisieren"});
        new AlertDialog.Builder(this).setTitle(name+" · Rollo")
                .setMessage("Aqara meldet: "+blindLabel(state)+". Kein Positionswert verfügbar."
                        +(canStart?"":" Auf/Ab erst bei bestätigtem Status."))
                .setItems(items,(d,i)->{
                    String item=items[i];
                    if("Stopp".equals(item)){requestStop(mapping);}
                    else if("Status aktualisieren".equals(item)){queryLights();}
                    else writeBlind(mapping,"Auf".equals(item)?AqaraClient.BlindCommand.UP:AqaraClient.BlindCommand.DOWN);
                })
                .setNegativeButton("Schließen",null).show();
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
        final Set<String> lights=planNames(),blinds=planNames(true);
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
                        return client.queryAll(lights,blinds);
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

    private Plan readSaved() {
        try{return decode(new AqaraStore(this).loadPlan());}
        catch(Exception e){return null;}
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
        private final RectF rect = new RectF();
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
            radius = Math.max(10f, Math.min(20f, Math.min(w,h)*.022f));
            for (int i = 0; i < plan.data.lights.size(); i++) {
                FloorPlanData.Light light = plan.data.lights.get(i);
                float x = rect.left + (float)light.x * rect.width();
                float y = rect.top + (float)light.y * rect.height();
                if(light.isBlind())drawBlind(c,x,y,light.name,i==selected);
                else drawLamp(c,x,y,light.name,i == selected);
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
                    if(picked.isBlind())selectBlind(picked.name);else selectLamp(picked.name);
                    invalidate();
                    performClick();
                }
            }
            return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
