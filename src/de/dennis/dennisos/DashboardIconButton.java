package de.dennis.dennisos;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
/** High contrast icon drawn rather than relying on missing KitKat fonts. */
final class DashboardIconButton extends View{
 static final int LIGHT=0,GEAR=1,REFRESH=2;
 private final int kind;private boolean on;
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
 DashboardIconButton(Context c,int kind){super(c);this.kind=kind;
  StateListDrawable bg=new StateListDrawable();
  bg.addState(new int[]{android.R.attr.state_pressed},UiStyle.panel(UiStyle.SOFT,UiStyle.INK,10,2));
  bg.addState(new int[]{},UiStyle.panel(Color.WHITE,UiStyle.LINE,10,1));setBackground(bg);
  setClickable(true);setFocusable(true);
 }
 void setOnState(boolean value){on=value;invalidate();}
 @Override protected void onDraw(Canvas c){
  super.onDraw(c);float size=Math.min(getWidth(),getHeight())*.76f;
  c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/48,size/48);
  p.setStyle(Paint.Style.STROKE);p.setColor(Color.BLACK);p.setStrokeWidth(2.6f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
  if(kind==LIGHT){
   if(on){p.setStyle(Paint.Style.FILL);c.drawCircle(24,24,9,p);p.setStyle(Paint.Style.STROKE);}
   else c.drawCircle(24,24,9,p);
   for(int i=0;i<8;i++){double a=i*Math.PI/4;c.drawLine((float)(24+14*Math.cos(a)),(float)(24+14*Math.sin(a)),(float)(24+20*Math.cos(a)),(float)(24+20*Math.sin(a)),p);}
   if(!on){p.setColor(Color.WHITE);p.setStrokeWidth(5);c.drawLine(7,7,41,41,p);
     p.setColor(Color.BLACK);p.setStrokeWidth(2.6f);c.drawLine(7,7,41,41,p);}
  }else if(kind==GEAR){
   Path cog=new Path();
   for(int i=0;i<32;i++){double a=i*Math.PI/16-Math.PI/2;float r=(i%4==0||i%4==3)?15.5f:20f;
    float x=(float)(24+r*Math.cos(a)),y=(float)(24+r*Math.sin(a));if(i==0)cog.moveTo(x,y);else cog.lineTo(x,y);}
   cog.close();c.drawPath(cog,p);c.drawCircle(24,24,7,p);
  }else{
   c.drawArc(new RectF(7,7,41,41),-45,290,false,p);
   Path head=new Path();head.moveTo(37,6);head.lineTo(39,14);head.lineTo(30,14);c.drawPath(head,p);
  }
  c.restore();
 }
}
