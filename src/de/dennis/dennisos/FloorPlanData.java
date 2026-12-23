package de.dennis.dennisos;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Private, portable floor-plan format; the application contains no user's plan. */
final class FloorPlanData {
    static final int MAX_BYTES = 4 * 1024 * 1024;
    final String title;
    final String image;
    final List<Light> lights;

    static final class Light {
        final String name, kind;
        final double x, y;
        Light(String name, double x, double y, String kind) {
            this.name = name;
            this.kind = kind;
            this.x = x;
            this.y = y;
        }
        boolean isBlind(){return "blind".equals(kind);}
        boolean isFan(){return "fan".equals(kind);}
        boolean isSensor(){return "sensor".equals(kind);}
        boolean isBinary(){return "light".equals(kind)||isFan();}
    }

    private FloorPlanData(String title, String image, List<Light> lights) {
        this.title = title;
        this.image = image;
        this.lights = Collections.unmodifiableList(lights);
    }

    static byte[] read(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = input.read(buffer)) != -1) {
            if (out.size() + n > MAX_BYTES) throw new IOException("Datei ist zu groß.");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    static FloorPlanData parse(byte[] bytes) throws Exception {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new IOException("Ungültige Dateigröße.");
        JSONObject doc = new JSONObject(new String(bytes, "UTF-8"));
        if (doc.getInt("version") != 1) throw new IOException("Unbekanntes Planformat.");
        String title = checkedName(doc.getString("title"));
        String image = doc.getString("image");
        if (image.isEmpty()) throw new IOException("Grundrissbild fehlt.");
        JSONArray list = doc.getJSONArray("lights");
        if (list.length() < 1 || list.length() > 80) throw new IOException("Ungültige Anzahl Lampen.");
        ArrayList<Light> lights = new ArrayList<Light>();
        java.util.Map<String,String> kinds=new java.util.HashMap<String,String>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            String name = checkedName(item.getString("name"));
            double x = item.getDouble("x"), y = item.getDouble("y");
            if (Double.isNaN(x) || Double.isInfinite(x) || x < 0 || x > 1
                    || Double.isNaN(y) || Double.isInfinite(y) || y < 0 || y > 1)
                throw new IOException("Ungültige Lampenposition.");
            String kind=item.optString("kind","light");
            if(!"light".equals(kind)&&!"blind".equals(kind)&&!"fan".equals(kind)&&!"sensor".equals(kind))throw new IOException("Unbekannte Symbolart.");
            String previous=kinds.put(name,kind);
            if(previous!=null && !previous.equals(kind))throw new IOException("Doppelte Symbolart.");
            lights.add(new Light(name, x, y, kind));
        }
        return new FloorPlanData(title, image, lights);
    }

    private static String checkedName(String name) throws IOException {
        name = name.trim();
        if (name.length() == 0 || name.length() > 72) throw new IOException("Ungültiger Name.");
        for (int i = 0; i < name.length(); i++)
            if (Character.isISOControl(name.charAt(i))) throw new IOException("Ungültiger Name.");
        return name;
    }

    /** The temporary transfer may only address a literal private LAN IPv4 host. */
    static URI lanAddress(String value) throws Exception {
        value = value.trim();
        if (!value.contains("://")) value = "http://" + value;
        URI uri = new URI(value);
        String host = uri.getHost();
        if (!"http".equals(uri.getScheme()) || host == null || uri.getRawUserInfo() != null
                || uri.getRawFragment() != null || uri.getPort() < 1 || uri.getPort() > 65535
                || uri.getRawPath() == null || uri.getRawPath().length() < 2)
            throw new IOException("Bitte die vollständige lokale WLAN-Adresse eingeben.");
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) throw new IOException("Nur eine lokale IPv4-Adresse ist erlaubt.");
        int[] p = new int[4];
        for (int i = 0; i < p.length; i++) {
            if (!parts[i].matches("[0-9]{1,3}")) throw new IOException("Ungültige IP-Adresse.");
            p[i] = Integer.parseInt(parts[i]);
            if (p[i] > 255) throw new IOException("Ungültige IP-Adresse.");
        }
        if (!(p[0] == 10 || (p[0] == 192 && p[1] == 168)
                || (p[0] == 172 && p[1] >= 16 && p[1] <= 31)))
            throw new IOException("Diese Adresse liegt nicht im privaten WLAN.");
        return uri;
    }
}
