package de.dennis.doomtolino;
import android.view.View;
import java.lang.reflect.Method;

/** Per-view NTX waveform request. No system configuration changes.
 * API confirmed by KOReader's NTX/Tolino controller (GPL project);
 * this independent frontend uses the same vendor View overload. */
final class EinkRefresh {
 static final int DU=1, A2=5, FULL_GRAY=32+2;
 private Method request;
 EinkRefresh(){try{request=View.class.getMethod("postInvalidateDelayed",long.class,int.class,int.class,int.class,int.class,int.class);}catch(Exception ignored){request=null;}}
 boolean available(){return request!=null;}
 boolean draw(View view,int mode){if(request==null||view.getWidth()==0||view.getHeight()==0)return false;try{request.invoke(view,0L,0,0,view.getWidth(),view.getHeight(),mode);return true;}catch(Exception ignored){request=null;return false;}}
}
