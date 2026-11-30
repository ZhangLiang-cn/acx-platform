package cn.acx.task;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipOutputStream;

/** Downloadable original bytes and SHA-256 checksum. No user-controlled archive paths. */
final class ArtifactEvidenceExport {
    private ArtifactEvidenceExport(){}
    static byte[] zip(TaskArtifactStore.Download source){
        byte[] payload=source.content();
        String hash=TaskArtifactStore.sha256(payload);
        if(!hash.equals(source.metadata().sha256())||payload.length!=source.metadata().bytes())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"归档文件完整性验证失败");
        var output=new ByteArrayOutputStream();
        try(var zip=new ZipOutputStream(output,StandardCharsets.UTF_8)){
            DeterministicZip.entry(zip,"result.txt",payload);
            DeterministicZip.entry(zip,"manifest-sha256.txt",(hash+"  result.txt\n").getBytes(StandardCharsets.US_ASCII));
        }catch(IOException e){throw new IllegalStateException("Evidence package generation failed",e);}
        return output.toByteArray();
    }
}
