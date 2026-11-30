package cn.acx.task;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Stable stored entries; callers supply fixed internal filenames only. */
final class DeterministicZip {
    private DeterministicZip(){}
    static void entry(ZipOutputStream zip,String name,byte[] data)throws IOException{
        var crc=new CRC32();crc.update(data);
        var e=new ZipEntry(name);
        e.setTimeLocal(LocalDateTime.of(2000,1,1,0,0));e.setMethod(ZipEntry.STORED);
        e.setSize(data.length);e.setCompressedSize(data.length);e.setCrc(crc.getValue());
        zip.putNextEntry(e);zip.write(data);zip.closeEntry();
    }
}
