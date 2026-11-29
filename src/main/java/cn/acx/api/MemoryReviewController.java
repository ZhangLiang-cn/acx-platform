package cn.acx.api;
import cn.acx.context.MemoryReviewService;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/context/memory-review")
public class MemoryReviewController {
    private final MemoryReviewService service;
    public MemoryReviewController(MemoryReviewService service){this.service=service;}
    @PostMapping public MemoryReviewService.Report review(@RequestBody MemoryReviewService.Request request){return service.review(request);}
}
