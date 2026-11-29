package cn.acx.api;
import cn.acx.cognitive.CognitiveService;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class CognitiveControllerTest {
 @Test void enhancedChatEndpointDelegatesToTheRealCognitiveEngine(){
  var service=mock(CognitiveService.class);var controller=new CognitiveController(service);
  var request=new CognitiveService.Request("local","你好",List.of(),false,false,false,512);
  var response=new CognitiveService.Response("你好",2L,15,1,List.of(),List.of("输入校验","模型调用"),List.of(),2,"local","DISABLED",24000,"stop");
  when(service.run(request)).thenReturn(response);
  assertSame(response,controller.chat(request));verify(service).run(request);
 }
}
