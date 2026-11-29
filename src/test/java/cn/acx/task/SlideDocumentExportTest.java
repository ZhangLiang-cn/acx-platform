package cn.acx.task;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.apache.poi.xslf.usermodel.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SlideDocumentExportTest {
    @Test void generatesReadableDeterministicLiteralTextSlides()throws Exception{
        byte[] source=("中文 & <tag> 😀\n"+"长".repeat(41)+"\n"+"下一行\n".repeat(12)).getBytes(StandardCharsets.UTF_8);
        byte[] deck=SlideDocumentExport.pptx(source);
        assertArrayEquals(deck,SlideDocumentExport.pptx(source));
        try(var reopened=new XMLSlideShow(new ByteArrayInputStream(deck))){
            assertEquals(2,reopened.getSlides().size());
            assertEquals(960,reopened.getPageSize().width);
            assertTrue(reopened.getSlides().getFirst().getShapes().stream().filter(XSLFTextShape.class::isInstance)
                .map(XSLFTextShape.class::cast).anyMatch(s->s.getText().equals("中文 & <tag> 😀")));
        }
    }
    @Test void paginationPreservesCodePointsAndRejectsExcessivePages(){
        var rows=SlideDocumentExport.pages("a".repeat(39)+"😀"+"尾").getFirst();
        assertEquals("a".repeat(39)+"😀",rows.getFirst());
        assertEquals("尾",rows.get(1));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->SlideDocumentExport.pptx("\n".repeat(769).getBytes(StandardCharsets.UTF_8)));
    }
}
