package cn.acx.api;

import cn.acx.skill.SkillRegistry;
import cn.acx.cognitive.CognitiveService;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class SkillController {
    private final SkillRegistry skills;
    private final CognitiveService cognitive;
    public SkillController(SkillRegistry skills,CognitiveService cognitive){this.skills=skills;this.cognitive=cognitive;}
    @GetMapping("/skills") public Object list(){return skills.list();}
    @PostMapping("/skills") public Object install(@RequestBody SkillRegistry.Install input){return skills.install(input);}
    @PostMapping("/skills/{id}/edit") public Object edit(@PathVariable String id,@RequestBody SkillRegistry.Edit input){return skills.edit(id,input);}
    @PostMapping("/skills/{id}/delete") public Object delete(@PathVariable String id){skills.remove(id);return Map.of("deleted",true);}
    public record Activation(boolean enabled){}
    @PostMapping("/skills/{id}/activation") public Object activate(@PathVariable String id,@RequestBody Activation input){
        skills.enable(id,input.enabled());return Map.of("enabled",input.enabled());
    }
    @PostMapping("/acx/chat") public Object chat(@RequestBody CognitiveService.Request input){return cognitive.run(input);}
}
