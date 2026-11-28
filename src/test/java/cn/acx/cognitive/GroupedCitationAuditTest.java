package cn.acx.cognitive;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class GroupedCitationAuditTest {
    @Test void recognizesGroupedAndFullwidthReferences() {
        var refs=List.of(new CognitiveService.Reference("S1",UUID.randomUUID(),"knowledge","Title","source",0),
                         new CognitiveService.Reference("S2",UUID.randomUUID(),"knowledge","Title","source",1));
        var audit=CognitiveService.auditCitations("[S1, S2] ［S1］ [S2、S3] [S3；S4] [2026]",refs);
        assertEquals(List.of("S1","S2"),audit.recognized());
        assertEquals(List.of("S3","S4"),audit.unknown());
        assertEquals(List.of(),audit.unused());
    }
    @Test void handlesNullAndUnusedReferences() {
        var refs=List.of(new CognitiveService.Reference("S1",UUID.randomUUID(),"knowledge","Title","source",0));
        var audit=CognitiveService.auditCitations(null,refs);
        assertEquals(List.of(),audit.recognized());
        assertEquals(List.of(),audit.unknown());
        assertEquals(List.of("S1"),audit.unused());
    }
}
