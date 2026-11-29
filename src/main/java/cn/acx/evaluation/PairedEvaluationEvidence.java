package cn.acx.evaluation;

import java.util.Collection;
import java.util.Map;
import cn.acx.evaluation.ModelEvaluationEvidence.Sample;

/** Same-run paired descriptive statistics, with explicit missing-usage and equal-dispatch subsets. */
final class PairedEvaluationEvidence {
    private PairedEvaluationEvidence(){}
    record Summary(int runs,int validPairs,int excluded,int bothPassed,int enhancedOnly,int controlOnly,int neither,
                   Double accuracyDelta,int equalCallPairs,Double equalCallAccuracyDelta,int knownTokenPairs,
                   Double enhancedMeanTokens,Double controlMeanTokens,Double enhancedTokensPerSuccess,
                   Double controlTokensPerSuccess,Double meanCallDelta){}
    static Summary summarize(Collection<Map<String,Sample>> runs){
        int valid=0,both=0,enhancedOnly=0,controlOnly=0,neither=0,equal=0,equalNet=0,known=0,enhancedSuccess=0,controlSuccess=0,callDelta=0;
        double enhancedTokens=0,controlTokens=0;
        for(var run:runs){
            var a=run.get("ACX");var b=run.get("RETRY_CONTROL");
            if(!ModelEvaluationEvidence.valid(a)||!ModelEvaluationEvidence.valid(b)||b.calls()!=2)continue;
            valid++;
            int net=(a.passed()?1:0)-(b.passed()?1:0);
            if(a.passed()&&b.passed())both++;
            else if(a.passed())enhancedOnly++;
            else if(b.passed())controlOnly++;
            else neither++;
            callDelta+=a.calls()-b.calls();
            if(a.calls()==b.calls()){equal++;equalNet+=net;}
            if(a.tokens()!=null&&a.tokens()>=0&&b.tokens()!=null&&b.tokens()>=0){
                known++;enhancedTokens+=a.tokens();controlTokens+=b.tokens();
                if(a.passed())enhancedSuccess++;if(b.passed())controlSuccess++;
            }
        }
        return new Summary(runs.size(),valid,runs.size()-valid,both,enhancedOnly,controlOnly,neither,
            valid==0?null:(double)(enhancedOnly-controlOnly)/valid,equal,equal==0?null:(double)equalNet/equal,
            known,known==0?null:enhancedTokens/known,known==0?null:controlTokens/known,
            enhancedSuccess==0?null:enhancedTokens/enhancedSuccess,controlSuccess==0?null:controlTokens/controlSuccess,
            valid==0?null:(double)callDelta/valid);
    }
}
