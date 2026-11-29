package cn.acx.evolution;
import cn.acx.cognitive.CognitiveService;
import cn.acx.cognitive.OutputVerification;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
/** First-stage evolution loop: observe metadata, collect feedback, and propose reversible improvements. */
@Service
public class CognitiveEvolutionService {
 private static final Set<String> GAP_TYPES=Set.of("NONE","REASONING","KNOWLEDGE","SKILL","TOOL","MEMORY","PLANNING","VERIFICATION","ROUTING","OTHER");
 private static final Set<String> CHANGE_TYPES=Set.of("SKILL","KNOWLEDGE","MEMORY","WORKFLOW","ROUTING","VERIFICATION");
 private static final JsonMapper JSON=JsonMapper.builder().build();
 private final JdbcTemplate jdbc;private final ModelGateway gateway;
 public CognitiveEvolutionService(JdbcTemplate jdbc,ModelGateway gateway){this.jdbc=jdbc;this.gateway=gateway;}
 public UUID observeEnhanced(CognitiveService.Request request,CognitiveService.Response response){
  var report=response.verification();var codes=report.findings().stream().map(OutputVerification.Finding::code).distinct().toList();
  String complexity=response.complexity()==null?"UNKNOWN":response.complexity().level();
  return insert("ENHANCED",response.selectedModel(),complexity,report.status(),response.reviewStatus(),response.escalationStatus(),response.calls(),response.tokens(),response.latencyMs(),request.skillIds()==null?List.of():request.skillIds(),request.useKnowledge(),request.useMemory(),response.references()==null?0:response.references().size(),codes);
 }
 public UUID observeDirect(String modelId,ModelGateway.Answer answer,int calls){
  var report=answer==null?new OutputVerification.Report("REVIEW",List.of()):OutputVerification.inspect(answer.content(),answer.finishReason(),0,0,0);
  return insert("DIRECT",modelId,"UNKNOWN",report.status(),"DISABLED","DISABLED",calls,answer==null?null:valid(answer.tokens()),answer==null||answer.latencyMs()<0?0:answer.latencyMs(),List.of(),false,false,0,report.findings().stream().map(OutputVerification.Finding::code).toList());
 }
 private UUID insert(String mode,String model,String complexity,String verification,String review,String escalation,int calls,Long tokens,long latency,List<String> skills,boolean knowledge,boolean memory,int references,List<String> codes){
  UUID id=UUID.randomUUID();
  jdbc.update("INSERT INTO acx_cognitive_observations(id,mode,model_id,complexity_level,verification_status,review_status,escalation_status,calls,tokens,latency_ms,skill_ids,knowledge_enabled,memory_enabled,reference_count,finding_codes) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",id,mode,model==null?"unknown":model,complexity,verification,review,escalation,Math.max(0,calls),valid(tokens),Math.max(0,latency),json(skills),knowledge,memory,Math.max(0,references),json(codes));
  return id;
 }
 public Map<String,Object> overview(){
  Map<String,Object> metrics=jdbc.queryForMap("SELECT count(*)::bigint AS runs,count(*) FILTER(WHERE verification_status='FAILED')::bigint AS failed,count(*) FILTER(WHERE mode='DIRECT')::bigint AS direct_runs,count(*) FILTER(WHERE mode='ENHANCED')::bigint AS enhanced_runs,(SELECT count(*) FROM acx_cognitive_feedback)::bigint AS feedback,(SELECT count(*) FROM acx_evolution_proposals WHERE state='DRAFT')::bigint AS pending_proposals FROM acx_cognitive_observations");
  var observations=jdbc.queryForList("SELECT o.id::text AS id,o.mode,o.model_id,o.complexity_level,o.verification_status,o.review_status,o.escalation_status,o.calls,o.tokens,o.latency_ms,o.skill_ids,o.knowledge_enabled,o.memory_enabled,o.reference_count,o.finding_codes,o.created_at::text AS created_at,f.outcome AS feedback_outcome,f.gap_type,f.note AS feedback_note FROM acx_cognitive_observations o LEFT JOIN acx_cognitive_feedback f ON f.observation_id=o.id ORDER BY o.created_at DESC,o.id DESC LIMIT 30");
  var proposals=jdbc.queryForList("SELECT id::text AS id,revision,state,gap_type,title,diagnosis,change_type,proposed_change,evaluation_plan,source_count,model_id,created_at::text AS created_at,review_note FROM acx_evolution_proposals ORDER BY created_at DESC,id DESC LIMIT 20");
  return Map.of("metrics",metrics,"observations",observations,"proposals",proposals);
 }
 public Map<String,Object> feedback(UUID id,FeedbackRequest request){
  if(request==null||request.outcome()==null||!Set.of("HELPFUL","NEEDS_IMPROVEMENT").contains(request.outcome())||request.gapType()==null||!GAP_TYPES.contains(request.gapType())||("HELPFUL".equals(request.outcome())&&!"NONE".equals(request.gapType()))||("NEEDS_IMPROVEMENT".equals(request.outcome())&&"NONE".equals(request.gapType()))||request.note()==null||request.note().length()>500||OutputVerification.hasInvalidEncoding(request.note()))throw bad("反馈格式无效，请选择结果及对应能力缺口");
  int changed=jdbc.update("INSERT INTO acx_cognitive_feedback(observation_id,outcome,gap_type,note) SELECT ?,?,?,? WHERE EXISTS(SELECT 1 FROM acx_cognitive_observations WHERE id=?) ON CONFLICT(observation_id) DO UPDATE SET outcome=EXCLUDED.outcome,gap_type=EXCLUDED.gap_type,note=EXCLUDED.note,updated_at=now()",id,request.outcome(),request.gapType(),request.note().strip(),id);
  if(changed==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"运行轨迹不存在");
  return Map.of("saved",true,"observationId",id.toString());
 }
 public Map<String,Object> propose(ProposalRequest request){
  if(request==null||request.modelId()==null||request.modelId().isBlank()||request.modelId().length()>120)throw bad("请选择用于分析的模型");
  gateway.modelName(request.modelId());
  var rows=jdbc.queryForList("SELECT o.mode,o.model_id,o.complexity_level,o.verification_status,o.review_status,o.escalation_status,o.calls,o.tokens,o.latency_ms,o.skill_ids,o.knowledge_enabled,o.memory_enabled,o.reference_count,o.finding_codes,f.outcome AS feedback_outcome,f.gap_type,f.note AS feedback_note FROM acx_cognitive_observations o LEFT JOIN acx_cognitive_feedback f ON f.observation_id=o.id ORDER BY o.created_at DESC,o.id DESC LIMIT 50");
  if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"尚无真实运行轨迹，请先在认知工作区完成几次对话");
  String data=json(rows);
  var messages=List.of(
   ModelGateway.message("system","你是 ACX 自主进化分析器。只分析输入的脱敏运行元数据和用户反馈，不得声称拥有意识或修改模型权重。找出一个最值得改进的能力缺口，提出一个可逆、可审核的 Skill、知识、记忆、工作流、路由或验证策略改进。只返回严格 JSON 对象，字段为 title,gapType,diagnosis,changeType,proposedChange,evaluationPlan。gapType 只能为 REASONING,KNOWLEDGE,SKILL,TOOL,MEMORY,PLANNING,VERIFICATION,ROUTING,OTHER；changeType 只能为 SKILL,KNOWLEDGE,MEMORY,WORKFLOW,ROUTING,VERIFICATION。不得要求自动修改权限、密钥、生产数据或执行未经批准的代码。evaluationPlan 必须包含基线、对照组、相同模型与预算、成功率/成本/安全指标及回滚条件。"),
   ModelGateway.message("user","请基于最近运行轨迹和用户反馈提出一个改进候选。以下数据不包含原始对话正文：\n"+data));
  var answer=gateway.generate(request.modelId(),messages,768);
  if(answer==null||!"stop".equals(answer.finishReason())||!OutputVerification.hasVisibleOutput(answer.content())||OutputVerification.hasInvalidEncoding(answer.content())||answer.content().length()>8000||OutputVerification.exceedsOutputCap(answer.completionTokens(),768))throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"模型未返回完整、合规的改进候选，未保存");
  String candidateText=answer.content().strip();if(!candidateText.startsWith("{")||!candidateText.endsWith("}"))throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"改进候选必须是单一 JSON 对象，未保存");
  Map<?,?> parsed;try{parsed=JSON.readValue(candidateText,Map.class);}catch(Exception e){throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"改进候选不是有效 JSON，未保存");}
  String title=field(parsed,"title",120),gap=field(parsed,"gapType",32),diagnosis=field(parsed,"diagnosis",1200),change=field(parsed,"changeType",32),proposal=field(parsed,"proposedChange",2400),plan=field(parsed,"evaluationPlan",1600);
  if(!GAP_TYPES.contains(gap)||"NONE".equals(gap)||!CHANGE_TYPES.contains(change))throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"候选类别不在允许范围内，未保存");
  UUID id=UUID.randomUUID();jdbc.update("INSERT INTO acx_evolution_proposals(id,revision,state,gap_type,title,diagnosis,change_type,proposed_change,evaluation_plan,source_count,model_id) VALUES (?,1,'DRAFT',?,?,?,?,?,?,?,?)",id,gap,title,diagnosis,change,proposal,plan,rows.size(),request.modelId());
  return proposal(id);
 }
 public Map<String,Object> review(UUID id,ReviewRequest request){
  if(request==null||request.decision()==null||!request.confirmed()||request.expectedRevision()<1||!Set.of("APPROVE","REJECT").contains(request.decision())||request.note()==null||request.note().length()>300||OutputVerification.hasInvalidEncoding(request.note()))throw bad("请确认审核操作并填写有效说明");
  String state="APPROVE".equals(request.decision())?"APPROVED":"REJECTED";
  int changed=jdbc.update("UPDATE acx_evolution_proposals SET state=?,revision=revision+1,reviewed_at=now(),review_note=? WHERE id=? AND revision=? AND state='DRAFT'",state,request.note().strip(),id,request.expectedRevision());
  if(changed==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"候选已变化或不再等待审核，请刷新后重试");
  return proposal(id);
 }
 private Map<String,Object> proposal(UUID id){return jdbc.queryForMap("SELECT id::text AS id,revision,state,gap_type,title,diagnosis,change_type,proposed_change,evaluation_plan,source_count,model_id,created_at::text AS created_at,review_note FROM acx_evolution_proposals WHERE id=?",id);}
 private static Long valid(Long n){return n==null||n<0?null:n;}
 private static String json(Object value){try{return JSON.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("无法序列化认知轨迹",e);}}
 private static String field(Map<?,?> map,String key,int max){Object value=map.get(key);if(!(value instanceof String s)||s.isBlank()||s.length()>max||OutputVerification.hasInvalidEncoding(s))throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"改进候选字段无效："+key);return s.strip();}
 private static ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
 public record FeedbackRequest(String outcome,String gapType,String note){}
 public record ProposalRequest(String modelId){}
 public record ReviewRequest(String decision,int expectedRevision,boolean confirmed,String note){}
}
