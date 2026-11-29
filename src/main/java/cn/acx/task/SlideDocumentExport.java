package cn.acx.task;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.geom.Rectangle2D;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.apache.poi.xslf.usermodel.*;
import org.apache.poi.common.usermodel.fonts.FontGroup;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Literal text slides. Fixed layout, no external references or model-controlled package parts. */
final class SlideDocumentExport {
    private SlideDocumentExport(){}
    static final int COLUMNS=40,ROWS=12,MAX_SLIDES=64,MAX_BYTES=2_000_000;
    static List<List<String>> pages(String text){
        var rows=new ArrayList<String>();
        for(String line:text.replace("\r\n","\n").replace('\r','\n').split("\n",-1)){
            // Tabs are displayed as four spaces. Original bytes remain in the immutable TXT.
            String display=line.replace("\t","    ");
            int[] cp=display.codePoints().toArray();
            if(cp.length==0)rows.add("");
            for(int i=0;i<cp.length;i+=COLUMNS)
                rows.add(new String(cp,i,Math.min(COLUMNS,cp.length-i)));
            if(rows.size()>ROWS*MAX_SLIDES)
                throw new ResponseStatusException(HttpStatus.CONFLICT,"PPTX 文本分页超过64页，请下载原始文本");
        }
        var pages=new ArrayList<List<String>>();
        for(int i=0;i<rows.size();i+=ROWS)pages.add(List.copyOf(rows.subList(i,Math.min(i+ROWS,rows.size()))));
        return List.copyOf(pages);
    }
    static byte[] pptx(byte[] source){
        var pages=pages(TextDocumentExport.validatedText(source));
        try(var deck=new XMLSlideShow()){
            deck.setPageSize(new Dimension(960,540));
            var core=deck.getProperties().getCoreProperties();
            core.setCreator("ACX");core.setTitle("ACX 任务交付");
            var fixed=Optional.of(Date.from(java.time.Instant.parse("2000-01-01T00:00:00Z")));
            core.setCreated(fixed);core.setModified(fixed);
            for(int i=0;i<pages.size();i++){
                var slide=deck.createSlide();
                slide.getBackground().setFillColor(Color.WHITE);
                text(slide,"ACX  /  任务交付",40,24,880,40,26,true,new Color(35,65,108));
                int row=0;
                for(String line:pages.get(i)){
                    text(slide,line,40,82+row*32,880,32,19,false,new Color(32,45,60));
                    row++;
                }
                text(slide,String.format(Locale.ROOT,"原文分页  ·  %02d / %02d",i+1,pages.size()),40,490,880,26,12,false,new Color(90,105,125));
            }
            var raw=new ByteArrayOutputStream();
            deck.write(raw);
            return stablePackage(raw.toByteArray());
        }catch(IOException e){throw new IllegalStateException("PPTX generation failed",e);}
    }
    private static void text(XSLFSlide slide,String content,double x,double y,double w,double h,double font,boolean bold,Color color){
        var box=slide.createTextBox();
        box.setAnchor(new Rectangle2D.Double(x,y,w,h));
        box.setLeftInset(0);box.setRightInset(0);box.setTopInset(0);box.setBottomInset(0);
        box.setWordWrap(false);
        var run=box.setText(content);
        run.setFontFamily("Arial");
        run.setFontFamily("Microsoft YaHei",FontGroup.EAST_ASIAN);
        run.setFontSize(font);run.setBold(bold);run.setFontColor(color);
    }
    private static byte[] stablePackage(byte[] raw)throws IOException{
        // Normalize ZIP ordering and timestamps so variant metadata and download bytes agree.
        var parts=new TreeMap<String,byte[]>();
        int total=0;
        try(var in=new ZipInputStream(new ByteArrayInputStream(raw))){
            for(var e=in.getNextEntry();e!=null;e=in.getNextEntry()){
                if(e.isDirectory())continue;
                byte[] data=in.readNBytes(MAX_BYTES+1);
                total+=data.length;
                if(total>MAX_BYTES||parts.putIfAbsent(e.getName(),data)!=null)
                    throw new ResponseStatusException(HttpStatus.CONFLICT,"PPTX 交付超过大小限制或结构异常");
            }
        }
        var bytes=new ByteArrayOutputStream();
        try(var zip=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){
            for(var part:parts.entrySet())DeterministicZip.entry(zip,part.getKey(),part.getValue());
        }
        if(bytes.size()>MAX_BYTES)throw new ResponseStatusException(HttpStatus.CONFLICT,"PPTX 交付超过大小限制");
        return bytes.toByteArray();
    }
}
