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
import java.util.HashMap;

/** Stand-alone GPL-2.0-or-later frontend. */
public class DoomActivity extends Activity {
 static{System.loadLibrary("doomtolino");}
 static native void nativeStart(String wad,String config);
 static native void nativeKey(int key,boolean down);
 static native void nativeRelease();
 static native void nativePause(boolean paused);
 static native void nativeSpeed(int percent);
 static native int nativeFrame(int[] frame,int sequence);
 static volatile boolean started=false;
 static final int W=320,H=200,UP=0xad,DOWN=0xaf,LEFT=0xac,RIGHT=0xae,FIRE=0xa3,USE=0xa2,RUN=0xb6,ENTER=13,ESC=27,MAP=9;
 final Handler handler=new Handler();
 final int[] pixels=new int[W*H], monochrome=new int[W*H];
 final Bitmap bitmap=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
 final HashMap<Integer,Integer> presses=new HashMap<>();
 final EinkRefresh eink=new EinkRefresh();
 int seq=0,mode=0,interval=66,weapon=1,speed=100; // DU, A2, grayscale
 boolean visible=false,moreDither=true;
 Screen screen; Pad pad; TextView refreshButton,speedButton,strafeButton;
 boolean strafe=false;
 Runnable ticker=new Runnable(){public void run(){if(!visible)return;if(started){int n=nativeFrame(pixels,seq);if(n!=seq){seq=n;paintFrame();}}handler.postDelayed(this,interval);}};
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  applyDennisBrightness();
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_FULLSCREEN);
  getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
  LinearLayout outer=column();outer.setBackgroundColor(Color.WHITE);
  LinearLayout header=row();
  TextView title=label(" DOOM",22);title.setTypeface(null,Typeface.BOLD);header.addView(title,new LinearLayout.LayoutParams(0,dp(38),1));
  refreshButton=action("",()->cycleMode());header.addView(refreshButton,new LinearLayout.LayoutParams(dp(110),dp(38)));
  speedButton=action("TEMPO 100%",()->{speed=speed==100?70:speed==70?50:100;speedButton.setText("TEMPO "+speed+"%");if(started)nativeSpeed(speed);});header.addView(speedButton,new LinearLayout.LayoutParams(dp(112),dp(38)));
  header.addView(action("KLAR",()->{View v=outer;if(!eink.draw(v,EinkRefresh.FULL_GRAY))v.invalidate();}),new LinearLayout.LayoutParams(dp(65),dp(38)));
  header.addView(action("MENÜ",()->tap(ESC)),new LinearLayout.LayoutParams(dp(66),dp(38)));
  header.addView(action("✕ ENDE",()->exitPrompt()),new LinearLayout.LayoutParams(dp(78),dp(38)));
  outer.addView(header);
  LinearLayout middle=row();outer.addView(middle,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout left=column();left.setGravity(Gravity.CENTER);middle.addView(left,new LinearLayout.LayoutParams(dp(132),-1));
  pad=new Pad();left.addView(pad,new LinearLayout.LayoutParams(-1,0,1));
  strafeButton=action("DREHEN",()->{pad.clear();strafe=!strafe;strafeButton.setText(strafe?"SEITWÄRTS":"DREHEN");});left.addView(strafeButton,new LinearLayout.LayoutParams(-1,dp(36)));
  left.addView(key("LAUFEN",RUN),new LinearLayout.LayoutParams(-1,dp(45)));
  screen=new Screen();middle.addView(screen,new LinearLayout.LayoutParams(0,-1,1));
  LinearLayout right=column();middle.addView(right,new LinearLayout.LayoutParams(dp(118),-1));
  TextView fire=key("●\nFEUER",FIRE);fire.setTextSize(20);right.addView(fire,new LinearLayout.LayoutParams(-1,0,2));
  TextView use=key("ÖFFNEN",USE);right.addView(use,new LinearLayout.LayoutParams(-1,0,1));
  right.addView(action("WAFFE +",()->{weapon=weapon%7+1;tap('0'+weapon);}),new LinearLayout.LayoutParams(-1,dp(44)));
  LinearLayout bottom=row();outer.addView(bottom,new LinearLayout.LayoutParams(-1,dp(44)));
  for(TextView v:new TextView[]{key("OK / START",ENTER),key("KARTE",MAP),key("JA",'y'),key("NEIN",'n'),key("SPEICHERN",0xbc),key("LADEN",0xbd)})bottom.addView(v,new LinearLayout.LayoutParams(0,-1,1));
  setContentView(outer);
  if(!eink.available())mode=2;updateMode();
  if(!started){new Thread(()->{try{
   File data=new File(getFilesDir(),"doom1.wad");
   if(!SharewareArchive.validWad(data))SharewareArchive.extract(getAssets().open("doom19s.zip"),getCacheDir(),data);
   File cfg=new File(getFilesDir(),"config");cfg.mkdirs();
   started=true;nativeSpeed(speed);nativeStart(data.getAbsolutePath(),cfg.getAbsolutePath());
  }catch(final Throwable e){runOnUiThread(()->new AlertDialog.Builder(DoomActivity.this).setTitle("Start nicht möglich").setMessage(String.valueOf(e.getMessage())).setPositiveButton("Schließen",(d,w)->finish()).show());}},"doom-engine").start();}
 }
 void cycleMode(){if(!eink.available())mode=2;else mode=(mode+1)%3;updateMode();if(seq!=0)paintFrame();}
 void updateMode(){
  interval=mode==0?66:mode==1?50:125;
  refreshButton.setText(mode==0?"DU · SCHNELL":mode==1?"A2 · TURBO":eink.available()?"GRAU · 8 FPS":"GRAU · NORMAL");
 }
 void paintFrame(){
  if(mode!=2){TouchLogic.monochrome(pixels,monochrome,W,mode==0);bitmap.setPixels(monochrome,0,W,0,0,W,H);if(!eink.draw(screen,mode==0?EinkRefresh.DU:EinkRefresh.A2)){mode=2;updateMode();bitmap.setPixels(pixels,0,W,0,0,W,H);screen.invalidate();}}
  else{bitmap.setPixels(pixels,0,W,0,0,W,H);screen.invalidate();}
 }
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);r.setMotionEventSplittingEnabled(true);return r;}
 LinearLayout column(){LinearLayout r=new LinearLayout(this);r.setOrientation(LinearLayout.VERTICAL);r.setMotionEventSplittingEnabled(true);return r;}
 TextView label(String t,int size){TextView v=new TextView(this);v.setText(t);v.setTextColor(Color.BLACK);v.setGravity(Gravity.CENTER);v.setTextSize(size);return v;}
 TextView button(String s){TextView v=label(s,14);v.setTypeface(null,Typeface.BOLD);android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(Color.WHITE);d.setStroke(dp(1),Color.BLACK);v.setBackground(d);return v;}
 TextView action(String s,final Runnable r){TextView v=button(s);v.setOnClickListener(x->r.run());return v;}
 TextView key(String name,final int code){final TextView v=button(name);v.setOnTouchListener(new View.OnTouchListener(){boolean down=false;public boolean onTouch(View x,MotionEvent e){int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN&&!down){down=true;press(code);v.setTextColor(Color.DKGRAY);return true;}if((a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)&&down){down=false;release(code);v.setTextColor(Color.BLACK);}return true;}});return v;}
 void press(int key){Integer n=presses.get(key);int count=n==null?0:n;if(count==0)nativeKey(key,true);presses.put(key,count+1);}
 void release(int key){Integer n=presses.get(key);if(n==null)return;if(n<=1){presses.remove(key);nativeKey(key,false);}else presses.put(key,n-1);}
 void tap(final int key){press(key);handler.postDelayed(()->release(key),115);}
 void applyDennisBrightness(){if(getIntent()!=null&&getIntent().hasExtra("dennisos_brightness")){float v=getIntent().getFloatExtra("dennisos_brightness",1f);WindowManager.LayoutParams p=getWindow().getAttributes();p.screenBrightness=Math.max(.01f,Math.min(1f,v));getWindow().setAttributes(p);}}
 @Override protected void onResume(){super.onResume();applyDennisBrightness();visible=true;if(started)nativePause(false);handler.removeCallbacks(ticker);handler.post(ticker);}
 @Override protected void onPause(){visible=false;handler.removeCallbacks(ticker);if(pad!=null)pad.clear();if(screen!=null)screen.clearLook();presses.clear();nativeRelease();if(started)nativePause(true);super.onPause();}
 @Override public void onBackPressed(){exitPrompt();}
 void exitPrompt(){new AlertDialog.Builder(this).setTitle("DOOM beenden?").setMessage("Nicht gespeicherter Spielfortschritt geht verloren.").setNegativeButton("Weiterspielen",null).setPositiveButton("Beenden",(d,w)->{nativeRelease();finish();Process.killProcess(Process.myPid());}).show();}
 class Pad extends View{
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);int mask=0;float px,py;int pointer=-1;
  Pad(){super(DoomActivity.this);setContentDescription("Steuerkreuz, ziehen für diagonale Bewegung");}
  void clear(){apply(0);pointer=-1;invalidate();}
  int code(int bit){return bit==1?UP:bit==2?DOWN:bit==4?(strafe?0xa0:LEFT):(strafe?0xa1:RIGHT);}
  void apply(int next){for(int bit=1;bit<=8;bit*=2){if((mask&bit)!=0&&(next&bit)==0)release(code(bit));if((mask&bit)==0&&(next&bit)!=0)press(code(bit));}if(next!=mask){mask=next;invalidate();}}
  void update(float x,float y){px=x;py=y;float r=Math.min(getWidth(),getHeight())*.43f;apply(TouchLogic.direction((x-getWidth()/2f)/r,(y-getHeight()/2f)/r));}
  @Override public boolean onTouchEvent(MotionEvent e){int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN){pointer=e.getPointerId(0);update(e.getX(),e.getY());return true;}if(a==MotionEvent.ACTION_MOVE){int i=e.findPointerIndex(pointer);if(i>=0)update(e.getX(i),e.getY(i));return true;}if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL||(a==MotionEvent.ACTION_POINTER_UP&&e.getPointerId(e.getActionIndex())==pointer)){clear();return true;}return true;}
  @Override protected void onDraw(Canvas c){float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(getWidth(),getHeight())*.45f;p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,r,p);p.setColor(Color.BLACK);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(r*.48f);c.drawText("▲",x,y-r*.40f,p);c.drawText("▼",x,y+r*.73f,p);c.drawText("◀",x-r*.61f,y+r*.17f,p);c.drawText("▶",x+r*.61f,y+r*.17f,p);p.setColor(mask==0?0xffbbbbbb:Color.BLACK);c.drawCircle(x,y,r*.25f,p);}
 }
 class Screen extends View{
  final Paint paint=new Paint();final Rect dst=new Rect();float anchor;int looking=0,pointer=-1;boolean dragged=false;
  Screen(){super(DoomActivity.this);setBackgroundColor(Color.WHITE);setContentDescription("Spielfeld: horizontal wischen zum Drehen, kurz antippen zum Feuern");}
  void look(int key){if(key==looking)return;if(looking!=0)release(looking);looking=key;if(key!=0)press(key);}
  void clearLook(){look(0);pointer=-1;}
  @Override public boolean onTouchEvent(MotionEvent e){int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN){pointer=e.getPointerId(0);anchor=e.getX();dragged=false;return true;}if(a==MotionEvent.ACTION_MOVE){int i=e.findPointerIndex(pointer);if(i>=0){float dx=e.getX(i)-anchor;if(Math.abs(dx)>dp(12)){dragged=true;look(dx<0?LEFT:RIGHT);}else look(0);}return true;}if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL||(a==MotionEvent.ACTION_POINTER_UP&&e.getPointerId(e.getActionIndex())==pointer)){if(a==MotionEvent.ACTION_UP&&!dragged)tap(FIRE);clearLook();return true;}return true;}
  @Override protected void onDraw(Canvas c){super.onDraw(c);if(seq==0){paint.setColor(Color.BLACK);paint.setTextSize(dp(20));paint.setTextAlign(Paint.Align.CENTER);c.drawText("DOOM wird gestartet …",getWidth()/2f,getHeight()/2f,paint);return;}float ratio=Math.min(getWidth()/320f,getHeight()/240f);int width=Math.round(320*ratio),height=Math.round(240*ratio),x=(getWidth()-width)/2,y=(getHeight()-height)/2;dst.set(x,y,x+width,y+height);paint.setFilterBitmap(false);c.drawBitmap(bitmap,null,dst,paint);}
 }
}
