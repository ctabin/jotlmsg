package ch.astorm.jotlmsg.io;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Represents an [MS-OXCDATA] 2.2.5.2 Address Book EntryID Structure in Java.
 * <p>This EntryID references an object of the Exchange address book (GAL) by its
 * X500 distinguished name ({@code legacyExchangeDN}), for instance
 * {@code /o=Org/ou=Exchange Administrative Group (FYDIBOHF23SPDLT)/cn=Recipients/cn=mailbox}.</p>
 */
public class AddressBookEntryIDStructure {
    // Flags indicate a long-term EntryID.
    private static final byte[] FLAGS = { 0, 0, 0, 0 };

    // Provider UID of the Exchange address book: {C840A7DC-42C0-1A10-B4B9-08002B2FE182}.
    private static final byte[] PROVIDER_UID = { (byte) 0xDC, (byte) 0xA7, (byte) 0x40, (byte) 0xC8, (byte) 0xC0, (byte) 0x42,
            (byte) 0x10, (byte) 0x1A, (byte) 0xB4, (byte) 0xB9, (byte) 0x08, (byte) 0x00, (byte) 0x2B, (byte) 0x2F,
            (byte) 0xE1, (byte) 0x82 };

    private static final int VERSION = 1;

    /**
     * Type of the referenced object: a local mail user (mailbox).
     */
    public static final int TYPE_LOCAL_MAIL_USER = 0x00000000;

    private static final int HEADER_LENGTH = FLAGS.length + PROVIDER_UID.length + 4 + 4;

    private final int type;
    private final String x500DN;

    /**
     * Creates a new structure referencing a mailbox by its {@code legacyExchangeDN}.
     *
     * @param x500DN The X500 distinguished name ({@code legacyExchangeDN}) of the mailbox.
     */
    public AddressBookEntryIDStructure(String x500DN) {
        this(TYPE_LOCAL_MAIL_USER, x500DN);
    }

    /**
     * Creates a new structure.
     *
     * @param type The type of the referenced object (see [MS-OXCDATA] 2.2.5.2).
     * @param x500DN The X500 distinguished name of the referenced object.
     */
    public AddressBookEntryIDStructure(int type, String x500DN) {
        if(x500DN==null || x500DN.isEmpty()) { throw new IllegalArgumentException("x500DN must not be empty"); }
        this.type = type;
        this.x500DN = x500DN;
    }

    /**
     * Returns true if the given bytes represent an Address Book EntryID.
     *
     * @param entryID The EntryID bytes.
     * @return True if the provider UID matches the Exchange address book.
     */
    public static boolean isAddressBookEntryID(byte[] entryID) {
        return entryID!=null && entryID.length>HEADER_LENGTH &&
               Arrays.equals(PROVIDER_UID, Arrays.copyOfRange(entryID, FLAGS.length, FLAGS.length+PROVIDER_UID.length));
    }

    /**
     * Parses an Address Book EntryID.
     *
     * @param entryID The EntryID bytes.
     * @return The parsed structure.
     * @throws IllegalArgumentException If the bytes do not represent an Address Book EntryID.
     */
    public static AddressBookEntryIDStructure parse(byte[] entryID) {
        if(!isAddressBookEntryID(entryID)) { throw new IllegalArgumentException("not an address book EntryID"); }
        ByteBuffer bf = ByteBuffer.wrap(entryID).order(ByteOrder.LITTLE_ENDIAN);
        int type = bf.getInt(FLAGS.length + PROVIDER_UID.length + 4);
        int end = HEADER_LENGTH;
        while(end<entryID.length && entryID[end]!=0) { ++end; }
        return new AddressBookEntryIDStructure(type, new String(entryID, HEADER_LENGTH, end-HEADER_LENGTH, StandardCharsets.US_ASCII));
    }

    /**
     * Returns the type of the referenced object.
     *
     * @return The type.
     */
    public int getType() {
        return type;
    }

    /**
     * Returns the X500 distinguished name of the referenced object.
     *
     * @return The X500 DN.
     */
    public String getX500DN() {
        return x500DN;
    }

    /**
     * Returns the binary EntryID.
     *
     * @return The EntryID bytes.
     */
    public byte[] getEntryID() {
        byte[] dn = x500DN.getBytes(StandardCharsets.US_ASCII);
        ByteBuffer bf = ByteBuffer.allocate(HEADER_LENGTH + dn.length + 1).order(ByteOrder.LITTLE_ENDIAN);
        bf.put(FLAGS).put(PROVIDER_UID).putInt(VERSION).putInt(type).put(dn).put((byte) 0);
        return bf.array();
    }
}
