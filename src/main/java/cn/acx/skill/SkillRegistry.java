package cn.acx.skill;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SkillRegistry {
    public record Skill(String id,String name,String description,String instructions,boolean enabled) {}
    public record Install(String id,String name,String description,String instructions) {}
    private final JdbcTemplate jdbc;
    public SkillRegistry(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public List<Skill> list(){
        return jdbc.query("SELECT id,name,description,instructions,enabled FROM acx_skills ORDER BY id",
            (rs,n)->new Skill(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getBoolean(5)));
    }
    public Skill install(Install s){
        if(s==null || s.id()==null || !s.id().matches("[a-z0-9][a-z0-9-]{1,62}") ||
           !valid(s.name(),100)||!valid(s.description(),1000)||!valid(s.instructions(),12000))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"技能字段无效");
        int n=jdbc.update("INSERT INTO acx_skills(id,name,description,instructions,enabled) VALUES (?,?,?,?,false) ON CONFLICT(id) DO NOTHING",
            s.id(),s.name().strip(),s.description().strip(),s.instructions().strip());
        if(n==0) throw new ResponseStatusException(HttpStatus.CONFLICT,"技能 ID 已存在");
        return new Skill(s.id(),s.name().strip(),s.description().strip(),s.instructions().strip(),false);
    }
    public record Edit(String name,String description,String instructions) {}
    public Skill edit(String id, Edit s){
        if(s==null||!valid(s.name(),100)||!valid(s.description(),1000)||!valid(s.instructions(),12000))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"技能字段无效");
        if(jdbc.update("UPDATE acx_skills SET name=?,description=?,instructions=?,enabled=false WHERE id=?",
            s.name().strip(),s.description().strip(),s.instructions().strip(),id)==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"技能不存在");
        return new Skill(id,s.name().strip(),s.description().strip(),s.instructions().strip(),false);
    }
    public void remove(String id){
        if(jdbc.update("DELETE FROM acx_skills WHERE id=? AND enabled=false",id)==0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"技能不存在或仍在启用，请先停用");
    }
    public void enable(String id, boolean enabled){
        if(jdbc.update("UPDATE acx_skills SET enabled=? WHERE id=?",enabled,id)==0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"技能不存在");
    }
    public List<Skill> select(String text,List<String> requested){
        var active=list().stream().filter(Skill::enabled).toList();
        if(requested!=null&&!requested.isEmpty()){
            if(requested.size()>3 || requested.stream().anyMatch(id->id==null||id.isBlank()) || new HashSet<>(requested).size()!=requested.size())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"每次最多选择三个不同技能");
            return requested.stream().map(id->active.stream().filter(s->s.id().equals(id)).findFirst()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.BAD_REQUEST,"技能未启用或不存在"))).toList();
        }
        return active.stream().filter(s->score(s,text)>0)
            .sorted(Comparator.<Skill>comparingInt(s->score(s,text)).reversed().thenComparing(Skill::id))
            .limit(3).toList();
    }
    static int score(Skill skill,String text){
        if(text==null||text.isBlank())return 0;
        String input=normalize(text);
        return (int)Arrays.stream(normalize(skill.name()+" "+skill.description()+" "+skill.id())
            .split("[\\s\\p{Punct}，。；、：！？（）]+")).filter(t->t.length()>=2 && input.contains(t)).distinct().count();
    }
    private static String normalize(String value){
        return java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
    static boolean valid(String x,int n){return x!=null&&!x.isBlank()&&x.length()<=n;}
}
