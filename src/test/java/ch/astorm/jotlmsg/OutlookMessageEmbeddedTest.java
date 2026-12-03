package ch.astorm.jotlmsg;

import ch.astorm.jotlmsg.OutlookMessageRecipient.Type;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.DocumentInputStream;
import org.apache.poi.poifs.filesystem.Entry;
import org.apache.poi.poifs.filesystem.EntryUtils;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

public class OutlookMessageEmbeddedTest {
    private static final String ATTACHMENT_DIR = "__attach_version1.0_#00000000";
    private static final String PROPERTIES = "__properties_version1.0";

    /**
     * Creates a message with an embedded message attachment, with the same structure as
     * a message forwarded as attachment by Outlook: the attachment has no binary data
     * but a {@code __substg1.0_3701000D} storage holding the embedded message.
     */
    private static byte[] createMessageWithEmbeddedMessage(OutlookMessage inner) throws IOException {
        OutlookMessage outer = new OutlookMessage();
        outer.setSubject("Outer message");
        outer.setPlainTextBody("See the attached message");
        outer.addRecipient(Type.TO, "to@jotlmsg.com");
        outer.addAttachment("placeholder", null, new ByteArrayInputStream(new byte[0]));

        try(POIFSFileSystem outerFs = new POIFSFileSystem(new ByteArrayInputStream(MsgTestUtils.toMsg(outer)));
            POIFSFileSystem innerFs = new POIFSFileSystem(new ByteArrayInputStream(MsgTestUtils.toMsg(inner)))) {
            DirectoryEntry attachment = (DirectoryEntry)outerFs.getRoot().getEntry(ATTACHMENT_DIR);
            attachment.getEntry("__substg1.0_37010102").delete(); //binary data
            attachment.getEntry("__substg1.0_3704001F").delete(); //file name
            attachment.getEntry("__substg1.0_3707001F").delete(); //long file name
            attachment.createDocument("__substg1.0_3001001F", new ByteArrayInputStream("Inner message".getBytes(StandardCharsets.UTF_16LE))); //display name

            DirectoryEntry embedded = attachment.createDirectory("__substg1.0_3701000D");
            for(Entry entry : innerFs.getRoot()) {
                if(entry.getName().startsWith("__nameid_version1.0") || entry.getName().equals(PROPERTIES)) { continue; }
                EntryUtils.copyNodeRecursively(entry, embedded);
            }

            //the header of the properties stream of an embedded message is 24 bytes long instead of 32
            byte[] props;
            try(InputStream is = new DocumentInputStream((org.apache.poi.poifs.filesystem.DocumentEntry)innerFs.getRoot().getEntry(PROPERTIES))) {
                props = is.readAllBytes();
            }
            ByteArrayOutputStream embeddedProps = new ByteArrayOutputStream();
            embeddedProps.write(props, 0, 24);
            embeddedProps.write(props, 32, props.length-32);
            embedded.createDocument(PROPERTIES, new ByteArrayInputStream(embeddedProps.toByteArray()));

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            outerFs.writeFilesystem(baos);
            return baos.toByteArray();
        }
    }

    private static OutlookMessage createInnerMessage() {
        OutlookMessage inner = new OutlookMessage();
        inner.setSubject("Inner subject");
        inner.setPlainTextBody("Inner body");
        inner.addRecipient(Type.TO, "inner@jotlmsg.com");
        inner.addAttachment("inner.txt", "text/plain", new ByteArrayInputStream("inner content".getBytes(StandardCharsets.UTF_8)));
        return inner;
    }

    private static void assertInnerMessage(OutlookMessageAttachment attachment) throws IOException {
        assertEquals("Inner message.msg", attachment.getName());
        assertEquals("application/vnd.ms-outlook", attachment.getMimeType());
        try(InputStream is = attachment.getNewInputStream()) {
            OutlookMessage inner = new OutlookMessage(is);
            assertEquals("Inner subject", inner.getSubject());
            assertEquals("Inner body", inner.getPlainTextBody());
            assertEquals("inner@jotlmsg.com", inner.getAllRecipients().get(0).getEmail());
            assertEquals(1, inner.getAttachments().size());
            assertEquals("inner.txt", inner.getAttachments().get(0).getName());
        }
    }

    @Test
    public void testParsingEmbeddedMessage() throws Exception {
        OutlookMessage message = new OutlookMessage(new ByteArrayInputStream(createMessageWithEmbeddedMessage(createInnerMessage())));
        assertEquals("Outer message", message.getSubject());
        assertEquals(1, message.getAttachments().size());
        assertInnerMessage(message.getAttachments().get(0));
    }

    @Test
    public void testEmbeddedMessageToMsg() throws Exception {
        OutlookMessage message = new OutlookMessage(new ByteArrayInputStream(createMessageWithEmbeddedMessage(createInnerMessage())));
        OutlookMessage rewritten = new OutlookMessage(new ByteArrayInputStream(MsgTestUtils.toMsg(message)));
        assertEquals(1, rewritten.getAttachments().size());
        assertInnerMessage(rewritten.getAttachments().get(0));
    }

    @Test
    public void testEmbeddedMessageToMime() throws Exception {
        OutlookMessage message = new OutlookMessage(new ByteArrayInputStream(createMessageWithEmbeddedMessage(createInnerMessage())));
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        message.toMimeMessage().writeTo(baos);

        MimeMessage mime = new MimeMessage(null, new ByteArrayInputStream(baos.toByteArray()));
        Multipart multipart = (Multipart)mime.getContent();
        assertEquals(2, multipart.getCount());
        BodyPart part = multipart.getBodyPart(1);
        assertEquals("Inner message.msg", part.getFileName());
        try(InputStream is = part.getInputStream()) {
            assertEquals("Inner subject", new OutlookMessage(is).getSubject());
        }
    }
}
