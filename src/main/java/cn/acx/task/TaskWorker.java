package cn.acx.task;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TaskWorker {
    private final TaskService service;
    public TaskWorker(TaskService service){this.service=service;}
    @Scheduled(fixedDelay=1000)
    public void tick(){executeOne();}
    @Scheduled(fixedDelay=1000,initialDelay=500)
    public void secondLane(){executeOne();}
    private void executeOne(){
        var claim=service.claim();
        if(claim!=null)service.execute(claim);
    }
}
