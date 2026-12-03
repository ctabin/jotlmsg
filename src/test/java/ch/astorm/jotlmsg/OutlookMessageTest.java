
package ch.astorm.jotlmsg;

import ch.astorm.jotlmsg.OutlookMessageRecipient.Type;
import ch.astorm.jotlmsg.io.FlatEntryListStructureTest;
import ch.astorm.jotlmsg.io.OneOffEntryIDStructure;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import org.apache.commons.io.IOUtils;
import org.apache.poi.hsmf.MAPIMessage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import org.junit.jupiter.api.Test;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.io.TempDir;
import java.time.Duration;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import ch.astorm.jotlmsg.io.AddressBookEntryIDStructure;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class OutlookMessageTest {
    
    @Test
    public void testFromScratch() throws Exception {
        OutlookMessage message = new OutlookMessage();
        message.setSubject("This is a message");
        message.setPlainTextBody("Hello,\n\nThis is a simple message.\n\n.Bye.");
        message.addRecipient(Type.TO, "cedric@jotlmsg.com", "Cédric");
        message.addRecipient(Type.TO, "ctabin@jotlmsg.com");
        message.addRecipient(Type.CC, "cc@jotlmsg.com", "Copy");
        message.addAttachment("Empty file", "text/plain", a -> null);
        
        assertEquals("This is a message", message.getSubject());
        assertEquals("Hello,\n\nThis is a simple message.\n\n.Bye.", message.getPlainTextBody());
        assertEquals(2, message.getRecipients(Type.TO).size());
        assertEquals(1, message.getRecipients(Type.CC).size());
        assertEquals(0, message.getRecipients(Type.BCC).size());
        assertEquals("cedric@jotlmsg.com", message.getRecipients(Type.TO).get(0).getEmail());
        assertEquals("Cédric", message.getRecipients(Type.TO).get(0).getName());
        assertEquals("ctabin@jotlmsg.com", message.getRecipients(Type.TO).get(1).getEmail());
        assertEquals("cc@jotlmsg.com", message.getRecipients(Type.CC).get(0).getEmail());
        assertEquals("Copy", message.getRecipients(Type.CC).get(0).getName());
        assertNull(message.getRecipients(Type.TO).get(1).getName());
        assertEquals(1, message.getAttachments().size());
        assertEquals("Empty file", message.getAttachments().get(0).getName());
        assertNull(message.getAttachments().get(0).getNewInputStream());
        
        message.removeAllRecipients(Type.TO);
        assertEquals(0, message.getRecipients(Type.TO).size());
        
        message.removeAllRecipients();
        assertEquals(0, message.getRecipients(Type.CC).size());
        assertEquals(0, message.getRecipients(Type.BCC).size());
        
        message.removeAllAttachments();
        assertEquals(0, message.getAttachments().size());
    }
    
    @Test
    public void testParsingSimple1() throws IOException {
        InputStream msg = OutlookMessageTest.class.getResourceAsStream("msoutlook/simple.msg");
        OutlookMessage message = new OutlookMessage(msg);
        
        assertEquals("Test subject", message.getSubject());
        assertEquals("Hello,This is a simple test message.See ya,Tester", message.getPlainTextBody().replaceAll("\r?\n\\s*", ""));
        assertEquals(0, message.getAttachments().size());
        assertEquals(1, message.getRecipients(Type.TO).size());
        assertEquals(1, message.getRecipients(Type.CC).size());
        assertEquals(1, message.getRecipients(Type.BCC).size());
        assertEquals("to@test.com", message.getRecipients(Type.TO).get(0).getEmail());
        assertNull(message.getRecipients(Type.TO).get(0).getName());
        assertEquals("cc@test.com", message.getRecipients(Type.CC).get(0).getEmail());
        assertNull(message.getRecipients(Type.CC).get(0).getName());
        assertEquals("bcc@test.com", message.getRecipients(Type.BCC).get(0).getEmail());
        assertNull(message.getRecipients(Type.BCC).get(0).getName());
    }
    
    @Test
    public void testParsingSimple2() throws IOException {
        InputStream msg = OutlookMessageTest.class.getResourceAsStream("msoutlook/simple2.msg");
        OutlookMessage message = new OutlookMessage(msg);
        
        assertEquals("My subject", message.getSubject());
        assertEquals("Hello, world.", message.getPlainTextBody());
        assertEquals(0, message.getAttachments().size());
        assertEquals(1, message.getRecipients(Type.TO).size());
        assertEquals(0, message.getRecipients(Type.CC).size());
        assertEquals(0, message.getRecipients(Type.BCC).size());
        assertEquals("roger@test.com", message.getRecipients(Type.TO).get(0).getEmail());
        assertNull(message.getRecipients(Type.TO).get(0).getName());
    }
    
    @Test
    public void testParsingAttachment() throws IOException {
        InputStream msg = OutlookMessageTest.class.getResourceAsStream("msoutlook/attachment.msg");
        OutlookMessage message = new OutlookMessage(msg);
        
        assertNull(message.getSubject());
        assertEquals("Mail with attachment and no subject.", message.getPlainTextBody());
        assertEquals(1, message.getAttachments().size());
        assertEquals(1, message.getRecipients(Type.TO).size());
        assertEquals(0, message.getRecipients(Type.CC).size());
        assertEquals(0, message.getRecipients(Type.BCC).size());
        assertEquals("to@test.com", message.getRecipients(Type.TO).get(0).getEmail());
        assertNull(message.getRecipients(Type.TO).get(0).getName());
        
        assertEquals("myAttachement.txt", message.getAttachments().get(0).getName());
        
        String data = IOUtils.toString(message.getAttachments().get(0).getNewInputStream(), StandardCharsets.UTF_8);
        assertEquals("This is some basic content of attached file.", data);
    }

    @Test
    public void testParsingSent() throws Exception {
        InputStream msg = OutlookMessageTest.class.getResourceAsStream("msoutlook/sent.msg");
        OutlookMessage message = new OutlookMessage(msg);
        Date sentDate = message.getSentDate();
        assertNotNull(sentDate);

        SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yyyy");
        sdf.setTimeZone(TimeZone.getTimeZone("CET"));
        assertEquals(sdf.parse("28.02.2018"), sentDate);
    }

    @Test
    public void testParsingReplyTo() throws IOException {
        InputStream msg = OutlookMessageTest.class.getResourceAsStream("msoutlook/replyto.msg");
        OutlookMessage message = new OutlookMessage(msg);
        
        assertNull(message.getSubject());
        assertEquals("Mail with two reply to recipients.", message.getPlainTextBody());
        assertEquals(1, message.getRecipients(Type.TO).size());       
        assertEquals("to@test.com", message.getRecipients(Type.TO).get(0).getEmail());
        assertNull(message.getRecipients(Type.TO).get(0).getName());
        
        List<String> replyTo = message.getReplyTo();
        assertNotNull(replyTo);
        assertEquals(2, replyTo.size());
        assertEquals("reply1@test.com", replyTo.get(0));
        assertEquals("reply2@test.com", replyTo.get(1));
    }    
    
    @Test
    public void testEmailExtraction() {
        assertNull(OutlookMessage.extractEmail(null));
        assertNull(OutlookMessage.extractEmail("      "));
        assertNull(OutlookMessage.extractEmail("John"));
        assertNull(OutlookMessage.extractEmail("John Doe"));
        assertNull(OutlookMessage.extractEmail("John Doe@ gmail"));
        assertNull(OutlookMessage.extractEmail("@John"));
        assertNull(OutlookMessage.extractEmail("John @Doe"));
        assertEquals("john.doe@gmail.com", OutlookMessage.extractEmail("john.doe@gmail.com"));
        assertEquals("john.doe@gmail.com", OutlookMessage.extractEmail("John Doe <john.doe@gmail.com>"));
        assertEquals("john.doe@gmail.com", OutlookMessage.extractEmail("<john.doe@gmail.com>"));
        assertEquals("john_doe+someTag@gmail.com", OutlookMessage.extractEmail("john_doe+someTag@gmail.com"));
        assertEquals("john.doe_extended+someTag@gmail.com", OutlookMessage.extractEmail("John Doe <john.doe_extended+someTag@gmail.com>"));

        assertEquals("john.doe@gmail.com", OutlookMessage.extractEmail("john.doe@gmail.com,francis.max@blast.com"));
        assertEquals("john.doe@gmail.com", OutlookMessage.extractEmail("John <john.doe@gmail.com>,francis.max@blast.com"));
        assertEquals("john.doe@gmail.com", OutlookMessage.extractEmail("john.doe@gmail.com , Francis <francis.max@blast.com>"));
    }

    @Test
    public void testParsingReplyToWithAlignedEntry() throws IOException {
        OutlookMessage source = new OutlookMessage();
        source.setSubject("Reply-To with display name");
        source.setPlainTextBody("Body");
        source.setReplyTo(List.of("john@ex.com"));

        //entry of 80 bytes (already aligned on 4 bytes), as written by Outlook for 'John Doe <john@ex.com>'
        byte[] entries = FlatEntryListStructureTest.encodeFlatEntryList(List.of(new OneOffEntryIDStructure("John Doe", "john@ex.com"), new OneOffEntryIDStructure("reply@test.com")));
        byte[] msg = MsgTestUtils.replaceDocument(MsgTestUtils.toMsg(source), null, "__substg1.0_004F0102", entries);

        OutlookMessage message = new OutlookMessage(new ByteArrayInputStream(msg));
        assertEquals("Reply-To with display name", message.getSubject());
        assertEquals(List.of("john@ex.com", "reply@test.com"), message.getReplyTo());
    }

    private static OutlookMessage createMessageWithAttachment() {
        OutlookMessage message = new OutlookMessage();
        message.setSubject("Subject");
        message.setPlainTextBody("Body");
        message.addRecipient(Type.TO, "to@test.com");
        message.addAttachment("file.txt", "text/plain", new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)));
        return message;
    }

    @Test
    public void testParsingWithNullOnMissingChunk() throws IOException {
        //unsent message: no date at all
        byte[] msg = MsgTestUtils.toMsg(createMessageWithAttachment());
        try(MAPIMessage mapiMessage = new MAPIMessage(new ByteArrayInputStream(msg))) {
            mapiMessage.setReturnNullOnMissingChunk(true);
            OutlookMessage message = new OutlookMessage(mapiMessage);
            assertNull(message.getSentDate());
            assertEquals("Subject", message.getSubject());
        }
    }

    @Test
    public void testParsingAttachmentWithEmptyName() throws IOException {
        String attachDir = "__attach_version1.0_#00000000";
        byte[] msg = MsgTestUtils.replaceDocument(MsgTestUtils.toMsg(createMessageWithAttachment()), attachDir, "__substg1.0_3707001F", new byte[0]); //long filename

        OutlookMessage message = new OutlookMessage(new ByteArrayInputStream(msg));
        assertEquals("file.txt", message.getAttachments().get(0).getName());

        msg = MsgTestUtils.replaceDocument(msg, attachDir, "__substg1.0_3704001F", " ".getBytes(StandardCharsets.UTF_16LE)); //short filename
        message = new OutlookMessage(new ByteArrayInputStream(msg));
        assertEquals(attachDir, message.getAttachments().get(0).getName());
        assertEquals("content", IOUtils.toString(message.getAttachments().get(0).getNewInputStream(), StandardCharsets.UTF_8));
    }

    @Test
    public void testParsingCorruptedReplyTo() throws IOException {
        OutlookMessage source = createMessageWithAttachment();
        source.setReplyTo(List.of("reply@test.com"));
        byte[] corrupted = { 1, 0, 0, 0, 8, 0, 0, 0, 10, 0, 0, 0, 1, 2 }; //entry of 10 bytes, only 2 available
        byte[] msg = MsgTestUtils.replaceDocument(MsgTestUtils.toMsg(source), null, "__substg1.0_004F0102", corrupted);

        OutlookMessage message = new OutlookMessage(new ByteArrayInputStream(msg));
        assertNull(message.getReplyTo());
        assertEquals("Subject", message.getSubject());
        assertEquals("Body", message.getPlainTextBody());
        assertEquals(1, message.getAllRecipients().size());
        assertEquals(1, message.getAttachments().size());
    }

    private static long countOpenFileDescriptors() throws IOException {
        try(var fds = Files.list(Path.of("/proc/self/fd"))) {
            return fds.count();
        }
    }

    @Test
    public void testParsingFileReleasesIt(@TempDir Path tempDir) throws IOException {
        Assumptions.assumeTrue(Files.isDirectory(Path.of("/proc/self/fd")), "requires /proc/self/fd");

        File file = tempDir.resolve("attachment.msg").toFile();
        try(InputStream msg = OutlookMessageTest.class.getResourceAsStream("msoutlook/attachment.msg")) {
            Files.copy(msg, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }

        long before = countOpenFileDescriptors();
        OutlookMessage message = null;
        for(int i=0 ; i<50 ; ++i) { message = new OutlookMessage(file); }
        long after = countOpenFileDescriptors();
        assertTrue(after-before<10, "leaked file descriptors: "+(after-before));

        //the data is still available once the file is released
        Files.delete(file.toPath());
        String data = IOUtils.toString(message.getAttachments().get(0).getNewInputStream(), StandardCharsets.UTF_8);
        assertEquals("This is some basic content of attached file.", data);
    }

    @Test
    public void testEmailExtractionLongInput() {
        //the previous regular expression took several seconds (quadratic time) on such inputs
        String noAt = "a".repeat(1_000_000);
        String lateAt = noAt+" john@doe.com";
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            assertNull(OutlookMessage.extractEmail(noAt));
            assertEquals("john@doe.com", OutlookMessage.extractEmail(lateAt));
        });
    }

    @Test
    public void testEmailExtractionSameAsPattern() {
        //compares with the regular expression that was used previously
        Pattern pattern = Pattern.compile("[^\\s<>,/]+@[^\\s<>,/]+");
        char[] alphabet = {'a', 'b', '.', '@', '@', ' ', '\t', '\n', '\r', '<', '>', ',', '/', '+', '-'};
        Random random = new Random(42);
        for(int i=0 ; i<100_000 ; ++i) {
            char[] chars = new char[random.nextInt(16)];
            for(int j=0 ; j<chars.length ; ++j) { chars[j] = alphabet[random.nextInt(alphabet.length)]; }
            String str = new String(chars);

            String expected = null;
            if(!str.trim().isEmpty()) {
                Matcher matcher = pattern.matcher(str);
                expected = matcher.find() ? matcher.group() : null;
            }
            assertEquals(expected, OutlookMessage.extractEmail(str), "input: '"+str+"'");
        }
    }

    private static byte[] encodeFlatEntryList(byte[]... entryIDs) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for(byte[] entryID : entryIDs) {
            assertTrue((4+entryID.length)%4!=0); //aligned entries are covered by FlatEntryListStructureTest
            body.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(entryID.length).array());
            body.writeBytes(entryID);
            while(body.size()%4!=0) { body.write(0); }
        }
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        list.writeBytes(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(entryIDs.length).putInt(body.size()).array());
        list.writeBytes(body.toByteArray());
        return list.toByteArray();
    }

    private static OutlookMessage parseWithReplyTo(byte[] entries, String names) throws IOException {
        OutlookMessage source = new OutlookMessage();
        source.setSubject("Subject");
        source.setPlainTextBody("Body");
        source.setReplyTo(List.of("placeholder@test.com"));
        byte[] msg = MsgTestUtils.replaceDocument(MsgTestUtils.toMsg(source), null, "__substg1.0_004F0102", entries);
        msg = MsgTestUtils.replaceDocument(msg, null, "__substg1.0_0050001F", names.getBytes(StandardCharsets.UTF_16LE));
        return new OutlookMessage(new ByteArrayInputStream(msg));
    }

    private static final byte[] ADDRESS_BOOK_ENTRY = new AddressBookEntryIDStructure("/o=Org/ou=Exchange Administrative Group (FYDIBOHF23SPDLT)/cn=Recipients/cn=johndoe").getEntryID();

    @Test
    public void testParsingReplyToAddressBookEntryWithAddressInName() throws IOException {
        byte[] entries = encodeFlatEntryList(ADDRESS_BOOK_ENTRY, new OneOffEntryIDStructure("other@test.com").getEntryID());
        OutlookMessage message = parseWithReplyTo(entries, "John Doe <jdoe@test.com>;other@test.com");
        assertEquals("Subject", message.getSubject());
        assertEquals(List.of("jdoe@test.com", "other@test.com"), message.getReplyTo());
    }

    @Test
    public void testParsingReplyToAddressBookEntryWithoutAddress() throws IOException {
        byte[] entries = encodeFlatEntryList(ADDRESS_BOOK_ENTRY, new OneOffEntryIDStructure("other@test.com").getEntryID());
        OutlookMessage message = parseWithReplyTo(entries, "John Doe;other@test.com");
        assertEquals("Subject", message.getSubject());
        assertEquals(List.of("other@test.com"), message.getReplyTo());
    }

    @Test
    public void testParsingReplyToUnknownEntry() throws IOException {
        byte[] unknown = new byte[30]; //unknown provider UID
        byte[] entries = encodeFlatEntryList(unknown, new OneOffEntryIDStructure("other@test.com").getEntryID());
        OutlookMessage message = parseWithReplyTo(entries, "Unknown <unknown@test.com>;other@test.com");
        assertEquals(List.of("other@test.com"), message.getReplyTo());
    }
}
