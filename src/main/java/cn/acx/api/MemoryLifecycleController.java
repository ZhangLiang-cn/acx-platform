package cn.acx.api;
import cn.acx.context.MemoryLifecycleService;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/context/{id}/lifecycle")
public class MemoryLifecycleController {
    private final MemoryLifecycleService service;
    public MemoryLifecycleController(MemoryLifecycleService service){this.service=service;}
    @GetMapping public MemoryLifecycleService.State get(@PathVariable UUID id){return service.get(id);}
    @PostMapping public MemoryLifecycleService.State update(@PathVariable UUID id,@RequestBody MemoryLifecycleService.Update input){return service.update(id,input);}
}
