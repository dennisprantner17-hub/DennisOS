package de.dennis.dennisos;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Local calendar-month estimate, not the vendor's official account balance. */
final class AqaraQuota {
    static final int MONTH_LIMIT=100000;
    static String month(long millis){
        SimpleDateFormat format=new SimpleDateFormat("yyyy-MM",Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("Europe/Vienna"));
        return format.format(new Date(millis));
    }
    static int used(String storedMonth,int count,String currentMonth){
        return currentMonth.equals(storedMonth)?Math.max(0,count):0;
    }
    static int increment(int used){return used==Integer.MAX_VALUE?used:used+1;}
    static int seeded(int used,int baseline){return Math.max(used,Math.max(0,baseline));}
    static int remaining(int used){return Math.max(0,MONTH_LIMIT-used);}
}
