package cn.acx.model;

import java.io.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SseFramesTest {
    @Test void handlesBomCommentsCrLfAndMultilineData() throws Exception {
        var values=new ArrayList<String>();
        var result=SseFrames.read(new StringReader("\ufeff: heartbeat\r\ndata: first\r\ndata: second\r\n\r\ndata: [DONE]\r\n\r\n"),values::add);
        assertEquals(List.of("first\nsecond"),values);
        assertEquals(new SseFrames.Result(true,1),result);
    }
    @Test void incompleteEndDoesNotInventCompletion() throws Exception {
        var values=new ArrayList<String>();
        assertEquals(new SseFrames.Result(false,1),SseFrames.read(new StringReader("data: ok\n\ndata: partial"),values::add));
        assertEquals(List.of("ok"),values);
    }
    @Test void supportsEmptyDataAndIgnoresOtherFields() throws Exception {
        var values=new ArrayList<String>();
        SseFrames.read(new StringReader("id: 1\revent: chunk\rdata:\r\rdata: [DONE]\r\r"),values::add);
        assertEquals(List.of(""),values);
    }
    @Test void rejectsOversizedLineAndFrame(){
        assertThrows(IOException.class,()->SseFrames.read(new StringReader("data: "+"x".repeat(65536)+"\n\n"),v->{}));
        assertThrows(IOException.class,()->SseFrames.read(new StringReader("data: "+"x".repeat(40000)+"\ndata: "+"y".repeat(40000)+"\n\n"),v->{}));
    }
}
