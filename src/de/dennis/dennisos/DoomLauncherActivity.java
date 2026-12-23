package de.dennis.dennisos;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.security.*;

/** The game is a separate GPL-licensed application. DennisOS simply installs/launches it. */
public class DoomLauncherActivity extends Activity {
    private static final String GAME="de.dennis.doomtolino";
    private static final String APK_HASH="df3f8fb806d6941ae4ccb6b5bb34078f42205dd78f4b8f2013842ae53fbeb127";
    private static final int INSTALL=713;
    private boolean launching=false;
    private TextView status;
    private Button install;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setGravity(Gravity.CENTER);l.setPadding(24,16,24,16);l.setBackgroundColor(Color.WHITE);
        AppTile title=new AppTile(this,5);l.addView(title,new LinearLayout.LayoutParams(400,135));
        status=new TextView(this);status.setTextSize(18);status.setTextColor(Color.BLACK);status.setGravity(Gravity.CENTER);status.setText("Original DOOM (1993) – kostenlose Shareware\n9 Level · Touch-Steuerung · E-Ink-Modus");status.setPadding(5,16,5,16);l.addView(status);
        install=new Button(this);install.setText("DOOM INSTALLIEREN");install.setTextColor(Color.WHITE);install.setTypeface(null,android.graphics.Typeface.BOLD);install.setBackgroundColor(Color.BLACK);install.setOnClickListener(v->installGame());l.addView(install,new LinearLayout.LayoutParams(320,64));
        Button back=new Button(this);back.setText("Zurück zu DennisOS");back.setOnClickListener(v->finish());l.addView(back,new LinearLayout.LayoutParams(320,64));
        setContentView(l);
    }
    @Override public void onResume(){super.onResume();if(!launching)openIfInstalled();}
    private boolean openIfInstalled(){
        try{
            PackageManager pm=getPackageManager();PackageInfo info=pm.getPackageInfo(GAME,0);
            if(pm.checkSignatures(getPackageName(),GAME)!=PackageManager.SIGNATURE_MATCH){
                status.setText("Eine App mit gleichem Namen, aber anderer Signatur ist installiert.");install.setEnabled(false);return false;
            }
            if(info.versionCode<3){status.setText("DOOM 1.2 ist verfügbar – schneller E-Ink-Modus und optimierte Steuerung.");install.setText("DOOM UPDATE INSTALLIEREN");return false;}
            Intent game=pm.getLaunchIntentForPackage(GAME);if(game==null)throw new IOException("Spiel-Start nicht gefunden");
            launching=true;startActivity(game);finish();return true;
        }catch(PackageManager.NameNotFoundException e){return false;}catch(Exception e){status.setText("DOOM konnte nicht gestartet werden: "+e.getMessage());return false;}
    }
    private void installGame(){
        if(openIfInstalled())return;
        if(!install.isEnabled())return;
        try{
            File dir=getExternalFilesDir(null);if(dir==null||!dir.canWrite())dir=getCacheDir();
            if(!dir.exists()&&!dir.mkdirs())throw new IOException("Kein Speicher");
            dir.setExecutable(true,false);
            File apk=new File(dir,"doom-tolino.apk");
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            try(InputStream in=getAssets().open("doom-tolino.apk");OutputStream out=new FileOutputStream(apk)){
                byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1){hash.update(buf,0,n);out.write(buf,0,n);}
            }
            StringBuilder result=new StringBuilder();for(byte b:hash.digest())result.append(String.format(java.util.Locale.US,"%02x",b&255));
            if(!APK_HASH.equals(result.toString())){apk.delete();throw new IOException("Prüfsumme stimmt nicht");}
            apk.setReadable(true,false);
            Intent i=new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.fromFile(apk),"application/vnd.android.package-archive");
            i.putExtra(Intent.EXTRA_RETURN_RESULT,true);
            status.setText("Bitte die einmalige Installation bestätigen. Anschließend öffnet sich DOOM.");
            startActivityForResult(i,INSTALL);
        }catch(Exception e){status.setText("Installation konnte nicht geöffnet werden: "+e.getMessage());}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==INSTALL&&!openIfInstalled())status.setText("Installation noch nicht abgeschlossen. Tippe erneut auf DOOM installieren.");}
}
