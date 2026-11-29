package cn.acx.task;
import cn.acx.model.ModelGateway;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.web.server.ResponseStatusException;

class TaskPlanTest {
    @Test void persistedGraphMustBeCompleteBeforeDispatch(){
        var steps=TaskPlan.parse("1|-|分析\n2|-|设计\n3|1,2|综合");
        assertEquals(steps,TaskPlan.validateGraph(steps));
        assertThrows(IllegalArgumentException.class,()->TaskPlan.validateGraph(java.util.List.of(steps.getFirst(),steps.getLast())));
        assertThrows(IllegalArgumentException.class,()->TaskPlan.validateGraph(java.util.List.of(steps.getFirst(),new TaskPlan.Step(2,java.util.List.of(),"无依赖"))));
        assertThrows(IllegalArgumentException.class,()->TaskPlan.validateGraph(java.util.List.of(steps.getFirst(),new TaskPlan.Step(2,java.util.List.of(1),"bad"+(char)0))));
    }
    @Test void acceptsBoundedDag(){
        var steps=TaskPlan.parse("1|-|分析\n2|-|设计\n3|1,2|综合");
        assertEquals(3,steps.size());
        assertEquals(java.util.List.of(1,2),steps.getLast().dependencies());
    }
    @Test void rejectsCyclesAndDisconnectedNodes(){
        assertThrows(ResponseStatusException.class,()->TaskPlan.parse("1|2|a\n2|1|b"));
        assertThrows(ResponseStatusException.class,()->TaskPlan.parse("1|-|a\n2|-|b"));
        assertThrows(ResponseStatusException.class,()->TaskPlan.parse("1|-|a\n2|1,1|b"));
        assertThrows(ResponseStatusException.class,()->TaskPlan.parse("1|-|a\n2|1|b\n3|2|c\n4|3|d\n5|4|e"));
    }
    @Test void independentVerificationRejectsWrongAnswerAndTruncatedOutput(){
        assertNull(TaskService.validateOutput(new ModelGateway.Answer("42",10L,8L,2L,"stop",1),"42"));
        assertNotNull(TaskService.validateOutput(new ModelGateway.Answer("43",10L,8L,2L,"stop",1),"42"));
        assertNotNull(TaskService.validateOutput(new ModelGateway.Answer("42",10L,8L,2L,"length",1),"42"));
        assertNotNull(TaskService.validateOutput(new ModelGateway.Answer("",null,null,null,"stop",1),null));
    }
    @Test void taskNodesRejectInvisibleAndMalformedOutput(){
        for(String value:new String[]{"\u200B\uFEFF","text"+(char)0,"text"+(char)0xD800})
            assertNotNull(TaskService.validateOutput(new ModelGateway.Answer(value,10L,8L,2L,"stop",1),null));
        assertNull(TaskService.validateOutput(new ModelGateway.Answer("中文😀\t\n",10L,8L,2L,"stop",1),null));
    }

    @Test void rejectsMalformedAndInvisiblePlanInstructions(){
        for(String value:new String[]{"\u200B\uFEFF","text"+(char)0,"text"+(char)0xD800})
            assertThrows(ResponseStatusException.class,()->TaskPlan.parse("1|-|"+value+"\n2|1|综合"));
        assertEquals(2,TaskPlan.parse("1|-|分析😀\n2|1|综合").size());
    }
    @Test void persistedDependenciesMustBeCanonical(){
        assertEquals(java.util.List.of(),TaskPlan.dependencies(""));
        assertEquals(java.util.List.of(1,2),TaskPlan.dependencies("1,2"));
        for(String malformed:new String[]{"1,","1,,2",",1","01","+1","1, 2","5","-1"," "})
            assertThrows(IllegalArgumentException.class,()->TaskPlan.dependencies(malformed));
        assertThrows(IllegalArgumentException.class,()->TaskPlan.dependencies(null));
    }
}
