package de.dennis.dennisos;
import java.util.*;import java.nio.file.*;import java.time.*;
public class FunctionalTest {
 static int n=0;static void check(boolean v,String s){if(!v)throw new AssertionError(s);n++;}
 static String read(String p)throws Exception{return new String(Files.readAllBytes(Paths.get(p)),java.nio.charset.StandardCharsets.UTF_8);}
 public static void main(String[] args)throws Exception{
  java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Vienna"));
  String ics="BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VEVENT\nSUMMARY:Test\nDTSTART:20261223T090000\nDTEND:20261223T100000\nDESCRIPTION:Zeile\\nZwei\nLOCATION:Graz\nEND:VEVENT\nBEGIN:VEVENT\nSUMMARY:Mehrtag\nDTSTART;VALUE=DATE:20261224\nDTEND;VALUE=DATE:20261227\nEND:VEVENT\nBEGIN:VEVENT\nSUMMARY:UTC spät\nDTSTART:20261223T233000Z\nDTEND:20261224T001500Z\nEND:VEVENT\nBEGIN:VEVENT\nSUMMARY:Wiederholt\nDTSTART;VALUE=DATE:20261221\nDTEND;VALUE=DATE:20261222\nRRULE:FREQ=WEEKLY;BYDAY=MO,WE;COUNT=4\nEXDATE;VALUE=DATE:20261223\nEND:VEVENT\nBEGIN:VEVENT\nSUMMARY:Monat\nDTSTART;VALUE=DATE:20261231\nRRULE:FREQ=MONTHLY;COUNT=3\nEND:VEVENT\nEND:VCALENDAR";
  ArrayList<CalendarEvent> ev=CalendarSync.parseCalendar(ics);
  check(ev.size()==9,"expected 3 fixed + 3 weekly + 3 monthly: "+ev.size());
  CalendarEvent first=ev.get(0);check(first.occursOn("20261223"),"timed same day");check(!first.occursOn("20261224"),"exclusive end");check(first.getDescription().contains("\n"),"escaped newline");
  check(ev.get(1).occursOn("20261226")&&!ev.get(1).occursOn("20261227"),"multi-day exclusive");
  check(ev.get(2).occursOn("20261224")&&!ev.get(2).occursOn("20261223"),"UTC timezone");
  check(ev.stream().anyMatch(x->x.getTitle().equals("Wiederholt")&&x.occursOn("20261230")),"weekly BYDAY with exclusions");
  check(ev.stream().noneMatch(x->x.getTitle().equals("Wiederholt")&&x.occursOn("20261223")),"EXDATE");
  check(ev.stream().anyMatch(x->x.getTitle().equals("Monat")&&x.occursOn("20270331")),"monthly skips shorter month");
  check(WeatherSync.parseCurrent("{\"current\":{\"temperature_2m\":2.4}}").equals("2°C"),"temperature");
  ArrayList<WeatherForecastSync.ForecastDay> days=WeatherForecastSync.parseForecast(read(args[0]+"/forecast.json"));
  check(days.size()==7,"forecast 7 days");
  check(WarningSync.parse(read(args[0]+"/warning.json"))!=null,"real warning schema");
  check(NewsActivity.parseFeed(read(args[0]+"/news.xml")).size()>0,"ORF RDF feed");
  check(NewsActivity.parseFeed(read(args[0]+"/austria.xml")).size()>0,"ORF RSS feed");
  org.json.JSONArray lotto=new org.json.JSONArray(read(args[0]+"/lotto.json"));
  check(lotto.length()==3&&lotto.getJSONObject(0).getJSONObject("results").getJSONArray("regular").length()==6,"new Lotto endpoint");
  org.json.JSONArray euro=new org.json.JSONArray(read(args[0]+"/euro.json"));
  check(euro.length()==3&&euro.getJSONObject(0).getJSONObject("results").getJSONArray("star").length()==2,"EuroMillions");
  System.out.println("PASS: "+n+" functional checks (synthetic calendar, real public weather/warnings/news/Lotto).");
 }
}
