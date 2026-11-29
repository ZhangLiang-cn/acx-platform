package cn.acx.cognitive;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class OutputVerificationTest {
    @Test void validOutputPasses(){
        var report=OutputVerification.inspect("Answer [S1]","stop",1,0,1);
        assertEquals("PASSED",report.status());
        assertTrue(report.findings().isEmpty());
    }
    @Test void missingCitationRequiresReview(){
        var report=OutputVerification.inspect("Answer","stop",0,0,2);
        assertEquals("REVIEW",report.status());
        assertEquals("NO_REFERENCE_LABELS",report.findings().getFirst().code());
    }
    @Test void incompleteOrUnknownOutputFails(){
        for(String reason:new String[]{null,"length","ERROR"})
            assertEquals("FAILED",OutputVerification.inspect("Answer",reason,0,0,0).status());
        assertEquals("FAILED",OutputVerification.inspect(" ","stop",0,0,0).status());
        assertEquals("FAILED",OutputVerification.inspect("Answer [S9]","stop",0,1,0).status());
    }
    @Test void invisibleOnlyOutputsFailButVisibleMultilingualTextPasses(){
        for(String output:new String[]{"\u200B\uFEFF","\u00A0\u202F","\u0000\t\n","\u2060\u200D"})
            assertEquals("FAILED",OutputVerification.inspect(output,"stop",0,0,0).status());
        for(String output:new String[]{"中文","Hello \u200D world","👩‍💻","مرحبا"})
            assertEquals("PASSED",OutputVerification.inspect(output,"stop",0,0,0).status());
    }
    @Test void inconsistentMetadataFails(){
        for(int[] c:new int[][]{{-1,0,1},{0,-1,1},{0,0,-1},{2,0,1}}){
            var report=OutputVerification.inspect("Answer","stop",c[0],c[1],c[2]);
            assertEquals("FAILED",report.status());
            assertTrue(report.findings().stream().anyMatch(f->f.code().equals("INVALID_AUDIT")));
        }
    }
}
