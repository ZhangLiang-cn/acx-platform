package cn.acx.context;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class AdaptiveRetrievalTest {
    @Test void missingPrerequisitesAlwaysStayLocal(){
        for(int mask=0;mask<7;mask++){
            var d=AdaptiveRetrieval.select("请综合分析企业采购流程的主要风险",(mask&1)!=0,(mask&2)!=0,(mask&4)!=0);
            assertEquals("LOCAL",d.strategy());assertFalse(d.embeddingRequired());assertFalse(d.reason().isBlank());
        }
    }
    @Test void selectsStrategiesWithConsent(){
        assertEquals("LOCAL",AdaptiveRetrieval.select("acx-model",true,true,true).strategy());
        assertEquals("LOCAL",AdaptiveRetrieval.select("采购",true,true,true).strategy());
        assertEquals("HYBRID",AdaptiveRetrieval.select("What is the procedure for procurement?",true,true,true).strategy());
        assertEquals("HYBRID_RERANK",AdaptiveRetrieval.select("请综合分析企业采购流程的主要风险",true,true,true).strategy());
        assertTrue(AdaptiveRetrieval.select("Compare procurement approaches",true,true,true).embeddingRequired());
    }
    @Test void comparativeIntentOverridesShortIdentifier(){
        assertEquals("HYBRID_RERANK",AdaptiveRetrieval.select("对比 acx-model",true,true,true).strategy());
        assertEquals("HYBRID_RERANK",AdaptiveRetrieval.select("Compare acx-model",true,true,true).strategy());
        assertEquals("HYBRID",AdaptiveRetrieval.select("Find the uncompared records",true,true,true).strategy());
        assertEquals("LOCAL",AdaptiveRetrieval.select("对比 acx-model",true,true,false).strategy());
    }
    @Test void rejectsBlankInput(){
        assertThrows(IllegalArgumentException.class,()->AdaptiveRetrieval.select(" ",true,true,true));
        assertThrows(IllegalArgumentException.class,()->AdaptiveRetrieval.select(null,true,true,true));
    }
}
