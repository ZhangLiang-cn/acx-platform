package cn.acx.model;

import java.io.*;
import java.util.function.Consumer;

/** Bounded SSE framing; JSON interpretation belongs to the provider adapter. */
public final class SseFrames {
    private SseFrames(){}
    public static final int MAX_FRAME_CHARS=65536;
    public static final int MAX_STREAM_CHARS=4194304;
    public record Result(boolean done,int events){}
    public static Result read(Reader source,Consumer<String> receiver) throws IOException {
        var reader=new PushbackReader(new BufferedReader(source),1);
        var line=new StringBuilder();
        var data=new StringBuilder();
        int events=0,total=0;
        boolean hasData=false;
        boolean first=true;
        for(int ch;(ch=reader.read())!=-1;){
            if(++total>MAX_STREAM_CHARS)throw new IOException("SSE stream exceeds limit");
            if(first){first=false;if(ch==0xfeff)continue;}
            if(ch!='\r'&&ch!='\n'){
                if(line.length()>=MAX_FRAME_CHARS)throw new IOException("SSE line exceeds limit");
                line.append((char)ch);continue;
            }
            if(ch=='\r'){
                int next=reader.read();
                if(next!=-1&&next!='\n')reader.unread(next);
                else if(next=='\n'&&++total>MAX_STREAM_CHARS)throw new IOException("SSE stream exceeds limit");
            }
            if(line.isEmpty()){
                if(hasData){
                    String payload=data.toString();
                    if("[DONE]".equals(payload.strip()))return new Result(true,events);
                    receiver.accept(payload);events++;
                    data.setLength(0);hasData=false;
                }
            }else if(line.toString().equals("data")||line.indexOf("data:")==0){
                String value=line.length()==4?"":line.substring(5);
                if(value.startsWith(" "))value=value.substring(1);
                if(data.length()+value.length()+(hasData?1:0)>MAX_FRAME_CHARS)throw new IOException("SSE frame exceeds limit");
                if(hasData)data.append('\n');
                data.append(value);hasData=true;
            }
            line.setLength(0);
        }
        // An unterminated event is not dispatched. EOF without [DONE] is incomplete.
        return new Result(false,events);
    }
}
