package cn.acx.context;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmbeddingGateway {
    private final String url,model,key;
    private final int dimensions;
    @Value("${ACX_EMBEDDING_REVISION:1}") private String revision="1";
    private final RestClient client;
    private final Semaphore slot=new Semaphore(1);
    public record Status(boolean configured,String model,int dimensions,String transport,int activeRequests){}
    public EmbeddingGateway(@Value("${ACX_EMBEDDING_URL:}") String url,
                            @Value("${ACX_EMBEDDING_MODEL:}") String model,
                            @Value("${ACX_EMBEDDING_KEY:}") String key,
                            @Value("${ACX_EMBEDDING_DIMENSIONS:768}") int dimensions){
        if(dimensions<1||dimensions>VectorRanking.MAX_DIMENSIONS)throw new IllegalArgumentException("Invalid embedding dimensions");
        if(url.isBlank()!=model.isBlank())throw new IllegalArgumentException("Embedding URL and model must be configured together");
        if(!url.isBlank()){
            URI uri=URI.create(url);
            if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null||!Set.of("http","https").contains(uri.getScheme())||(!key.isBlank()&&!"https".equals(uri.getScheme())))throw new IllegalArgumentException("Invalid embedding endpoint");
        }
        this.url=url.replaceAll("/+$","");this.model=model;this.key=key;this.dimensions=dimensions;
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(Duration.ofSeconds(40));
        client=RestClient.builder().requestFactory(factory).build();
    }
    public String fingerprint(){
        if(url.isBlank())return "";
        try{
            var digest=java.security.MessageDigest.getInstance("SHA-256");
            for(String part:List.of(url,model,Integer.toString(dimensions),revision)){
                byte[] bytes=part.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public Status status(){return new Status(!url.isBlank(),model,dimensions,url.isBlank()?"NONE":URI.create(url).getScheme().toUpperCase(Locale.ROOT),1-slot.availablePermits());}
    public double[] embed(String text){
        if(url.isBlank())throw new ResponseStatusException(HttpStatus.CONFLICT,"尚未配置 Embedding 模型");
        if(text==null||text.isBlank()||text.length()>16000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"向量输入长度不合法");
        if(!slot.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"向量模型正在执行");
        try{
            var request=client.post().uri(url+"/embeddings").contentType(MediaType.APPLICATION_JSON).body(Map.of("model",model,"input",text,"encoding_format","float"));
            if(!key.isBlank())request.header("Authorization","Bearer "+key);
            return decode(request.retrieve().body(Map.class),dimensions);
        }catch(RestClientResponseException e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"向量供应商请求失败 (HTTP "+e.getStatusCode().value()+")");}
        catch(RestClientException|IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"向量连接或响应格式异常");}
        finally{slot.release();}
    }
    static double[] decode(Map<?,?> response,int dimensions){
        if(response==null||!(response.get("data") instanceof List<?> data)||data.size()!=1||!(data.getFirst() instanceof Map<?,?> row)||!(row.get("embedding") instanceof List<?> vector)||vector.size()!=dimensions)throw new IllegalArgumentException("Invalid embedding response");
        if(!(row.get("index") instanceof Number index)||index.doubleValue()!=0)throw new IllegalArgumentException("Invalid embedding index");
        var values=new double[dimensions];
        for(int i=0;i<dimensions;i++){
            if(!(vector.get(i) instanceof Number n))throw new IllegalArgumentException("Invalid embedding value");
            values[i]=n.doubleValue();
        }
        return VectorRanking.normalize(values);
    }
}
