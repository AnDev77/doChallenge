package com.fitmeet.daily;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** The existing source-usage contract is configured explicitly, never inferred from HTTP 200. */
@Component
public class DailyUsagePolicy {
    private final Environment env;
    public DailyUsagePolicy(Environment env){this.env=env;}
    public String reference(){return env.getProperty("app.daily.alpaca.contract-reference","");}
    public boolean allowed(String operation){return env.getProperty("app.daily.alpaca.allowed-"+operation,Boolean.class,false)
        &&!env.getProperty("app.daily.alpaca.contract-reference","").isBlank();}
    public void require(String operation){
        if(!allowed(operation))
            throw new IllegalStateException("DAILY_SOURCE_USAGE_NOT_CONFIGURED_"+operation.toUpperCase(java.util.Locale.ROOT));
    }
}
