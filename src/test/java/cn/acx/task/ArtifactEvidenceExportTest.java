package cn.acx.task;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactEvidenceExportTest {
    @Test void preservesExactBytesAndManifestAndRejectsCorruption()throws Exception{
        byte[] data="中文 😀\r\n<script>literal</script>\n".getBytes(StandardCharsets.UTF_8);
        var meta=new TaskArtifactStore.Metadata(UUID.randomUUID(),2,"unused.txt",data.length,TaskArtifactStore.sha256(data),"fixed");
        var source=new TaskArtifactStore.Download(meta,data);
        byte[] zip=ArtifactEvidenceExport.zip(source);
        assertArrayEquals(zip,ArtifactEvidenceExport.zip(source));
        var entries=new LinkedHashMap<String,byte[]>();
        try(var in=new ZipInputStream(new ByteArrayInputStream(zip))){
            for(var e=in.getNextEntry();e!=null;e=in.getNextEntry())entries.put(e.getName(),in.readAllBytes());
        }
        assertEquals(Set.of("result.txt","manifest-sha256.txt"),entries.keySet());
        assertArrayEquals(data,entries.get("result.txt"));
        assertEquals(meta.sha256()+"  result.txt\n",new String(entries.get("manifest-sha256.txt"),StandardCharsets.US_ASCII));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->ArtifactEvidenceExport.zip(new TaskArtifactStore.Download(meta,new byte[]{1})));
    }
}
