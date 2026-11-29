package cn.acx.evaluation;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class BudgetBatchEvidenceTest {
    private BudgetBatchEvidence.Report sample(String split,int n,boolean regress,boolean missing,long candidate){
        var id=UUID.randomUUID();var policy=UUID.randomUUID();
        var rows=new ArrayList<BudgetBatchEvidence.Row>();
        for(int i=0;i<n;i++)rows.add(new BudgetBatchEvidence.Row(id,policy,"m","fp",split,0,"COMPLETED",true,true,!regress||i!=0,100L,missing&&i==0?null:candidate,20L,10L));
        return BudgetBatchEvidence.aggregate(rows);
    }
    @Test void holdoutRequiresFullCoverageNoRegressionAndMeasuredSavings(){
        assertTrue(sample("HOLDOUT",10,false,false,90).holdoutReady());
        assertFalse(sample("DEV",10,false,false,90).holdoutReady());
        assertFalse(sample("HOLDOUT",9,false,false,90).holdoutReady());
        assertFalse(sample("HOLDOUT",10,true,false,90).holdoutReady());
        assertFalse(sample("HOLDOUT",10,false,true,90).holdoutReady());
        assertFalse(sample("HOLDOUT",10,false,false,99).holdoutReady());
    }
    @Test void diagnosesFailuresAndUsesExactIntegerSavingsBoundary(){
        var rejected=sample("HOLDOUT",10,true,true,90);
        var checks=rejected.diagnostics().checks();
        assertFalse(checks.stream().filter(c->c.code().equals("KNOWN_USAGE")).findFirst().orElseThrow().passed());
        assertFalse(checks.stream().filter(c->c.code().equals("NO_REGRESSION")).findFirst().orElseThrow().passed());
        assertNull(rejected.diagnostics().tokenSavingsPercent());
        assertEquals(1,rejected.diagnostics().regressions());
        var rows=new ArrayList<BudgetBatchEvidence.Row>();
        UUID id=UUID.randomUUID(),policy=UUID.randomUUID();
        long baseline=9_000_000_000_000_000_000L,candidate=8_550_000_000_000_000_001L;
        for(int i=0;i<10;i++)rows.add(new BudgetBatchEvidence.Row(id,policy,"m","fp","HOLDOUT",0,"COMPLETED",true,true,true,baseline,candidate,20L,10L));
        assertFalse(BudgetBatchEvidence.aggregate(rows).holdoutReady(),"One token above exact 95% cap must fail even when double rounds it away");
        assertTrue(sample("HOLDOUT",10,false,false,95).holdoutReady());
        assertEquals(5.0,sample("HOLDOUT",10,false,false,95).diagnostics().tokenSavingsPercent());
    }
    @Test void unitSuccessCostIncludesWrongAnswersAndRequiresCompleteUsage(){
        var rows=new ArrayList<BudgetBatchEvidence.Row>();
        UUID id=UUID.randomUUID(),policy=UUID.randomUUID();
        rows.add(new BudgetBatchEvidence.Row(id,policy,"m","fp","DEV",0,"COMPLETED",true,true,true,100L,80L,20L,10L));
        rows.add(new BudgetBatchEvidence.Row(id,policy,"m","fp","DEV",0,"COMPLETED",true,false,true,100L,80L,-1L,10L));
        var e=BudgetBatchEvidence.aggregate(rows).diagnostics().efficiency();
        assertEquals(200.0,e.baselineTokensPerSuccess());
        assertEquals(80.0,e.candidateTokensPerSuccess());
        assertEquals(60.0,e.unitSuccessSavingsPercent(),0.00001);
        assertEquals(1,e.latencyPairs());
        rows.set(1,new BudgetBatchEvidence.Row(id,policy,"m","fp","DEV",0,"COMPLETED",true,false,true,null,80L,20L,10L));
        assertNull(BudgetBatchEvidence.aggregate(rows).diagnostics().efficiency().baselineTokensPerSuccess());
        assertNull(BudgetBatchEvidence.aggregate(rows).diagnostics().efficiency().candidateTokensPerSuccess());
        assertNull(BudgetBatchEvidence.aggregate(rows).diagnostics().efficiency().unitSuccessSavingsPercent());
        rows.set(0,new BudgetBatchEvidence.Row(id,policy,"m","fp","DEV",0,"COMPLETED",true,false,true,100L,80L,20L,10L));
        rows.set(1,new BudgetBatchEvidence.Row(id,policy,"m","fp","DEV",0,"COMPLETED",true,false,true,100L,80L,20L,10L));
        e=BudgetBatchEvidence.aggregate(rows).diagnostics().efficiency();
        assertNull(e.baselineTokensPerSuccess());assertEquals(80.0,e.candidateTokensPerSuccess());assertNull(e.unitSuccessSavingsPercent());
    }
    @Test void exposesBoundedPairedDiagnosticsWithoutInventingMissingMeasurements(){
        UUID id=UUID.randomUUID(),policy=UUID.randomUUID();
        var rows=List.of(
            new BudgetBatchEvidence.Row(id,policy,"m","fp","DEV",0,"RUNNING",true,true,false,Long.MAX_VALUE,0L,20L,10L),
            new BudgetBatchEvidence.Row(id,policy,"m","fp","DEV",0,"RUNNING",true,false,true,null,10L,-1L,20L),
            new BudgetBatchEvidence.Row(id,policy,"m","fp","DEV",0,"RUNNING",false,true,true,4L,5L,6L,7L));
        var report=BudgetBatchEvidence.aggregate(rows);
        assertNull(report.diagnostics().tokenSavingsPercent());
        assertNull(report.diagnostics().exactPairedP());
        var pairs=report.diagnostics().pairs();
        assertEquals("REGRESSION",pairs.get(0).outcome());
        assertEquals(Long.toString(Long.MAX_VALUE),pairs.get(0).baselineTokens());
        assertEquals("-9223372036854775807",pairs.get(0).tokenDelta());
        assertEquals("IMPROVEMENT",pairs.get(1).outcome());
        assertNull(pairs.get(1).baselineTokens());assertNull(pairs.get(1).candidateTokens());
        assertNull(pairs.get(1).baselineLatencyMs());assertNull(pairs.get(1).candidateLatencyMs());
        assertEquals("UNVERIFIED",pairs.get(2).outcome());assertNull(pairs.get(2).tokenDelta());
        assertEquals(3,pairs.get(2).ordinal());
        assertEquals(10,BudgetBatchEvidence.pairDiagnostics(Collections.nCopies(15,rows.getFirst())).size());
        var unfinished=BudgetBatchEvidence.aggregate(List.of(rows.getFirst()));
        assertEquals(1,unfinished.knownTokens());assertNull(unfinished.diagnostics().tokenSavingsPercent());
    }
    @Test void pairedTestIsExactAndTwoSided(){
        assertEquals(1.0,BudgetBatchEvidence.exactPairedP(0,0));
        assertEquals(1.0,BudgetBatchEvidence.exactPairedP(2,2));
        assertEquals(0.001953125,BudgetBatchEvidence.exactPairedP(10,0));
        assertEquals(BudgetBatchEvidence.exactPairedP(1,7),BudgetBatchEvidence.exactPairedP(7,1));
    }
    private BudgetBatchEvidence.Report repeat(UUID policy,long candidate,boolean missing){
        var rows=new ArrayList<BudgetBatchEvidence.Row>();var batch=UUID.randomUUID();
        for(int i=0;i<10;i++)rows.add(new BudgetBatchEvidence.Row(batch,policy,"m","fp","DEV",0,"COMPLETED",true,true,true,100L,missing&&i==0?null:candidate,20L,10L));
        return BudgetBatchEvidence.aggregate(rows);
    }
    @Test void repeatRankingUsesWorstRunAndRejectsIncompleteOrTruncatedEvidence(){
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),d=UUID.randomUUID();
        var all=List.of(repeat(a,40,false),repeat(a,90,false),repeat(b,60,false),repeat(b,60,false),
            repeat(c,20,false),repeat(c,20,true),repeat(d,10,false));
        var summaries=BudgetBatchEvidence.repeatSummaries(all,false);
        var front=BudgetBatchEvidence.repeatFront(summaries);
        assertEquals(1,front.size());assertEquals(b,front.getFirst().policyId());
        assertEquals(90.0,summaries.getFirst().worstMeanTokens());
        assertFalse(summaries.get(2).comparable());assertEquals(1,summaries.get(2).eligibleBatches());
        assertFalse(summaries.get(3).comparable());
        assertTrue(BudgetBatchEvidence.repeatFront(BudgetBatchEvidence.repeatSummaries(all,true)).isEmpty());
    }
    @Test void exclusionCountsAreMutuallyExclusiveAndConservative(){
        var policy=UUID.randomUUID();
        var good=repeat(policy,80,false);
        var missing=repeat(policy,80,true);
        var failed=new ArrayList<BudgetBatchEvidence.Row>();
        UUID batch=UUID.randomUUID();
        for(int i=0;i<10;i++)failed.add(new BudgetBatchEvidence.Row(batch,policy,"m","fp","DEV",0,"COMPLETED",true,false,false,100L,80L,20L,10L));
        var noSuccess=BudgetBatchEvidence.aggregate(failed);
        var unfinished=BudgetBatchEvidence.aggregate(List.of(new BudgetBatchEvidence.Row(UUID.randomUUID(),policy,"m","fp","DEV",0,"RUNNING",false,false,false,null,null,null,null)));
        var s=BudgetBatchEvidence.repeatSummaries(List.of(good,missing,noSuccess,unfinished),false).getFirst();
        assertEquals(4,s.batches());assertEquals(1,s.eligibleBatches());assertFalse(s.comparable());
        assertEquals(new BudgetBatchEvidence.Exclusions(1,1,0,1,0),s.exclusions());
        assertTrue(BudgetBatchEvidence.repeatFront(List.of(s)).isEmpty());
        assertEquals(BudgetBatchEvidence.Exclusion.REGRESSION,BudgetBatchEvidence.exclusion(sample("DEV",10,true,false,80)));
    }
    @Test void paretoDropsStrictlyDominatedCandidate(){
        var a=sample("DEV",10,false,false,80);
        var b=sample("DEV",10,false,false,90);
        assertEquals(List.of(a),BudgetBatchEvidence.front(List.of(a,b)));
    }
}
