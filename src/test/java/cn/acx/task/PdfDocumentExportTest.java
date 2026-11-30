package cn.acx.task;

import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PdfDocumentExportTest {
    @Test void deterministicChinesePdfWithEmbeddedFontAndRenderablePages()throws Exception{
        byte[] source=("中文任务 & <tag>\n"+"中文内容".repeat(50)+"\n"+"下一行\n".repeat(40)).getBytes(StandardCharsets.UTF_8);
        byte[] bytes=PdfDocumentExport.pdf(source);
        assertArrayEquals(bytes,PdfDocumentExport.pdf(source));
        try(var doc=Loader.loadPDF(bytes)){
            assertTrue(doc.getNumberOfPages()>=2);
            assertTrue(new PDFTextStripper().getText(doc).contains("中文任务 & <tag>"));
            var resources=doc.getPage(0).getResources();
            for(var name:resources.getFontNames())assertTrue(resources.getFont(name).isEmbedded());
            var image=new PDFRenderer(doc).renderImageWithDPI(0,72);
            assertTrue(image.getWidth()>500&&image.getHeight()>700);
        }
    }
    @Test void rejectsUnrepresentableGlyphAndExcessivePages(){
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->PdfDocumentExport.pdf("😀".getBytes(StandardCharsets.UTF_8)));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->PdfDocumentExport.pdf("\n".repeat(2241).getBytes(StandardCharsets.UTF_8)));
    }
}
