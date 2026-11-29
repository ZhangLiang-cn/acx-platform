package cn.acx.context;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MemoryReviewServiceTest {
    private MemoryReviewService.Candidate row(String title,String body){return new MemoryReviewService.Candidate(UUID.randomUUID(),title,"fixture",body,2);}
    @Test void reviewPrioritizesExactThenNormalizedAndTitleMatches(){
        var exact=row("other","Preferred editor VS Code");
        var normalized=row("other","preferred  editor VS code");
        var title=row("Editor","Use IntelliJ instead");
        var unrelated=row("Other","Coffee");
        var report=MemoryReviewService.compare(new MemoryReviewService.Request("editor","Preferred editor VS Code",null),List.of(title,unrelated,normalized,exact));
        assertEquals(List.of("EXACT_BODY","NORMALIZED_BODY","SAME_TITLE"),report.matches().stream().map(MemoryReviewService.Match::reason).toList());
        assertEquals(4,report.reviewed());
        assertEquals(3,report.matching());
        assertFalse(report.truncated());
    }
    @Test void lexicalOverlapIsAdvisoryAndExcludedRevisionDoesNotMatchItself(){
        var row=row("different","preferred editor vscode java");
        var self=row("editor","preferred editor vscode python");
        var report=MemoryReviewService.compare(new MemoryReviewService.Request("editor",self.content(),self.id()),List.of(self,row));
        assertEquals(1,report.reviewed());assertEquals(1,report.matches().size());
        assertEquals("LEXICAL_OVERLAP",report.matches().getFirst().reason());
        assertEquals(0.6,report.matches().getFirst().overlap(),1e-9);
    }
    @Test void resultLimitAndUnicodeExcerptAreBounded(){
        var rows=new ArrayList<MemoryReviewService.Candidate>();
        for(int i=0;i<12;i++)rows.add(row("same","😀".repeat(321)));
        var report=MemoryReviewService.compare(new MemoryReviewService.Request("same","different",null),rows);
        assertTrue(report.truncated());assertEquals(12,report.matching());assertEquals(10,report.matches().size());
        var excerpt=report.matches().getFirst().excerpt();
        assertEquals(321,excerpt.codePointCount(0,excerpt.length()));
    }
}
