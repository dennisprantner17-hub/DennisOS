package de.dennis.dennisos;

import android.content.Context;
import android.os.AsyncTask;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;

public class CalendarSync {

    private static final String CALENDAR_URL =
            "https://p164-caldav.icloud.com/published/2/NTUyOTU3NjIyNTUyOTU3NiEdXMOBO0dAlCU2HEZa3mprtDPTYqFnWybDF4MAEcmyCyrhxT-r0Omj_JbBwZaKssXqT6NWJvH-Q2BxUKkGJ-s";

    public interface Callback {
        void onFinished(
                ArrayList<CalendarEvent> events
        );

        void onError(
                Exception exception
        );
    }

    public static void sync(
            final Context context,
            final Callback callback
    ) {
        new AsyncTask<Void, Void, Result>() {

            @Override
            protected Result doInBackground(
                    Void... params
            ) {
                HttpURLConnection connection = null;

                try {
                    connection=NetworkSupport.open(CALENDAR_URL);

                    connection.setConnectTimeout(
                            15000
                    );

                    connection.setReadTimeout(
                            15000
                    );

                    connection.setRequestMethod(
                            "GET"
                    );

                    connection.setRequestProperty(
                            "User-Agent",
                            "DennisOS/2.0"
                    );

                    if(connection.getResponseCode()!=200)throw new java.io.IOException("Kalenderserver nicht erreichbar");
                    InputStream input =
                            connection.getInputStream();

                    BufferedReader reader =
                            new BufferedReader(
                                    new InputStreamReader(
                                            input,
                                            "UTF-8"
                                    )
                            );

                    StringBuilder raw =
                            new StringBuilder();

                    String line;

                    while ((line = reader.readLine())
                            != null) {
                        raw.append(line);
                        raw.append("\n");
                    }

                    reader.close();

                    if(!raw.toString().contains("BEGIN:VCALENDAR")||!raw.toString().contains("END:VCALENDAR"))throw new java.io.IOException("Ungültiger Kalender");
                    ArrayList<CalendarEvent> events =
                            parseCalendar(
                                    raw.toString()
                            );

                    StorageHelper.saveCalendar(
                            context,
                            raw.toString()
                    );

                    StorageHelper.saveSyncTime(
                            context,
                            System.currentTimeMillis()
                    );

                    return new Result(
                            events,
                            null
                    );

                } catch (Exception exception) {
                    try {
                        String cached =
                                StorageHelper.loadCalendar(
                                        context
                                );

                        if (cached != null
                                && cached.length() > 0) {

                            return new Result(
                                    parseCalendar(cached),
                                    null
                            );
                        }

                    } catch (Exception ignored) {
                    }

                    return new Result(
                            null,
                            exception
                    );

                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
            }

            @Override
            protected void onPostExecute(
                    Result result
            ) {
                if (result.error != null) {
                    callback.onError(
                            result.error
                    );
                } else {
                    callback.onFinished(
                            result.events
                    );
                }
            }
        }.execute();
    }

    static ArrayList<CalendarEvent> parseCalendar(
            String rawCalendar
    ) {
        ArrayList<CalendarEvent> events =
                new ArrayList<CalendarEvent>();

        String normalized =
                rawCalendar
                        .replace(
                                "\r\n",
                                "\n"
                        )
                        .replace(
                                "\r",
                                "\n"
                        );

        String[] originalLines =
                normalized.split("\n");

        ArrayList<String> lines =
                new ArrayList<String>();

        for (String originalLine
                : originalLines) {

            if ((originalLine.startsWith(" ")
                    || originalLine.startsWith("\t"))
                    && lines.size() > 0) {

                int lastIndex =
                        lines.size() - 1;

                lines.set(
                        lastIndex,
                        lines.get(lastIndex)
                                + originalLine.substring(1)
                );

            } else {
                lines.add(
                        originalLine
                );
            }
        }

        boolean insideEvent = false;

        String title = "";
        String startDate = "";
        String endDateExclusive = "";
        boolean startAllDay = false;
        boolean endAllDay = false;
        String description = "";
        String location = "";
        String attendees = "";
        String recurrenceRule = "";
        HashSet<String> excludedDates =
                new HashSet<String>();

        for (String line : lines) {
            if ("BEGIN:VEVENT".equals(line)) {
                insideEvent = true;
                title = "";
                startDate = "";
                endDateExclusive = "";
                startAllDay = false;
                endAllDay = false;
                description = "";
                location = "";
                attendees = "";
                recurrenceRule = "";
                excludedDates.clear();
                continue;
            }

            if ("END:VEVENT".equals(line)) {
                if (insideEvent
                        && startDate.length() > 0) {

                    String normalizedEnd =
                            normalizeEndDate(
                                    startDate,
                                    endDateExclusive,
                                    startAllDay,
                                    endAllDay
                            );

                    addEventOccurrences(
                            events,
                            unescapeText(title),
                            startDate,
                            normalizedEnd,
                            unescapeText(description),
                            unescapeText(location),
                            unescapeText(attendees),
                            recurrenceRule,
                            excludedDates
                    );
                }

                insideEvent = false;
                continue;
            }

            if (!insideEvent) {
                continue;
            }

            if (line.startsWith("SUMMARY")) {
                title =
                        valueAfterColon(line);

            } else if (line.startsWith("DTSTART")) {
                String rawStart =
                        valueAfterColon(line);

                startAllDay =
                        isAllDayValue(
                                line,
                                rawStart
                        );

                startDate =
                        parseDateKey(
                                rawStart
                        );

            } else if (line.startsWith("DTEND")) {
                String rawEnd =
                        valueAfterColon(line);

                endAllDay =
                        isAllDayValue(
                                line,
                                rawEnd
                        );

                endDateExclusive =
                        parseDateKey(
                                rawEnd
                        );

            } else if (line.startsWith("DESCRIPTION")) {
                description =
                        valueAfterColon(line);

            } else if (line.startsWith("LOCATION")) {
                location =
                        valueAfterColon(line);

            } else if (line.startsWith("ATTENDEE")) {
                String attendee =
                        valueAfterColon(line);

                if (attendees.length() > 0) {
                    attendees += ", ";
                }

                attendees += attendee
                        .replace(
                                "mailto:",
                                ""
                        );
            } else if (line.startsWith("RRULE")) {
                recurrenceRule = valueAfterColon(line);

            } else if (line.startsWith("EXDATE")) {
                String[] values = valueAfterColon(line).split(",");
                for (String value : values) {
                    String excluded = parseDateKey(value);
                    if (excluded.length() > 0) {
                        excludedDates.add(excluded);
                    }
                }
            }
        }

        return events;
    }

    private static void addEventOccurrences(
            ArrayList<CalendarEvent> events,
            String title,
            String startDate,
            String endDateExclusive,
            String description,
            String location,
            String attendees,
            String recurrenceRule,
            HashSet<String> excludedDates
    ) {
        String frequency=ruleValue(recurrenceRule,"FREQ");
        if(!("DAILY".equals(frequency)||"WEEKLY".equals(frequency)||"MONTHLY".equals(frequency)||"YEARLY".equals(frequency))) {
            if (!excludedDates.contains(startDate)) {
                events.add(new CalendarEvent(
                        title,
                        startDate,
                        endDateExclusive,
                        description,
                        location,
                        attendees
                ));
            }
            return;
        }

        try {
            SimpleDateFormat format = new SimpleDateFormat(
                    "yyyyMMdd",
                    Locale.US
            );
            format.setLenient(false);

            Date parsedStart = format.parse(startDate);
            Date parsedEnd = format.parse(endDateExclusive);
            long durationDays = Math.max(
                    1L,
                    Math.round((parsedEnd.getTime() - parsedStart.getTime()) / (24d * 60d * 60d * 1000d))
            );

            int interval = ruleInt(
                    recurrenceRule,
                    "INTERVAL",
                    1
            );
            int maximumCount = ruleInt(
                    recurrenceRule,
                    "COUNT",
                    Integer.MAX_VALUE
            );
            String until = ruleValue(
                    recurrenceRule,
                    "UNTIL"
            );
            String untilDate = parseDateKey(until);

            Calendar earliest = Calendar.getInstance();
            earliest.add(Calendar.YEAR, -1);
            String earliestKey = format.format(earliest.getTime());

            Calendar latest = Calendar.getInstance();
            latest.add(Calendar.YEAR, 2);
            String latestKey = format.format(latest.getTime());

            Calendar occurrence = Calendar.getInstance();
            occurrence.setTime(parsedStart);

            int generatedCount=0;
            String byDay=ruleValue(recurrenceRule,"BYDAY");
            boolean multiWeekly="WEEKLY".equals(frequency)&&!byDay.isEmpty();
            Calendar firstMonday=(Calendar)occurrence.clone();
            firstMonday.add(Calendar.DAY_OF_MONTH,-((firstMonday.get(Calendar.DAY_OF_WEEK)+5)%7));
            String[] dayNames={"","SU","MO","TU","WE","TH","FR","SA"};
            while (generatedCount < maximumCount) {
                String occurrenceStart = format.format(
                        occurrence.getTime()
                );

                if (occurrenceStart.compareTo(latestKey) > 0
                        || (untilDate.length() > 0
                        && occurrenceStart.compareTo(untilDate) > 0)) {
                    break;
                }

                boolean matches=true;
                if(multiWeekly){
                    Calendar week=(Calendar)occurrence.clone();week.add(Calendar.DAY_OF_MONTH,-((week.get(Calendar.DAY_OF_WEEK)+5)%7));
                    int weekNumber=(int)Math.round((week.getTimeInMillis()-firstMonday.getTimeInMillis())/(7d*24d*60d*60d*1000d));
                    String dayName=dayNames[occurrence.get(Calendar.DAY_OF_WEEK)];
                    matches=(weekNumber%Math.max(1,interval)==0 && (","+byDay+",").contains(","+dayName+","))||occurrenceStart.equals(startDate);
                }
                if (matches && occurrenceStart.compareTo(earliestKey) >= 0
                        && !excludedDates.contains(occurrenceStart)) {
                    Calendar occurrenceEnd = (Calendar) occurrence.clone();
                    occurrenceEnd.add(
                            Calendar.DAY_OF_MONTH,
                            (int) durationDays
                    );

                    events.add(new CalendarEvent(
                            title,
                            occurrenceStart,
                            format.format(occurrenceEnd.getTime()),
                            description,
                            location,
                            attendees
                    ));
                }

                if(matches)generatedCount++;
                int step=Math.max(1,Math.min(interval,366));
                if("DAILY".equals(frequency))occurrence.add(Calendar.DAY_OF_MONTH,step);
                else if("WEEKLY".equals(frequency))occurrence.add(Calendar.DAY_OF_MONTH,multiWeekly?1:7*step);
                else {
                    Calendar anchor=Calendar.getInstance();anchor.setTime(parsedStart);
                    int originalDay=anchor.get(Calendar.DAY_OF_MONTH);
                    int originalMonth=anchor.get(Calendar.MONTH);
                    occurrence.set(Calendar.DAY_OF_MONTH,1);
                    do{
                        if("MONTHLY".equals(frequency))occurrence.add(Calendar.MONTH,step);
                        else {occurrence.add(Calendar.YEAR,step);occurrence.set(Calendar.MONTH,originalMonth);}
                    }while(originalDay>occurrence.getActualMaximum(Calendar.DAY_OF_MONTH)&&format.format(occurrence.getTime()).compareTo(latestKey)<=0);
                    occurrence.set(Calendar.DAY_OF_MONTH,Math.min(originalDay,occurrence.getActualMaximum(Calendar.DAY_OF_MONTH)));
                }
            }
        } catch (Exception ignored) {
            if (!excludedDates.contains(startDate)) {
                events.add(new CalendarEvent(
                        title,
                        startDate,
                        endDateExclusive,
                        description,
                        location,
                        attendees
                ));
            }
        }
    }

    private static int ruleInt(
            String rule,
            String name,
            int fallback
    ) {
        try {
            String value = ruleValue(rule, name);
            return value.length() == 0
                    ? fallback
                    : Integer.parseInt(value);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String ruleValue(
            String rule,
            String name
    ) {
        if (rule == null) {
            return "";
        }

        String prefix = name + "=";
        String[] parts = rule.split(";");
        for (String part : parts) {
            if (part.startsWith(prefix)) {
                return part.substring(prefix.length());
            }
        }
        return "";
    }

    private static String valueAfterColon(
            String line
    ) {
        int colon =
                line.indexOf(':');

        if (colon < 0
                || colon + 1 >= line.length()) {
            return "";
        }

        return line.substring(
                colon + 1
        );
    }

    private static String parseDateKey(
            String rawValue
    ) {
        if (rawValue == null) {
            return "";
        }

        String value =
                rawValue.trim();

        if(value.length()==16&&value.endsWith("Z")){
            try{SimpleDateFormat utc=new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'",Locale.US);utc.setLenient(false);utc.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));Date time=utc.parse(value);return new SimpleDateFormat("yyyyMMdd",Locale.US).format(time);}catch(Exception ignored){}
        }
        if(value.length()>=8 && value.substring(0,8).matches("[0-9]{8}")) {
            try{SimpleDateFormat date=new SimpleDateFormat("yyyyMMdd",Locale.US);date.setLenient(false);date.parse(value.substring(0,8));return value.substring(0,8);}catch(Exception ignored){}
        }

        return "";
    }

    private static boolean isAllDayValue(
            String propertyLine,
            String rawValue
    ) {
        if (propertyLine != null
                && propertyLine.toUpperCase().contains(
                        "VALUE=DATE"
                )) {
            return true;
        }

        return rawValue != null
                && rawValue.trim().length() == 8;
    }

    private static String normalizeEndDate(
            String startDate,
            String parsedEndDate,
            boolean startAllDay,
            boolean endAllDay
    ) {
        if (parsedEndDate == null
                || parsedEndDate.length() == 0) {
            return nextDayKey(
                    startDate
            );
        }

        if(startAllDay||endAllDay){return parsedEndDate.compareTo(startDate)>0?parsedEndDate:nextDayKey(startDate);}

        /*
         * Bei Terminen mit Uhrzeit liegt DTSTART und DTEND
         * oft am selben Kalendertag. Der bisherige Code hat
         * dann Start und exklusives Ende identisch gespeichert,
         * wodurch der Termin an keinem Tag sichtbar war.
         */
        return nextDayKey(
                parsedEndDate
        );
    }

    private static String nextDayKey(
            String dateKey
    ) {
        try {
            java.text.SimpleDateFormat format =
                    new java.text.SimpleDateFormat(
                            "yyyyMMdd",
                            java.util.Locale.US
                    );

            format.setLenient(false);

            java.util.Date date =
                    format.parse(dateKey);

            java.util.Calendar calendar =
                    java.util.Calendar.getInstance();

            calendar.setTime(date);
            calendar.add(
                    java.util.Calendar.DAY_OF_MONTH,
                    1
            );

            return format.format(
                    calendar.getTime()
            );

        } catch (Exception ignored) {
            return dateKey;
        }
    }

    private static String unescapeText(
            String text
    ) {
        if (text == null) {
            return "";
        }

        return text
                .replace("\\n", "\n")
                .replace("\\N", "\n")
                .replace("\\,", ",")
                .replace("\\;", ";")
                .replace("\\\\", "\\");
    }

    private static class Result {
        private final ArrayList<CalendarEvent> events;
        private final Exception error;

        private Result(
                ArrayList<CalendarEvent> events,
                Exception error
        ) {
            this.events = events;
            this.error = error;
        }
    }
}
