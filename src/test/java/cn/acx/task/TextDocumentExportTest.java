package cn.acx.task;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TextDocumentExportTest {
    @Test void safeDeterministicWordPackagePreservesUnicodeWhitespaceAndLiteralMarkup()throws Exception{
        String text="中文 & <tag> 😀\t尾  \n\n第二行";
        byte[] source=text.getBytes(StandardCharsets.UTF_8);
        byte[] doc=TextDocumentExport.docx(source);
        assertArrayEquals(doc,TextDocumentExport.docx(source));
        var parts=new LinkedHashMap<String,byte[]>();
        try(var zip=new ZipInputStream(new ByteArrayInputStream(doc))){
            for(var e=zip.getNextEntry();e!=null;e=zip.getNextEntry())parts.put(e.getName(),zip.readAllBytes());
        }
        assertEquals(Set.of("[Content_Types].xml","_rels/.rels","word/document.xml"),parts.keySet());
        var factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        for(var part:parts.values())factory.newDocumentBuilder().parse(new ByteArrayInputStream(part));
        var xml=factory.newDocumentBuilder().parse(new ByteArrayInputStream(parts.get("word/document.xml")));
        String ns="http://schemas.openxmlformats.org/wordprocessingml/2006/main";
        assertEquals(3,xml.getElementsByTagNameNS(ns,"p").getLength());
        assertEquals(1,xml.getElementsByTagNameNS(ns,"tab").getLength());
        assertEquals("中文 & <tag> 😀",xml.getElementsByTagNameNS(ns,"t").item(0).getTextContent());
        assertEquals("尾  ",xml.getElementsByTagNameNS(ns,"t").item(1).getTextContent());
        assertEquals("第二行",xml.getElementsByTagNameNS(ns,"t").item(2).getTextContent());
        assertFalse(new String(parts.get("_rels/.rels"),StandardCharsets.UTF_8).contains("TargetMode"));
    }
    @Test void invalidXmlCharactersAndOversizedTextFailClosed(){
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->TextDocumentExport.docx(("a"+(char)0xFFFF).getBytes(StandardCharsets.UTF_8)));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->TextDocumentExport.docx("a".repeat(16001).getBytes(StandardCharsets.UTF_8)));
    }

    @Test void spreadsheetStoresLiteralCellsAndValidRelationships()throws Exception{
        String text="中文 & <tag> 😀\n=1+1\n+123\n-456\n@SUM(A1)\n\n_x0041_";
        byte[] source=text.getBytes(StandardCharsets.UTF_8);
        byte[] sheet=TextDocumentExport.xlsx(source);
        assertArrayEquals(sheet,TextDocumentExport.xlsx(source));
        var parts=new LinkedHashMap<String,byte[]>();
        try(var zip=new ZipInputStream(new ByteArrayInputStream(sheet))){
            for(var e=zip.getNextEntry();e!=null;e=zip.getNextEntry())parts.put(e.getName(),zip.readAllBytes());
        }
        assertEquals(Set.of("[Content_Types].xml","_rels/.rels","xl/workbook.xml","xl/_rels/workbook.xml.rels","xl/worksheets/sheet1.xml"),parts.keySet());
        var factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        for(var part:parts.values())factory.newDocumentBuilder().parse(new ByteArrayInputStream(part));
        var xml=factory.newDocumentBuilder().parse(new ByteArrayInputStream(parts.get("xl/worksheets/sheet1.xml")));
        String ns="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
        var cells=xml.getElementsByTagNameNS(ns,"c");
        assertEquals(7,cells.getLength());
        assertEquals(0,xml.getElementsByTagNameNS(ns,"f").getLength());
        for(int i=0;i<cells.getLength();i++)assertEquals("inlineStr",((org.w3c.dom.Element)cells.item(i)).getAttribute("t"));
        assertEquals("=1+1",cells.item(1).getTextContent());
        assertEquals("_x005F_x0041_",cells.item(6).getTextContent());
    }
}
