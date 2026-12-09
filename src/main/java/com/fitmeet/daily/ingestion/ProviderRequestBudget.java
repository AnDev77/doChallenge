package com.fitmeet.daily.ingestion;

import java.time.*;

/** One quota scope shared by all symbols/retries in a process; DB provider lease excludes other collectors. */
public final class ProviderRequestBudget {
    @FunctionalInterface public interface Sleeper {void sleep(long millis) throws InterruptedException;}
    private final Clock clock;private final Sleeper sleeper;private final Duration spacing;
    private Instant next=Instant.MIN;
    public ProviderRequestBudget(Clock clock,Sleeper sleeper,Duration spacing){if(spacing.isNegative()||spacing.compareTo(Duration.ofMinutes(1))>0)throw new IllegalArgumentException("Invalid provider quota");this.clock=clock;this.sleeper=sleeper;this.spacing=spacing;}
    public synchronized void cooldown(Instant until){if(until.isAfter(next))next=until;}
    public synchronized void acquire(Instant deadline) throws InterruptedException,AlpacaNewsProvider.Failure {
        if(Thread.currentThread().isInterrupted())throw new InterruptedException();
        while(clock.instant().isBefore(next)){
            if(!next.isBefore(deadline))throw new AlpacaNewsProvider.Failure("NEWS_PROVIDER_COOLDOWN",next);
            sleeper.sleep(Math.max(1,Duration.between(clock.instant(),next).toMillis()));
        }
        if(!clock.instant().isBefore(deadline))throw new AlpacaNewsProvider.Failure("NEWS_COLLECTION_DEADLINE",null);
        next=clock.instant().plus(spacing);
    }
}
