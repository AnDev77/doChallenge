package com.fitmeet.daily.ingestion;

import com.fitmeet.daily.*;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import com.fitmeet.briefing.retrieval.opensearch.QueryEmbedding;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

public final class NewsIndexWorker {
    @FunctionalInterface public interface Writer {void put(NewsRepository.Job job,NewsRepository.Version version,List<NewsRepository.Chunk> chunks,List<String> symbols);}
    private final NewsRepository repo;private final QueryEmbedding embedding;private final NewsIndexContract contract;private final Writer writer;
    private final DailyUsagePolicy usage;private final Duration ttl;private final int maxAttempts,budget;
    private final Semaphore external=new Semaphore(1);
    public NewsIndexWorker(NewsRepository repo,QueryEmbedding embedding,NewsSearchIndex index,DailyUsagePolicy usage){this(repo,embedding,index::put,usage,Duration.ofMinutes(5),4,600);}
    public NewsIndexWorker(NewsRepository repo,QueryEmbedding embedding,Writer writer,DailyUsagePolicy usage,Duration ttl,int maxAttempts,int budget){
        if(ttl.compareTo(Duration.ofSeconds(10))<0||maxAttempts<1||maxAttempts>10||budget<1||budget>6000)throw new IllegalArgumentException("Invalid index worker budget");
        this.repo=repo;this.embedding=embedding;this.contract=NewsIndexContract.of(embedding);this.writer=writer;this.usage=usage;this.ttl=ttl;this.maxAttempts=maxAttempts;this.budget=budget;
    }
    public String processOne(Instant deadline) throws InterruptedException {
        usage.require("embedding");
        if(Thread.currentThread().isInterrupted())throw new InterruptedException();
        if(!Instant.now().isBefore(deadline))return "DEADLINE";
        var claim=repo.claim(contract,ttl,maxAttempts);if(claim.isEmpty())return "EMPTY";var job=claim.get();
        try {
            var version=repo.version(job.versionId());var texts=DailyStore.chunks(version.article());if(texts.isEmpty()||texts.size()>200)throw new IllegalStateException("NEWS_CHUNK_BUDGET");
            var chunks=new ArrayList<NewsRepository.Chunk>();
            for(int ordinal=0;ordinal<texts.size();ordinal++){
                repo.renew(job,ttl);String text=texts.get(ordinal);var cached=repo.cached(job,ordinal,text,embedding.dimensions());
                if(cached.isPresent()){chunks.add(cached.get());continue;}
                usage.require("embedding");
                float[] vector=bounded(()->{repo.reserveEmbedding(job,budget);return embedding.embed(text,true);},deadline);NewsRepository.vector(vector,embedding.dimensions());
                repo.owned(job);var chunk=new NewsRepository.Chunk(ordinal,text,EligibleEvidenceStore.sha256(text),vector);repo.cache(job,chunk);chunks.add(chunk);
            }
            repo.renew(job,ttl);repo.version(job.versionId());
            var symbols=repo.jdbc().queryForList("SELECT symbol FROM news_article_symbol WHERE article_id=?",String.class,version.articleId());
            bounded(()->{writer.put(job,version,chunks,symbols);return true;},deadline);
            repo.complete(job);return "SUCCEEDED";
        }catch(InterruptedException e){Thread.currentThread().interrupt();repo.fail(job,"NEWS_INDEX_INTERRUPTED",true,maxAttempts);throw e;}
        catch(RuntimeException e){String code=e.getMessage()!=null&&e.getMessage().matches("NEWS_[A-Z_]{1,58}")?e.getMessage():"NEWS_INDEX_EXTERNAL_FAILURE";
            if(e.getMessage()!=null&&e.getMessage().matches("(?:OpenSearch|Gemini embedding) HTTP (?:400|401|403)"))code="NEWS_INDEX_CONFIGURATION_ERROR";
            boolean retry=!Set.of("NEWS_SOURCE_RESTRICTED","NEWS_SOURCE_CHANGED","NEWS_SOURCE_INVALID","NEWS_RAW_ARTICLE_MISMATCH","NEWS_EMBEDDING_CACHE_CHANGED","NEWS_EMBEDDING_CACHE_INVALID","NEWS_EMBEDDING_BUDGET","NEWS_CHUNK_BUDGET","NEWS_VECTOR_INVALID","NEWS_VECTOR_DIMENSION","NEWS_INDEX_CONTRACT_CHANGED","NEWS_INDEX_CONFIGURATION_ERROR").contains(code);
            repo.fail(job,code,retry,maxAttempts);return "FAILED_OR_RETRY_WAIT";}
    }
    private <T>T bounded(Callable<T> action,Instant deadline) throws InterruptedException {
        long millis=Duration.between(Instant.now(),deadline).toMillis();if(millis<1)throw new IllegalStateException("NEWS_INDEX_DEADLINE");
        // Do not join an uncooperative provider after timeout. A cancelled result can never complete the DB job.
        if(!external.tryAcquire())throw new IllegalStateException("NEWS_EXTERNAL_BUSY");
        var task=new FutureTask<T>(()->{try{return action.call();}finally{external.release();}});Thread.ofVirtual().start(task);
        try{return task.get(millis,TimeUnit.MILLISECONDS);}
        catch(TimeoutException e){task.cancel(true);throw new IllegalStateException("NEWS_INDEX_DEADLINE");}
        catch(InterruptedException e){task.cancel(true);throw e;}
        catch(ExecutionException e){if(e.getCause() instanceof RuntimeException runtime)throw runtime;throw new IllegalStateException("NEWS_INDEX_EXTERNAL_FAILURE");}
    }
}
