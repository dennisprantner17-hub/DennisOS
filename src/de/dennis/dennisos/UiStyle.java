package de.dennis.dennisos;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** DennisOS 5 visual language: monochrome, readable, no animated decoration. */
public final class UiStyle {
 public static final int PAPER=0xfff3f3f3, INK=0xff171717, SURFACE=Color.WHITE, LINE=0xffb5b5b5, SOFT=0xffe6e6e6, MUTED=0xff555555;
 private UiStyle(){}
 public static GradientDrawable panel(int fill,int edge,float radius,int width){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(radius);if(width>0)d.setStroke(width,edge);return d;}
 public static TextView text(Context c,String value,float size,int color,boolean bold){TextView v=new TextView(c);v.setText(value);v.setTextSize(size);v.setTextColor(color);v.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));v.setIncludeFontPadding(true);return v;}
 public static void button(TextView v,boolean selected){
   v.setGravity(Gravity.CENTER);v.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));v.setTextColor(selected?Color.WHITE:INK);
   StateListDrawable d=new StateListDrawable();d.addState(new int[]{android.R.attr.state_pressed},panel(selected?INK:SOFT,INK,10,2));d.addState(new int[]{},panel(selected?INK:SURFACE,selected?INK:LINE,10,1));v.setBackground(d);v.setClickable(true);v.setFocusable(true);
 }
 public static void card(TextView v){v.setBackground(panel(SURFACE,LINE,10,1));}
 public static LinearLayout.LayoutParams spaced(int width,int height,int h,int v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width,height);p.setMargins(h,v,h,v);return p;}
 public static void styleSettingsTree(android.view.View view){
   if(view instanceof android.widget.SeekBar){
     android.widget.SeekBar bar=(android.widget.SeekBar)view;
     float density=bar.getResources().getDisplayMetrics().density;
     GradientDrawable base=panel(SOFT,LINE,6,1);base.setSize(1,(int)(8*density));
     GradientDrawable active=panel(INK,INK,6,0);active.setSize(1,(int)(8*density));
     android.graphics.drawable.ClipDrawable fill=new android.graphics.drawable.ClipDrawable(active,Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL);
     android.graphics.drawable.LayerDrawable track=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base,fill});
     track.setId(0,android.R.id.background);track.setId(1,android.R.id.progress);bar.setProgressDrawable(track);
     GradientDrawable thumb=panel(Color.WHITE,INK,20,3);thumb.setShape(GradientDrawable.OVAL);int t=(int)(25*density);thumb.setSize(t,t);
     bar.setThumb(thumb);bar.setThumbOffset(t/2);bar.setMinimumHeight((int)(38*density));bar.setProgress(bar.getProgress());
   }
   if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++)styleSettingsTree(group.getChildAt(i));}
 }
}
