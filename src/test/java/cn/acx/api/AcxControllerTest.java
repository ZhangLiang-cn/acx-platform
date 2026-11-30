package cn.acx.api;
import cn.acx.cognitive.ConversationHistory;
import cn.acx.evaluation.EvaluationService;
import cn.acx.model.ModelGateway;
import cn.acx.model.ModelHealthService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class AcxControllerTest {
 @Test void directChatForwardsValidatedConversationTurns(){
  var gateway=mock(ModelGateway.class);
  when(gateway.generate(eq("local"),anyList(),eq(256))).thenReturn(new ModelGateway.Answer("继续",4L,2L,2L,"stop",1));
  var controller=new AcxController(gateway,mock(EvaluationService.class),mock(ModelHealthService.class));
  var history=List.of(new ConversationHistory.Turn("user","第一问"),new ConversationHistory.Turn("assistant","第一答"));
  var answer=(ModelGateway.Answer)controller.chat(new AcxController.Chat("local","第二问",256,false,history));
  assertEquals("继续",answer.content());
  verify(gateway).generate(eq("local"),argThat(messages->messages.size()==3&&messages.get(0).get("content").equals("第一问")&&messages.get(1).get("content").equals("第一答")&&messages.get(2).get("content").equals("第二问")),eq(256));
 }
 @Test void directCacheRejectsMultiTurnWithoutCallingProvider(){
  var gateway=mock(ModelGateway.class);var controller=new AcxController(gateway,mock(EvaluationService.class),mock(ModelHealthService.class));
  var history=List.of(new ConversationHistory.Turn("user","第一问"),new ConversationHistory.Turn("assistant","第一答"));
  assertThrows(ResponseStatusException.class,()->controller.chat(new AcxController.Chat("local","第二问",256,true,history)));
  verifyNoInteractions(gateway);
 }
}
