package ch.astorm.jotlmsg.io;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

import org.apache.poi.util.StringUtil;

/**
 * Represents an [MS-OXCDATA] 2.2.5.1 One-Off EntryID Structure in Java.
 * 
 * @author Guido Stein
 */
public class OneOffEntryIDStructure extends FlatEntryStructure {
    // Flags indicate a long-term EntryID.
    private static final byte[] FLAGS = { 0, 0, 0, 0 };

    // Provider UUID is always fix.
    private static final byte[] UUID = { (byte) 0x81, (byte) 0x2B, (byte) 0x1F, (byte) 0xA4, (byte) 0xBE, (byte) 0xA3,
            (byte) 0x10, (byte) 0x19, (byte) 0x9D, (byte) 0x6E, (byte) 0x00, (byte) 0xDD, (byte) 0x01, (byte) 0x0F,
            (byte) 0x54, (byte) 0x02 };

    // Version is 0x0000.
    private static final byte[] VERSION = { 0, 0 };

    // Pad MAE Format M U R L Pad
    private static final byte[] PAD_MAE_FORMAT_M_U_R_L_PAD = { 1, -112, };

    // AddressType is SMTP.
    private static final byte[] ADDRESSTYPE = { 83, 0, 77, 0, 84, 0, 80, 0, 0, 0 };

    private String displayName = null;
    private String emailAddress = null;

    /**
     * Constructor for byte parsing.
     * 
     * @param bf {@link java.nio.ByteBuffer} source for parsing.
     */
    public OneOffEntryIDStructure(ByteBuffer bf) {
        super(bf);

        // Allocate a new ByteBuffer.
        ByteBuffer bf2 = ByteBuffer.wrap(getEntryID()).order(ByteOrder.LITTLE_ENDIAN);

        // Set position to begin of DisplayName.
        bf2.position(OneOffEntryIDStructure.FLAGS.length + OneOffEntryIDStructure.UUID.length
                + OneOffEntryIDStructure.VERSION.length + OneOffEntryIDStructure.PAD_MAE_FORMAT_M_U_R_L_PAD.length);
        int remaining = bf2.remaining();
        byte[] unicodeLEStrings = new byte[remaining];
        bf2.get(unicodeLEStrings, 0, remaining);

        displayName = StringUtil.getFromUnicodeLE0Terminated(unicodeLEStrings, 0, remaining / 2);
        int offset = displayName.length() * 2 + 2;
        String addressType = StringUtil.getFromUnicodeLE0Terminated(unicodeLEStrings, offset, (remaining - offset) / 2);
        offset += addressType.length() * 2 + 2;
        emailAddress = StringUtil.getFromUnicodeLE0Terminated(unicodeLEStrings, offset, (remaining - offset) / 2);
    }

    /**
     * Returns true if the given bytes represent a One-Off EntryID, ie its provider UID
     * is the one-off provider UID.
     *
     * @param entryID The EntryID bytes.
     * @return True if the bytes represent a One-Off EntryID.
     */
    public static boolean isOneOffEntryID(byte[] entryID) {
        int headerLength = FLAGS.length + UUID.length + VERSION.length + PAD_MAE_FORMAT_M_U_R_L_PAD.length;
        return entryID!=null && entryID.length>=headerLength &&
               Arrays.equals(UUID, Arrays.copyOfRange(entryID, FLAGS.length, FLAGS.length+UUID.length));
    }

    /**
     * Parses a One-Off EntryID (without the size prefix of the FlatEntry).
     *
     * @param entryID The EntryID bytes.
     * @return The parsed structure.
     * @throws IllegalArgumentException If the bytes do not represent a One-Off EntryID.
     */
    public static OneOffEntryIDStructure parse(byte[] entryID) {
        if(!isOneOffEntryID(entryID)) { throw new IllegalArgumentException("not a one-off EntryID"); }
        ByteBuffer bf = ByteBuffer.allocate(4+entryID.length).order(ByteOrder.LITTLE_ENDIAN);
        bf.putInt(entryID.length).put(entryID).flip();
        return new OneOffEntryIDStructure(bf);
    }

    /**
     * Constructor for byte conversion.
     * 
     * @param emailAddress ReplyTo email address.
     */
    public OneOffEntryIDStructure(String emailAddress) {
        this(emailAddress, emailAddress);
    }

    /**
     * Constructor for byte conversion.
     * 
     * @param displayName ReplyTo display name of email address.
     * @param emailAddress ReplyTo email address.
     */
    public OneOffEntryIDStructure(String displayName, String emailAddress) {
        super();

        // Calculate total size of ByteBuffer
        long totalSize = OneOffEntryIDStructure.FLAGS.length + OneOffEntryIDStructure.UUID.length
                + OneOffEntryIDStructure.VERSION.length + OneOffEntryIDStructure.PAD_MAE_FORMAT_M_U_R_L_PAD.length;

        byte[] displayNameBytes = StringUtil.getToUnicodeLE(displayName);
        totalSize += displayNameBytes.length + 2; // 2-byte terminating null character

        totalSize += OneOffEntryIDStructure.ADDRESSTYPE.length;

        byte[] emailAddressBytes = StringUtil.getToUnicodeLE(emailAddress);
        totalSize += emailAddressBytes.length + 2; // 2-byte terminating null character

        // Allocate the complete ByteBuffer.
        ByteBuffer bf = ByteBuffer.allocate((int) totalSize).order(ByteOrder.LITTLE_ENDIAN);

        // Fill ByteBuffer.
        bf.put(OneOffEntryIDStructure.FLAGS).put(OneOffEntryIDStructure.UUID).put(OneOffEntryIDStructure.VERSION)
                .put(OneOffEntryIDStructure.PAD_MAE_FORMAT_M_U_R_L_PAD);
        bf.put(displayNameBytes).put((byte) 0).put((byte) 0);
        bf.put(OneOffEntryIDStructure.ADDRESSTYPE);
        bf.put(emailAddressBytes).put((byte) 0).put((byte) 0);

        // Fill FlatEntryStructure's entryID.
        setEntryID(bf.array());
    }

    /**
     * Returns the displayName.
     * 
     * @return The displayName
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Returns the emailAddress.
     * 
     * @return The emailAddress
     */
    public String getEmailAddress() {
        return emailAddress;
    }
}
