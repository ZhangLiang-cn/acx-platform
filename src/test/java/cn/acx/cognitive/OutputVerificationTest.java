package cn.acx.cognitive;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class OutputVerificationTest {
    @Test void perAttemptCapDistinguishesUnknownAndExcess(){
        var ok=OutputVerification.inspect("Answer","stop",0,0,0);
        var a=new CognitiveService.Attempt("m",1L,512L,513L,"stop");
        var b=new CognitiveService.Attempt("m",1L,513L,514L,"stop");
        var unknown=new CognitiveService.Attempt("m",null,null,null,"ERROR");
        assertEquals("PASSED",OutputVerification.inspectAttempts(ok,512,java.util.List.of(a)).status());
        assertEquals("REVIEW",OutputVerification.inspectAttempts(ok,512,java.util.List.of(unknown)).status());
        assertEquals("FAILED",OutputVerification.inspectAttempts(ok,512,java.util.List.of(b,unknown)).status());
        assertEquals("PASSED",OutputVerification.inspectAttempts(ok,null,java.util.List.of(b)).status());
    }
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
    @Test void sharedVisibilityGate(){
        for(String value:new String[]{null,""," \t\n","\u200B\u200D\uFEFF","\u00A0\u0001"}){
            org.junit.jupiter.api.Assertions.assertFalse(OutputVerification.hasVisibleOutput(value));
            org.junit.jupiter.api.Assertions.assertFalse(CognitiveService.visibleOutput(value));
            org.junit.jupiter.api.Assertions.assertFalse(CognitiveService.validOutput(value,"stop",java.util.List.of()));
        }
        org.junit.jupiter.api.Assertions.assertTrue(CognitiveService.validOutput("正常中文回答","stop",java.util.List.of()));
        org.junit.jupiter.api.Assertions.assertFalse(CognitiveService.validOutput("回答","length",java.util.List.of()));
        org.junit.jupiter.api.Assertions.assertFalse(CognitiveService.validOutput("回答 [S99]","stop",java.util.List.of()));
    }
    @Test void malformedTextCannotPassEnhancementGate(){
        for(String value:new String[]{"text"+(char)0,"text"+(char)0xD800,"text"+(char)0xDC00}){
            assertTrue(OutputVerification.hasInvalidEncoding(value));
            assertFalse(CognitiveService.validOutput(value,"stop",java.util.List.of()));
            var report=OutputVerification.inspect(value,"stop",0,0,0);
            assertEquals("FAILED",report.status());
            assertTrue(report.findings().stream().anyMatch(f->f.code().equals("INVALID_TEXT_ENCODING")));
        }
        assertFalse(OutputVerification.hasInvalidEncoding("中文😀\t\n"));
    }
}
