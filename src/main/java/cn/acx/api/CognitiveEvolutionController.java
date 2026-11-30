package cn.acx.api;
import cn.acx.evolution.CognitiveEvolutionService;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/cognitive-evolution")
public class CognitiveEvolutionController {
 private final CognitiveEvolutionService evolution;
 public CognitiveEvolutionController(CognitiveEvolutionService evolution){this.evolution=evolution;}
 @GetMapping("/overview") public Map<String,Object> overview(){return evolution.overview();}
 @PostMapping("/observations/{id}/feedback") public Map<String,Object> feedback(@PathVariable UUID id,@RequestBody CognitiveEvolutionService.FeedbackRequest request){return evolution.feedback(id,request);}
 @PostMapping("/proposals") public Map<String,Object> propose(@RequestBody CognitiveEvolutionService.ProposalRequest request){return evolution.propose(request);}
 @PostMapping("/proposals/{id}/review") public Map<String,Object> review(@PathVariable UUID id,@RequestBody CognitiveEvolutionService.ReviewRequest request){return evolution.review(id,request);}
}
