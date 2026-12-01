package ch.astorm.jotlmsg.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

public class AddressBookEntryIDStructureTest {

    @Test
    public void testOutlookCompatibleBytes() {
        // EntryID as written by Outlook for an Exchange mailbox (/o=X/cn=a)
        byte[] expected = {
            0, 0, 0, 0,
            (byte) 0xDC, (byte) 0xA7, 0x40, (byte) 0xC8, (byte) 0xC0, 0x42, 0x10, 0x1A, (byte) 0xB4, (byte) 0xB9, 0x08, 0x00, 0x2B, 0x2F, (byte) 0xE1, (byte) 0x82,
            1, 0, 0, 0,
            0, 0, 0, 0,
            '/', 'o', '=', 'X', '/', 'c', 'n', '=', 'a', 0 };
        AddressBookEntryIDStructure s = new AddressBookEntryIDStructure("/o=X/cn=a");
        assertArrayEquals(expected, s.getEntryID());

        assertTrue(AddressBookEntryIDStructure.isAddressBookEntryID(expected));
        AddressBookEntryIDStructure parsed = AddressBookEntryIDStructure.parse(expected);
        assertEquals("/o=X/cn=a", parsed.getX500DN());
        assertEquals(AddressBookEntryIDStructure.TYPE_LOCAL_MAIL_USER, parsed.getType());
    }

    @Test
    public void testOneOffIsNotAddressBook() {
        assertFalse(AddressBookEntryIDStructure.isAddressBookEntryID(new OneOffEntryIDStructure("a@b.c").getEntryID()));
        assertFalse(AddressBookEntryIDStructure.isAddressBookEntryID(null));
    }
}
