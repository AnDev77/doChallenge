package com.fitmeet.daily;

import java.time.*;

/** An explicit provider session; never manufactures sessions from weekdays. */
public record MarketSession(LocalDate date,Instant opensAt,Instant closesAt) {
    public static final ZoneId NEW_YORK=ZoneId.of("America/New_York");
    public MarketSession {
        if(date==null||opensAt==null||closesAt==null||!opensAt.isBefore(closesAt)
                ||!opensAt.atZone(NEW_YORK).toLocalDate().equals(date)
                ||!closesAt.atZone(NEW_YORK).toLocalDate().equals(date))
            throw new IllegalArgumentException("Invalid explicit market session");
    }
    public static MarketSession fromAlpaca(String date,String open,String close) {
        var day=LocalDate.parse(date);
        return new MarketSession(day,day.atTime(LocalTime.parse(open)).atZone(NEW_YORK).toInstant(),
            day.atTime(LocalTime.parse(close)).atZone(NEW_YORK).toInstant());
    }
}
