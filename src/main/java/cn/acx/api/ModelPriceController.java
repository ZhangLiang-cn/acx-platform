package cn.acx.api;

import cn.acx.model.ModelPriceService;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/model-prices")
public class ModelPriceController {
    private final ModelPriceService prices;
    public ModelPriceController(ModelPriceService prices){this.prices=prices;}
    @GetMapping public Object list(){return prices.list();}
    @PostMapping("/{id}") public Object save(@PathVariable String id,@RequestBody ModelPriceService.Rate rate){return prices.save(id,rate);}
    @PostMapping("/{id}/delete") public Object delete(@PathVariable String id){prices.delete(id);return Map.of("deleted",true);}
}
