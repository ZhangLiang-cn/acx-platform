package cn.acx.api;
import cn.acx.cognitive.CognitiveService;
import java.util.Map;
import java.util.LinkedHashMap;
import org.springframework.web.bind.annotation.*;
/** Authenticated endpoint for the ACX cognitive-enhanced conversation path. */
@RestController
@RequestMapping("/api/v1/acx")
public class CognitiveController {
 private final CognitiveService cognitive;
 @org.springframework.beans.factory.annotation.Autowired(required=false) private cn.acx.evolution.CognitiveEvolutionService evolution;
 public CognitiveController(CognitiveService cognitive){this.cognitive=cognitive;}
 @PostMapping("/chat")
 public Object chat(@RequestBody CognitiveService.Request request){
  var response=cognitive.run(request);
  if(evolution==null)return response;
  try{
   var id=evolution.observeEnhanced(request,response);
   @SuppressWarnings("unchecked") Map<String,Object> body=(Map<String,Object>)tools.jackson.databind.json.JsonMapper.builder().build().convertValue(response,Map.class);
   var copy=new LinkedHashMap<String,Object>(body);copy.put("observationId",id.toString());return copy;
  }catch(org.springframework.dao.DataAccessException e){org.slf4j.LoggerFactory.getLogger(CognitiveController.class).warn("Cognitive observation unavailable: {}",e.getClass().getSimpleName());return response;}
 }
}
