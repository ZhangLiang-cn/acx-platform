package cn.acx.model;

import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Server-side lifecycle manager for the private, bundled Ollama runtime. */
@Service
public class OllamaService {
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record InstalledModel(String name,long size,String modifiedAt,String family,String parameterSize,String quantizationLevel) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record RuntimeStatus(boolean available,String version,List<InstalledModel> models,String message) {}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record ResidentModel(String name,long bytes,Long vramBytes,Long contextLength,String expiresAt){}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record Residency(boolean available,List<ResidentModel> models,String asOf,String message){}
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record PullView(String id,String model,String state,String stage,long completed,long total,String error,String updatedAt) {}
    private static final Pattern MODEL_NAME=Pattern.compile("[A-Za-z0-9][A-Za-z0-9._:/-]{0,119}");
    private final URI base;
    private final HttpClient client;
    private final JsonMapper json=JsonMapper.builder().build();
    private final ExecutorService pullExecutor=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"acx-ollama-pull");t.setDaemon(true);return t;});
    private final ConcurrentMap<String,PullJob> jobs=new ConcurrentHashMap<>();
    private final AtomicReference<String> activePull=new AtomicReference<>();
    private final OllamaPullJournal journal;
    private final UUID owner=UUID.randomUUID();

    public OllamaService(String baseUrl){this(baseUrl,null);}
    @org.springframework.beans.factory.annotation.Autowired
    public OllamaService(@Value("$"+"{ACX_OLLAMA_URL:http://ollama:11434}") String baseUrl,OllamaPullJournal journal) {
        this.journal=journal;
        String value=Objects.requireNonNullElse(baseUrl,"").strip().replaceAll("/+$","");
        URI uri=URI.create(value);
        if(!"http".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null)
            throw new IllegalArgumentException("ACX_OLLAMA_URL must be a private HTTP service URL");
        this.base=uri;
        this.client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    public RuntimeStatus status() {
        try {
            JsonNode tags=get("/api/tags",Duration.ofSeconds(5));
            String version=null;
            try { version=get("/api/version",Duration.ofSeconds(3)).path("version").asText(null); } catch(InterruptedException e){throw e;} catch(Exception ignored) {}
            return new RuntimeStatus(true,version,parseInstalledModels(tags),null);
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();
            return new RuntimeStatus(false,null,List.of(),"本地模型列表查询已中断。");
        } catch(Exception e) {
            return new RuntimeStatus(false,null,List.of(),"内置 Ollama 服务不可用或模型列表响应异常，请检查容器状态。");
        }
    }

    static List<InstalledModel> parseInstalledModels(JsonNode root){
        JsonNode list=root.path("models");
        if(!list.isArray()||list.size()>2048)throw new IllegalArgumentException("Invalid installed model list");
        var models=new ArrayList<InstalledModel>();
        var names=new HashSet<String>();
        for(JsonNode item:list){
            var field=item.path("name");
            if(!field.isString())throw new IllegalArgumentException("Invalid model name");
            String name=field.asText();
            if(!name.equals(validateModelName(name))||!names.add(name))throw new IllegalArgumentException("Invalid or duplicate model name");
            long size=nonnegative(item,"size",true);
            if(size>9007199254740991L)throw new IllegalArgumentException("Model size exceeds safe JSON range");
            JsonNode details=item.path("details");
            String modified=optionalText(item,"modified_at",80);
            if(modified!=null)java.time.OffsetDateTime.parse(modified);
            models.add(new InstalledModel(name,size,modified,optionalText(details,"family",120),optionalText(details,"parameter_size",120),optionalText(details,"quantization_level",120)));
        }
        models.sort(Comparator.comparing(InstalledModel::name));
        return List.copyOf(models);
    }
    private static String optionalText(JsonNode root,String field,int max){
        var value=root.path(field);
        if(value.isMissingNode()||value.isNull())return null;
        if(!value.isString()||value.asText().length()>max)throw new IllegalArgumentException("Invalid "+field);
        return value.asText();
    }

    /** Read the local runtime's actual loaded models; no inference or lifecycle mutation. */
    public Residency residency(){
        String now=Instant.now().toString();
        try{
            return new Residency(true,parseResidency(get("/api/ps",Duration.ofSeconds(5))),now,null);
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
            return new Residency(false,List.of(),now,"本地驻留状态查询已中断");
        }catch(Exception e){
            return new Residency(false,List.of(),now,"Ollama 驻留状态不可用或响应异常，请检查服务版本与容器");
        }
    }
    static List<ResidentModel> parseResidency(JsonNode root){
        JsonNode list=root.path("models");
        if(!list.isArray()||list.size()>128)throw new IllegalArgumentException("Invalid running model list");
        var result=new ArrayList<ResidentModel>();
        var seen=new HashSet<String>();
        for(JsonNode item:list){
            String name=item.path("name").asText("");
            if(!MODEL_NAME.matcher(name).matches()||!seen.add(name))throw new IllegalArgumentException("Invalid running model name");
            Long bytes=nonnegative(item,"size",true),vram=nonnegative(item,"size_vram",false),context=nonnegative(item,"context_length",false);
            String expires=item.path("expires_at").asText(null);
            if(expires!=null){
                if(expires.length()>80)throw new IllegalArgumentException("Invalid expiry");
                java.time.OffsetDateTime.parse(expires);
            }
            result.add(new ResidentModel(name,bytes,vram,context,expires));
        }
        result.sort(Comparator.comparing(ResidentModel::name));
        return List.copyOf(result);
    }
    private static Long nonnegative(JsonNode node,String field,boolean required){
        var value=node.path(field);
        if(value.isMissingNode()||value.isNull()){
            if(required)throw new IllegalArgumentException("Missing "+field);
            return null;
        }
        if(!value.isIntegralNumber()||!value.canConvertToLong()||value.asLong()<0)throw new IllegalArgumentException("Invalid "+field);
        return value.asLong();
    }
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record ActivePull(PullView job) {}
    /** Recover the current process-owned download without creating another. */
    public synchronized ActivePull activeDownload(){
        String id=activePull.get();
        PullJob job=id==null?null:jobs.get(id);
        PullView view=job==null?null:job.view();
        return new ActivePull(view!=null&&("QUEUED".equals(view.state())||"PULLING".equals(view.state()))?view:null);
    }

    public synchronized PullView startPull(String model) {
        String name=validateModelName(model);
        String id=UUID.randomUUID().toString();
        if(!activePull.compareAndSet(null,id))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"已有一个本地模型下载任务正在运行，请等待完成后再下载。");
        PullJob job=new PullJob(id,name);
        try{if(journal!=null)journal.create(owner,job.view());}
        catch(RuntimeException e){activePull.compareAndSet(id,null);throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"无法持久化下载记录，未发起下载");}
        jobs.put(id,job);
        pruneJobs();
        try { pullExecutor.execute(()->runPull(job)); }
        catch(RejectedExecutionException e){job.fail("本地模型下载队列暂不可用");persistTerminal(job);activePull.compareAndSet(id,null);throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"本地模型下载队列暂不可用");}
        return job.view();
    }

    public PullView pullStatus(String id) {
        PullJob job=jobs.get(id);
        if(job!=null)return job.view();
        if(journal!=null)return journal.find(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"下载任务不存在或已过期"));
        throw new ResponseStatusException(HttpStatus.NOT_FOUND,"下载任务不存在或已过期");
    }
    public List<PullView> downloadHistory(){
        if(journal==null)return jobs.values().stream().map(PullJob::view).sorted(Comparator.comparing(PullView::updatedAt).reversed()).limit(30).toList();
        return journal.recent().stream().map(row->{PullJob current=jobs.get(row.id());return current==null?row:current.view();}).toList();
    }
    private void persistTerminal(PullJob job){
        if(journal==null)return;
        try{journal.finish(owner,job.view());}
        catch(RuntimeException e){org.slf4j.LoggerFactory.getLogger(OllamaService.class).warn("Ollama terminal journal update failed; download outcome requires verification");}
    }

    public record ReleaseResult(String outcome,Residency snapshot) {}
    /** Request unload, then report observed residency, never inferred resource savings. */
    public synchronized ReleaseResult release(String model,boolean confirmed){
        if(!confirmed)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"请确认释放模型驻留资源");
        String name=validateModelName(model);
        if(activePull.get()!=null)throw new ResponseStatusException(HttpStatus.CONFLICT,"模型下载期间不允许释放驻留资源");
        Residency before=residency();
        if(!before.available())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"无法确认驻留状态，未发送释放请求");
        if(before.models().stream().noneMatch(m->m.name().equals(name)))return new ReleaseResult("NOT_RESIDENT",before);
        try{
            String body="{\"model\":\""+name+"\",\"keep_alive\":0,\"stream\":false}";
            var request=HttpRequest.newBuilder(base.resolve("/api/generate")).timeout(Duration.ofSeconds(15))
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
            var response=client.send(request,HttpResponse.BodyHandlers.discarding());
            if(response.statusCode()<200||response.statusCode()>=300)
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"释放请求未获运行时确认，请刷新驻留状态");
        }catch(ResponseStatusException e){throw e;}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"释放请求状态不确定，请刷新驻留状态");}
        catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"释放请求状态不确定，请刷新驻留状态");}
        Residency after=residency();
        String outcome=!after.available()?"UNVERIFIED":after.models().stream().anyMatch(m->m.name().equals(name))?"STILL_RESIDENT":"RELEASED";
        return new ReleaseResult(outcome,after);
    }

    public synchronized void deleteModel(String model) {
        String name=validateModelName(model);
        String active=activePull.get();
        if(active!=null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"本地模型下载正在运行，暂不能删除模型。");
        try {
            HttpRequest request=HttpRequest.newBuilder(base.resolve("/api/delete"))
                .timeout(Duration.ofSeconds(60)).header("Content-Type","application/json")
                .method("DELETE",HttpRequest.BodyPublishers.ofString("{\"model\":\""+name+"\"}")).build();
            HttpResponse<String> response=client.send(request,HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()==404)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"本地模型不存在");
            if(response.statusCode()<200||response.statusCode()>=300)
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Ollama 删除模型失败（HTTP "+response.statusCode()+"）");
        } catch(ResponseStatusException e){throw e;}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"删除请求已中断");}
        catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"无法连接内置 Ollama 服务");}
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record ModelDetails(String model,String architecture,String format,String family,String parameterSize,String quantizationLevel,Long contextLength,List<String> capabilities,String asOf){}
    public ModelDetails inspect(String model){
        String name=validateModelName(model);
        try{
            var request=HttpRequest.newBuilder(base.resolve("/api/show")).timeout(Duration.ofSeconds(10))
                .header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"model\":\""+name+"\",\"verbose\":false}")).build();
            var response=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
            try(var body=response.body()){
                if(response.statusCode()==404)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"本地模型不存在");
                if(response.statusCode()<200||response.statusCode()>=300)
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Ollama 模型详情不可用");
                byte[] bytes=body.readNBytes(2_097_153);
                if(bytes.length>2_097_152)throw new IllegalArgumentException("Oversized metadata");
                return parseDetails(name,json.readTree(bytes));
            }
        }catch(ResponseStatusException e){throw e;}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"模型详情查询中断");}
        catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"模型详情响应异常或服务不可用");}
    }
    static ModelDetails parseDetails(String name,JsonNode root){
        if(!root.isObject()||!root.path("details").isObject())throw new IllegalArgumentException("Missing model details");
        JsonNode info=root.path("model_info"),details=root.path("details");
        String arch=optionalText(info,"general.architecture",80);
        if(arch!=null&&!arch.matches("[A-Za-z0-9_.-]{1,80}"))throw new IllegalArgumentException("Invalid architecture");
        Long context=arch==null?null:nonnegative(info,arch+".context_length",false);
        if(context!=null&&(context==0||context>9007199254740991L))throw new IllegalArgumentException("Invalid context length");
        JsonNode caps=root.path("capabilities");
        List<String> capabilities=null;
        if(!caps.isMissingNode()&&!caps.isNull()){
            if(!caps.isArray()||caps.size()>32)throw new IllegalArgumentException("Invalid capabilities");
            var seen=new LinkedHashSet<String>();
            for(var cap:caps){
                if(!cap.isString()||!cap.asText().matches("[A-Za-z0-9_.-]{1,48}"))throw new IllegalArgumentException("Invalid capability");
                seen.add(cap.asText());
            }
            capabilities=List.copyOf(seen);
        }
        return new ModelDetails(name,arch,optionalText(details,"format",80),optionalText(details,"family",80),
            optionalText(details,"parameter_size",80),optionalText(details,"quantization_level",80),context,capabilities,Instant.now().toString());
    }

    public static boolean sameTag(String left,String right){
        return left!=null&&right!=null&&canonicalTag(left).equals(canonicalTag(right));
    }
    private static String canonicalTag(String name){
        String value=name.strip().toLowerCase(java.util.Locale.ROOT);
        return value.lastIndexOf(':')>value.lastIndexOf('/')?value:value+":latest";
    }

    static String validateModelName(String model) {
        if(model==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"模型名称不能为空");
        String name=model.strip();
        if(!MODEL_NAME.matcher(name).matches()||name.contains("..")||name.contains("//")||name.startsWith("/")||name.endsWith("/")||name.endsWith(":"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"模型名称格式无效，请使用 Ollama 模型标签，例如 qwen3:4b");
        return name;
    }

    private JsonNode get(String path,Duration timeout) throws Exception {
        HttpRequest request=HttpRequest.newBuilder(base.resolve(path)).timeout(timeout).GET().build();
        HttpResponse<String> response=client.send(request,HttpResponse.BodyHandlers.ofString());
        if(response.statusCode()<200||response.statusCode()>=300)throw new IllegalStateException("Ollama HTTP "+response.statusCode());
        return json.readTree(response.body());
    }

    private void runPull(PullJob job) {
        try {
            String body="{\"model\":\""+job.model+"\",\"stream\":true}";
            HttpRequest request=HttpRequest.newBuilder(base.resolve("/api/pull"))
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<Stream<String>> response=client.send(request,HttpResponse.BodyHandlers.ofLines());
            try(Stream<String> lines=response.body()){
                if(response.statusCode()<200||response.statusCode()>=300)throw new IllegalStateException("Ollama 下载请求未成功");
                Iterator<String> iterator=lines.iterator();
                while(iterator.hasNext()){
                    String line=iterator.next();
                    if(line==null||line.isBlank())continue;
                    JsonNode item=json.readTree(line);
                    if(job.accept(item))break;
                }
            }
            if(!"SUCCEEDED".equals(job.view().state()))throw new IllegalStateException("下载连接提前结束，未收到 Ollama success 状态。");
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();job.fail("下载线程被中断。");
        } catch(Exception e) {
            job.fail("本地模型下载失败或响应异常，请查看 Ollama 容器日志。");
        } finally {
            persistTerminal(job);
            activePull.compareAndSet(job.id,null);
        }
    }

    private void pruneJobs() {
        if(jobs.size()<=30)return;
        jobs.values().stream().filter(j->"SUCCEEDED".equals(j.view().state())||"FAILED".equals(j.view().state()))
            .sorted(Comparator.comparing(j->j.view().updatedAt())).limit(Math.max(0,jobs.size()-20))
            .forEach(j->jobs.remove(j.id,j));
    }

    @PreDestroy void close(){pullExecutor.shutdownNow();}

    /** Publish immutable snapshots atomically; byte counters are for the current layer only. */
    static final class PullJob {
        final String id,model;
        private volatile PullView snapshot;
        PullJob(String id,String model){
            this.id=id;this.model=model;
            snapshot=new PullView(id,model,"QUEUED","等待下载",0,0,null,Instant.now().toString());
        }
        boolean accept(JsonNode item){
            if(!item.isObject()||!item.path("error").isMissingNode()&&!item.path("error").isNull())
                throw new IllegalArgumentException("Invalid download response");
            String raw=optionalText(item,"status",256);
            if(raw==null||raw.isBlank()||raw.codePoints().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Invalid status");
            boolean success="success".equalsIgnoreCase(raw);
            Long done=nonnegative(item,"completed",false),total=nonnegative(item,"total",false);
            long d=0,t=0;
            if(!success&&done!=null&&total!=null){
                if(done>total||total>9007199254740991L)throw new IllegalArgumentException("Invalid download size");
                d=done;t=total;
            }
            // Use generic status, not untrusted upstream text or layer identifiers.
            String phase=success?"下载完成":t>0?"下载模型文件层":"准备、校验或写入模型";
            snapshot=new PullView(id,model,success?"SUCCEEDED":"PULLING",phase,d,t,null,Instant.now().toString());
            return success;
        }
        void fail(String message){snapshot=new PullView(id,model,"FAILED","下载失败",0,0,message,Instant.now().toString());}
        PullView view(){return snapshot;}
    }
}
