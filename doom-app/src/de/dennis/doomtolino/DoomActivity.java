package de.dennis.doomtolino;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Process;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.zip.*;
import java.security.MessageDigest;

/** Stand-alone GPL-2.0-or-later frontend. No access to DennisOS data. */
public class DoomActivity extends Activity {
    static { System.loadLibrary("doomtolino"); }
    static native void nativeStart(String wad, String config);
    static native void nativeKey(int key, boolean down);
    static native void nativeRelease();
    static native void nativePause(boolean paused);
    static native int nativeFrame(int[] frame,int sequence);
    static volatile boolean started=false;
    static final int W=320,H=200, UP=0xad,DOWN=0xaf,LEFT=0xac,RIGHT=0xae,FIRE=0xa3,USE=0xa2,RUN=0xb6,ENTER=13,ESC=27,MAP=9;
    final Handler handler=new Handler();
    final int[] pixels=new int[W*H];
    final Bitmap bitmap=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
    int seq=0, interval=125, weapon=1;
    boolean visible=false;
    Screen screen;
    TextView rate;
    Runnable ticker=new Runnable(){public void run(){if(!visible)return; if(started){int n=nativeFrame(pixels,seq);if(n!=seq){seq=n;bitmap.setPixels(pixels,0,W,0,0,W,H);screen.invalidate();}} handler.postDelayed(this,interval);}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        LinearLayout outer=new LinearLayout(this); outer.setOrientation(LinearLayout.VERTICAL);outer.setBackgroundColor(Color.WHITE);
        LinearLayout header=row();
        TextView title=label(" DOOM · TOLINO",18);header.addView(title,new LinearLayout.LayoutParams(0,dp(38),1));
        rate=action("8 FPS",new Runnable(){public void run(){interval=interval==125?250:interval==250?83:125;rate.setText(interval==125?"8 FPS":interval==250?"4 FPS":"12 FPS");}});header.addView(rate,new LinearLayout.LayoutParams(dp(85),dp(38)));
        header.addView(action("MENÜ",new Runnable(){public void run(){tap(ESC);}}),new LinearLayout.LayoutParams(dp(85),dp(38)));
        header.addView(action("✕ ENDE",new Runnable(){public void run(){exitPrompt();}}),new LinearLayout.LayoutParams(dp(90),dp(38)));
        outer.addView(header);
        LinearLayout middle=row();outer.addView(middle,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout left=column(); middle.addView(left,new LinearLayout.LayoutParams(dp(92),-1));
        left.addView(key("▲",UP),weighted());left.addView(key("◀",LEFT),weighted());left.addView(key("▶",RIGHT),weighted());left.addView(key("▼",DOWN),weighted());
        screen=new Screen();middle.addView(screen,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout right=column();middle.addView(right,new LinearLayout.LayoutParams(dp(105),-1));
        right.addView(key("FEUER",FIRE),weighted());right.addView(key("ÖFFNEN",USE),weighted());right.addView(key("LAUFEN",RUN),weighted());right.addView(action("WAFFE",new Runnable(){public void run(){weapon=weapon%7+1;tap('0'+weapon);}}),weighted());
        LinearLayout bottom=row(); outer.addView(bottom,new LinearLayout.LayoutParams(-1,dp(42)));
        for(TextView v:new TextView[]{key("OK / START",ENTER),key("KARTE",MAP),key("JA",'y'),key("NEIN",'n'),key("← SEITE",0xa0),key("SEITE →",0xa1),key("SPEICHERN",0xbc),key("LADEN",0xbd)})bottom.addView(v,new LinearLayout.LayoutParams(0,-1,1));
        setContentView(outer);
        if(!started){
            new Thread(new Runnable(){public void run(){try{
                File data=new File(getFilesDir(),"doom1.wad");
                if(!validWad(data))extractOriginalShareware(data);
                File cfg=new File(getFilesDir(),"config");cfg.mkdirs();
                started=true;nativeStart(data.getAbsolutePath(),cfg.getAbsolutePath());
            }catch(final Throwable e){runOnUiThread(new Runnable(){public void run(){new AlertDialog.Builder(DoomActivity.this).setTitle("Start nicht möglich").setMessage(String.valueOf(e.getMessage())).setPositiveButton("Schließen",(d,w)->finish()).show();}});}}},"doom-engine").start();
        }
    }
    static final String WAD_SHA="1d7d43be501e67d927e415e0b8f3e29c3bf33075e859721816f652a526cac771";
    static boolean validWad(File file) throws Exception {
        if(!file.isFile()||file.length()!=4196020)return false;
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)sha.update(b,0,n);}
        StringBuilder h=new StringBuilder();for(byte v:sha.digest())h.append(String.format(java.util.Locale.US,"%02x",v&255));return WAD_SHA.equals(h.toString());
    }
    void copyStream(InputStream in,OutputStream out)throws IOException{byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
    void extractOriginalShareware(File data)throws Exception {
        // Original unmodified id Software DOOM v1.9 shareware distribution.
        // Join the two parts of the DOS SFX ZIP; never execute any DOS executable.
        File archive=new File(getCacheDir(),"doom19s.zip"), joined=new File(getCacheDir(),"dooms19.zip"), tmp=new File(getFilesDir(),"doom1.tmp");
        try {
            try(InputStream in=getAssets().open("doom19s.zip");OutputStream out=new FileOutputStream(archive)){copyStream(in,out);}
            try(ZipFile zip=new ZipFile(archive);OutputStream out=new FileOutputStream(joined)){
                for(String part:new String[]{"DOOMS_19.1","DOOMS_19.2"}){
                    ZipEntry e=zip.getEntry(part);if(e==null)throw new IOException("Originalarchiv unvollständig");
                    try(InputStream in=zip.getInputStream(e)){copyStream(in,out);}
                }
            }
            try(ZipFile zip=new ZipFile(joined);OutputStream out=new FileOutputStream(tmp)){
                ZipEntry e=zip.getEntry("DOOM1.WAD");if(e==null||e.getSize()!=4196020)throw new IOException("Spieldatei fehlt");
                try(InputStream in=zip.getInputStream(e)){copyStream(in,out);}
            }
            if(!validWad(tmp))throw new IOException("Prüfsumme der Spieldatei stimmt nicht");
            if(data.exists()&&!data.delete())throw new IOException("Spieldatei konnte nicht ersetzt werden");
            if(!tmp.renameTo(data))throw new IOException("Spieldatei konnte nicht gespeichert werden");
        }finally{archive.delete();joined.delete();tmp.delete();}
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);r.setMotionEventSplittingEnabled(true);return r;}
    LinearLayout column(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);r.setMotionEventSplittingEnabled(true);return r;}
    LinearLayout.LayoutParams weighted(){return new LinearLayout.LayoutParams(-1,0,1);}
    TextView label(String t,int size){TextView v=new TextView(this);v.setText(t);v.setTextColor(Color.BLACK);v.setGravity(Gravity.CENTER);v.setTextSize(size);return v;}
    TextView button(String s){TextView v=label(s,14);v.setTypeface(null,Typeface.BOLD); android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(Color.WHITE);d.setStroke(dp(1),Color.BLACK);v.setBackground(d);return v;}
    TextView action(String s,final Runnable r){TextView v=button(s);v.setOnClickListener(x->r.run());return v;}
    TextView key(String name,final int code){final TextView v=button(name);v.setOnTouchListener(new View.OnTouchListener(){public boolean onTouch(View x,MotionEvent e){int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN){nativeKey(code,true);v.setTextColor(Color.DKGRAY);return true;}if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){nativeKey(code,false);v.setTextColor(Color.BLACK);return true;}return true;}});return v;}
    void tap(final int key){nativeKey(key,true);handler.postDelayed(new Runnable(){public void run(){nativeKey(key,false);}},100);}
    @Override protected void onResume(){super.onResume();visible=true;if(started)nativePause(false);handler.removeCallbacks(ticker);handler.post(ticker);}
    @Override protected void onPause(){visible=false;handler.removeCallbacks(ticker);nativeRelease();if(started)nativePause(true);super.onPause();}
    @Override public void onBackPressed(){exitPrompt();}
    void exitPrompt(){new AlertDialog.Builder(this).setTitle("DOOM beenden?").setMessage("Nicht gespeicherter Spielfortschritt geht verloren.").setNegativeButton("Weiterspielen",null).setPositiveButton("Beenden",(d,w)->{nativeRelease();finish();Process.killProcess(Process.myPid());}).show();}
    class Screen extends View{
        final Paint paint=new Paint();final Rect dst=new Rect();
        Screen(){super(DoomActivity.this);setBackgroundColor(Color.WHITE);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);if(seq==0){paint.setColor(Color.BLACK);paint.setTextSize(dp(20));paint.setTextAlign(Paint.Align.CENTER);c.drawText("DOOM wird gestartet …",getWidth()/2f,getHeight()/2f,paint);return;}float ratio=Math.min(getWidth()/320f,getHeight()/240f);int width=Math.round(320*ratio),height=Math.round(240*ratio),x=(getWidth()-width)/2,y=(getHeight()-height)/2;dst.set(x,y,x+width,y+height);paint.setFilterBitmap(false);c.drawBitmap(bitmap,null,dst,paint);}
    }
}
