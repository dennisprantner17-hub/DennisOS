package de.dennis.dennisos;
import java.net.*;
import javax.net.ssl.*;
/** HTTPS on KitKat using TLS 1.2 with default platform trust validation. */
final class NetworkSupport {
 private NetworkSupport(){}
 static HttpURLConnection open(String address)throws Exception {
  HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
  c.setConnectTimeout(15000);c.setReadTimeout(15000);c.setUseCaches(false);
  c.setRequestProperty("User-Agent","DennisOS/5.0");
  if(c instanceof HttpsURLConnection && android.os.Build.VERSION.SDK_INT<21){
   SSLContext context=SSLContext.getInstance("TLSv1.2");context.init(null,null,null);
   ((HttpsURLConnection)c).setSSLSocketFactory(new Tls12SocketFactory(context.getSocketFactory()));
  }
  return c;
 }
}
