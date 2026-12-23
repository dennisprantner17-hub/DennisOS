package de.dennis.dennisos;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Hand-drawn monochrome settings symbols, independent of emoji font support. */
final class SettingsGlyph extends View {
 private final int kind;private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
 SettingsGlyph(Context c,int k){super(c);kind=k;}
 void l(Canvas c,float x,float y,float a,float b){c.drawLine(x,y,a,b,p);}
 void circle(Canvas c,float x,float y,float r){c.drawCircle(x,y,r,p);}
 @Override protected void onDraw(Canvas c){
  super.onDraw(c);c.save();c.scale(getWidth()/64f,getHeight()/64f);
  p.setStyle(Paint.Style.FILL);p.setColor(UiStyle.INK);c.drawRoundRect(new RectF(1,1,63,63),12,12,p);
  p.setColor(Color.WHITE);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3.2f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
  switch(kind){
   case 0: // light
    circle(c,32,32,12);for(int i=0;i<8;i++){double a=i*Math.PI/4;l(c,(float)(32+18*Math.cos(a)),(float)(32+18*Math.sin(a)),(float)(32+24*Math.cos(a)),(float)(32+24*Math.sin(a)));}break;
   case 1: // pictures / screensaver
    c.drawRoundRect(new RectF(12,15,52,49),3,3,p);circle(c,42,24,4);Path mountain=new Path();mountain.moveTo(15,43);mountain.lineTo(28,29);mountain.lineTo(39,42);mountain.lineTo(45,34);mountain.lineTo(50,41);c.drawPath(mountain,p);break;
   case 2: // battery
    c.drawRoundRect(new RectF(12,22,51,43),3,3,p);l(c,55,28,55,37);p.setStyle(Paint.Style.FILL);c.drawRect(17,27,42,38,p);break;
   case 3: // synchronize
    c.drawArc(new RectF(13,13,51,51),200,145,false,p);c.drawArc(new RectF(13,13,51,51),20,145,false,p);l(c,50,21,50,32);l(c,50,32,39,32);l(c,14,43,14,32);l(c,14,32,25,32);break;
   case 4: // update
    l(c,32,13,32,40);l(c,21,24,32,13);l(c,43,24,32,13);l(c,12,39,12,51);l(c,12,51,52,51);l(c,52,51,52,39);break;
   case 5: // reset/clock
    circle(c,32,32,20);l(c,32,32,32,20);l(c,32,32,42,38);break;
  }
  c.restore();
 }
}
