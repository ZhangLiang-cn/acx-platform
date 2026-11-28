package cn.acx.cognitive;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TaskComplexityTest {
    @Test void plainTaskIsLow(){
        var a=TaskComplexity.assess("你好",0,0,false);
        assertEquals("LOW",a.level());assertEquals(0,a.score());
    }
    @Test void lengthBoundariesUseCodePoints(){
        assertEquals(0,TaskComplexity.assess("😀".repeat(400),0,0,false).score());
        assertEquals(1,TaskComplexity.assess("😀".repeat(401),0,0,false).score());
        assertEquals(1,TaskComplexity.assess("字".repeat(2000),0,0,false).score());
        assertEquals(3,TaskComplexity.assess("字".repeat(2001),0,0,false).score());
    }
    @Test void combinedSignalsAreExplainable(){
        var a=TaskComplexity.assess("比较数据库架构并核验来源",2,1,true);
        assertEquals("HIGH",a.level());assertEquals(9,a.score());
        assertEquals(6,a.reasons().size());assertEquals("RULES_V1",a.method());
    }
    @Test void repeatedKeywordDoesNotInflateScore(){
        var a=TaskComplexity.assess("算法算法算法",0,0,false);
        assertEquals("MEDIUM",a.level());assertEquals(2,a.score());
    }
    @Test void embeddedEnglishWordsDoNotInflateBudget(){
        assertEquals(0,TaskComplexity.assess("waterproof, uncompared, auditor",0,0,false).score());
        assertEquals(2,TaskComplexity.assess("debugging the issue",0,0,false).score());
        assertEquals(2,TaskComplexity.assess("compare the options",0,0,false).score());
        assertEquals(2,TaskComplexity.assess("multi-step task",0,0,false).score());
    }
}
