package cn.acx.task;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TaskWorker {
    private final TaskService service;
    public TaskWorker(TaskService service){this.service=service;}
    @Scheduled(fixedDelay=1000)
    public void tick(){
        var claim=service.claim();
        if(claim!=null)service.execute(claim);
    }
}
