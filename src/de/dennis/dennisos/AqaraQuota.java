package de.dennis.dennisos;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/** Local calendar-month estimate, not the vendor's official account balance. */
final class AqaraQuota {
    static final int MONTH_LIMIT=100000;
    private static final TimeZone ZONE=TimeZone.getTimeZone("Europe/Vienna");
    static final class Status {
        final int used,remaining,daysUntilReset;
        final String resetDate;
        Status(int count,int days,String date){used=count;remaining=AqaraQuota.remaining(count);daysUntilReset=days;resetDate=date;}
    }
    static Status status(String storedMonth,int count,long millis){
        Calendar local=Calendar.getInstance(ZONE,Locale.ROOT);local.setTimeInMillis(millis);
        int days=local.getActualMaximum(Calendar.DAY_OF_MONTH)-local.get(Calendar.DAY_OF_MONTH)+1;
        local.set(Calendar.DAY_OF_MONTH,1);local.add(Calendar.MONTH,1);
        SimpleDateFormat date=new SimpleDateFormat("dd.MM.yyyy",Locale.GERMANY);date.setTimeZone(ZONE);
        return new Status(used(storedMonth,count,month(millis)),days,date.format(local.getTime()));
    }

    static String month(long millis){
        SimpleDateFormat format=new SimpleDateFormat("yyyy-MM",Locale.ROOT);
        format.setTimeZone(ZONE);
        return format.format(new Date(millis));
    }
    static int used(String storedMonth,int count,String currentMonth){
        return currentMonth.equals(storedMonth)?Math.max(0,count):0;
    }
    static int increment(int used){return used==Integer.MAX_VALUE?used:used+1;}
    static int seeded(int used,int baseline){return Math.max(used,Math.max(0,baseline));}
    static int remaining(int used){return Math.max(0,MONTH_LIMIT-used);}
}
