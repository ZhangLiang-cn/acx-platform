package cn.acx.api;
import cn.acx.context.MemoryExtractionService;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/context/memory-extraction")
public class MemoryExtractionController {
    private final MemoryExtractionService service;
    public MemoryExtractionController(MemoryExtractionService service){this.service=service;}
    @PostMapping public MemoryExtractionService.Result extract(@RequestBody MemoryExtractionService.Request input){return service.extract(input);}
}
