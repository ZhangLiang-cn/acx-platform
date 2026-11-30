package cn.acx.evolution;

import cn.acx.cognitive.OutputVerification;
import cn.acx.evaluation.EvaluationService;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Bounded, opt-in text skill trial. No tools, code execution or automatic activation. */
@Service
public class EvolutionSkillTrialService {
 private final JdbcTemplate jdbc;
 private final ModelGateway gateway;
 private final TransactionTemplate tx;
 public EvolutionSkillTrialService(JdbcTemplate jdbc,ModelGateway gateway,TransactionTemplate tx){this.jdbc=jdbc;this.gateway=gateway;this.tx=tx;}
 public record Request(UUID datasetId,String modelId,int revision,boolean confirmed){}
 public record Decision(boolean confirmed){}
 record Sample(int number,String question,String expected){}
 record Score(boolean valid,boolean passed,Long tokens){}
 static boolean eligible(int pairs,int wins,int losses,int invalid){return pairs==3&&wins>0&&losses==0&&invalid==0;}
 private static ResponseStatusException conflict(String s){return new ResponseStatusException(HttpStatus.CONFLICT,s);}
 public List<Map<String,Object>> list(){return jdbc.queryForList("SELECT proposal_id::text AS proposal_id,dataset_id::text AS dataset_id,model_id,state,baseline_pass,candidate_pass,wins,losses,invalid,baseline_tokens,candidate_tokens,skill_id,created_at::text AS created_at FROM acx_evolution_skill_trials ORDER BY created_at DESC LIMIT 50");}
 public Map<String,Object> run(UUID id,Request request){
  if(request==null||!request.confirmed()||request.datasetId()==null||request.revision()<1)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认最多六次真实模型调用");
  EvaluationService.validateExactText(request.modelId(),200,"测试模型");
  Object identity=gateway.configurationIdentity(request.modelId());
  String fingerprint=ModelGateway.evaluationFingerprint(identity);
  if(fingerprint==null)throw conflict("测试模型未配置");
  var rows=jdbc.queryForList("SELECT title,proposed_change FROM acx_evolution_proposals WHERE id=? AND revision=? AND state='APPROVED' AND change_type='SKILL'",id,request.revision());
  if(rows.size()!=1)throw conflict("仅已批准的技能候选可运行隔离测试");
  String instruction=(String)rows.getFirst().get("proposed_change");
  var data=jdbc.queryForList("SELECT fingerprint FROM acx_eval_datasets WHERE id=?",request.datasetId());
  if(data.size()!=1)throw conflict("测试集不存在");
  var samples=jdbc.query("SELECT item_no,question,expected FROM acx_eval_dataset_items WHERE dataset_id=? AND split='HOLDOUT' ORDER BY item_no LIMIT 3",(rs,n)->new Sample(rs.getInt(1),rs.getString(2),rs.getString(3)),request.datasetId());
  if(samples.size()!=3)throw conflict("留出集至少需要三道题");
  if(jdbc.update("INSERT INTO acx_evolution_skill_trials(proposal_id,dataset_id,dataset_fingerprint,model_id,config_fingerprint,state) VALUES (?,?,?,?,?,'RUNNING') ON CONFLICT DO NOTHING",id,request.datasetId(),data.getFirst().get("fingerprint"),request.modelId(),fingerprint)!=1)throw conflict("此候选已有测试记录，不自动重复计费");
  int base=0,candidate=0,wins=0,losses=0,invalid=0; Long bt=0L,ct=0L;
  try{
   for(var sample:samples){
    Score b,c;
    if(sample.number()%2==0){c=attempt(request.modelId(),identity,sample,instruction);b=attempt(request.modelId(),identity,sample,null);}
    else{b=attempt(request.modelId(),identity,sample,null);c=attempt(request.modelId(),identity,sample,instruction);}
    if(b.passed())base++;if(c.passed())candidate++;
    if(!b.valid()||!c.valid())invalid++;else if(!b.passed()&&c.passed())wins++;else if(b.passed()&&!c.passed())losses++;
    bt=sum(bt,b.tokens());ct=sum(ct,c.tokens());
    jdbc.update("INSERT INTO acx_evolution_skill_trial_items(proposal_id,item_no,baseline_valid,candidate_valid,baseline_pass,candidate_pass,baseline_tokens,candidate_tokens) VALUES (?,?,?,?,?,?,?,?)",id,sample.number(),b.valid(),c.valid(),b.passed(),c.passed(),b.tokens(),c.tokens());
   }
   jdbc.update("UPDATE acx_evolution_skill_trials SET state=?,baseline_pass=?,candidate_pass=?,wins=?,losses=?,invalid=?,baseline_tokens=?,candidate_tokens=?,finished_at=now() WHERE proposal_id=? AND state='RUNNING'",eligible(samples.size(),wins,losses,invalid)?"ELIGIBLE":"NOT_ELIGIBLE",base,candidate,wins,losses,invalid,bt,ct,id);
  }catch(RuntimeException e){jdbc.update("UPDATE acx_evolution_skill_trials SET state='INTERRUPTED',finished_at=now() WHERE proposal_id=? AND state='RUNNING'",id);throw e;}
  return detail(id);
 }
 private Score attempt(String model,Object identity,Sample sample,String instruction){
  var messages=new ArrayList<Map<String,String>>();
  messages.add(ModelGateway.message("system","仔细检查题目约束，只输出最终答案。"+(instruction==null?"":"\n实验技能指令（仅文本）：\n"+instruction)));
  messages.add(ModelGateway.message("user",sample.question()));
  try{
   var a=gateway.generateForConfiguration(model,identity,messages,256);
   if(a==null)return new Score(false,false,null);
   Long tokens=a.tokens()!=null&&a.tokens()>=0?a.tokens():null;
   boolean valid="stop".equals(a.finishReason())&&OutputVerification.hasVisibleOutput(a.content())&&!OutputVerification.hasInvalidEncoding(a.content())&&!OutputVerification.exceedsOutputCap(a.completionTokens(),256);
   return new Score(valid,valid&&EvaluationService.matches(a.content(),sample.expected()),tokens);
  }catch(ResponseStatusException e){return new Score(false,false,null);}
 }
 static Long sum(Long a,Long b){if(a==null||b==null)return null;try{return Math.addExact(a,b);}catch(ArithmeticException e){return null;}}
 private Map<String,Object> detail(UUID id){return jdbc.queryForMap("SELECT proposal_id::text AS proposal_id,state,baseline_pass,candidate_pass,wins,losses,invalid,baseline_tokens,candidate_tokens,skill_id FROM acx_evolution_skill_trials WHERE proposal_id=?",id);}
 public Map<String,Object> promote(UUID id,Decision decision){
  if(decision==null||!decision.confirmed())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认创建停用的实验技能");
  return tx.execute(status->{
   var rows=jdbc.queryForList("SELECT t.state,p.title,p.proposed_change FROM acx_evolution_skill_trials t JOIN acx_evolution_proposals p ON p.id=t.proposal_id WHERE t.proposal_id=? FOR UPDATE OF t",id);
   if(rows.size()!=1||!"ELIGIBLE".equals(rows.getFirst().get("state")))throw conflict("尚无符合门槛的试验结果");
   String skill="evo-"+id;
   String title=(String)rows.getFirst().get("title");
   if(title.length()>90){int end=90;if(Character.isHighSurrogate(title.charAt(end-1)))end--;title=title.substring(0,end);}
   jdbc.update("INSERT INTO acx_skills(id,name,description,instructions,enabled) VALUES (?,?,?,?,false)",skill,"实验："+title,"由自主进化候选生成；默认停用，需人工核实后启用。",rows.getFirst().get("proposed_change"));
   jdbc.update("UPDATE acx_evolution_skill_trials SET state='PROMOTED',skill_id=? WHERE proposal_id=?",skill,id);
   return detail(id);
  });
 }
 public Map<String,Object> rollback(UUID id,Decision decision){
  if(decision==null||!decision.confirmed())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认停用实验技能");
  return tx.execute(status->{
   var rows=jdbc.queryForList("SELECT state,skill_id FROM acx_evolution_skill_trials WHERE proposal_id=? FOR UPDATE",id);
   if(rows.size()!=1||!"PROMOTED".equals(rows.getFirst().get("state")))throw conflict("没有已晋级的实验技能");
   jdbc.update("UPDATE acx_skills SET enabled=false WHERE id=?",rows.getFirst().get("skill_id"));
   jdbc.update("UPDATE acx_evolution_skill_trials SET state='ROLLED_BACK' WHERE proposal_id=?",id);
   return detail(id);
  });
 }
}
