package cn.acx.model;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class OllamaDetailsTest {
 @Test void usesOfficialHttpMethodsAndReturnsOnlySelectedMetadata() throws Exception {
   var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
   var method=new AtomicReference<String>();
   var sent=new AtomicReference<String>();
   server.createContext("/api/delete",x->{method.set(x.getRequestMethod());sent.set(new String(x.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));x.sendResponseHeaders(200,-1);x.close();});
   server.createContext("/api/show",x->{
     method.set(x.getRequestMethod());sent.set(new String(x.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
     byte[] data="{\"details\":{\"format\":\"gguf\",\"quantization_level\":\"Q4_K_M\"},\"model_info\":{\"general.architecture\":\"qwen\",\"qwen.context_length\":32768},\"capabilities\":[\"completion\",\"tools\"],\"modelfile\":\"private path\"}".getBytes(StandardCharsets.UTF_8);
     x.sendResponseHeaders(200,data.length);try(var out=x.getResponseBody()){out.write(data);}
   });
   server.start();var service=new OllamaService("http://127.0.0.1:"+server.getAddress().getPort());
   var json=JsonMapper.builder().build();
   try{
     assertThrows(ResponseStatusException.class,()->service.deleteModel(".."));
     assertNull(method.get());
     service.deleteModel("m:latest");assertEquals("DELETE",method.get());assertEquals("m:latest",json.readTree(sent.get()).path("model").asText());
     var detail=service.inspect("m:latest");
     assertEquals("POST",method.get());assertFalse(json.readTree(sent.get()).path("verbose").asBoolean(true));
     assertEquals(32768L,detail.contextLength());assertEquals("Q4_K_M",detail.quantizationLevel());assertEquals(java.util.List.of("completion","tools"),detail.capabilities());
     assertFalse(json.writeValueAsString(detail).contains("private path"));
   }finally{service.close();server.stop(0);}
 }
 @Test void protectsImplicitLatestAliasesConservatively(){
    assertTrue(OllamaService.sameTag("qwen","QWEN:latest"));
    assertTrue(OllamaService.sameTag("registry:5000/ns/model","registry:5000/ns/model:latest"));
    assertFalse(OllamaService.sameTag("qwen:4b","qwen:8b"));
    assertFalse(OllamaService.sameTag(null,"qwen"));
 }
 @Test void distinguishesUnknownAndMalformedMetadata(){
   var json=JsonMapper.builder().build();
   var detail=OllamaService.parseDetails("m",json.readTree("{\"details\":{}}"));
   assertNull(detail.contextLength());assertNull(detail.capabilities());
   assertThrows(IllegalArgumentException.class,()->OllamaService.parseDetails("m",json.readTree("{}")));
   assertThrows(IllegalArgumentException.class,()->OllamaService.parseDetails("m",json.readTree("{\"details\":{},\"model_info\":{\"general.architecture\":\"qwen\",\"qwen.context_length\":-1}}")));
 }
}
