package cn.acx.api;
import cn.acx.evolution.EvolutionSkillTrialService;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/cognitive-evolution/skill-trials")
public class EvolutionSkillTrialController {
 private final EvolutionSkillTrialService service;
 public EvolutionSkillTrialController(EvolutionSkillTrialService service){this.service=service;}
 @GetMapping public Object list(){return service.list();}
 @PostMapping("/{id}") public Object run(@PathVariable UUID id,@RequestBody EvolutionSkillTrialService.Request request){return service.run(id,request);}
 @PostMapping("/{id}/promote") public Object promote(@PathVariable UUID id,@RequestBody EvolutionSkillTrialService.Decision request){return service.promote(id,request);}
 @PostMapping("/{id}/rollback") public Object rollback(@PathVariable UUID id,@RequestBody EvolutionSkillTrialService.Decision request){return service.rollback(id,request);}
}
