package cn.acx.task;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Minimal text-only OOXML package. No external references, macros, or model-supplied XML. */
final class TextDocumentExport {
    private TextDocumentExport(){}
    private static final String HEADER="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>";
    private static final String TYPES=HEADER+"""
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
        <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
        <Default Extension="xml" ContentType="application/xml"/>
        <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
        </Types>""";
    private static final String RELS=HEADER+"""
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
        <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
        </Relationships>""";
    private static String validatedText(byte[] source){
        String text=new String(source,StandardCharsets.UTF_8);
        if(!java.util.Arrays.equals(TaskArtifactStore.encode(text),source)||text.codePoints().anyMatch(c->c==0xFFFE||c==0xFFFF))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"归档包含无法导出为 Office 文档的字符");
        return text;
    }
    static byte[] docx(byte[] source){
        String text=validatedText(source);
        var document=new StringBuilder(HEADER).append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
        for(String line:text.replace("\r\n","\n").replace('\r','\n').split("\n",-1)){
            document.append("<w:p>");
            String[] parts=line.split("\t",-1);
            for(int i=0;i<parts.length;i++){
                if(i>0)document.append("<w:r><w:tab/></w:r>");
                if(!parts[i].isEmpty())document.append("<w:r><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:eastAsia=\"Microsoft YaHei\"/><w:sz w:val=\"22\"/></w:rPr><w:t xml:space=\"preserve\">")
                    .append(escape(parts[i])).append("</w:t></w:r>");
            }
            document.append("</w:p>");
        }
        document.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");
        return pack("[Content_Types].xml",TYPES,"_rels/.rels",RELS,"word/document.xml",document.toString());
    }
    private static final String SHEET_NS="http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String SHEET_TYPES=HEADER+"""
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
        <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
        <Default Extension="xml" ContentType="application/xml"/>
        <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
        <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
        </Types>""";
    private static final String SHEET_RELS=RELS.replace("word/document.xml","xl/workbook.xml");
    private static final String WORKBOOK=HEADER+"""
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
        <sheets><sheet name="任务原文" sheetId="1" r:id="rId1"/></sheets></workbook>""";
    private static final String WORKBOOK_RELS=HEADER+"""
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
        <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
        </Relationships>""";
    static byte[] xlsx(byte[] source){
        String text=validatedText(source);
        var sheet=new StringBuilder(HEADER).append("<worksheet xmlns=\"").append(SHEET_NS)
            .append("\"><cols><col min=\"1\" max=\"1\" width=\"90\" customWidth=\"1\"/></cols><sheetData>");
        int row=0;
        for(String line:text.replace("\r\n","\n").replace('\r','\n').split("\n",-1)){
            row++;
            // Every value is literal text, including strings beginning with =, +, - or @.
            sheet.append("<row r=\"").append(row).append("\"><c r=\"A").append(row)
                .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                .append(escape(line.replaceAll("(?i)_x([0-9a-f]{4})_","_x005F_x$1_")))
                .append("</t></is></c></row>");
        }
        sheet.append("</sheetData></worksheet>");
        return pack("[Content_Types].xml",SHEET_TYPES,"_rels/.rels",SHEET_RELS,
            "xl/workbook.xml",WORKBOOK,"xl/_rels/workbook.xml.rels",WORKBOOK_RELS,
            "xl/worksheets/sheet1.xml",sheet.toString());
    }
    private static byte[] pack(String... parts){
        try{
            var bytes=new ByteArrayOutputStream();
            try(var zip=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){
                for(int i=0;i<parts.length;i+=2)entry(zip,parts[i],parts[i+1]);
            }
            if(bytes.size()>2_000_000)throw new ResponseStatusException(HttpStatus.CONFLICT,"Office 导出超过大小限制");
            return bytes.toByteArray();
        }catch(IOException e){throw new IllegalStateException("Office package generation failed",e);}
    }
    private static String escape(String text){return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");}
    private static void entry(ZipOutputStream zip,String name,String text)throws IOException{
        byte[] data=text.getBytes(StandardCharsets.UTF_8);
        var crc=new CRC32();crc.update(data);
        var e=new ZipEntry(name);
        e.setTimeLocal(LocalDateTime.of(2000,1,1,0,0));e.setMethod(ZipEntry.STORED);
        e.setSize(data.length);e.setCompressedSize(data.length);e.setCrc(crc.getValue());
        zip.putNextEntry(e);zip.write(data);zip.closeEntry();
    }
}
