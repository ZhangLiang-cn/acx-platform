package cn.acx.api;
import cn.acx.cognitive.IndependentComparisonService;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/cognitive-comparisons")
public class CognitiveComparisonController {
    private final IndependentComparisonService service;
    public CognitiveComparisonController(IndependentComparisonService service){this.service=service;}
    @PostMapping public Object compare(@RequestBody IndependentComparisonService.Request request){return service.compare(request);}
}
