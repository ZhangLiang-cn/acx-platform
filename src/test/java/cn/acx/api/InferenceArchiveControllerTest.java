package cn.acx.api;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InferenceArchiveControllerTest {
    private static final String KEY="0123456789abcdef0123456789abcdef";
    private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
    private final PlatformTransactionManager manager=mock(PlatformTransactionManager.class);
    private final InferenceArchiveController api=new InferenceArchiveController(jdbc,manager,KEY);
    private void status(int expected,org.junit.jupiter.api.function.Executable action){
        assertEquals(expected,assertThrows(ResponseStatusException.class,action).getStatusCode().value());
    }
    @Test void allEndpointsRejectWrongKeyBeforeDatabaseAccess(){
        UUID id=UUID.randomUUID();
        status(401,()->api.list(null,0,20));
        status(401,()->api.detail("wrong",id));
        status(401,()->api.save("wrong",null));
        status(401,()->api.delete("wrong",id));
        verifyNoInteractions(jdbc,manager);
    }
    @Test void rejectsWeakServerKey(){
        var weak=new InferenceArchiveController(jdbc,manager,"short");
        status(401,()->weak.list("short",0,20));
        verifyNoInteractions(jdbc,manager);
    }
    @Test void validatesPaginationBeforeDatabaseAccess(){
        status(400,()->api.list(KEY,-1,20));
        status(400,()->api.list(KEY,1001,20));
        status(400,()->api.list(KEY,0,0));
        status(400,()->api.list(KEY,0,51));
        verifyNoInteractions(jdbc,manager);
    }
    @Test void searchRejectsUnauthorizedAndInvalidFilters(){
        status(401,()->api.search("wrong","","ALL","",0,20));
        status(400,()->api.search(KEY,"a".repeat(201),"ALL","",0,20));
        status(400,()->api.search(KEY,"","invalid","",0,20));
        status(400,()->api.search(KEY,"","ALL","m".repeat(201),0,20));
        status(400,()->api.search(KEY,"","ALL","",-1,20));
        status(400,()->api.search(KEY,"","ALL","",0,51));
        verifyNoInteractions(jdbc,manager);
    }
    @Test void validatesSaveBeforeStartingTransaction(){
        status(400,()->api.save(KEY,null));
        status(400,()->api.save(KEY,new InferenceArchiveController.Save("m","invalid","p","a",null,null)));
        status(400,()->api.save(KEY,new InferenceArchiveController.Save("m","direct"," ","a",null,null)));
        status(400,()->api.save(KEY,new InferenceArchiveController.Save("m","direct","p","a",-1L,null)));
        status(400,()->api.save(KEY,new InferenceArchiveController.Save("m","direct","p","a",0L,-1L)));
        status(400,()->api.save(KEY,new InferenceArchiveController.Save("m","direct","p","a".repeat(131073),null,null)));
        verifyNoInteractions(jdbc,manager);
    }
    @Test void deletingMissingArchiveReturnsNotFound(){
        UUID id=UUID.randomUUID();
        when(jdbc.update("DELETE FROM acx_inference_archives WHERE id=?",id)).thenReturn(0);
        status(404,()->api.delete(KEY,id));
    }
    @Test void deletesExistingArchive(){
        UUID id=UUID.randomUUID();
        when(jdbc.update("DELETE FROM acx_inference_archives WHERE id=?",id)).thenReturn(1);
        assertEquals(java.util.Map.of("deleted",true),api.delete(KEY,id));
    }
}
