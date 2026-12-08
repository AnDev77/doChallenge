package com.fitmeet.daily;

import java.math.BigDecimal;
import java.time.*;
import java.util.Set;

/** One captured version, with decimals preserved and an explicit identity/feed/adjustment. */
public record MarketBar(String symbol,String assetId,LocalDate sessionDate,String feed,String adjustment,
        BigDecimal open,BigDecimal high,BigDecimal low,BigDecimal close,BigDecimal volume,
        Instant fetchedAt,String rawSha256) {
    public MarketBar {
        if(symbol==null||!symbol.matches("[A-Z][A-Z0-9.]{0,11}")||assetId==null||!assetId.matches("[a-zA-Z0-9_.-]{1,128}")
                ||sessionDate==null||feed==null||!Set.of("sip","iex").contains(feed)
                ||adjustment==null||!Set.of("raw","split","all").contains(adjustment)||fetchedAt==null
                ||rawSha256==null||!rawSha256.matches("[a-f0-9]{64}"))
            throw new IllegalArgumentException("Invalid market bar lineage");
        for(var value:new BigDecimal[]{open,high,low,close,volume})
            if(value==null||value.signum()<0||value.precision()>30||Math.abs(value.scale())>15)
                throw new IllegalArgumentException("Invalid market bar decimal");
        if(low.compareTo(high)>0||low.compareTo(open)>0||low.compareTo(close)>0
                ||high.compareTo(open)<0||high.compareTo(close)<0)
            throw new IllegalArgumentException("Inconsistent market bar range");
    }
}
