package cn.acx.api;
import cn.acx.model.ModelConfigurationService;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController
@RequestMapping("/api/v1/model-config")
public class ModelConfigurationController {
    private final ModelConfigurationService config;
    public ModelConfigurationController(ModelConfigurationService config){this.config=config;}
    @GetMapping public Object options(){return config.options();}
    @PostMapping public Object create(@RequestBody ModelConfigurationService.Create input){return Map.of("id",config.create(input));}
    @GetMapping("/{id}") public Object detail(@PathVariable String id){return config.detail(id);}
    @PostMapping("/{id}/edit") public Object edit(@PathVariable String id,@RequestBody ModelConfigurationService.Create input){config.edit(id,input);return Map.of("updated",true);}
    @PostMapping("/{id}/credential") public Object credential(@PathVariable String id,@RequestBody ModelConfigurationService.CredentialUpdate input){config.updateCredential(id,input);return Map.of("updated",true);}
    @PostMapping("/{id}/delete") public Object delete(@PathVariable String id){config.delete(id);return Map.of("deleted",true);}
}
