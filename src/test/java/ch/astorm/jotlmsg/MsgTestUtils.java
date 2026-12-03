package ch.astorm.jotlmsg;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;

/**
 * Helpers to craft {@code .msg} files in tests.
 */
public final class MsgTestUtils {
    private MsgTestUtils() {}

    /**
     * Writes the given message as {@code .msg} bytes.
     */
    public static byte[] toMsg(OutlookMessage message) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        message.writeTo(baos);
        return baos.toByteArray();
    }

    /**
     * Replaces (or creates) the document {@code docName} in the directory {@code dirName}
     * (null for the root) of the given {@code .msg} bytes.
     */
    public static byte[] replaceDocument(byte[] msg, String dirName, String docName, byte[] content) throws IOException {
        try(POIFSFileSystem fs = new POIFSFileSystem(new ByteArrayInputStream(msg))) {
            DirectoryEntry dir = dirName==null ? fs.getRoot() : (DirectoryEntry)fs.getRoot().getEntry(dirName);
            if(dir.hasEntry(docName)) { dir.getEntry(docName).delete(); }
            dir.createDocument(docName, new ByteArrayInputStream(content));
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            fs.writeFilesystem(baos);
            return baos.toByteArray();
        }
    }
}
