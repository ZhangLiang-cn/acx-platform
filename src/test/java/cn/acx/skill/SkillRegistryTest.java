package cn.acx.skill;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SkillRegistryTest {
    @Test void relevantSkillScoresHigher(){
        var s=new SkillRegistry.Skill("coding","代码","Java 测试 调试","检查边界条件",true);
        assertTrue(SkillRegistry.score(s,"请使用 Java 编写代码并测试")>0);
        assertEquals(0,SkillRegistry.score(s,"翻译一段诗歌"));
    }
    @Test void emptyOrOversizedFieldsRejected(){
        assertFalse(SkillRegistry.valid("",10));
        assertFalse(SkillRegistry.valid("123",2));
        assertTrue(SkillRegistry.valid("123",3));
    }
}
