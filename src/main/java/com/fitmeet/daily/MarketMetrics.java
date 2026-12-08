package com.fitmeet.daily;

import java.math.*;
import java.time.*;
import java.util.*;

/** Retrospective observation, not a prediction or a causal attribution. */
public final class MarketMetrics {
    public static final String VERSION="market-metrics-v1";
    public enum Status {READY,PARTIAL,UNAVAILABLE}
    public enum Direction {UP,DOWN,FLAT,UNKNOWN}
    public record Result(String symbol,LocalDate sessionDate,Instant windowStart,Instant windowEnd,
            Instant asOf,String feed,String adjustment,BigDecimal close,BigDecimal previousClose,
            BigDecimal returnPct,BigDecimal volumeRatio20d,Direction direction,Status status,List<String> findings) {}

    public static Result calculate(String symbol,LocalDate sessionDate,Instant asOf,Duration publicationDelay,
            LocalDate instrumentValidFrom,List<MarketSession> calendar,List<MarketBar> bars) {
        if(symbol==null||!symbol.matches("[A-Z][A-Z0-9.]{0,11}")||sessionDate==null||asOf==null
                ||publicationDelay==null||publicationDelay.isNegative()||publicationDelay.compareTo(Duration.ofDays(1))>0
                ||calendar==null||calendar.isEmpty()||calendar.size()>400||bars==null||bars.size()>400)
            throw new IllegalArgumentException("Invalid market calculation scope");
        var sessions=new TreeMap<LocalDate,MarketSession>();
        for(var session:calendar) if(sessions.put(session.date(),session)!=null)
            throw new IllegalArgumentException("Duplicate market session");
        var target=sessions.get(sessionDate);var findings=new ArrayList<String>();
        if(target==null)return unavailable(symbol,sessionDate,asOf,"NON_SESSION_OR_CALENDAR_MISSING");
        if(target.closesAt().plus(publicationDelay).isAfter(asOf))
            return unavailable(symbol,sessionDate,asOf,"SESSION_NOT_COMPLETED_OR_FEED_DELAY");
        if(instrumentValidFrom!=null&&sessionDate.isBefore(instrumentValidFrom))
            return unavailable(symbol,sessionDate,asOf,"BEFORE_INSTRUMENT_VALIDITY");
        var eligible=new HashMap<LocalDate,MarketBar>();String identity=null,feed=null,adjustment=null;
        for(var bar:bars) {
            if(!bar.symbol().equals(symbol))throw new IllegalArgumentException("Market symbol mismatch");
            if(instrumentValidFrom!=null&&bar.sessionDate().isBefore(instrumentValidFrom))continue;
            if(bar.fetchedAt().isAfter(asOf)||bar.sessionDate().isAfter(sessionDate))continue;
            var session=sessions.get(bar.sessionDate());
            if(session==null)throw new IllegalArgumentException("Bar has no authoritative session");
            if(session.closesAt().plus(publicationDelay).isAfter(bar.fetchedAt()))
                throw new IllegalArgumentException("Bar captured before session completion/feed delay");
            if(identity==null){identity=bar.assetId();feed=bar.feed();adjustment=bar.adjustment();}
            if(!identity.equals(bar.assetId())||!feed.equals(bar.feed())||!adjustment.equals(bar.adjustment()))
                throw new IllegalArgumentException("Mixed market identity/feed/adjustment");
            if(eligible.put(bar.sessionDate(),bar)!=null)throw new IllegalArgumentException("Multiple bar versions in one input snapshot");
        }
        var current=eligible.get(sessionDate);var previousSession=sessions.lowerEntry(sessionDate);
        var previous=previousSession==null?null:eligible.get(previousSession.getKey());
        if(current==null||current.close().signum()==0)return new Result(symbol,sessionDate,previousSession==null?null:previousSession.getValue().closesAt(),target.closesAt(),
            asOf,feed,adjustment,null,previous==null?null:previous.close(),null,null,Direction.UNKNOWN,Status.UNAVAILABLE,List.of("CURRENT_CLOSE_MISSING"));
        BigDecimal change=null,ratio=null;Direction direction=Direction.UNKNOWN;
        if(previous==null||previous.close().signum()==0)findings.add("PREVIOUS_SESSION_CLOSE_MISSING");
        else {
            change=current.close().subtract(previous.close()).multiply(new BigDecimal("100"))
                .divide(previous.close(),6,RoundingMode.HALF_UP);
            direction=switch(current.close().compareTo(previous.close())){case 1->Direction.UP;case -1->Direction.DOWN;default->Direction.FLAT;};
        }
        var history=sessions.headMap(sessionDate,false).descendingMap().values().stream().limit(20).toList();
        if(history.size()<20||history.stream().anyMatch(s->!eligible.containsKey(s.date()))) findings.add("TWENTY_COMPLETED_SESSIONS_MISSING");
        else {
            var total=history.stream().map(s->eligible.get(s.date()).volume()).reduce(BigDecimal.ZERO,BigDecimal::add);
            if(total.signum()==0)findings.add("ZERO_TWENTY_SESSION_VOLUME");
            else ratio=current.volume().multiply(new BigDecimal("20")).divide(total,6,RoundingMode.HALF_UP);
        }
        return new Result(symbol,sessionDate,previousSession==null?null:previousSession.getValue().closesAt(),target.closesAt(),
            asOf,feed,adjustment,current.close(),previous==null?null:previous.close(),change,ratio,direction,
            change!=null&&ratio!=null?Status.READY:change!=null||ratio!=null?Status.PARTIAL:Status.UNAVAILABLE,List.copyOf(findings));
    }
    private static Result unavailable(String symbol,LocalDate date,Instant asOf,String reason){
        return new Result(symbol,date,null,null,asOf,null,null,null,null,null,null,Direction.UNKNOWN,Status.UNAVAILABLE,List.of(reason));
    }
    private MarketMetrics() {}
}
