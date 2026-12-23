package de.dennis.dennisos;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.widget.TextView;
import android.view.Gravity;
/** The Tolino uses a fixed pixel layout, while its system font scaling varies.
 * Fit one line using actual Paint metrics rather than assuming dp/sp equals px. */
final class DashboardText extends TextView{
 private final float preferredPx;
 DashboardText(Context c,String value,float size,boolean bold){
  super(c);preferredPx=size;
  setIncludeFontPadding(false);setSingleLine(true);setGravity(Gravity.CENTER);
  setPadding(4,2,4,2);setTextColor(Color.BLACK);
  setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
  setTextSize(TypedValue.COMPLEX_UNIT_PX,size);setText(value);
 }
 void setValue(String value){setText(value);fit(getWidth(),getHeight());}
 @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);fit(w,h);}
 private void fit(int w,int h){
  if(w<=8||h<=4||getText()==null)return;
  float px=preferredPx;setTextSize(TypedValue.COMPLEX_UNIT_PX,px);
  float usableWidth=w-getPaddingLeft()-getPaddingRight(),usableHeight=h-getPaddingTop()-getPaddingBottom();
  android.graphics.Paint.FontMetrics fm=getPaint().getFontMetrics();
  float height=fm.descent-fm.ascent,measured=getPaint().measureText(getText().toString());
  if(height>0&&measured>0)px*=Math.min(1f,Math.min(usableWidth/measured,usableHeight/height));
  setTextSize(TypedValue.COMPLEX_UNIT_PX,Math.max(9,px));
 }
}
