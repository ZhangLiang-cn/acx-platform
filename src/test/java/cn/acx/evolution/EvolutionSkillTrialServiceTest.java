package cn.acx.evolution;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EvolutionSkillTrialServiceTest {
 @Test void promotionRequiresAllPairsValidAndNoRegression(){
  assertTrue(EvolutionSkillTrialService.eligible(3,1,0,0));
  assertFalse(EvolutionSkillTrialService.eligible(2,1,0,0));
  assertFalse(EvolutionSkillTrialService.eligible(3,2,1,0));
  assertFalse(EvolutionSkillTrialService.eligible(3,1,0,1));
  assertFalse(EvolutionSkillTrialService.eligible(3,0,0,0));
 }
 @Test void unknownAndOverflowUsageRemainUnknown(){
  assertNull(EvolutionSkillTrialService.sum(null,2L));
  assertNull(EvolutionSkillTrialService.sum(Long.MAX_VALUE,1L));
  assertEquals(5L,EvolutionSkillTrialService.sum(2L,3L));
 }
}
