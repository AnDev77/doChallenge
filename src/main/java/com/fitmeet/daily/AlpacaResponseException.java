package com.fitmeet.daily;

import java.io.IOException;

/** Header metadata for bounded retries only. Vendor bodies and credentials are never attached. */
public final class AlpacaResponseException extends IOException {
    private final int status;
    private final String retryAfter;
    public AlpacaResponseException(int status,String retryAfter){super("ALPACA_HTTP_"+status);this.status=status;this.retryAfter=retryAfter!=null&&retryAfter.length()<=128?retryAfter:null;}
    public int status(){return status;}
    public String retryAfter(){return retryAfter;}
}
