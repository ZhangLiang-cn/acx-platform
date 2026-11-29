package cn.acx.model;

import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
@org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization
public class ModelConfigurationService {
    public record Create(String name,String url,String apiKey){}
    public record Endpoint(String url,String type){}
    private final JdbcTemplate jdbc;
    private final ModelGateway gateway;
    private final byte[] key;
    private final List<Endpoint> endpoints;
    private final SecureRandom random=new SecureRandom();

    public ModelConfigurationService(JdbcTemplate jdbc,ModelGateway gateway,
        @Value("${ACX_CREDENTIAL_KEY:}") String encodedKey,
        @Value("${ACX_ALLOWED_PROVIDER_URLS:}") String allowed) {
        this.jdbc=jdbc;this.gateway=gateway;
        if(encodedKey.isBlank())key=null;
        else{
            key=Base64.getDecoder().decode(encodedKey);
            if(key.length!=32)throw new IllegalArgumentException("ACX_CREDENTIAL_KEY must be 32 random bytes encoded as Base64");
        }
        var list=new ArrayList<Endpoint>();
        for(String raw:allowed.split(",")){
            if(raw.isBlank())continue;
            String url=raw.strip().replaceAll("/+$","");
            var uri=java.net.URI.create(url);
            if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null||
                !Set.of("http","https").contains(uri.getScheme()))throw new IllegalArgumentException("Invalid allowed provider URL");
            list.add(new Endpoint(url,uri.getScheme().equals("https")?"CLOUD":"LOCAL"));
        }
        endpoints=List.copyOf(list.stream().distinct().toList());
    }
    @PostConstruct void restore(){
        var rows=jdbc.queryForList("SELECT id,name,url,encrypted_key FROM acx_custom_models");
        if(!rows.isEmpty()&&key==null)throw new IllegalStateException("Existing model credentials require ACX_CREDENTIAL_KEY");
        for(var row:rows){
            String id=(String)row.get("id"),url=(String)row.get("url");
            var endpoint=endpoints.stream().filter(e->e.url().equals(url)).findFirst();
            if(endpoint.isPresent())gateway.registerConfigured(id,(String)row.get("name"),url,
                decrypt((String)row.get("encrypted_key"),id),endpoint.get().type());
        }
    }
    public Map<String,Object> options(){return Map.of("enabled",key!=null&&!endpoints.isEmpty(),"endpoints",endpoints);}
    private static final String BUNDLED_OLLAMA="http://ollama:11434/v1";
    public record BundledRegistration(String id,String model,boolean created){}
    /** Shares the configuration monitor with create/edit/delete and file deletion.
     * Only the explicitly allowed bundled service can be registered by this shortcut. */
    public synchronized BundledRegistration registerBundled(OllamaService ollama,String model){
        String name=OllamaService.validateModelName(model);
        if(key==null||endpoints.stream().noneMatch(e->BUNDLED_OLLAMA.equals(e.url())&&"LOCAL".equals(e.type())))
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"内置 Ollama 接入未启用，请检查服务端授权配置");
        var status=ollama.status();
        if(!status.available())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"无法核验本地模型库");
        var installed=status.models().stream().filter(m->OllamaService.sameTag(m.name(),name)).findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"模型未安装，请先下载"));
        var existing=gateway.list().stream().filter(m->"LOCAL".equals(m.type())&&OllamaService.sameTag(m.name(),installed.name())).findFirst();
        if(existing.isPresent())return new BundledRegistration(existing.get().id(),installed.name(),false);
        return new BundledRegistration(create(new Create(installed.name(),BUNDLED_OLLAMA,"")),installed.name(),true);
    }
    public synchronized void deleteBundledFile(OllamaService ollama,String model){
        String name=OllamaService.validateModelName(model);
        gateway.withLocalMaintenance(()->{
            if(gateway.list().stream().anyMatch(m->"LOCAL".equals(m.type())&&OllamaService.sameTag(m.name(),name))
                ||jdbc.queryForList("SELECT name FROM acx_custom_models WHERE url=?",String.class,BUNDLED_OLLAMA).stream().anyMatch(n->OllamaService.sameTag(n,name)))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"请先移除 ACX 模型注册，再删除本地文件");
            ollama.deleteModel(name);
            return null;
        });
    }
    public synchronized String create(Create c){
        if(key==null)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"服务器未启用凭据加密");
        if(c==null||c.name()==null||c.name().isBlank()||c.name().length()>200||c.apiKey()==null||c.apiKey().length()>4096)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"模型名称或凭据无效");
        var endpoint=endpoints.stream().filter(e->e.url().equals(c.url())).findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.BAD_REQUEST,"供应商地址不在服务器授权清单中"));
        if(endpoint.type().equals("CLOUD")&&c.apiKey().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"云端模型必须填写供应商官方 API Key");
        if(endpoint.type().equals("LOCAL")&&!c.apiKey().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"HTTP 本地端点不允许传输 API 密钥，请使用 HTTPS");
        if(jdbc.queryForObject("SELECT count(*) FROM acx_custom_models",Long.class)>=100)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"自定义模型数量已达上限");
        String id="custom-"+UUID.randomUUID();
        jdbc.update("INSERT INTO acx_custom_models(id,name,url,encrypted_key) VALUES (?,?,?,?)",id,c.name().strip(),endpoint.url(),encrypt(c.apiKey(),id));
        gateway.registerConfigured(id,c.name().strip(),endpoint.url(),c.apiKey(),endpoint.type());
        return id;
    }
    public record Detail(String id,String name,String url,String type){}
    public synchronized Detail detail(String id){
        if(!id.startsWith("custom-"))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"自定义模型不存在");
        var rows=jdbc.queryForList("SELECT name,url FROM acx_custom_models WHERE id=?",id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"自定义模型不存在");
        String url=(String)rows.getFirst().get("url");
        String type=endpoints.stream().filter(e->e.url().equals(url)).map(Endpoint::type).findFirst().orElse("UNAUTHORIZED");
        return new Detail(id,(String)rows.getFirst().get("name"),url,type);
    }
    public synchronized void edit(String id,Create input){
        if(key==null)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"服务器未启用凭据加密");
        if(input==null||input.name()==null||input.name().isBlank()||input.name().length()>200||input.apiKey()==null||input.apiKey().length()>4096)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"模型名称或凭据无效");
        detail(id);
        var endpoint=endpoints.stream().filter(e->e.url().equals(input.url())).findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.BAD_REQUEST,"供应商地址不在服务器授权清单中"));
        if(endpoint.type().equals("CLOUD")&&input.apiKey().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"云端模型必须填写供应商官方 API Key");
        if(endpoint.type().equals("LOCAL")&&!input.apiKey().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"HTTP 本地端点不允许传输 API 密钥");
        String encrypted=encrypt(input.apiKey(),id);
        synchronized(gateway){
            jdbc.update("DELETE FROM acx_model_probes WHERE model_id=?",id);
            jdbc.update("DELETE FROM acx_model_prices WHERE model_id=?",id);
            jdbc.update("DELETE FROM acx_model_capabilities WHERE model_id=?",id);
            if(jdbc.update("UPDATE acx_custom_models SET name=?,url=?,encrypted_key=? WHERE id=?",input.name().strip(),endpoint.url(),encrypted,id)==0)
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,"自定义模型不存在");
            gateway.registerConfigured(id,input.name().strip(),endpoint.url(),input.apiKey(),endpoint.type());
        }
    }
    public record CredentialUpdate(String apiKey){}
    public synchronized void updateCredential(String id,CredentialUpdate input){
        if(key==null)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"服务器未启用凭据加密");
        if(input==null||input.apiKey()==null||input.apiKey().length()>4096)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"凭据无效");
        if(!id.startsWith("custom-"))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"自定义模型不存在");
        var rows=jdbc.queryForList("SELECT name,url FROM acx_custom_models WHERE id=?",id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"自定义模型不存在");
        String name=(String)rows.getFirst().get("name"),url=(String)rows.getFirst().get("url");
        var endpoint=endpoints.stream().filter(e->e.url().equals(url)).findFirst()
            .orElseThrow(()->new ResponseStatusException(HttpStatus.BAD_REQUEST,"供应商地址不在服务器授权清单中"));
        if(endpoint.type().equals("CLOUD")&&input.apiKey().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"云端模型必须填写供应商官方 API Key");
        if(endpoint.type().equals("LOCAL")&&!input.apiKey().isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"HTTP 本地端点不允许传输 API 密钥");
        String encrypted=encrypt(input.apiKey(),id);
        synchronized(gateway){
            jdbc.update("DELETE FROM acx_model_probes WHERE model_id=?",id);
            if(jdbc.update("UPDATE acx_custom_models SET encrypted_key=? WHERE id=?",encrypted,id)==0)
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,"自定义模型不存在");
            gateway.registerConfigured(id,name,url,input.apiKey(),endpoint.type());
        }
    }
    public synchronized void delete(String id){
        synchronized(gateway){
            if(!id.startsWith("custom-")||jdbc.update("DELETE FROM acx_custom_models WHERE id=?",id)==0)
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,"自定义模型不存在");
            gateway.unregisterConfigured(id);
            jdbc.update("DELETE FROM acx_model_probes WHERE model_id=?",id);
            jdbc.update("DELETE FROM acx_model_prices WHERE model_id=?",id);
            jdbc.update("DELETE FROM acx_model_capabilities WHERE model_id=?",id);
        }
    }
    private String encrypt(String value,String id){
        try{
            byte[] nonce=new byte[12];random.nextBytes(nonce);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));
            byte[] bytes=cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] payload=java.nio.ByteBuffer.allocate(nonce.length+bytes.length).put(nonce).put(bytes).array();
            return Base64.getEncoder().encodeToString(payload);
        }catch(Exception e){throw new IllegalStateException("Credential encryption failed");}
    }
    private String decrypt(String value,String id){
        try{
            byte[] payload=Base64.getDecoder().decode(value);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,Arrays.copyOf(payload,12)));
            cipher.updateAAD(id.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(Arrays.copyOfRange(payload,12,payload.length)),StandardCharsets.UTF_8);
        }catch(Exception e){throw new IllegalStateException("Credential decryption failed; check configured encryption key");}
    }
}
