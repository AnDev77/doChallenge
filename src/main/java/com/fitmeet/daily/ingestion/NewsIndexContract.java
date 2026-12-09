package com.fitmeet.daily.ingestion;

import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import com.fitmeet.briefing.retrieval.opensearch.QueryEmbedding;

public record NewsIndexContract(String model,int dimensions,String chunkVersion) {
    public NewsIndexContract {
        if(model==null||!model.matches("[a-zA-Z0-9._/-]{1,100}")||dimensions<2||dimensions>2048||!"overlap-1200-120-v1".equals(chunkVersion))
            throw new IllegalArgumentException("Invalid news embedding contract");
    }
    public static NewsIndexContract of(QueryEmbedding embedding){return new NewsIndexContract(embedding.model(),embedding.dimensions(),"overlap-1200-120-v1");}
    public String hash(){return EligibleEvidenceStore.sha256("news-mapping-v1|"+model+"|"+dimensions+"|"+chunkVersion);}
    public String index(){return "sg-news-v1-"+hash().substring(0,24);}
}
