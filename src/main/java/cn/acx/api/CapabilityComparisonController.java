package cn.acx.api;
import cn.acx.cognitive.CapabilityComparisonService;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/capability-comparison")
public class CapabilityComparisonController {
 private final CapabilityComparisonService service;
 public CapabilityComparisonController(CapabilityComparisonService service){this.service=service;}
 @PostMapping public Object compare(@RequestBody CapabilityComparisonService.Request request){return service.compare(request);}
}
