package cn.acx.api;
import cn.acx.task.TaskService;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {
    private final TaskService service;
    private final cn.acx.task.TaskArtifactStore artifacts;
    private final cn.acx.task.TaskDispatchGate dispatch;
    public TaskController(TaskService service,cn.acx.task.TaskArtifactStore artifacts,cn.acx.task.TaskDispatchGate dispatch){this.service=service;this.artifacts=artifacts;this.dispatch=dispatch;}
    @GetMapping public Object list(){return service.list();}
    @GetMapping("/queue-summary") public Object queueSummary(){return service.queueSummary();}
    @GetMapping("/dispatch-policy") public Object dispatchPolicy(){return dispatch.state();}
    @GetMapping("/dispatch-policy/history") public Object dispatchHistory(){return dispatch.history();}
    @PostMapping("/dispatch-policy") public Object dispatchPolicy(@RequestBody cn.acx.security.VersionedPausePolicy.Change change){return dispatch.change(change);}
    @PostMapping public Object create(@RequestBody TaskService.Create input){return service.create(input);}
    @GetMapping("/artifacts") public Object artifacts(@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="0") int page){return artifacts.list(search,page);}
    @GetMapping("/{id}") public Object detail(@PathVariable UUID id){return service.detail(id);}
    @PostMapping("/{id}/approve") public Object approve(@PathVariable UUID id){return service.approve(id);}
    @PostMapping("/{id}/accept") public Object accept(@PathVariable UUID id,@RequestBody TaskService.Acceptance acceptance){return service.accept(id,acceptance);}
    @PostMapping("/{id}/retry") public Object retry(@PathVariable UUID id){return service.retry(id);}
    @PostMapping("/{id}/artifact") public Object materialize(@PathVariable UUID id){return artifacts.ensure(id);}
    @GetMapping("/{id}/artifact") public Object artifact(@PathVariable UUID id){return artifacts.metadata(id);}
    @GetMapping("/{id}/artifact/variant") public Object variant(@PathVariable UUID id,@RequestParam(defaultValue="TXT") String format){return artifacts.export(id,format).metadata();}
    @GetMapping("/{id}/artifact/download") public org.springframework.http.ResponseEntity<byte[]> download(@PathVariable UUID id,@RequestParam(defaultValue="TXT") String format){
        var file=artifacts.export(id,format);
        return org.springframework.http.ResponseEntity.ok()
            .header("Content-Disposition","attachment; filename=\""+file.metadata().filename()+"\"")
            .header("X-Content-Type-Options","nosniff")
            .header("Cache-Control","no-store")
            .header("X-ACX-Content-SHA256",file.metadata().sha256())
            .contentType(org.springframework.http.MediaType.parseMediaType(switch(format){case "DOCX"->"application/vnd.openxmlformats-officedocument.wordprocessingml.document";case "XLSX"->"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";case "PDF"->"application/pdf";case "PPTX"->"application/vnd.openxmlformats-officedocument.presentationml.presentation";case "MD"->"text/markdown;charset=UTF-8";case "ZIP"->"application/zip";default->"text/plain;charset=UTF-8";}))
            .contentLength(file.content().length).body(file.content());
    }
    @PostMapping("/{id}/cancel") public Object cancel(@PathVariable UUID id){return service.cancel(id);}
}
