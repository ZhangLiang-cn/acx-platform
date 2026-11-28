package cn.acx.api;

import cn.acx.cognitive.CognitiveService;
import cn.acx.skill.SkillRegistry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SkillControllerTest {
    @Test void previewReusesSelectionWithoutInvokingCognitiveEngine(){
        var skills=mock(SkillRegistry.class);
        var cognitive=mock(CognitiveService.class);
        var controller=new SkillController(skills,cognitive);
        when(skills.select("question",List.of())).thenReturn(List.of(
            new SkillRegistry.Skill("test","Name","Description","private instructions",true)));
        assertEquals(Map.of("selection","AUTO","matches",List.of(
            Map.of("id","test","name","Name","description","Description"))),
            controller.preview(new SkillController.Preview("question",List.of())));
        verify(skills).select("question",List.of());
        verifyNoInteractions(cognitive);
    }
    @Test void explicitSelectionAndEmptyMatchesAreRepresented(){
        var skills=mock(SkillRegistry.class);
        var cognitive=mock(CognitiveService.class);
        when(skills.select("question",List.of("test"))).thenReturn(List.of(
            new SkillRegistry.Skill("test","Name","Description","instructions",true)));
        when(skills.select("other",null)).thenReturn(List.of());
        var controller=new SkillController(skills,cognitive);
        assertEquals("MANUAL",((Map<?,?>)controller.preview(new SkillController.Preview("question",List.of("test")))).get("selection"));
        assertEquals(Map.of("selection","AUTO","matches",List.of()),controller.preview(new SkillController.Preview("other",null)));
        verifyNoInteractions(cognitive);
    }
    @Test void invalidPromptStopsBeforeSelection(){
        var skills=mock(SkillRegistry.class);
        var cognitive=mock(CognitiveService.class);
        var controller=new SkillController(skills,cognitive);
        assertThrows(ResponseStatusException.class,()->controller.preview(new SkillController.Preview(" ",List.of())));
        assertThrows(ResponseStatusException.class,()->controller.preview(new SkillController.Preview("a".repeat(16001),List.of())));
        verifyNoInteractions(skills,cognitive);
    }
}
