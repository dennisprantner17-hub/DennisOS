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

/** Read-only lamp map. The owner's geometry and lamp locations stay in app-private storage. */
public class FloorPlanActivity extends AppBaseActivity {
    private static final String FILE = "home-floorplan.dplan";
    private static final int REQUEST_PLAN = 90;
    private Plan loaded;
    private TextView status;
    private boolean importing;
    private int selected = -1;

    private static final class Plan {
        final FloorPlanData data;
        final Bitmap picture;
        Plan(FloorPlanData data, Bitmap picture) { this.data = data; this.picture = picture; }
    }

    @Override protected String appTitle() { return "Wohnungsplan"; }

    @Override protected void buildApp() {
        loaded = readSaved();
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
        content.addView(toolbar);
        status = label(importing ? "Plan wird importiert …" :
                loaded == null ? "Noch kein privater Grundriss importiert." :
                loaded.data.lights.size() + " Lampensymbole · Noch keine Aqara-Verbindung",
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
        content.addView(map, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height));
        content.addView(label("Antippen = Lampenname anzeigen. Positionen sind schematisch; "
                + "die Steuerung ist noch nicht verbunden.", 16, Color.DKGRAY));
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
        if (importing) return;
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
                    status.setText("Import abgeschlossen · " + plan.data.lights.size()
                            + " Lampensymbole · Offline");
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
        if (importing) return;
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
        if (importing) return;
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
                drawLamp(c,x,y,i == selected);
            }
        }

        private void drawLamp(Canvas c, float x, float y, boolean active) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(active ? Color.BLACK : Color.WHITE);
            c.drawCircle(x,y,radius,p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.4f, radius*.11f));
            p.setColor(active ? Color.WHITE : Color.BLACK);
            c.drawCircle(x,y,radius*.92f,p);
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
                    status.setText(plan.data.lights.get(nearest).name+" · Noch nicht verbunden");
                    invalidate();
                    performClick();
                }
            }
            return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
