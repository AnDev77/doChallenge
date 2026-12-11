package com.fitmeet.daily.ingestion;

import com.fitmeet.daily.*;
import com.fitmeet.briefing.retrieval.opensearch.*;
import java.time.*;
import java.util.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Explicit one-shot jobs, disabled unless selected; never a second background scheduler or public write API. */
@Component
@ConditionalOnProperty(name="app.news.operator.action")
public class NewsPipelineOperator implements ApplicationRunner {
    private final NewsRepository repo;private final DailyUsagePolicy usage;private final Environment env;
    public NewsPipelineOperator(NewsRepository repo,DailyUsagePolicy usage,Environment env){this.repo=repo;this.usage=usage;this.env=env;}
    public void run(ApplicationArguments arguments) throws Exception {
        if(!"none".equals(env.getProperty("spring.main.web-application-type"))||!env.getProperty("app.news.enabled",Boolean.class,false)
                ||env.containsProperty("app.daily.operator.action")||env.containsProperty("app.insight.operator.action")||env.getProperty("app.insight.refresh",Boolean.class,false))throw new IllegalStateException("NEWS_OPERATOR_REQUIRES_ISOLATED_NONWEB_MODE");
        try {
            String action=env.getRequiredProperty("app.news.operator.action");var clock=Clock.systemUTC();
            var embedding=new GeminiQueryEmbedding(env.getProperty("GEMINI_API_KEY",""),repo.json());var contract=NewsIndexContract.of(embedding);
            switch(action){
                case "collect","reconcile"->{
                    long spacing=env.getProperty("app.news.request-spacing-ms",Long.class,1000L);if(spacing<50||spacing>60000)throw new IllegalArgumentException("Invalid quota spacing");
                    var quota=new ProviderRequestBudget(clock,Thread::sleep,Duration.ofMillis(spacing));
                    String trading=env.getProperty("ALPACA_TRADING_ENVIRONMENT","paper");if(!Set.of("paper","live").contains(trading))throw new IllegalArgumentException("Invalid Alpaca environment");
                    var provider=new AlpacaNewsProvider(AlpacaDataClient.authenticatedBudgeted(env.getRequiredProperty("ALPACA_API_KEY_ID"),env.getRequiredProperty("ALPACA_API_SECRET_KEY"),trading.equals("paper")),quota,clock,Math::random);
                    var config=new NewsCollectionService.Config(duration("initial-lookback","P1D"),duration("overlap","PT30M"),duration("delay","PT15M"),duration("collection-deadline","PT2M"),duration("collection-lease","PT5M"),env.getProperty("app.news.max-pages",Integer.class,100));
                    var service=new NewsCollectionService(repo,provider,contract,clock,config);
                    var symbols=env.getProperty("app.news.symbols","CAMT").split(",");if(symbols.length>5)throw new IllegalArgumentException("News scope bound");
                    for(String symbol:symbols){NewsRepository.symbol(symbol);
                        var result=action.equals("collect")?service.collect(symbol):service.reconcile(symbol,Instant.parse(env.getRequiredProperty("app.news.from")),Instant.parse(env.getRequiredProperty("app.news.to")));
                        System.out.println("NEWS_COLLECTION_V1 symbol="+symbol+" status="+result.status()+" pages="+result.pages()+" newVersions="+result.newVersions());
                    }
                }
                case "index"->{
                    var index=new NewsSearchIndex(new OpenSearchHttp(env.getRequiredProperty("app.briefing.search.endpoint"),env.getProperty("OPENSEARCH_USERNAME",""),env.getProperty("OPENSEARCH_PASSWORD",""),repo.json()),contract);
                    var worker=new NewsIndexWorker(repo,embedding,index::put,usage,duration("index-lease","PT5M"),env.getProperty("app.news.max-index-attempts",Integer.class,4),env.getProperty("app.news.embedding-budget",Integer.class,600));
                    var run=duration("index-deadline","PT10M");int maxJobs=env.getProperty("app.news.max-index-jobs",Integer.class,5);
                    if(run.isNegative()||run.isZero()||run.compareTo(Duration.ofMinutes(15))>0||maxJobs<1||maxJobs>20)throw new IllegalArgumentException("Invalid worker run budget");
                    Instant deadline=clock.instant().plus(run);
                    for(int n=0;n<maxJobs;n++){String status=worker.processOne(deadline);System.out.println("NEWS_INDEX_V1 status="+status);if(Set.of("EMPTY","DEADLINE").contains(status))break;}
                }
                case "status"->{
                    System.out.println("NEWS_PIPELINE_STATUS_V1="+repo.write(repo.metrics()));
                }
                case "requeue"->repo.requeue(env.getRequiredProperty("app.news.job-id",Long.class));
                case "restrict"->repo.restrict(env.getRequiredProperty("app.news.article-id",Long.class));
                default->throw new IllegalArgumentException("Unknown news operation");
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("NEWS_OPERATOR_INTERRUPTED");}
        catch(Exception e){throw new IllegalStateException("NEWS_OPERATOR_FAILED");}
    }
    private Duration duration(String key,String fallback){return Duration.parse(env.getProperty("app.news."+key,fallback));}
}
