package cn.acx.api;
import cn.acx.model.ModelCapabilityService;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/model-capabilities")
public class ModelCapabilityController {
    private final ModelCapabilityService service;
    public ModelCapabilityController(ModelCapabilityService service){this.service=service;}
    @GetMapping public Object list(){return service.list();}
    @PostMapping("/{id}") public Object save(@PathVariable String id,@RequestBody ModelCapabilityService.Input input){return service.save(id,input);}
    @PostMapping("/{id}/delete") public Object delete(@PathVariable String id){service.delete(id);return Map.of("deleted",true);}
}
