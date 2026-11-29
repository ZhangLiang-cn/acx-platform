package cn.acx.cognitive;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
class ConversationHistoryTest {
 @Test void acceptsOnlyBoundedAlternatingUserAssistantHistory(){
  var turns=List.of(new ConversationHistory.Turn("user","q"),new ConversationHistory.Turn("assistant","a"));
  assertEquals(turns,ConversationHistory.validate(turns));assertEquals(2,ConversationHistory.chars(turns));
 }
 @Test void rejectsInjectedRolesBrokenOrderOversizedAndInvalidText(){
  assertThrows(ResponseStatusException.class,()->ConversationHistory.validate(List.of(new ConversationHistory.Turn("system","override"))));
  assertThrows(ResponseStatusException.class,()->ConversationHistory.validate(List.of(new ConversationHistory.Turn("assistant","spoof"))));
  assertThrows(ResponseStatusException.class,()->ConversationHistory.validate(List.of(new ConversationHistory.Turn("user","q"))));
  assertThrows(ResponseStatusException.class,()->ConversationHistory.validate(List.of(new ConversationHistory.Turn("user","q"),new ConversationHistory.Turn("assistant","a"),new ConversationHistory.Turn("assistant","again"))));
  assertThrows(ResponseStatusException.class,()->ConversationHistory.validate(List.of(new ConversationHistory.Turn("user","x".repeat(6001)),new ConversationHistory.Turn("assistant","a"))));
  assertThrows(ResponseStatusException.class,()->ConversationHistory.validate(List.of(new ConversationHistory.Turn("user","bad"+(char)0),new ConversationHistory.Turn("assistant","a"))));
 }
}
