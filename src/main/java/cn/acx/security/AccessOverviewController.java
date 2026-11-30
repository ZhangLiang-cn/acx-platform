package cn.acx.security;

import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/security")
public class AccessOverviewController {
    private final ApiAccessPolicy access;
    public AccessOverviewController(ApiAccessPolicy access){this.access=access;}
    public record Overview(boolean monitoringConfigured,List<String> monitoringPaths,String authorizationModel){}
    @GetMapping("/access-overview")
    public Overview overview(){
        return new Overview(access.monitorConfigured(),access.monitorPaths(),"ADMIN_AND_READ_ONLY_MONITOR");
    }
}
