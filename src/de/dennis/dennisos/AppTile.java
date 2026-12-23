package de.dennis.dennisos;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** High-contrast, custom monochrome app artwork, no emoji fonts needed. */
public final class AppTile extends View {
 private static final String[] TITLE={"FORMEL 1","NEWS","HOROSKOP","LOTTO","SCHICHTWERK","DOOM","WOHNUNGSPLAN"};
 private static final String[] SUB={"RENNEN · LIVE","AKTUELL · ORF","STERNZEICHEN","6 AUS 45","DIENSTPLAN","1993 · CLASSIC","LICHT · ZUHAUSE"};
 private final int kind;
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Typeface bold=Typeface.create("sans-serif-condensed",Typeface.BOLD);
 private final Typeface mono=Typeface.create("monospace",Typeface.BOLD);
 public AppTile(Context c,int k){super(c);kind=k;setContentDescription(TITLE[k]);setFocusable(true);}
 void fill(Canvas c,int color,float l,float t,float r,float b){p.setColor(color);p.setStyle(Paint.Style.FILL);c.drawRect(l,t,r,b,p);}
 void line(Canvas c,int color,float width,float x,float y,float a,float b){p.setColor(color);p.setStrokeWidth(width);p.setStyle(Paint.Style.STROKE);c.drawLine(x,y,a,b,p);p.setStyle(Paint.Style.FILL);}
 void stroke(Canvas c,int color,float width,float l,float t,float r,float b){p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);c.drawRect(l,t,r,b,p);p.setStyle(Paint.Style.FILL);}
 void circle(Canvas c,int color,float x,float y,float r,boolean outline){p.setColor(color);p.setStyle(outline?Paint.Style.STROKE:Paint.Style.FILL);p.setStrokeWidth(3);c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);}
 void text(Canvas c,String s,int color,float size,float x,float y,float max,Typeface face){p.setTypeface(face);p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(Paint.Align.LEFT);p.setTextSize(size);float sw=p.measureText(s);if(sw>max)p.setTextSize(size*max/sw);c.drawText(s,x,y,p);}
 void poly(Canvas c,int color,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);path.close();p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawPath(path,p);}
 void star(Canvas c,float x,float y,float r,int color){poly(c,color,x,y-r,x+r*.23f,y-r*.23f,x+r,y,x+r*.23f,y+r*.23f,x,y+r,x-r*.23f,y+r*.23f,x-r,y,x-r*.23f,y-r*.23f);}
 @Override protected void onDraw(Canvas c){
  super.onDraw(c);c.save();c.scale(getWidth()/400f,getHeight()/160f);
  if(kind==5){drawDoom(c);c.restore();return;}
  int black=Color.BLACK,white=Color.WHITE,gray=0xffdddddd;
  fill(c,white,0,0,400,160);stroke(c,black,4,2,2,398,158);
  fill(c,black,2,2,400,8);fill(c,gray,11,16,134,144);
  icon(c,black,white);
  text(c,TITLE[kind],black,39,148,75,241,bold);
  line(c,black,2,149,89,387,89);
  text(c,SUB[kind],black,19,149,114,236,mono);
  // Individual corner detail and launch indicator.
  poly(c,black,382,131,392,139,382,147);
  if(isPressed())stroke(c,black,6,6,6,394,154);
  c.restore();
 }
 void icon(Canvas c,int b,int w){
   switch(kind){
   case 0:
    // Flowing track and checkered flag.
    p.setColor(b);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(8);Path track=new Path();track.moveTo(29,125);track.cubicTo(106,122,41,83,103,71);track.cubicTo(133,58,98,36,64,39);track.cubicTo(24,44,40,67,62,70);c.drawPath(track,p);p.setStyle(Paint.Style.FILL);
    line(c,b,3,29,25,29,86);for(int y=0;y<3;y++)for(int x=0;x<5;x++)fill(c,(x+y)%2==0?b:w,31+x*10,26+y*10,41+x*10,36+y*10);stroke(c,b,2,31,26,81,56);
    break;
   case 1:
    // Newspaper with bold headline and column layout.
    fill(c,w,26,29,118,132);stroke(c,b,4,26,29,118,132);
    text(c,"NEWS",b,23,36,53,70,bold);line(c,b,3,35,60,109,60);
    fill(c,b,36,70,66,102);for(int y=72;y<=100;y+=9)line(c,b,3,75,y,109,y);for(int y=112;y<129;y+=8)line(c,b,3,36,y,109,y);
    break;
   case 2:
    // Crescent and constellation.
    circle(c,b,72,81,40,false);circle(c,0xffdddddd,89,65,33,false);
    star(c,33,40,12,b);star(c,111,39,15,b);star(c,105,109,12,b);star(c,43,123,7,b);
    circle(c,b,49,26,3,false);circle(c,b,121,81,3,false);
    break;
   case 3:
    // Lottery balls with readable numbers.
    circle(c,b,72,46,24,false);circle(c,w,72,46,19,false);text(c,"6",b,23,65,54,24,bold);
    circle(c,b,44,91,25,false);circle(c,w,44,91,20,false);text(c,"21",b,21,32,98,27,bold);
    circle(c,b,102,93,26,false);circle(c,w,102,93,21,false);text(c,"45",b,21,90,100,27,bold);
    break;
   case 4:
    // Calendar with shift-day cells.
    fill(c,w,24,40,119,132);stroke(c,b,4,24,40,119,132);fill(c,b,24,40,119,61);
    line(c,b,6,46,29,46,48);line(c,b,6,98,29,98,48);
    for(int y=0;y<3;y++)for(int x=0;x<4;x++){int gray=(x+y)%3==0?b:(x+y)%3==1?0xffbbbbbb:w;fill(c,gray,32+x*21,69+y*19,49+x*21,85+y*19);stroke(c,b,1,32+x*21,69+y*19,49+x*21,85+y*19);}
    break;
   case 6:
    // Abstract house plan, deliberately not the owner's physical layout.
    fill(c,w,26,30,118,132);stroke(c,b,5,26,30,118,132);
    line(c,b,4,72,30,72,76);line(c,b,4,26,76,53,76);
    line(c,b,4,75,76,118,76);line(c,b,4,83,98,83,132);
    circle(c,b,50,53,8,true);circle(c,b,94,53,8,true);circle(c,b,53,104,8,true);
    line(c,b,2,45,65,55,65);line(c,b,2,89,65,99,65);line(c,b,2,48,116,58,116);
    break;
   }
 }
 void drawDoom(Canvas c){
   int b=Color.BLACK,w=Color.WHITE,mid=0xff777777,gray=0xffcccccc;
   fill(c,b,0,0,400,160);
   poly(c,gray,4,9,38,9,22,25,22,135,38,151,4,151);
   poly(c,gray,396,9,362,9,378,25,378,135,362,151,396,151);
   poly(c,mid,41,10,359,10,342,22,58,22);poly(c,mid,41,150,359,150,342,138,58,138);
   // Heavily outlined, metal-like lettering and diagonal panel corners.
   text(c,"DOOM",mid,98,50,109,306,bold);
   text(c,"DOOM",w,98,46,103,306,bold);
   line(c,gray,3,52,115,348,115);
   text(c,"1993  ·  CLASSIC",w,19,106,135,220,mono);
   if(isPressed())stroke(c,w,4,8,8,392,152);
 }
}
