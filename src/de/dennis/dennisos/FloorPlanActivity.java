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
    private boolean importing;
    private int selected = -1;
    private PlanView currentMap;
    private volatile boolean visible;
    private boolean querying;
    private boolean paired;
    private Map<String,AqaraConfig.Light> mapped=Collections.emptyMap();
    private Map<String,AqaraClient.State> live=Collections.emptyMap();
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
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        TextView tag = label(loaded == null ? "DEIN ZUHAUSE" : loaded.data.title + "  /  LAMPEN",
                19, Color.BLACK);
        toolbar.addView(tag, new LinearLayout.LayoutParams(0, 52, 1));
        TextView wifi = actionButton("WLAN-IMPORT");
        wifi.setContentDescription("Grundriss aus dem eigenen WLAN importieren");
        wifi.setOnClickListener(v -> showWifiImport());
        toolbar.addView(wifi, UiStyle.spaced(170, 52, 5, 0));
        TextView file = actionButton("DATEI");
        file.setContentDescription("Grundriss aus einer Datei importieren");
        file.setOnClickListener(v -> openFile());
        toolbar.addView(file, UiStyle.spaced(100, 52, 5, 0));
        TextView aqara=actionButton("AQARA");
        aqara.setContentDescription("Aqara Lampen verbinden");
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
                    + "Der Plan wird nur auf diesem Gerät gespeichert.", 20, Color.BLACK));
            content.addView(label("Die Symbole zeigen später deine Lampen. "
                    + "Bis Aqara verbunden ist, wird keine Leuchte geschaltet.", 18, Color.DKGRAY));
            return;
        }

        final Plan current = loaded;
        final PlanView map = new PlanView(this, current);
        int height = Math.max(300, getResources().getDisplayMetrics().heightPixels - 214);
        currentMap=map;
        content.addView(map, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height));
        content.addView(label(paired
                ? "Schwarz = Ein · Weiß = Aus · ? = Unbekannt. Antippen zum Schalten. Positionen schematisch."
                : "Antippen = Lampenname anzeigen. Positionen schematisch; Aqara noch nicht verbunden.",
                16, Color.DKGRAY));
    }

    @Override protected void onResume(){
        super.onResume();visible=true;queryLights();
    }

    @Override protected void onPause(){
        visible=false;aqaraHandler.removeCallbacks(periodicRefresh);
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

    private Set<String> planNames(){
        Set<String> names=new HashSet<String>();
        if(loaded!=null)for(FloorPlanData.Light l:loaded.data.lights)names.add(l.name);
        return names;
    }

    private void refreshMappings(){
        LinkedHashMap<String,AqaraConfig.Light> next=new LinkedHashMap<String,AqaraConfig.Light>();
        paired=false;
        if(loaded!=null)try{
            synchronized(AqaraStore.class){
                AqaraConfig config=new AqaraStore(this).load();
                Set<String> names=planNames();
                for(AqaraConfig.Light l:config.lights)if(names.contains(l.name))next.put(l.name,l);
                paired=true;
            }
        }catch(Exception ignored){}
        mapped=next;
    }

    private String summary(){
        if(loaded==null)return "Noch kein privater Grundriss importiert.";
        if(!paired)return loaded.data.lights.size()+" Lampensymbole · Aqara noch nicht verbunden";
        if(mapped.isEmpty())return "Aqara verbunden · Keine Lampen dieses Plans zugeordnet";
        int on=0,off=0;
        for(AqaraClient.State state:live.values()){
            if(state==AqaraClient.State.ON)on++;
            if(state==AqaraClient.State.OFF)off++;
        }
        return mapped.size()+" zugeordnet · "+on+" Ein · "+off+" Aus · "
                +(mapped.size()-on-off)+" unbekannt";
    }

    private AqaraClient.State lightState(String name){
        AqaraClient.State value=live.get(name);
        return value==null?AqaraClient.State.UNKNOWN:value;
    }

    private void scheduleQuery(){
        aqaraHandler.removeCallbacks(periodicRefresh);
        if(visible && !mapped.isEmpty())aqaraHandler.postDelayed(periodicRefresh,60_000L);
    }

    private void updateMap(){
        if(currentMap!=null)currentMap.invalidate();
    }

    private void queryLights(){
        if(!visible || querying || importing || mapped.isEmpty() || loaded==null)return;
        aqaraHandler.removeCallbacks(periodicRefresh);
        final Set<String> names=planNames();
        querying=true;
        status.setText("Aqara wird aktualisiert …");
        new AsyncTask<Void,Void,Map<String,AqaraClient.State>>(){
            private Exception failure;
            @Override protected Map<String,AqaraClient.State> doInBackground(Void... unused){
                try{
                    if(!visible)return null;
                    synchronized(AqaraClient.class){
                        if(!visible)return null;
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                        AqaraClient client=new AqaraClient(store.load(),new AqaraHttps(),store::save,System::currentTimeMillis);
                        return client.query(names);
                    }
                }catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(Map<String,AqaraClient.State> result){
                querying=false;
                if(isFinishing() || isDestroyed())return;
                live=result==null?Collections.emptyMap():result;
                updateMap();
                status.setText(result==null?errorText(failure):summary());
                scheduleQuery();
            }
        }.execute();
    }

    private String errorText(Exception failure){
        if(failure instanceof AqaraClient.ApiError && ((AqaraClient.ApiError)failure).needsPairing())
            return "Aqara-Zugang nicht mehr gültig · bitte neu verbinden";
        return "Aqara-Status unbekannt · Verbindung prüfen oder ↻";
    }

    private void showAqaraSettings(){
        if(loaded==null){
            status.setText("Bitte zuerst den privaten Grundriss importieren.");return;
        }
        if(querying || importing){status.setText("Bitte warte, bis der Vorgang abgeschlossen ist.");return;}
        if(!paired){showPairing();return;}
        new AlertDialog.Builder(this).setTitle("Aqara · Nur Lampen")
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
        new AsyncTask<Void,Void,Void>(){
            @Override protected Void doInBackground(Void... unused){
                synchronized(AqaraClient.class){new AqaraStore(FloorPlanActivity.this).clear();}
                return null;
            }
            @Override protected void onPostExecute(Void unused){
                importing=false;
                if(isFinishing()||isDestroyed())return;
                live=Collections.emptyMap();refreshApp();
            }
        }.execute();
    }

    private void showPairing(){
        final EditText address=new EditText(this);
        address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        address.setSingleLine(true);address.setHint("192.168.x.x:8765/…");
        final EditText code=new EditText(this);
        code.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        code.setSingleLine(true);code.setHint("32-stelliger Kopplungscode");
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(18,6,18,4);
        form.addView(address);form.addView(code);
        new AlertDialog.Builder(this).setTitle("Aqara privat verbinden")
                .setMessage("Adresse und einmaligen Kopplungscode eingeben. Nur die zugeordneten Lampen werden verwendet.")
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
        final Set<String> names=planNames();
        new AsyncTask<Void,Void,Boolean>(){
            @Override protected Boolean doInBackground(Void... unused){
                byte[] plain=null;
                try{
                    plain=AqaraPairing.decrypt(download(uri),key);
                    AqaraConfig config=AqaraConfig.parse(plain);
                    for(AqaraConfig.Light l:config.lights)if(!names.contains(l.name))
                        throw new IOException("Lamp not present on map.");
                    synchronized(AqaraClient.class){new AqaraStore(FloorPlanActivity.this).save(config);}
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
        final Set<String> names=planNames();
        querying=true;
        Map<String,AqaraClient.State> pending=new LinkedHashMap<String,AqaraClient.State>(live);
        pending.put(mapping.name,AqaraClient.State.UNKNOWN);live=pending;updateMap();
        status.setText(mapping.name+" · Schaltbefehl wird gesendet …");
        new AsyncTask<Void,Void,Map<String,AqaraClient.State>>(){
            private Exception failure;
            @Override protected Map<String,AqaraClient.State> doInBackground(Void... unused){
                try{
                    if(!visible)return null;
                    synchronized(AqaraClient.class){
                        if(!visible)return null;
                        AqaraStore store=new AqaraStore(FloorPlanActivity.this);
                        AqaraConfig config=store.load();
                        if(!sameMapping(mapping,config.light(mapping.name)))throw new IOException("Mapping changed.");
                        AqaraClient client=new AqaraClient(config,new AqaraHttps(),store::save,System::currentTimeMillis);
                        client.write(mapping.name,on,names);
                        Thread.sleep(800);
                        return client.query(names);
                    }
                }catch(Exception e){failure=e;return null;}
            }
            @Override protected void onPostExecute(Map<String,AqaraClient.State> result){
                querying=false;
                if(isFinishing()||isDestroyed())return;
                live=result==null?Collections.emptyMap():result;
                updateMap();
                if(result==null)status.setText(mapping.name+" · Schalten nicht bestätigt. "+errorText(failure));
                else{
                    AqaraClient.State state=lightState(mapping.name);
                    boolean confirmed=state==(on?AqaraClient.State.ON:AqaraClient.State.OFF);
                    status.setText(mapping.name+" · "+(confirmed?"Status bestätigt: ":"Aqara meldet: ")+stateLabel(state));
                }
                scheduleQuery();
            }
        }.execute();
    }

    private Plan readSaved() {
        try (FileInputStream in = new AtomicFile(new File(getFilesDir(), FILE)).openRead()) {
            return decode(FloorPlanData.read(in));
        } catch (Exception e) {
            return null;
        }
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

    private void savePrivate(byte[] bytes) throws IOException {
        AtomicFile file = new AtomicFile(new File(getFilesDir(), FILE));
        FileOutputStream out = file.startWrite();
        try {
            out.write(bytes);
            file.finishWrite(out);
        } catch (IOException e) {
            file.failWrite(out);
            throw e;
        }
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
            setContentDescription("Grundriss mit Lampensymbolen. Durch Antippen wird der Lampenname angezeigt.");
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
                drawLamp(c,x,y,light.name,i == selected);
            }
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
                    selectLamp(plan.data.lights.get(nearest).name);
                    invalidate();
                    performClick();
                }
            }
            return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
