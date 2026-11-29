package cn.acx.api;
import cn.acx.tool.DecimalCalculator;
import cn.acx.tool.LocalToolRegistry;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController
@RequestMapping("/api/v1/tools")
public class ToolController {
    private final LocalToolRegistry registry;
    public ToolController(LocalToolRegistry registry){this.registry=registry;}
    public record Calculation(String operation,String left,String right){}
    @GetMapping public Object list(){return registry.list();}
    @PostMapping("/{id}/execute") public Object execute(@PathVariable String id,@RequestBody Map<String,String> arguments){
        return registry.execute(id,arguments);
    }
    // Retain the existing calculator response contract for older clients.
    @PostMapping("/decimal-calculator") public Object calculate(@RequestBody Calculation input){
        return DecimalCalculator.calculate(input.operation(),input.left(),input.right());
    }
}
