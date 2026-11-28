package cn.acx.context;

import java.util.Locale;

/** Deterministic, explainable retrieval policy. Never grants provider consent. */
public final class AdaptiveRetrieval {
    private AdaptiveRetrieval(){}
    public record Decision(String strategy,String reason,boolean embeddingRequired){}
    public static Decision select(String query,boolean embeddingConfigured,boolean scopedIndexAvailable,boolean embeddingConsent){
        if(query==null||query.isBlank())throw new IllegalArgumentException("Empty query");
        if(!embeddingConfigured)return new Decision("LOCAL","向量模型未配置",false);
        if(!scopedIndexAvailable)return new Decision("LOCAL","所选资料范围无有效向量索引",false);
        if(!embeddingConsent)return new Decision("LOCAL","未授权向量查询，使用本地检索",false);
        String q=query.strip().toLowerCase(Locale.ROOT);
        int length=q.codePointCount(0,q.length());
        boolean exact=q.contains("\"")||q.contains("“")||q.matches("(?s).*\\b[a-z]+[-_][a-z0-9_-]+\\b.*");
        boolean complex=length>=120||q.contains("比较")||q.contains("综合")||q.contains("分析")||
            q.contains("对比")||q.contains("权衡")||q.matches("(?s).*\\b(compare|comparison|synthesize|analyze|analyse|contrast)\\b.*");
        if(complex)return new Decision("HYBRID_RERANK","复杂查询采用混合检索与本地重排序",true);
        if(length<=24&&exact)return new Decision("LOCAL","短查询包含精确标识，优先本地匹配",false);
        if(length<=12)return new Decision("LOCAL","短查询优先低成本本地检索",false);
        return new Decision("HYBRID","普通语义查询采用混合检索",true);
    }
}
