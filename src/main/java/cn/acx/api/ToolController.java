package cn.acx.api;
import cn.acx.tool.LocalToolRegistry;
import cn.acx.tool.ToolAuditService;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController
@RequestMapping("/api/v1/tools")
public class ToolController {
    private final LocalToolRegistry registry;
    private final ToolAuditService audit;
    public ToolController(LocalToolRegistry registry,ToolAuditService audit){this.registry=registry;this.audit=audit;}
    public record Calculation(String operation,String left,String right){}
    @GetMapping public Object list(){return registry.list();}
    @GetMapping("/history") public Object history(){return audit.recent();}
    @GetMapping("/history/summary") public ToolAuditService.AuditSummary summary(@RequestParam(defaultValue="24") int hours){return audit.summary(hours);}
    @PostMapping("/{id}/execute") public Object execute(@PathVariable String id,@RequestBody Map<String,String> arguments){
        return audit.execute(id,arguments);
    }
    @PostMapping("/decimal-calculator") public Object calculate(@RequestBody Calculation input){
        var args=new java.util.HashMap<String,String>();
        args.put("operation",input.operation());args.put("left",input.left());args.put("right",input.right());
        return audit.execute("decimal-calculator",args).result();
    }
}
