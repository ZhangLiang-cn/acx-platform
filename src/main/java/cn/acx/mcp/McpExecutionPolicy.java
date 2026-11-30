package cn.acx.mcp;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class McpExecutionPolicy {
    private final Set<String> allowed;
    public McpExecutionPolicy(@Value("${ACX_MCP_ALLOWED_TOOLS:}") String configured){
        var names=new TreeSet<String>();
        for(String raw:configured.split(",")){
            String name=raw.trim();
            if(name.isEmpty())continue;
            if(!name.matches("[A-Za-z0-9_.-]{1,256}")||names.size()>=128)
                throw new IllegalArgumentException("Invalid ACX_MCP_ALLOWED_TOOLS configuration");
            names.add(name);
        }
        allowed=Collections.unmodifiableSet(names);
    }
    public boolean enabled(){return !allowed.isEmpty();}
    public boolean permits(String name){return name!=null&&allowed.contains(name);}
    public void requireAllowed(String name){
        if(!permits(name))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"远程工具未获得管理员授权");
    }
    public List<String> allowedTools(){return List.copyOf(allowed);}
}
