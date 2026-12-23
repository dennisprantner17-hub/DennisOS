package de.dennis.dennisos;
import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
public final class DashboardLayoutTest{
 private static int checked;
 private static void require(boolean v){if(!v)throw new AssertionError("Check "+checked);checked++;}
 private static double fit(String text,int width,int height,int size){
  Font f=new Font("SansSerif",Font.PLAIN,size);
  FontRenderContext context=new FontRenderContext(new AffineTransform(),true,true);
  double w=f.getStringBounds(text,context).getWidth(),h=f.getLineMetrics(text,context).getHeight();
  return size*Math.min(1,Math.min((width-8)/w,(height-4)/h));
 }
 public static void main(String[] args){
  for(int width:new int[]{1448,1072,800,720,600}){
   DashboardLayout d=new DashboardLayout(width);
   require(d.titleWidth(width)>90&&d.tagWidth(width)>50);
   require(d.icon>=48&&d.rowHeight>=64);
   require(fit("API lokal · 100.000 / 100.000",d.quota-6,29,20)>=11);
   require(fit("Rest 100.000 · 31 T. bis 01.01.2027",d.quota-6,29,18)>=10);
   require(fit("Laufzeit wird ermittelt",d.battery-6,29,18)>=10);
   if(width>=1072)require(fit("Wohnungsplan",d.titleWidth(width),64,27)>=20);
  }
  System.out.println("DashboardLayoutTest: "+checked+" synthetic layout checks passed.");
 }
}
