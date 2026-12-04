package com.fitmeet.briefing.insight;

import java.util.*;

/** Fixed qrels are supplied by a reviewer; these metrics do not infer correctness from retrieval similarity. */
public final class RetrievalMetrics {
    public record Scores(double recall,double ndcg,double mrr){}
    public static Scores score(List<Long> ranking,Map<Long,Integer> relevance,int k) {
        if(k<1||k>8||relevance.isEmpty()||relevance.values().stream().anyMatch(v->v<0||v>3)||relevance.values().stream().noneMatch(v->v>0)
            ||new HashSet<>(ranking).size()!=ranking.size()) throw new IllegalArgumentException("Invalid retrieval evaluation case");
        double hit=0,dcg=0,mrr=0;int total=(int)relevance.values().stream().filter(v->v>0).count();
        for(int i=0;i<Math.min(k,ranking.size());i++) {
            int grade=relevance.getOrDefault(ranking.get(i),0);
            if(grade>0){hit++;if(mrr==0)mrr=1.0/(i+1);}
            dcg+=(Math.pow(2,grade)-1)/(Math.log(i+2)/Math.log(2));
        }
        var ideal=relevance.values().stream().sorted(Comparator.reverseOrder()).limit(k).toList();double idcg=0;
        for(int i=0;i<ideal.size();i++) idcg+=(Math.pow(2,ideal.get(i))-1)/(Math.log(i+2)/Math.log(2));
        return new Scores(hit/total,dcg/idcg,mrr);
    }
}
