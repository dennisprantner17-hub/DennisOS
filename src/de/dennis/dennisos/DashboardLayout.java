package de.dennis.dennisos;
/** Pixel dimensions matching fixed E-Ink panel layout; flexible title/tag take the remainder. */
final class DashboardLayout {
 final int icon,home,apps,battery,quota,wifi,file,aqara;
 final int rowHeight=64;
 DashboardLayout(int width){
  icon=width>=1000?68:width>=720?54:48;
  home=width>=1000?116:width>=720?86:74;
  apps=width>=1000?96:width>=720?62:52;
  battery=width>=1100?214:width>=720?154:130;
  quota=width>=1100?380:width>=720?270:210;
  wifi=width>=1100?170:width>=720?114:90;
  file=width>=1100?100:width>=720?70:60;
  aqara=width>=1100?140:width>=720?84:72;
 }
 int titleWidth(int screen){return screen-36-(home+8)-(apps+8)-(battery+8)-3*(icon+8);}
 int tagWidth(int screen){return screen-36-(quota+10)-(wifi+10)-(file+10)-(aqara+10);}
}
