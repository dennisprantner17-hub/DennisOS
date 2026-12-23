package at.schichtwerk.tolino;
import java.util.*;
public class EngineTest {
    static int checks;
    static void expect(boolean b,String msg){checks++;if(!b)throw new AssertionError(msg);}
    static String roster(int model,int t,long d){StringBuilder s=new StringBuilder();for(String u:Engine.units(model))if(Engine.duty(model,u,Engine.reference(model),d,t)&&!Engine.relieved(model,u,Engine.reference(model),d,t))s.append(u).append(" ");return s.toString().trim();}
    static void r(String date,int m,String td,String nd,String bd)throws Exception{long d=Engine.parse(date);expect(roster(m,0,d).equals(td),date+" TD");expect(roster(m,1,d).equals(nd),date+" ND");expect(roster(m,2,d).equals(bd),date+" BD");}
    public static void main(String[] args)throws Exception{
        r("22.12.2026",4,"D","B","");r("23.12.2026",4,"A","D","");r("24.12.2026",4,"C","A","");r("25.12.2026",4,"B","C","");
        r("22.12.2026",5,"D1 D2","C1 C2","E1");r("23.12.2026",5,"E1 E2","D1 D2","A2");r("24.12.2026",5,"A1 A2","E1 E2","B2");r("27.12.2026",5,"D1 D2","C1 C2","E2");r("01.01.2027",5,"D1 D2","C1 C2","E1");
        r("28.12.2026",6,"A1 A2","B1","");r("29.12.2026",6,"C1 C2","A1","");r("30.12.2026",6,"B1 B2","C1","");r("31.12.2026",6,"A1 A2","B2","");r("01.01.2027",6,"C1 C2","A2","");r("02.01.2027",6,"B1 B2","C2","");r("03.01.2027",6,"A2","B1","");
        r("01.06.2027",4,"A","D","");r("01.06.2027",5,"E1 E2","D1 D2","A2");r("01.06.2027",6,"B1 B2","C2","");
        r("10.01.2027",6,"C2","A1","");r("17.01.2027",6,"B1","C1","");r("24.01.2027",6,"A1","B2","");r("31.01.2027",6,"C1","A2","");r("07.02.2027",6,"B2","C2","");r("14.02.2027",6,"A2","B1","");
        for(int m:new int[]{4,5})for(String unit:Engine.units(m)){long anchor=Engine.day(2027,3,1),ref=Engine.reference(m);while(!Engine.duty(m,unit,ref,anchor,1))anchor++;for(int i=-400;i<=400;i++)expect(Engine.omitted(m,unit,ref,anchor+i,1,anchor,m==4?10:8)==(i%40==0),"Omission "+unit+" "+i);}
        expect(Engine.day(1970,1,1)==0,"Epoch");expect(Engine.weekday(Engine.day(2026,12,22))==2,"Weekday");expect(Engine.dom(Engine.parse("28.02.2028")+1)==29,"Leap day");expect(Engine.holiday(Engine.parse("29.03.2027"),false).equals("Ostermontag"),"Easter");expect(Engine.holiday(Engine.parse("27.05.2027"),false).equals("Fronleichnam"),"Corpus Christi");int count=0;for(long d=Engine.day(2027,1,1);d<Engine.day(2028,1,1);d++)if(!Engine.holiday(d,false).isEmpty())count++;expect(count==13,"AT holidays");
        System.out.println("OK: "+checks+" checks passed (Original-Referenzdaten, entfallende Dienste, Feiertage).");
    }
}
