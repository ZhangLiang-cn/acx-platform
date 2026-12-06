package cn.acx.model;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ModelGateway {
    public record ModelView(String id, String name, String type, String state) {}
    private record Model(String id,String name,String url,String secret,String type) {}
    public record Answer(String content, Long tokens, Long promptTokens, Long completionTokens, String finishReason, long latencyMs) {}
    private final Map<String,Model> models = new java.util.concurrent.ConcurrentSkipListMap<>();
    // Explicitly opted-in direct requests only; the shared admin API is single-tenant.
    private static final int CACHE_LIMIT=128, CACHE_MAX_TEXT=32000;
    private static final long CACHE_TTL_NANOS=Duration.ofMinutes(5).toNanos();
    private record CacheKey(Model model,String prompt,int maxTokens) {}
    private record CacheEntry(String content,long created) {}
    public record CacheResult(Answer answer,boolean cacheHit,int calls,boolean coalesced) {
        public CacheResult(Answer answer,boolean cacheHit,int calls){this(answer,cacheHit,calls,false);}
    }
    public record CacheStatus(int entries,int capacity,int ttlSeconds,long hits,long misses,long coalesced,int inFlight,int waiting,long waitFailed,long queueRejected) {}
    private final Map<CacheKey,CacheEntry> directCache=new LinkedHashMap<>(16,0.75f,true);
    // Monotonic, process-local cooldown. Only actual upstream failures affect automatic routing.
    private final Map<String,Long> routeCooldowns=new HashMap<>();
    static long cooldownSeconds(int status){
        if(Set.of(401,402,403,404).contains(status))return 300;
        return status==408||status==429||status>=500&&status<600?60:0;
    }
    public long routingCooldownRemainingMs(String id){
        synchronized(directCache){
            Long until=routeCooldowns.get(id);
            if(until==null)return 0;
            long remaining=until-System.nanoTime();
            if(remaining<=0){routeCooldowns.remove(id);return 0;}
            return Math.max(1,remaining/1_000_000);
        }
    }
    private void recordRouteOutcome(Model model,long seconds){
        synchronized(directCache){
            if(models.get(model.id)!=model)return;
            if(seconds==0)routeCooldowns.remove(model.id);
            else routeCooldowns.put(model.id,System.nanoTime()+Duration.ofSeconds(seconds).toNanos());
        }
    }
    private long cacheHits,cacheMisses,cacheCoalesced,cacheWaitFailed,cacheQueueRejected;
    private static final int MAX_CACHE_WAITERS=32;
    private int cacheWaiters;
    private record FlightKey(CacheKey key,long generation) {}
    private final Map<FlightKey,java.util.concurrent.CompletableFuture<Answer>> cacheFlights=new HashMap<>();
    private final RestClient client;
    private final Semaphore slots, localSlots;
    private final GatewayPerformance performance=new GatewayPerformance();
    public GatewayPerformance.Snapshot performance(){return performance.snapshot();}
    private final int localConcurrencyLimit;
    private final java.util.concurrent.atomic.LongAdder accepted=new java.util.concurrent.atomic.LongAdder(), rejected=new java.util.concurrent.atomic.LongAdder(), succeeded=new java.util.concurrent.atomic.LongAdder(), failed=new java.util.concurrent.atomic.LongAdder();
    private final java.util.concurrent.atomic.LongAdder knownUsageRequests=new java.util.concurrent.atomic.LongAdder(), unknownUsageRequests=new java.util.concurrent.atomic.LongAdder();
    private final java.util.concurrent.atomic.AtomicReference<java.math.BigInteger> observedTokens=new java.util.concurrent.atomic.AtomicReference<>(java.math.BigInteger.ZERO);
    private final int concurrencyLimit, connectTimeoutSeconds, readTimeoutSeconds;
    public record RuntimeLimits(int concurrencyLimit,int activeRequests,int connectTimeoutSeconds,int readTimeoutSeconds) {}
    public record RuntimeCounters(long accepted,long rejected,long succeeded,long failed,long knownUsageRequests,long unknownUsageRequests,String observedTokens) {
        public RuntimeCounters(long accepted,long rejected,long succeeded,long failed){this(accepted,rejected,succeeded,failed,0,0,"0");}
    }
    private boolean localMaintenance;
    public record LocalRuntime(int concurrencyLimit,int activeRequests,int inferenceSlots,int maintenanceSlots,boolean maintenanceActive) {}
    public LocalRuntime localRuntime(){
        synchronized(localSlots){
            int occupied=localConcurrencyLimit-localSlots.availablePermits();
            return new LocalRuntime(localConcurrencyLimit,occupied,localMaintenance?0:occupied,localMaintenance?occupied:0,localMaintenance);
        }
    }
    private boolean acquireLocalInference(){synchronized(localSlots){return localSlots.tryAcquire();}}
    private void releaseLocalInference(){synchronized(localSlots){localSlots.release();}}
    /** Reserve every local slot atomically for a bounded administrative mutation.
     * This gates ACX gateway inference only, not direct access to other runtimes. */
    public <T> T withLocalMaintenance(java.util.function.Supplier<T> operation){
        synchronized(localSlots){
            if(!localSlots.tryAcquire(localConcurrencyLimit))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"本地推理或维护操作正在进行，请等待结束后刷新状态");
            localMaintenance=true;
        }
        try{return operation.get();}
        finally{synchronized(localSlots){localMaintenance=false;localSlots.release(localConcurrencyLimit);}}
    }
    public RuntimeCounters runtimeCounters(){return new RuntimeCounters(accepted.sum(),rejected.sum(),succeeded.sum(),failed.sum(),knownUsageRequests.sum(),unknownUsageRequests.sum(),observedTokens.get().toString());}
    public RuntimeLimits runtimeLimits(){return new RuntimeLimits(concurrencyLimit,concurrencyLimit-slots.availablePermits(),connectTimeoutSeconds,readTimeoutSeconds);}
    public ModelGateway(String cloudUrl,String cloudModel,String cloudKey,String localUrl,String localModel,String localKey){
        this(cloudUrl,cloudModel,cloudKey,localUrl,localModel,localKey,2,8,40);
    }
    public ModelGateway(String cloudUrl,String cloudModel,String cloudKey,String localUrl,String localModel,String localKey,int concurrencyLimit,int connectTimeoutSeconds,int readTimeoutSeconds){
        this(cloudUrl,cloudModel,cloudKey,localUrl,localModel,localKey,concurrencyLimit,connectTimeoutSeconds,readTimeoutSeconds,1);
    }
    @org.springframework.beans.factory.annotation.Autowired
    public ModelGateway(@Value("${ACX_CLOUD_URL:}") String cloudUrl,
                        @Value("${ACX_CLOUD_MODEL:}") String cloudModel,
                        @Value("${ACX_CLOUD_KEY:}") String cloudKey,
                        @Value("${ACX_LOCAL_URL:}") String localUrl,
                        @Value("${ACX_LOCAL_MODEL:}") String localModel,
                        @Value("${ACX_LOCAL_KEY:}") String localKey,
                        @Value("${ACX_MODEL_CONCURRENCY:2}") int concurrencyLimit,
                        @Value("${ACX_CONNECT_TIMEOUT_SECONDS:8}") int connectTimeoutSeconds,
                        @Value("${ACX_READ_TIMEOUT_SECONDS:40}") int readTimeoutSeconds,
                        @Value("${ACX_LOCAL_CONCURRENCY:1}") int localConcurrencyLimit) {
        if(localConcurrencyLimit<1||localConcurrencyLimit>concurrencyLimit||concurrencyLimit<1||concurrencyLimit>32||connectTimeoutSeconds<1||connectTimeoutSeconds>60||readTimeoutSeconds<1||readTimeoutSeconds>240)
            throw new IllegalArgumentException("Invalid ACX model gateway resource limits");
        this.concurrencyLimit=concurrencyLimit;
        this.connectTimeoutSeconds=connectTimeoutSeconds;
        this.readTimeoutSeconds=readTimeoutSeconds;
        this.slots=new Semaphore(concurrencyLimit,true);
        this.localConcurrencyLimit=localConcurrencyLimit;
        this.localSlots=new Semaphore(localConcurrencyLimit,true);
        add("cloud",cloudModel,cloudUrl,cloudKey,"CLOUD");
        add("local",localModel,localUrl,localKey,"LOCAL");
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(connectTimeoutSeconds))
            .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(readTimeoutSeconds));
        client = RestClient.builder().requestFactory(factory).build();
    }
    private void add(String id,String name,String url,String key,String type) {
        if (name.isBlank() || url.isBlank()) return;
        if(key==null)throw new IllegalArgumentException("Missing credential for "+id);
        if(type.equals("LOCAL") && !key.isBlank() && !url.startsWith("https://"))
            throw new IllegalArgumentException("Plain HTTP local provider must not transmit credentials: "+id);
        URI uri = URI.create(url);
        if (uri.getHost()==null || uri.getUserInfo()!=null || uri.getQuery()!=null || uri.getFragment()!=null
            || !Set.of("http","https").contains(uri.getScheme())
            || (type.equals("CLOUD") && !uri.getScheme().equals("https")))
            throw new IllegalArgumentException("Invalid provider URL for "+id);
        synchronized(directCache){models.put(id,new Model(id,name,url.replaceAll("/+$",""),key,type));routeCooldowns.remove(id);directCache.keySet().removeIf(k->k.model.id.equals(id));cacheGeneration++;}
    }
    // Only called by the authenticated, server-allowlisted configuration service.
    void registerConfigured(String id,String name,String url,String key,String type){
        if(!id.startsWith("custom-")) throw new IllegalArgumentException("Invalid custom model ID");
        add(id,name,url,key,type);
    }
    void unregisterConfigured(String id){
        if(id.startsWith("custom-")) synchronized(directCache){models.remove(id);routeCooldowns.remove(id);directCache.keySet().removeIf(k->k.model.id.equals(id));cacheGeneration++;}
    }
    public List<ModelView> list() {
        return models.values().stream().map(m -> new ModelView(m.id,m.name,m.type,"CONFIGURED")).toList();
    }
    public Object configurationIdentity(String id){return models.get(id);}
    // Stable fingerprint of non-secret routing configuration, NOT the provider's weight version.
    // API keys deliberately never enter the fingerprint or evaluation records.
    public static String evaluationFingerprint(Object identity){
        if(!(identity instanceof Model m))return null;
        try{
            var digest=java.security.MessageDigest.getInstance("SHA-256");
            for(String part:List.of("acx-endpoint-v1",m.id,m.name,m.type,m.url)){
                byte[] bytes=part.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException("SHA-256 unavailable",e);}
    }
    public String modelName(String id) { return require(id).name; }
    private Model require(String id) {
        Model m=models.get(id);
        if(m==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"模型未配置");
        return m;
    }
    public static Map<String,String> message(String role,String content) {
        return Map.of("role",role,"content",content);
    }
    private void expireCache(long now){directCache.values().removeIf(v->now-v.created>=CACHE_TTL_NANOS);}
    public CacheStatus cacheStatus(){synchronized(directCache){expireCache(System.nanoTime());return new CacheStatus(directCache.size(),CACHE_LIMIT,300,cacheHits,cacheMisses,cacheCoalesced,cacheFlights.size(),cacheWaiters,cacheWaitFailed,cacheQueueRejected);}}
    public void clearCache(){synchronized(directCache){directCache.clear();cacheGeneration++;}}
    private long cacheGeneration;
    public CacheResult generateDirectCached(String id,String prompt,int maxTokens){
        if(maxTokens<1||maxTokens>2048||prompt==null||prompt.isBlank()||prompt.length()>16000)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"缓存请求参数不合法");
        Model model;CacheKey key;long generation;FlightKey flightKey;
        java.util.concurrent.CompletableFuture<Answer> flight;boolean leader;
        synchronized(directCache){
            model=require(id);key=new CacheKey(model,prompt,maxTokens);generation=cacheGeneration;
            long now=System.nanoTime();expireCache(now);
            CacheEntry hit=directCache.get(key);
            if(hit!=null){cacheHits++;return new CacheResult(new Answer(hit.content,0L,0L,0L,"stop",0),true,0);}
            flightKey=new FlightKey(key,generation);flight=cacheFlights.get(flightKey);leader=flight==null;
            if(leader){
                if(cacheFlights.size()>=32){cacheQueueRejected++;throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"缓存执行队列已满");}
                cacheMisses++;flight=new java.util.concurrent.CompletableFuture<>();cacheFlights.put(flightKey,flight);
            }else{
                if(cacheWaiters>=MAX_CACHE_WAITERS){cacheQueueRejected++;throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"缓存等待队列已满");}
                cacheWaiters++;
            }
        }
        if(!leader){
            long started=System.nanoTime();boolean returned=false;
            try{
                Answer shared=flight.get(connectTimeoutSeconds+readTimeoutSeconds+5L,java.util.concurrent.TimeUnit.SECONDS);
                synchronized(directCache){cacheCoalesced++;}returned=true;
                return new CacheResult(new Answer(shared.content,0L,0L,0L,shared.finishReason,(System.nanoTime()-started)/1_000_000),false,0,true);
            }catch(java.util.concurrent.TimeoutException e){throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT,"合并请求等待超时，原请求可能仍在运行");}
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"合并请求等待已中断");}
            catch(java.util.concurrent.ExecutionException e){if(e.getCause() instanceof ResponseStatusException status)throw status;throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"合并请求执行失败");}
            finally{synchronized(directCache){cacheWaiters--;if(!returned)cacheWaitFailed++;}}
        }
        try{
        Answer answer=generate(model,List.of(message("user",prompt)),maxTokens);
        if(cn.acx.cognitive.OutputVerification.hasVisibleOutput(answer.content)
            &&!cn.acx.cognitive.OutputVerification.hasInvalidEncoding(answer.content)
            &&"stop".equals(answer.finishReason)&&answer.content.length()<=CACHE_MAX_TEXT){
            synchronized(directCache){
                if(generation==cacheGeneration&&models.get(id)==model){
                    directCache.put(key,new CacheEntry(answer.content,System.nanoTime()));
                    while(directCache.size()>CACHE_LIMIT)directCache.remove(directCache.keySet().iterator().next());
                }
            }
        }
        flight.complete(answer);
        return new CacheResult(answer,false,1);
        }catch(RuntimeException|Error e){flight.completeExceptionally(e);throw e;}
        finally{synchronized(directCache){cacheFlights.remove(flightKey,flight);}}
    }
    public Answer generate(String id,List<Map<String,String>> messages,int maxTokens) {
        return generate(require(id),messages,maxTokens);
    }
    public Answer generateForConfiguration(String id,Object identity,List<Map<String,String>> messages,int maxTokens) {
        Model m=require(id);
        if(m!=identity)throw new ResponseStatusException(HttpStatus.CONFLICT,"评测模型配置已变化，请重新开始实验");
        return generate(m,messages,maxTokens);
    }
    public Answer generateForModelName(String id,String expectedName,List<Map<String,String>> messages,int maxTokens) {
        Model m=require(id);
        if(!Objects.equals(m.name,expectedName))throw new ResponseStatusException(HttpStatus.CONFLICT,"任务模型名称已变化，请重新创建任务");
        return generate(m,messages,maxTokens);
    }
    /** Raised only before any provider request was submitted. A provider's own 429 is not this type. */
    public static final class InferenceCapacityUnavailable extends ResponseStatusException {
        public InferenceCapacityUnavailable(String message) { super(HttpStatus.TOO_MANY_REQUESTS,message); }
    }
    private Answer generate(Model m,List<Map<String,String>> messages,int maxTokens) {
        if(maxTokens<1 || maxTokens>2048) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"输出预算不合法");
        boolean local=m.type.equals("LOCAL");
        if(local&&!acquireLocalInference()){rejected.increment();throw new InferenceCapacityUnavailable("本地模型并发已满");}
        if(!slots.tryAcquire()){if(local)releaseLocalInference();rejected.increment();throw new InferenceCapacityUnavailable("推理并发已满");}
        accepted.increment();
        boolean completed=false;
        Long observedOutput=null;
        long start=System.nanoTime();
        try {
            Map<String,Object> body=Map.of("model",m.name,"messages",messages,"stream",false,"max_tokens",maxTokens);
            var request=client.post().uri(m.url+"/chat/completions").contentType(org.springframework.http.MediaType.APPLICATION_JSON).accept(org.springframework.http.MediaType.APPLICATION_JSON).body(body);
            if(!m.secret.isBlank()) request.header("Authorization","Bearer "+m.secret);
            Map<?,?> response=request.retrieve().body(Map.class);
            if(response==null || !(response.get("choices") instanceof List<?> choices) || choices.isEmpty()
                || !(choices.getFirst() instanceof Map<?,?> choice) || !(choice.get("message") instanceof Map<?,?> msg)
                || !(msg.get("content") instanceof String content))
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"供应商未返回文本结果");
            Map<?,?> usage=response.get("usage") instanceof Map<?,?> u?u:Map.of();
            Long prompt=number(usage.get("prompt_tokens")),completion=number(usage.get("completion_tokens"));
            Long total=number(usage.get("total_tokens"));
            if(total==null && prompt!=null && completion!=null && !usage.containsKey("total_tokens")) {
                try { total=Math.addExact(prompt,completion); } catch(ArithmeticException ignored) { /* unknown */ }
            }
            // A contradictory reported total cannot be used for cost or efficiency analysis.
            if(total!=null && prompt!=null && completion!=null) {
                try { if(total!=Math.addExact(prompt,completion)) total=null; }
                catch(ArithmeticException e) { total=null; }
            }
            if(total!=null){var amount=java.math.BigInteger.valueOf(total);observedTokens.updateAndGet(v->v.add(amount));knownUsageRequests.increment();}
            else unknownUsageRequests.increment();
            observedOutput=total!=null?completion:null;
            completed=true;
            recordRouteOutcome(m,0);
            return new Answer(content,total,prompt,
                completion,choice.get("finish_reason") instanceof String f?f:null,
                (System.nanoTime()-start)/1_000_000);
        } catch (RestClientResponseException e) {
            int status=e.getStatusCode().value();
            throw providerFailure(m,status);
        } catch(RestClientException e) {
            recordRouteOutcome(m,60);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"供应商连接、超时或响应解析异常");
        } finally { if(completed)succeeded.increment();else failed.increment();slots.release();if(local)releaseLocalInference();performance.record(local,false,completed,System.nanoTime()-start,observedOutput,null); }
    }

    private ResponseStatusException providerFailure(Model m,int status){
        long cooldown=cooldownSeconds(status);if(cooldown>0)recordRouteOutcome(m,cooldown);
        String message=switch(status) {
            case 400,422 -> "供应商不接受当前请求参数或模型配置";
            case 401 -> "模型认证失败，请检查 API Key";
            case 403 -> "模型访问权限不足";
            case 402 -> "模型余额或支付异常";
            case 404 -> "模型或接口地址不存在";
            case 429 -> "供应商限流或配额不足";
            case 408,504 -> "供应商请求超时";
            case 500,502,503 -> "供应商服务暂时异常";
            case 413 -> "供应商拒绝过大的请求，请缩减输入上下文";
            case 415 -> "供应商不支持当前请求格式，请检查接口兼容性";
            default -> status>=500&&status<600?"供应商服务暂时异常":"供应商请求失败";
        };
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,message+" (HTTP "+status+")");
    }
    public record StreamAnswer(String content,Long tokens,Long promptTokens,Long completionTokens,String finishReason,long latencyMs,Long firstTextMs) {}
    public StreamAnswer stream(String id,List<Map<String,String>> messages,int maxTokens,java.util.function.Consumer<String> delta){
        Model m=require(id);
        if(maxTokens<1||maxTokens>2048)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"输出预算不合法");
        Objects.requireNonNull(delta);
        boolean local=m.type.equals("LOCAL");
        if(local&&!acquireLocalInference()){rejected.increment();throw new InferenceCapacityUnavailable("本地模型并发已满");}
        if(!slots.tryAcquire()){if(local)releaseLocalInference();rejected.increment();throw new InferenceCapacityUnavailable("推理并发已满");}
        accepted.increment();boolean completed=false;long started=System.nanoTime();
        Long observedOutput=null,firstText=null;
        try{
            var request=client.post().uri(m.url+"/chat/completions").contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .accept(org.springframework.http.MediaType.TEXT_EVENT_STREAM)
                .body(Map.of("model",m.name,"messages",messages,"stream",true,"max_tokens",maxTokens));
            if(!m.secret.isBlank())request.header("Authorization","Bearer "+m.secret);
            StreamAnswer result=request.exchange((req,res)->{
                if(!res.getStatusCode().is2xxSuccessful())throw providerFailure(m,res.getStatusCode().value());
                var type=res.getHeaders().getContentType();
                if(type==null||!org.springframework.http.MediaType.TEXT_EVENT_STREAM.isCompatibleWith(type))
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"供应商未返回 SSE 流，请使用非流式模式");
                var decoder=new StreamChunks(delta,started);
                try(var reader=new java.io.InputStreamReader(res.getBody(),java.nio.charset.StandardCharsets.UTF_8)){
                    var frames=SseFrames.read(reader,decoder::accept);
                    if(!frames.done())throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"流式响应未正常结束，已接收文本可能不完整");
                    return decoder.finish();
                }
            });
            if(result.tokens()!=null){var amount=java.math.BigInteger.valueOf(result.tokens());observedTokens.updateAndGet(v->v.add(amount));knownUsageRequests.increment();}
            else unknownUsageRequests.increment();
            observedOutput=result.tokens()!=null?result.completionTokens():null;
            firstText=result.firstTextMs();
            completed=true;recordRouteOutcome(m,0);return result;
        }catch(RestClientResponseException e){throw providerFailure(m,e.getStatusCode().value());}
        catch(RestClientException e){recordRouteOutcome(m,60);throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"供应商流式连接、读取或协议解析异常");}
        finally{if(completed)succeeded.increment();else failed.increment();slots.release();if(local)releaseLocalInference();performance.record(local,true,completed,System.nanoTime()-started,observedOutput,firstText);}
    }
    static Long number(Object o) {
        if(!(o instanceof Number n)) return null;
        try {
            long value=new java.math.BigDecimal(n.toString()).longValueExact();
            return value>=0?value:null;
        } catch(NumberFormatException|ArithmeticException e) { return null; }
    }
}
