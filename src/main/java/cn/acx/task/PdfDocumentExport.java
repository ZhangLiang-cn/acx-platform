package cn.acx.task;

import java.awt.Color;
import java.io.*;
import java.util.*;
import org.apache.fontbox.ttf.TrueTypeCollection;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Bounded, searchable A4 text PDF with an embedded Chinese TrueType subset. */
final class PdfDocumentExport {
    private PdfDocumentExport(){}
    private static final File FONT=new File("/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc");
    private static final int ROWS=35,MAX_PAGES=64,MAX_BYTES=2_000_000;
    private static final float FONT_SIZE=12f,WIDTH=PDRectangle.A4.getWidth()-100f;
    static byte[] pdf(byte[] source){
        String text=TextDocumentExport.validatedText(source);
        if(!FONT.isFile())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"PDF 中文字体未安装，请使用标准 ACX 容器或安装 fonts-wqy-zenhei");
        try(var collection=new TrueTypeCollection(FONT);var doc=new PDDocument()){
            var ttf=collection.getFontByName("WenQuanYiZenHei");
            if(ttf==null)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"PDF 中文字体不可用");
            ttf.setEnableGsub(false);
            var font=PDType0Font.load(doc,ttf,true);
            var lines=wrap(text,font);
            int pages=(lines.size()+ROWS-1)/ROWS;
            var info=doc.getDocumentInformation();
            info.setTitle("ACX 任务交付");info.setAuthor("ACX");info.setCreator("ACX");
            Calendar fixed=new GregorianCalendar(TimeZone.getTimeZone("UTC"));
            fixed.clear();fixed.set(2000,Calendar.JANUARY,1,0,0,0);
            info.setCreationDate(fixed);info.setModificationDate(fixed);
            byte[] id=HexFormat.of().parseHex(TaskArtifactStore.sha256(source).substring(0,32));
            var ids=new COSArray();ids.add(new COSString(id));ids.add(new COSString(id));
            doc.getDocument().setDocumentID(ids);
            for(int p=0;p<pages;p++){
                var page=new PDPage(PDRectangle.A4);doc.addPage(page);
                float top=page.getMediaBox().getHeight();
                try(var out=new PDPageContentStream(doc,page)){
                    out.setNonStrokingColor(new Color(37,65,101));
                    line(out,font,18,"ACX / 任务交付",50,top-50);
                    out.setStrokingColor(new Color(210,220,232));out.moveTo(50,top-64);out.lineTo(50+WIDTH,top-64);out.stroke();
                    out.setNonStrokingColor(new Color(31,41,55));
                    for(int i=0;i<ROWS&&p*ROWS+i<lines.size();i++)
                        line(out,font,FONT_SIZE,lines.get(p*ROWS+i),50,top-90-i*19);
                    out.setNonStrokingColor(new Color(91,105,125));
                    line(out,font,10,String.format(Locale.ROOT,"ACX  /  %02d / %02d",p+1,pages),50,40);
                }
            }
            var bytes=new ByteArrayOutputStream();
            doc.save(bytes);
            if(bytes.size()>MAX_BYTES)throw new ResponseStatusException(HttpStatus.CONFLICT,"PDF 交付超过大小限制");
            return bytes.toByteArray();
        }catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.CONFLICT,"PDF 字体不支持归档中的部分字符，请下载原文或 Word");}
        catch(IOException e){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"PDF 生成失败，请检查服务器字体及运行环境");}
    }
    private static List<String> wrap(String text,PDType0Font font)throws IOException{
        var result=new ArrayList<String>();
        for(String line:text.replace("\r\n","\n").replace('\r','\n').replace("\t","    ").split("\n",-1)){
            var row=new StringBuilder();float width=0;
            for(var it=line.codePoints().iterator();it.hasNext();){
                String glyph=new String(Character.toChars(it.nextInt()));
                float next=font.getStringWidth(glyph)*FONT_SIZE/1000;
                if(width+next>WIDTH&&row.length()>0){add(result,row.toString());row.setLength(0);width=0;}
                row.append(glyph);width+=next;
            }
            add(result,row.toString());
        }
        return result;
    }
    private static void add(List<String> rows,String line){
        if(rows.size()>=ROWS*MAX_PAGES)throw new ResponseStatusException(HttpStatus.CONFLICT,"PDF 文本分页超过64页");
        rows.add(line);
    }
    private static void line(PDPageContentStream out,PDType0Font font,float size,String text,float x,float y)throws IOException{
        out.beginText();out.setFont(font,size);out.newLineAtOffset(x,y);out.showText(text);out.endText();
    }
}
