package ch.astorm.jotlmsg.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Iterator;
import java.util.List;

import org.apache.poi.hsmf.MAPIMessage;
import org.apache.poi.hsmf.datatypes.ByteChunk;
import org.apache.poi.hsmf.datatypes.Chunk;
import org.apache.poi.hsmf.datatypes.MAPIProperty;
import org.junit.jupiter.api.Test;

public class FlatEntryListStructureTest {

    @Test
    public void testFlatEntryListStructure1() throws IOException {
        try(InputStream msg = OneOffEntryIDStructureTest.class.getResourceAsStream("../msoutlook/replyto.msg");
            MAPIMessage mapiMessage = new MAPIMessage(msg)) {
            
            byte[] msgBytes = null;
            
            List<Chunk> replyEntriesChunks = mapiMessage.getMainChunks().getAll().get(MAPIProperty.REPLY_RECIPIENT_ENTRIES);
            if(replyEntriesChunks!=null && !replyEntriesChunks.isEmpty()) {
                for(Chunk chunk : replyEntriesChunks) {
                    if(chunk instanceof ByteChunk) {
                        ByteChunk bc = (ByteChunk)chunk;
                        msgBytes = bc.getValue();
                    }
                }
            }
            assertNotNull(msgBytes);
            FlatEntryListStructure<FlatEntryStructure> fels1 = new FlatEntryListStructure<>(FlatEntryStructure.class, msgBytes);
            byte[] newBytes = fels1.toBytes();
            FlatEntryListStructure<FlatEntryStructure> fels2 = new FlatEntryListStructure<>(FlatEntryStructure.class, newBytes);
            
            assertNotNull(fels1);
            assertNotNull(fels2);
            assertEquals(fels1.getCount(), fels2.getCount());
            assertEquals(fels1.getSize(), fels2.getSize());
            
            Iterator<FlatEntryStructure> ooels1Iterator = fels1.iterator();
            Iterator<FlatEntryStructure> ooels2Iterator = fels2.iterator();
            while(ooels1Iterator.hasNext() && ooels2Iterator.hasNext()) {
            	FlatEntryStructure ooe1 = ooels1Iterator.next();
            	FlatEntryStructure ooe2 = ooels2Iterator.next();
                assertEquals(ooe1.getSize(), ooe2.getSize());
                assertArrayEquals(ooe1.getEntryID(), ooe2.getEntryID());
            }
        }
    }
	
    @Test
    public void testFlatEntryListStructure2() throws IOException {
        try(InputStream msg = FlatEntryListStructureTest.class.getResourceAsStream("../msoutlook/replyto.msg");
            MAPIMessage mapiMessage = new MAPIMessage(msg)) {
            
            byte[] msgBytes = null;
            
            List<Chunk> replyEntriesChunks = mapiMessage.getMainChunks().getAll().get(MAPIProperty.REPLY_RECIPIENT_ENTRIES);
            if(replyEntriesChunks!=null && !replyEntriesChunks.isEmpty()) {
                for(Chunk chunk : replyEntriesChunks) {
                    if(chunk instanceof ByteChunk) {
                        ByteChunk bc = (ByteChunk)chunk;
                        msgBytes = bc.getValue();
                    }
                }
            }
            assertNotNull(msgBytes);
            
            FlatEntryListStructure<FlatEntryStructure> fels = new FlatEntryListStructure<>(FlatEntryStructure.class, msgBytes);
            assertEquals(2, fels.getCount());
            assertEquals(208, fels.getSize());
            
            for (FlatEntryStructure fes : fels) {
                assertEquals(98, fes.getSize());
            }
            
            FlatEntryStructure fes = new FlatEntryStructure();
            byte[] entryID = {1, 2, 3, 4};
            fes.setEntryID(entryID);
            fels.addFlatEntryStructure(fes);
            assertEquals(entryID.length, fes.getSize());
            
            assertEquals(3, fels.getCount());
        }
    }
    
    @Test
    public void testFlatEntryListStructure3() throws IOException {
        FlatEntryListStructure<FlatEntryStructure> fels = new FlatEntryListStructure<>();
        fels.addFlatEntryStructure(new FlatEntryStructure());
        fels.addFlatEntryStructure(new OneOffEntryIDStructure("test@test.com"));
        assertEquals(2, fels.getCount());
    }
    
    @Test
    public void testFlatEntryListStructure4() throws IOException {
        FlatEntryListStructure<OneOffEntryIDStructure> fels = new FlatEntryListStructure<>();
        fels.addFlatEntryStructure(new OneOffEntryIDStructure("test@test.com"));
        assertEquals(1, fels.getCount());
    }

