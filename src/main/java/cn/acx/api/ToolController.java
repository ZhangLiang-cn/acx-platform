package cn.acx.api;
import cn.acx.tool.DecimalCalculator;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.List;
@RestController
@RequestMapping("/api/v1/tools")
public class ToolController {
    public record Calculation(String operation,String left,String right){}
    @GetMapping public Object list(){
        return List.of(Map.of("id","decimal-calculator","name","十进制计算器","type","LOCAL_DETERMINISTIC","operations",List.of("ADD","SUBTRACT","MULTIPLY","DIVIDE"),"modelCalls",0));
    }
    @PostMapping("/decimal-calculator") public Object calculate(@RequestBody Calculation input){
        return DecimalCalculator.calculate(input.operation(),input.left(),input.right());
    }
}
