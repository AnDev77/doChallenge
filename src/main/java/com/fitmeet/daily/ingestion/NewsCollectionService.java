package com.fitmeet.daily.ingestion;

import java.io.IOException;
import java.time.*;
import java.util.*;

public final class NewsCollectionService {
    public record Config(Duration initialLookback,Duration overlap,Duration delay,Duration deadline,Duration lease,int maxPages){
        public Config {if(initialLookback.isNegative()||initialLookback.isZero()||initialLookback.compareTo(Duration.ofDays(7))>0||overlap.isNegative()||overlap.compareTo(Duration.ofDays(1))>0||delay.isNegative()||deadline.isNegative()||deadline.isZero()||deadline.compareTo(Duration.ofMinutes(10))>0||lease.compareTo(deadline.plusSeconds(20))<0||maxPages<1||maxPages>100)throw new IllegalArgumentException("Invalid news collection budget");}
        public static Config defaults(){return new Config(Duration.ofDays(1),Duration.ofMinutes(30),Duration.ofMinutes(15),Duration.ofMinutes(2),Duration.ofMinutes(5),100);}
    }
    public record Result(String status,int pages,int newVersions,Instant upper) {}
    private final NewsRepository repo;private final NewsProvider provider;private final NewsIndexContract contract;private final Clock clock;private final Config config;
    public NewsCollectionService(NewsRepository repo,NewsProvider provider,NewsIndexContract contract,Clock clock,Config config){this.repo=repo;this.provider=provider;this.contract=contract;this.clock=clock;this.config=config;}
    public Result collect(String symbol) throws IOException,InterruptedException{return run(symbol,null,null);}
    public Result reconcile(String symbol,Instant from,Instant to) throws IOException,InterruptedException {
        if(from==null||to==null||!from.isBefore(to)||Duration.between(from,to).compareTo(Duration.ofDays(8))>0||to.isAfter(clock.instant().minus(config.delay())))throw new IllegalArgumentException("Invalid reconciliation window");return run(symbol,from,to);
    }
    private Result run(String symbol,Instant requestedFrom,Instant requestedTo) throws IOException,InterruptedException {
        Instant to=clock.instant().minus(config.delay()),deadline=clock.instant().plus(config.deadline());
        var owned=repo.acquire(symbol,to.minus(config.initialLookback()),config.lease());
        if(owned.isEmpty())return new Result("BUSY_OR_COOLDOWN",0,0,null);var lease=owned.get();String error=null;Instant retryAt=null;
        try {
            // Process backlog in bounded consecutive windows; never jump the checkpoint past unqueried time.
            if(to.isAfter(lease.upper().plus(Duration.ofDays(7))))to=lease.upper().plus(Duration.ofDays(7));
            Instant from=requestedFrom==null?lease.upper().minus(config.overlap()):requestedFrom;if(requestedTo!=null)to=requestedTo;
            if(!from.isBefore(to))return new Result("NO_ADVANCE",0,0,lease.upper());
            String cursor=null;var visited=new HashSet<String>();int pages=0,versions=0;long bytes=0;
            do {
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                if(!clock.instant().isBefore(deadline))throw new IOException("NEWS_COLLECTION_DEADLINE");
                if(++pages>config.maxPages())throw new IOException("NEWS_PAGE_LIMIT");
                repo.requireOwned(lease);var page=provider.fetch(symbol,from,to,cursor,deadline);repo.requireOwned(lease);
                if(!clock.instant().isBefore(deadline))throw new IOException("NEWS_COLLECTION_DEADLINE");
                bytes+=page.raw().length;if(bytes>20_000_000||page.articles().size()>50)throw new IOException("NEWS_COLLECTION_BYTE_LIMIT");
                for(var a:page.articles())if(!a.symbols().contains(symbol)||a.updatedAt().isBefore(from)||a.updatedAt().isAfter(to)||a.fetchedAt().isAfter(clock.instant())||!a.fetchedAt().equals(page.fetchedAt()))throw new IOException("NEWS_PROVIDER_SCOPE");
                String next=page.nextCursor();if(next!=null&&(!visited.add(next)||next.isBlank()||next.length()>4096))throw new IOException("NEWS_REPEATED_CURSOR");
                versions+=repo.savePage(lease,from,to,cursor,page,contract);cursor=next;
            }while(cursor!=null);
            if(!clock.instant().isBefore(deadline))throw new IOException("NEWS_COLLECTION_DEADLINE");
            repo.finish(lease,to,requestedFrom==null);return new Result(requestedFrom==null?"COLLECTED":"RECONCILED",pages,versions,requestedFrom==null?to:lease.upper());
        }catch(InterruptedException e){error="NEWS_INTERRUPTED";Thread.currentThread().interrupt();throw e;}
        catch(IOException|RuntimeException e){error=e.getMessage()!=null&&e.getMessage().matches("[A-Z0-9_]{1,64}")?e.getMessage():"NEWS_COLLECTION_FAILED";if(e instanceof AlpacaNewsProvider.Failure failure)retryAt=failure.retryAt();throw e;}
        finally{repo.release(lease,error,retryAt);}
    }
}