    /**
     * Encodes the given entries as a FlatEntryList where each FlatEntry is padded
     * to a 4-byte boundary (no padding when already aligned), as Outlook does.
     */
    public static byte[] encodeFlatEntryList(List<? extends FlatEntryStructure> entries) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for(FlatEntryStructure entry : entries) {
            byte[] entryID = entry.getEntryID();
            body.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(entryID.length).array());
            body.writeBytes(entryID);
            while(body.size()%4!=0) { body.write(0); }
        }
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        list.writeBytes(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(entries.size()).putInt(body.size()).array());
        list.writeBytes(body.toByteArray());
        return list.toByteArray();
    }

    @Test
    public void testParseAlignedEntry() {
        //4 (size) + 38 + 2*(8+11) = 80 bytes: already aligned, hence no padding
        OneOffEntryIDStructure entry = new OneOffEntryIDStructure("John Doe", "john@ex.com");
        assertEquals(0, (4+entry.getSize())%4);

        byte[] bytes = encodeFlatEntryList(List.of(entry));
        FlatEntryListStructure<OneOffEntryIDStructure> fels = new FlatEntryListStructure<>(OneOffEntryIDStructure.class, bytes);
        assertEquals(1, fels.getCount());
        assertEquals("John Doe", fels.getFlatEntryStructures().get(0).getDisplayName());
        assertEquals("john@ex.com", fels.getFlatEntryStructures().get(0).getEmailAddress());
    }

    @Test
    public void testParseAlignedEntryFollowedByAnother() {
        List<OneOffEntryIDStructure> entries = List.of(new OneOffEntryIDStructure("John Doe", "john@ex.com"), new OneOffEntryIDStructure("reply@test.com"));
        byte[] bytes = encodeFlatEntryList(entries);
        FlatEntryListStructure<OneOffEntryIDStructure> fels = new FlatEntryListStructure<>(OneOffEntryIDStructure.class, bytes);
        assertEquals(2, fels.getCount());
        assertEquals("john@ex.com", fels.getFlatEntryStructures().get(0).getEmailAddress());
        assertEquals("reply@test.com", fels.getFlatEntryStructures().get(1).getEmailAddress());
    }

    @Test
    public void testWriteAlignedEntry() {
        List<OneOffEntryIDStructure> entries = List.of(new OneOffEntryIDStructure("John Doe", "john@ex.com"), new OneOffEntryIDStructure("reply@test.com"));
        FlatEntryListStructure<OneOffEntryIDStructure> fels = new FlatEntryListStructure<>();
        entries.forEach(fels::addFlatEntryStructure);

        byte[] expected = encodeFlatEntryList(entries);
        assertEquals(expected.length-8, fels.getSize());
        assertArrayEquals(expected, fels.toBytes());
        assertEquals(expected.length-8, fels.getSize());
    }

    @Test
    public void testParseUnpaddedLastEntry() {
        //some writers do not pad the last entry
        OneOffEntryIDStructure entry = new OneOffEntryIDStructure("reply@test.com");
        byte[] padded = encodeFlatEntryList(List.of(entry));
        int unpaddedLength = 8+4+(int)entry.getSize();
        byte[] unpadded = new byte[unpaddedLength];
        System.arraycopy(padded, 0, unpadded, 0, unpaddedLength);
        ByteBuffer.wrap(unpadded).order(ByteOrder.LITTLE_ENDIAN).putInt(4, unpaddedLength-8);

        FlatEntryListStructure<OneOffEntryIDStructure> fels = new FlatEntryListStructure<>(OneOffEntryIDStructure.class, unpadded);
        assertEquals("reply@test.com", fels.getFlatEntryStructures().get(0).getEmailAddress());
    }

    private static byte[] listWithEntrySize(int entrySize) {
        return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putInt(8).putInt(entrySize).putInt(0).array();
    }

    @Test
    public void testEntrySizeExceedingData() {
        //a 16 bytes list must not trigger an allocation of ~2 GB
        assertThrows(IllegalArgumentException.class, () -> new FlatEntryStructure(ByteBuffer.wrap(listWithEntrySize(0x7FFFFFF0), 8, 8).order(ByteOrder.LITTLE_ENDIAN)));
        assertThrows(IllegalArgumentException.class, () -> new FlatEntryStructure(ByteBuffer.wrap(listWithEntrySize(5), 8, 8).order(ByteOrder.LITTLE_ENDIAN)));
        assertThrows(RuntimeException.class, () -> new FlatEntryListStructure<>(FlatEntryStructure.class, listWithEntrySize(0x7FFFFFF0)));
    }

    @Test
    public void testNegativeEntrySize() {
        //0xFFFFFFFB is an unsigned size, not -5
        assertThrows(IllegalArgumentException.class, () -> new FlatEntryStructure(ByteBuffer.wrap(listWithEntrySize(-5), 8, 8).order(ByteOrder.LITTLE_ENDIAN)));
    }

    @Test
    public void testEntrySizeMatchingData() {
        FlatEntryStructure fes = new FlatEntryStructure(ByteBuffer.wrap(listWithEntrySize(4), 8, 8).order(ByteOrder.LITTLE_ENDIAN));
        assertEquals(4, fes.getSize());
        assertArrayEquals(new byte[4], fes.getEntryID());
    }
}
