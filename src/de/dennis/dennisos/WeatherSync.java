package de.dennis.dennisos;
import android.content.Context;
import android.os.AsyncTask;
import java.io.*;
import java.net.HttpURLConnection;
import org.json.JSONObject;

/** Current weather is sourced from the same HTTPS provider as the forecast. */
public class WeatherSync {
 private static final String WEATHER_URL="https://api.open-meteo.com/v1/forecast?latitude=47.0707&longitude=15.4395&current=temperature_2m,weather_code&timezone=Europe%2FVienna";
 public interface Callback {void onFinished(String weather);void onError(Exception e);}
 static String parseCurrent(String data)throws Exception {
  double temp=new JSONObject(data).getJSONObject("current").getDouble("temperature_2m");
  if(Double.isNaN(temp)||Double.isInfinite(temp)||temp< -100||temp>80)throw new IOException("Ungültige Wetterdaten");
  return Math.round(temp)+"°C";
 }
 public static void sync(final Context context,final Callback callback){
  new AsyncTask<Void,Void,String>(){
   Exception error;
   @Override protected String doInBackground(Void... params){
    HttpURLConnection c=null;
    try{
     c=NetworkSupport.open(WEATHER_URL);c.setRequestProperty("Accept","application/json");
     if(c.getResponseCode()!=200)throw new IOException("Wetterschnittstelle nicht erreichbar");
     StringBuilder b=new StringBuilder();try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))){String line;while((line=r.readLine())!=null)b.append(line);}
     String weather=parseCurrent(b.toString());StorageHelper.saveWeather(context,weather);return weather;
    }catch(Exception e){error=e;return null;}finally{if(c!=null)c.disconnect();}
   }
   @Override protected void onPostExecute(String value){if(value!=null)callback.onFinished(value);else callback.onError(error);}
  }.execute();
 }
}
