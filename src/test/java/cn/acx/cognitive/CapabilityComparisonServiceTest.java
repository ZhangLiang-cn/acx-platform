package cn.acx.cognitive;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
class CapabilityComparisonServiceTest {
 @Test void confirmationAndBoundedBudgetAreRequired(){
  assertThrows(ResponseStatusException.class,()->CapabilityComparisonService.validate(new CapabilityComparisonService.Request("local","题目",256,null,false)));
  assertThrows(ResponseStatusException.class,()->CapabilityComparisonService.validate(new CapabilityComparisonService.Request("local","题目",1025,null,true)));
  assertDoesNotThrow(()->CapabilityComparisonService.validate(new CapabilityComparisonService.Request("local","题目",256,"答案",true)));
 }
 @Test void reflectiveComparisonSharesTheTotalOutputCapAndBoundsCalls(){
  assertEquals(256,CapabilityComparisonService.enhancedCap(512,true));
  assertEquals(512,CapabilityComparisonService.enhancedCap(512,false));
  assertTrue(CapabilityComparisonService.enhancedCap(513,true)*2<=513);
  assertEquals(4,CapabilityComparisonService.maxCalls(true,true));
  assertEquals(2,CapabilityComparisonService.maxCalls(false,false));
  assertThrows(ResponseStatusException.class,()->CapabilityComparisonService.validate(new CapabilityComparisonService.Request("local","题目",32,null,true,true,null)));
  assertThrows(ResponseStatusException.class,()->CapabilityComparisonService.validate(new CapabilityComparisonService.Request("local","题目",256,null,true,true,"local")));
 }
 @Test void truncatedEmptyAndOverBudgetOutputCannotBeScored(){
  assertTrue(CapabilityComparisonService.complete("答案","stop",12L,32));
  assertFalse(CapabilityComparisonService.complete("答案","length",12L,32));
  assertFalse(CapabilityComparisonService.complete("","stop",0L,32));
  assertFalse(CapabilityComparisonService.complete("答案","stop",33L,32));
 }
}
