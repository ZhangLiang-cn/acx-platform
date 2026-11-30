package cn.acx.cognitive;

import java.util.List;
import cn.acx.model.ModelGateway;
import cn.acx.model.ModelHealthService;
import cn.acx.skill.SkillRegistry;
import cn.acx.context.ContextStore;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeterministicRoutingTest {
    @Test void arithmeticNeedsNoConfiguredModel(){
        var gateway=mock(ModelGateway.class);
        var skills=mock(SkillRegistry.class);
        var context=mock(ContextStore.class);
        var health=mock(ModelHealthService.class);
        var service=new CognitiveService(gateway,skills,context,health);
        var result=service.run(new CognitiveService.Request("acx-auto","0.1+0.2",List.of(),false,false,false,1024,false,"LOCAL_FIRST"));
        assertEquals("0.3",result.content());
        assertEquals(0,result.calls());
        assertEquals(0L,result.tokens());
        assertEquals(0L,result.promptTokens());
        assertEquals(0L,result.completionTokens());
        assertEquals("DETERMINISTIC",result.outputBudgetStrategy());
        assertEquals("decimal-calculator",result.selectedModel());
        verifyNoInteractions(gateway,skills,context,health);
    }
}
