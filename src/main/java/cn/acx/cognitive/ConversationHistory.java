package cn.acx.cognitive;
import cn.acx.model.ModelGateway;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
/** Validates client-supplied chat turns. Only alternating user/assistant turns are accepted. */
public final class ConversationHistory {
 public static final int MAX_TURNS=12,MAX_CHARS=6000;
 public record Turn(String role,String content){}
 private ConversationHistory(){}
 public static List<Turn> validate(List<Turn> raw){
  if(raw==null||raw.isEmpty())return List.of();
  if(raw.size()>MAX_TURNS)throw invalid("历史消息最多保留12条");
  int chars=0;String expected="user";var clean=new ArrayList<Turn>(raw.size());
  for(var turn:raw){
   if(turn==null||!expected.equals(turn.role())||turn.content()==null||turn.content().isBlank()||turn.content().length()>4000||OutputVerification.hasInvalidEncoding(turn.content()))throw invalid("对话历史格式无效，仅允许交替排列的用户与助手消息");
   chars=Math.addExact(chars,turn.content().length());if(chars>MAX_CHARS)throw invalid("对话历史超过6000字符，请新建对话");
   clean.add(new Turn(turn.role(),turn.content()));expected="user".equals(expected)?"assistant":"user";
  }
  if(!"assistant".equals(clean.getLast().role()))throw invalid("历史对话必须以助手回复结束");
  return List.copyOf(clean);
 }
 public static int chars(List<Turn> turns){return turns.stream().mapToInt(t->t.content().length()).sum();}
 public static List<Map<String,String>> messages(List<Turn> turns,String current){
  var result=new ArrayList<Map<String,String>>();for(var turn:turns)result.add(ModelGateway.message(turn.role(),turn.content()));
  result.add(ModelGateway.message("user",current));return List.copyOf(result);
 }
 private static ResponseStatusException invalid(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
}
