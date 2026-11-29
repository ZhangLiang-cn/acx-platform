package cn.acx.api;
import cn.acx.cognitive.CognitiveService;
import org.springframework.web.bind.annotation.*;
/** Authenticated endpoint for the ACX cognitive-enhanced conversation path. */
@RestController
@RequestMapping("/api/v1/acx")
public class CognitiveController {
 private final CognitiveService cognitive;
 public CognitiveController(CognitiveService cognitive){this.cognitive=cognitive;}
 @PostMapping("/chat")
 public CognitiveService.Response chat(@RequestBody CognitiveService.Request request){return cognitive.run(request);}
}
