package cn.acx.api;
import cn.acx.task.TaskService;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {
    private final TaskService service;
    public TaskController(TaskService service){this.service=service;}
    @GetMapping public Object list(){return service.list();}
    @PostMapping public Object create(@RequestBody TaskService.Create input){return service.create(input);}
    @GetMapping("/{id}") public Object detail(@PathVariable UUID id){return service.detail(id);}
    @PostMapping("/{id}/approve") public Object approve(@PathVariable UUID id){return service.approve(id);}
    @PostMapping("/{id}/retry") public Object retry(@PathVariable UUID id){return service.retry(id);}
    @PostMapping("/{id}/cancel") public Object cancel(@PathVariable UUID id){return service.cancel(id);}
}
