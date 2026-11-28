package cn.acx.api;

import cn.acx.context.ContextStore;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/context")
public class ContextController {
    private final ContextStore store;
    public ContextController(ContextStore store){this.store=store;}
    @GetMapping public Object list(@RequestParam String kind){return store.list(kind);}
    @GetMapping("/{id}") public Object detail(@PathVariable UUID id){return store.get(id);}
    @PostMapping public Object create(@RequestBody ContextStore.Create input){return store.create(input);}
    @PostMapping("/{id}/delete") public Object delete(@PathVariable UUID id){store.delete(id);return Map.of("deleted",true);}
    public record Search(String query,boolean knowledge,boolean memory){}
    @PostMapping("/search") public Object search(@RequestBody Search input){return store.search(input.query(),input.knowledge(),input.memory());}
}
