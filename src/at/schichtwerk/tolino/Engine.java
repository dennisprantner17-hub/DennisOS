package at.schichtwerk.tolino;

import java.util.*;
import java.text.*;

final class Engine {
    static final TimeZone UTC=TimeZone.getTimeZone("UTC");
    static final Locale DE=Locale.GERMANY;
    static final String[] CODES={"TD","ND","BD","SD","MDL","FB","RB"};
    static final String[] NAMES={"Tagdienst","Nachtdienst","Beidienst","Sonderdienst","Mehrdienstleistung","Fortbildung","Rufbereitschaft"};
    static final int[] START={420,1140,420,480,1140,480,1140}, END={1140,420,1140,960,1260,960,420};
    static long day(int y,int m,int d){ Calendar c=Calendar.getInstance(UTC,DE);c.clear();c.set(y,m-1,d);return c.getTimeInMillis()/86400000L; }
    static Calendar cal(long d){ Calendar c=Calendar.getInstance(UTC,DE);c.setTimeInMillis(d*86400000L);return c; }
    static long today(){ Calendar c=Calendar.getInstance(TimeZone.getTimeZone("Europe/Vienna"));return day(c.get(Calendar.YEAR),c.get(Calendar.MONTH)+1,c.get(Calendar.DAY_OF_MONTH));}
    static int year(long d){return cal(d).get(Calendar.YEAR);}
    static int month(long d){return cal(d).get(Calendar.MONTH)+1;}
    static int dom(long d){return cal(d).get(Calendar.DAY_OF_MONTH);}
    static int weekday(long d){return mod((int)(d+3),7)+1;}
    static int mod(int a,int b){int k=a%b;return k<0?k+b:k;}
    static int floor(int a,int b){return (a-mod(a,b))/b;}
    static long first(long d){return day(year(d),month(d),1);}
    static long moveMonth(long d,int n){Calendar c=cal(first(d));c.add(Calendar.MONTH,n);return c.getTimeInMillis()/86400000L;}
    static int monthDays(long d){return (int)(moveMonth(d,1)-first(d));}
    static String fmt(long d,String pattern){SimpleDateFormat f=new SimpleDateFormat(pattern,DE);f.setTimeZone(UTC);return f.format(new Date(d*86400000L));}
    static long parse(String s) throws ParseException {SimpleDateFormat f=new SimpleDateFormat("dd.MM.yyyy",DE);f.setLenient(false);f.setTimeZone(UTC);return f.parse(s).getTime()/86400000L;}
    static String hm(int m){return String.format(Locale.US,"%02d:%02d",mod(m,1440)/60,mod(m,1440)%60);}
    static int time(String s){String[] p=s.trim().split(":");if(p.length!=2)throw new IllegalArgumentException();int h=Integer.parseInt(p[0]),m=Integer.parseInt(p[1]);if(h<0||h>23||m<0||m>59)throw new IllegalArgumentException();return h*60+m;}
    static String hours(int m){String sign=m<0?"−":"";m=Math.abs(m);return sign+(m/60)+" h "+String.format(Locale.US,"%02d",m%60)+" min";}
    static int type(String code){for(int i=0;i<CODES.length;i++)if(CODES[i].equals(code))return i;return 0;}
    static String model(int m){return m==0?"Wechseldienst":m+"er-Rad";}
    static String[] units(int m){return m==4?new String[]{"A","B","C","D"}:m==5?new String[]{"A1","A2","B1","B2","C1","C2","D1","D2","E1","E2"}:m==6?new String[]{"A1","A2","B1","B2","C1","C2"}:new String[]{"—"};}
    static long reference(int m){return day(2026,12,m==6?28:22);}
    static String unitAt(int m,int type,int index){
        String[] a=null;
        if(m==4){if(type==0)a=new String[]{"D","A","C","B"};if(type==1)a=new String[]{"B","D","A","C"};}
        if(m==5){if(type==0)a=new String[]{"D","E","A","B","C","D","E","A","B","C"};if(type==1)a=new String[]{"C","D","E","A","B","C","D","E","A","B"};if(type==2)a=new String[]{"E1","A2","B2","C2","D2","E2","A1","B1","C1","D1"};}
        if(m==6){if(type==0)a=new String[]{"A","C","B","A","C","B"};if(type==1)a=new String[]{"B1","A1","C1","B2","A2","C2"};}
        return a==null?"":a[mod(index,a.length)];
    }
    static int cycle(int m){return m==5?10:m;}
    static boolean covers(String slot,String group){return slot.length()>0&&(slot.equals(group)||(slot.length()==1&&group.startsWith(slot)));}
    static boolean duty(int m,String unit,long ref,long d,int type){return m>0&&covers(unitAt(m,type,mod((int)(d-ref),cycle(m))),unit);}
    static int occurrence(int m,String unit,long ref,long d,int type){
        if(!duty(m,unit,ref,d,type))return Integer.MIN_VALUE;
        int n=cycle(m),delta=(int)(d-ref),j=mod(delta,n),count=0,pos=0;
        for(int i=0;i<n;i++)if(covers(unitAt(m,type,i),unit)){if(i<j)pos++;count++;}
        return floor(delta,n)*count+pos;
    }
    static boolean omitted(int m,String u,long ref,long d,int type,long anchor,int n){
        if(m!=4&&m!=5||type!=1||n<2||anchor==Long.MIN_VALUE)return false;
        int a=occurrence(m,u,ref,anchor,type),b=occurrence(m,u,ref,d,type);
        return a!=Integer.MIN_VALUE&&b!=Integer.MIN_VALUE&&mod(b-a,n)==0;
    }
    static boolean relieved(int m,String u,long ref,long d,int t){return m==6&&t==0&&weekday(d)==7&&duty(m,u,ref,d+1,1);}
    static String holiday(long d,boolean regional){
        int y=year(d), m=month(d), a=dom(d), k=m*100+a;
        switch(k){case 101:return "Neujahr";case 106:return "Heilige Drei Könige";case 501:return "Staatsfeiertag";case 815:return "Mariä Himmelfahrt";case 1026:return "Nationalfeiertag";case 1101:return "Allerheiligen";case 1208:return "Mariä Empfängnis";case 1225:return "Christtag";case 1226:return "Stefanitag";case 319:if(regional)return "Hl. Josef";}
        int ea=y%19,b=y/100,c=y%100,h=(19*ea+b-b/4-(b-(b+8)/25+1)/3+15)%30,l=(32+2*(b%4)+2*(c/4)-h-c%4)%7,n=h+l-7*((ea+11*h+22*l)/451)+114;
        long diff=d-day(y,n/31,n%31+1);if(diff==1)return "Ostermontag";if(diff==39)return "Christi Himmelfahrt";if(diff==50)return "Pfingstmontag";if(diff==60)return "Fronleichnam";
        return "";
    }
    static class Shift {
        final String id; final int type,start,end; final boolean generated;
        Shift(String id,int t,int start,int end,boolean g){this.id=id;this.type=t;this.start=start;this.end=end<=start?end+1440:end;generated=g;}
        String label(){return CODES[type]+"  "+hm(start)+"–"+hm(end)+(end>=1440?" (+1)":"");}
        int duration(){return end-start;}
    }
    static class Profile{
        int model=0;String unit="—";long ref=reference(4),anchor=Long.MIN_VALUE;int nth=0;int[] starts=START.clone(),ends=END.clone();long from=Long.MIN_VALUE;
        ArrayList<Shift> base(long d){
            ArrayList<Shift> v=new ArrayList<Shift>();
            for(int t=0;t<3;t++) if(duty(model,unit,ref,d,t)&&!relieved(model,unit,ref,d,t)&&!omitted(model,unit,ref,d,t,anchor,nth))v.add(new Shift("base-"+t,t,starts[t],ends[t],true));
            return v;
        }
    }
}
