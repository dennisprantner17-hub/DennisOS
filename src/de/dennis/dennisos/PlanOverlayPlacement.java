package de.dennis.dennisos;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
/** Place a local live overlay near identified room lights, avoiding drawn ink and existing markers.
 * No private coordinates are stored in the application. */
final class PlanOverlayPlacement{
 interface Space{boolean clear(double left,double top,double right,double bottom);}
 static final class Point{final double x,y;Point(double x,double y){this.x=x;this.y=y;}}
 static Point kitchen(FloorPlanData plan,double width,double height,double boxWidth,double boxHeight,double radius,Space space){
  List<FloorPlanData.Light> anchors=new ArrayList<FloorPlanData.Light>();
  for(FloorPlanData.Light l:plan.lights)if(l.isBinary()&&l.name.toLowerCase(Locale.ROOT).startsWith("küche – "))anchors.add(l);
  if(anchors.isEmpty()||width<=0||height<=0)return null;
  double minX=1,maxX=0,minY=1,maxY=0;
  for(FloorPlanData.Light l:anchors){minX=Math.min(minX,l.x);maxX=Math.max(maxX,l.x);minY=Math.min(minY,l.y);maxY=Math.max(maxY,l.y);}
  double hw=boxWidth/width/2,hh=boxHeight/height/2;
  double centerX=(minX+maxX)/2,centerY=(minY+maxY)/2;
  // Prefer below the kitchen grouping alongside its right-hand circuit.
  double[][] centers={{maxX,maxY+hh+7/height},{minX,maxY+hh+7/height},
    {centerX,maxY+hh+radius/height},{maxX,minY-hh-radius/height},{centerX,minY-hh-radius/height},
    {maxX+hw+radius/width,centerY},{minX-hw-radius/width,centerY}};
  for(double[] center:centers){
   for(int ring=0;ring<=4;ring++)for(int oy=-ring;oy<=ring;oy++)for(int ox=-ring;ox<=ring;ox++){
    if(Math.max(Math.abs(ox),Math.abs(oy))!=ring)continue;
    double x=center[0]+ox*6/width,y=center[1]+oy*6/height;
    // Do not drift into a distant room.
    if(x<minX-.065||x>maxX+.065||y<minY-.10||y>maxY+.10)continue;
    double left=x-hw,top=y-hh,right=x+hw,bottom=y+hh;
    if(left<.01||top<.01||right>.99||bottom>.99)continue;
    boolean collision=false;
    for(FloorPlanData.Light l:plan.lights){
     double rx=(l.isSensor()?Math.max(85,radius):radius+3)/width,ry=(l.isSensor()?Math.max(30,radius):radius+3)/height;
     if(right>l.x-rx&&left<l.x+rx&&bottom>l.y-ry&&top<l.y+ry){collision=true;break;}
    }
    if(!collision&&space.clear(left,top,right,bottom))return new Point(x,y);
   }
  }
  return null;
 }
}
