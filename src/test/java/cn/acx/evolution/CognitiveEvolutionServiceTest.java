package cn.acx.evolution;
import cn.acx.model.ModelGateway;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class CognitiveEvolutionServiceTest {
 @Test void directObservationStoresOnlyMetricsAndReturnsAnIdentifier(){
  var jdbc=mock(JdbcTemplate.class);var gateway=mock(ModelGateway.class);doReturn(1).when(jdbc).update(anyString(),any(Object[].class));
  var service=new CognitiveEvolutionService(jdbc,gateway);
  var id=service.observeDirect("local",new ModelGateway.Answer("hello",10L,4L,6L,"stop",25),1);
  assertNotNull(id);verify(jdbc).update(contains("INSERT INTO acx_cognitive_observations"),any(Object[].class));
 }
 @Test void invalidFeedbackCannotReachDatabase(){
  var jdbc=mock(JdbcTemplate.class);var service=new CognitiveEvolutionService(jdbc,mock(ModelGateway.class));
  assertThrows(ResponseStatusException.class,()->service.feedback(UUID.randomUUID(),new CognitiveEvolutionService.FeedbackRequest(null,"NONE","")));
  assertThrows(ResponseStatusException.class,()->service.feedback(UUID.randomUUID(),new CognitiveEvolutionService.FeedbackRequest("NEEDS_IMPROVEMENT","NONE","")));
  assertThrows(ResponseStatusException.class,()->service.feedback(UUID.randomUUID(),new CognitiveEvolutionService.FeedbackRequest("HELPFUL","REASONING","")));
  verifyNoInteractions(jdbc);
 }
 @Test void feedbackUsesSingleUpsertAndRequiresAnExistingObservation(){
  var jdbc=mock(JdbcTemplate.class);doReturn(1).when(jdbc).update(anyString(),any(Object[].class));
  var service=new CognitiveEvolutionService(jdbc,mock(ModelGateway.class));var id=UUID.randomUUID();
  assertTrue((Boolean)service.feedback(id,new CognitiveEvolutionService.FeedbackRequest("NEEDS_IMPROVEMENT","REASONING","推理步骤不完整")).get("saved"));
  verify(jdbc).update(contains("ON CONFLICT(observation_id) DO UPDATE"),any(Object[].class));
 }
 @Test void modelProposalUsesRedactedMetadataAndRequiresStrictBoundedJson(){
  var jdbc=mock(JdbcTemplate.class);var gateway=mock(ModelGateway.class);
  doReturn(List.of(Map.of("mode","ENHANCED","model_id","local","verification_status","FAILED","finding_codes","[\"OUTPUT_EMPTY\"]"))).when(jdbc).queryForList(anyString());
  when(gateway.modelName("local")).thenReturn("Local");
  String json="{\"title\":\"改进技能检索\",\"gapType\":\"SKILL\",\"diagnosis\":\"技能召回不足\",\"changeType\":\"SKILL\",\"proposedChange\":\"调整技能选择条件\",\"evaluationPlan\":\"固定模型和预算，在相同题集上对比成功率、成本与安全指标，失败则回滚\"}";
  when(gateway.generate(eq("local"),anyList(),eq(768))).thenReturn(new ModelGateway.Answer(json,120L,20L,100L,"stop",30));
  var id=UUID.randomUUID();doReturn(1).when(jdbc).update(anyString(),any(Object[].class));
  when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("id",id.toString(),"state","DRAFT"));
  var service=new CognitiveEvolutionService(jdbc,gateway);
  var result=service.propose(new CognitiveEvolutionService.ProposalRequest("local"));
  assertEquals("DRAFT",result.get("state"));
  org.mockito.ArgumentCaptor<List<Map<String,String>>> captured=org.mockito.ArgumentCaptor.forClass(List.class);
  verify(gateway).generate(eq("local"),captured.capture(),eq(768));
  assertFalse(captured.getValue().get(1).get("content").contains("原始用户问题"));
  verify(jdbc).update(contains("INSERT INTO acx_evolution_proposals"),any(Object[].class));
 }
 @Test void malformedCandidateIsNotPersisted(){
  var jdbc=mock(JdbcTemplate.class);var gateway=mock(ModelGateway.class);
  doReturn(List.of(Map.of("mode","DIRECT"))).when(jdbc).queryForList(anyString());
  when(gateway.modelName("local")).thenReturn("Local");
  when(gateway.generate(eq("local"),anyList(),eq(768))).thenReturn(new ModelGateway.Answer("{\"title\":\"bad\"} trailing",20L,10L,10L,"stop",5));
  var service=new CognitiveEvolutionService(jdbc,gateway);
  assertThrows(ResponseStatusException.class,()->service.propose(new CognitiveEvolutionService.ProposalRequest("local")));
  verify(jdbc,never()).update(startsWith("INSERT INTO acx_evolution_proposals"),any(Object[].class));
 }
 @Test void reviewRequiresExplicitConfirmationAndOptimisticRevision(){
  var jdbc=mock(JdbcTemplate.class);var service=new CognitiveEvolutionService(jdbc,mock(ModelGateway.class));var id=UUID.randomUUID();
  assertThrows(ResponseStatusException.class,()->service.review(id,new CognitiveEvolutionService.ReviewRequest("APPROVE",1,false,"")));
  doReturn(0).when(jdbc).update(anyString(),any(Object[].class));
  assertThrows(ResponseStatusException.class,()->service.review(id,new CognitiveEvolutionService.ReviewRequest("APPROVE",1,true,"reviewed")));
 }
}
