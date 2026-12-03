package ch.astorm.jotlmsg.io;

import java.nio.ByteBuffer;

/**
 * Represents an [MS-OXCDATA] 2.3.2 FlatEntry Structure in Java.
 * 
 * @author Guido Stein
 */
public class FlatEntryStructure {
    private long size; // Number of bytes of following EntryID field.
    private byte[] entryID;

    /**
     * Default constructor
     */
    public FlatEntryStructure() {
    };

    /**
     * Constructor for byte parsing.
     * 
     * @param bf {@link java.nio.ByteBuffer} source for parsing. 
     * @throws IllegalArgumentException If the size of the entry exceeds the available bytes.
     */
    public FlatEntryStructure(ByteBuffer bf) {
        // Size is stored in 4 bytes, as an unsigned integer.
        size = Integer.toUnsignedLong(bf.getInt());
        if(size>bf.remaining()) { throw new IllegalArgumentException("invalid FlatEntry size: "+size+" (remaining bytes: "+bf.remaining()+")"); }

        // Copy entry bytes from ByteBuffer.
        entryID = new byte[(int)size];
        bf.get(entryID, 0, (int)size);
    }
    
    /**
     * Returns the number of bytes of following EntryID field.
     * 
     * @return Number of bytes.
     */
    public long getSize() {
        return size;
    }

    /**
     * Returns the EntryID bytes.
     * 
     * @return Byte array representation of EntryID.
     */
    public byte[] getEntryID() {
        return entryID;
    }

    /**
     * Sets the EntryID bytes.
     * 
     * @param entryID Byte array data to set.
     */
    public void setEntryID(byte[] entryID) {
        this.entryID = entryID;
        this.size = entryID.length;
    }
}
