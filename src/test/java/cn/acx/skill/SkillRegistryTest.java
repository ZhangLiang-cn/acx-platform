package cn.acx.skill;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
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
    @Test void editingDisablesSkillAndTrimsFields(){
        var jdbc=mock(JdbcTemplate.class);
        when(jdbc.update("UPDATE acx_skills SET name=?,description=?,instructions=?,enabled=false WHERE id=?","Name","keywords","instructions","custom-test")).thenReturn(1);
        var edited=new SkillRegistry(jdbc).edit("custom-test",new SkillRegistry.Edit(" Name "," keywords "," instructions "));
        assertFalse(edited.enabled());
        assertEquals("Name",edited.name());
        assertEquals("custom-test",edited.id());
        verify(jdbc).update("UPDATE acx_skills SET name=?,description=?,instructions=?,enabled=false WHERE id=?","Name","keywords","instructions","custom-test");
    }
    @Test void invalidEditNeverWrites(){
        var jdbc=mock(JdbcTemplate.class);
        var registry=new SkillRegistry(jdbc);
        var ex=assertThrows(ResponseStatusException.class,()->registry.edit("test",new SkillRegistry.Edit("","keywords","instructions")));
        assertEquals(HttpStatus.BAD_REQUEST,ex.getStatusCode());
        verifyNoInteractions(jdbc);
    }
    @Test void missingSkillCannotBeEdited(){
        var registry=new SkillRegistry(mock(JdbcTemplate.class));
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->registry.edit("missing",new SkillRegistry.Edit("name","keywords","instructions"))).getStatusCode());
    }
    @Test void deletionRequiresDisabledSkill(){
        var jdbc=mock(JdbcTemplate.class);
        var registry=new SkillRegistry(jdbc);
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->registry.remove("test")).getStatusCode());
        when(jdbc.update("DELETE FROM acx_skills WHERE id=? AND enabled=false","test")).thenReturn(1);
        assertDoesNotThrow(()->registry.remove("test"));
    }

    @Test void multilingualMatchingNormalizesFullWidthAndPunctuation(){
        var skill=new SkillRegistry.Skill("code-review","代码审查","Java：测试、调试","检查代码",true);
        assertTrue(SkillRegistry.score(skill,"请使用 ＪＡＶＡ 测试")>=2);
        assertTrue(SkillRegistry.score(skill,"CODE review")>=2);
        assertEquals(0,SkillRegistry.score(skill,null));
        assertEquals(0,SkillRegistry.score(skill,"  "));
    }
    @Test void installReturnsPersistedTrimmedFields(){
        var jdbc=mock(JdbcTemplate.class);
        when(jdbc.update("INSERT INTO acx_skills(id,name,description,instructions,enabled) VALUES (?,?,?,?,false) ON CONFLICT(id) DO NOTHING","custom-test","Name","keywords","instructions")).thenReturn(1);
        var skill=new SkillRegistry(jdbc).install(new SkillRegistry.Install("custom-test"," Name "," keywords "," instructions "));
        assertEquals("Name",skill.name());
        assertEquals("keywords",skill.description());
        assertEquals("instructions",skill.instructions());
        assertFalse(skill.enabled());
    }
}
