package cn.acx.api;
import cn.acx.cognitive.CognitiveService;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class CognitiveControllerTest {
 @Test void skillsControllerDoesNotRegisterDuplicateChatMapping(){
  var routes=java.util.Arrays.stream(SkillController.class.getDeclaredMethods())
   .map(m->m.getAnnotation(org.springframework.web.bind.annotation.PostMapping.class))
   .filter(java.util.Objects::nonNull)
   .flatMap(m->java.util.Arrays.stream(m.value())).toList();
  assertFalse(routes.contains("/acx/chat"));
  assertEquals("/api/v1/acx",CognitiveController.class.getAnnotation(org.springframework.web.bind.annotation.RequestMapping.class).value()[0]);
  assertTrue(java.util.Arrays.stream(CognitiveController.class.getDeclaredMethods())
   .map(m->m.getAnnotation(org.springframework.web.bind.annotation.PostMapping.class))
   .filter(java.util.Objects::nonNull).flatMap(m->java.util.Arrays.stream(m.value())).anyMatch("/chat"::equals));
 }
 @Test void enhancedChatEndpointDelegatesToTheRealCognitiveEngine(){
  var service=mock(CognitiveService.class);var controller=new CognitiveController(service);
  var request=new CognitiveService.Request("local","你好",List.of(),false,false,false,512);
  var response=new CognitiveService.Response("你好",2L,15,1,List.of(),List.of("输入校验","模型调用"),List.of(),2,"local","DISABLED",24000,"stop");
  when(service.run(request)).thenReturn(response);
  assertSame(response,controller.chat(request));verify(service).run(request);
 }
}
