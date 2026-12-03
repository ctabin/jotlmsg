/*
  jotlmsg API
  Copyright (C) 2017 Cédric Tabin

  This file is part of jotlmsg, a library to easily manipulate and generate
  Outlook msg files.
  The author can be contacted on http://www.astorm.ch/blog/index.php?contact

  Redistribution and use in source and binary forms, with or without
  modification, are permitted provided that the following conditions
  are met:
  1. Redistributions of source code must retain the above copyright
     notice, this list of conditions and the following disclaimer.
  2. Redistributions in binary form must reproduce the above copyright
     notice, this list of conditions and the following disclaimer in
     the documentation and/or other materials provided with the
     distribution.
  3. The names of the authors may not be used to endorse or promote
     products derived from this software without specific prior
     written permission.
 
  THIS SOFTWARE IS PROVIDED BY THE AUTHORS ``AS IS'' AND ANY EXPRESS
  OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
  WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
  ARE DISCLAIMED.  IN NO EVENT SHALL THE AUTHORS BE LIABLE FOR ANY
  DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
  DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE
  GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
  INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER
  IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR
  OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN
  IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
*/

package ch.astorm.jotlmsg;

import ch.astorm.jotlmsg.OutlookMessageAttachment.InputStreamCreator;
import ch.astorm.jotlmsg.OutlookMessageAttachment.MemoryInputStreamCreator;
import ch.astorm.jotlmsg.OutlookMessageRecipient.Type;
import ch.astorm.jotlmsg.io.UncompressedRtfOutputStream;
import ch.astorm.jotlmsg.io.AddressBookEntryIDStructure;
import ch.astorm.jotlmsg.io.FlatEntryListStructure;
import ch.astorm.jotlmsg.io.FlatEntryStructure;
import ch.astorm.jotlmsg.io.MessagePropertiesChunk;
import ch.astorm.jotlmsg.io.OneOffEntryIDStructure;
import ch.astorm.jotlmsg.io.PropertiesChunk;
import static ch.astorm.jotlmsg.io.PropertiesChunk.FLAG_READABLE;
import static ch.astorm.jotlmsg.io.PropertiesChunk.FLAG_WRITEABLE;
import ch.astorm.jotlmsg.io.StoragePropertiesChunk;
import jakarta.activation.DataHandler;
import jakarta.mail.Address;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;
import org.apache.poi.hsmf.MAPIMessage;
import org.apache.poi.hsmf.datatypes.AttachmentChunks;
import org.apache.poi.hsmf.datatypes.ByteChunk;
import org.apache.poi.hsmf.datatypes.Chunk;
import org.apache.poi.hsmf.datatypes.MAPIProperty;
import org.apache.poi.hsmf.datatypes.NameIdChunks;
import org.apache.poi.hsmf.datatypes.PropertyValue;
import org.apache.poi.hsmf.datatypes.PropertyValue.BooleanPropertyValue;
import org.apache.poi.hsmf.datatypes.PropertyValue.LongPropertyValue;
import org.apache.poi.hsmf.datatypes.PropertyValue.TimePropertyValue;
import org.apache.poi.hsmf.datatypes.RecipientChunks;
import org.apache.poi.hsmf.datatypes.StringChunk;
import org.apache.poi.hsmf.datatypes.Types;
import org.apache.poi.hsmf.exceptions.ChunkNotFoundException;
import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.util.CodePageUtil;
import org.apache.poi.util.IOUtils;
import org.apache.poi.util.StringUtil;

/**
 * Represents an Outlook message.
 * <p>This class is meant to be a very simple and easy-to-use API to read and create
 * {@code .msg} files for Microsoft Outlook. It is also compatible with the standard
 * {@code javax.mail} package, by the usage of the {@link #toMimeMessage()} method.</p>
 * <p>This implementation is capable of generating {@code .msg} files that can be open by
 * Microsoft Outlook, so it behaves like if the user has created a new email. However it's
 * purpose is not to make a full-integration of Microsoft Outlook with all the features it
 * has (such as calendars, appointments, tasks, ...). Those features may be covered in future
 * developments.</p>
 * <p>The Microsoft specification {@code MS-OXCMSG} can be found in the {@code ms-specifications}
 * folder of jotlmsg, or can be downloaded <a href="https://msdn.microsoft.com/en-us/library/cc463900%28v=exchg.80%29.aspx">here</a>.
 * The detailed list of properties {@code MS-OXPROPS} is also available in the {@code ms-specifications}
 * folder or <a href="https://msdn.microsoft.com/en-us/library/cc433490%28v=exchg.80%29.aspx">here</a>.</p>
 * 
 * @author Cedric Tabin
 */
public class OutlookMessage {
    private static final int RECIPIENT_FLAGS_DISPLAY_NAME_INCLUDED = 0x10;
    private static final int TRANSMITTABLE_DISPLAY_NAME_SAME_AS_DISPLAY_NAME = 0x40;
    private static final int RECIPIENT_FLAGS_TYPE_SMTP = 0x3;
    private static final String RTF_PLACEHOLDER = "#empty";
    
    private String subject;
    private String plainTextBody;
    private String htmlBody;
    private String from;
    private String fromName;
    private String fromExchangeDN;
    private List<String> replyTo;
    private Date sentDate;
    
    private final Map<Type, List<OutlookMessageRecipient>> recipients = new EnumMap<>(Type.class);
    private final List<OutlookMessageAttachment> attachments = new ArrayList<>(8);

    /**
     * Format of a MIME date that can be used as pattern in a {@link SimpleDateFormat}.
     */
    public static final String MIME_DATE_FORMAT = "EEE, d MMM yyyy HH:mm:ss Z (z)";

    /**
     * Creates a new empty message.
     */
    public OutlookMessage() {}
    
    /**
     * Creates a new message with the data of the specified {@code mapiMessageInputStream}.
     * 
     * @param mapiMessageInputStream The source message data.
     * @throws IOException If an I/O error occurs.
     */
    public OutlookMessage(InputStream mapiMessageInputStream) throws IOException {
        try(MAPIMessage mapiMessage = new MAPIMessage(mapiMessageInputStream)) {
            parseMAPIMessage(mapiMessage);
        }
    }
    
    /**
     * Creates a new message with the data of the specified {@code mapiMessageFile}.
     * 
     * @param mapiMessageFile The source message data.
     * @throws IOException If an I/O error occurs.
     */
    public OutlookMessage(File mapiMessageFile) throws IOException {
        //all the data is copied during the parsing, hence the file can be released
        try(MAPIMessage mapiMessage = new MAPIMessage(mapiMessageFile)) {
            parseMAPIMessage(mapiMessage);
        }
    }
    
    /**
     * Creates a new message with the data of the specified {@code mapiMessage}.
     * All the data will be copied from the source message and the latter can be then discarded.
     * 
     * @param mapiMessage The source message data.
     */
    public OutlookMessage(MAPIMessage mapiMessage) {
        parseMAPIMessage(mapiMessage);
    }
    
    /**
     * Defines the subject of the message.
     * This value may be null.
     */
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }

    /**
     * Defines the plain text body of the message. This value may be null.
     * <p>If both a plain text and an html body are set, then the html body will be
     * displayed by Outlook.</p>
     */
    public String getPlainTextBody() { return plainTextBody; }
    public void setPlainTextBody(String plainTextBody) { this.plainTextBody = plainTextBody; }

    /**
     * Defines the HTML body of the message. This value may be null.
     * <p>If both a plain text and an html body are set, then the html body will be
     * displayed by Outlook.</p>
     */
    public String getHtmlBody() { return htmlBody; }
    public void setHtmlBody(String htmlBody) { this.htmlBody = htmlBody; }

    /**
     * Defines the {@code From} email address from which a message has been sent.
     * This value may be null.
     */
    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    /**
     * Defines the display name of the {@code From} address (for instance the name
     * of a shared mailbox). This value may be null.
     * <p>In the {@code .msg} file, this value is only used in combination with {@link #getFromExchangeDN()}.
     * It is also used as display name of the {@code From} address by {@link #toMimeMessage()}.</p>
     */
    public String getFromName() { return fromName; }
    public void setFromName(String fromName) { this.fromName = fromName; }

    /**
     * Defines the X500 distinguished name ({@code legacyExchangeDN}) of the Exchange
     * mailbox the message is sent from, for instance
     * {@code /o=Org/ou=Exchange Administrative Group (FYDIBOHF23SPDLT)/cn=Recipients/cn=shared}.
     * This value may be null.
     * <p>If set, the {@code .msg} file will contain the {@code PR_SENT_REPRESENTING_*} properties
     * with an Exchange Address Book EntryID referencing this mailbox, instead of the
     * {@code PR_SENDER_*} properties. This allows Outlook to send the message as/on behalf of
     * a shared mailbox (Exchange checks the SendAs/SendOnBehalf permission against the resolved
     * mailbox). The SMTP address is taken from {@link #getFrom()}.</p>
     * <p>The value can be obtained with {@code Get-Mailbox <mailbox> | fl LegacyExchangeDN}.</p>
     */
    public String getFromExchangeDN() { return fromExchangeDN; }
    public void setFromExchangeDN(String fromExchangeDN) { this.fromExchangeDN = fromExchangeDN; }

    /**
     * Defines the addresses use when the user hits the 'reply' button.
     * Currently, this value is only used to create a {@link MimeMessage} but isn't
     * used for {@code .msg} generation.
     * This value may be null.
     * 
     * @see #toMimeMessage()
     */
    public List<String> getReplyTo() { return replyTo; }
    public void setReplyTo(List<String> replyTo) { this.replyTo = replyTo; }

    /**
     * Defines the sent date of the message. If this value is not defined, then it
     * means the message is considered as unsent.
     * <p>However, it is possible that this value is set when reading a message that
     * was created by Outlook and may then contains its creation date.</p>
     */
    public Date getSentDate() { return sentDate; }
    public void setSentDate(Date d) { this.sentDate = d; }

    /**
     * Returns all the recipients of the specified type. If there is none, then an
     * empty list will be returned.
     * 
     * @param type The recipients type.
     * @return An immutable list with all the recipients of the given type.
     */
    public List<OutlookMessageRecipient> getRecipients(Type type) {
        return Collections.unmodifiableList(recipients.getOrDefault(type, new ArrayList<>(0)));
    }
    
    /**
     * Returns all the recipients of this message. If there is no recipient, an empty
     * list will be returned.
     * 
     * @return A new list with all the recipients.
     */
    public List<OutlookMessageRecipient> getAllRecipients() {
        List<OutlookMessageRecipient> allRecipients = new ArrayList<>(16);
        recipients.forEach((k,v) -> allRecipients.addAll(v));
        return allRecipients;
    }
    
    /**
     * Creates and add a new {@code OutlookMessageRecipient} to this message.
     * 
     * @param type The type.
     * @param email The email.
     * @return The created recipient.
     */
    public OutlookMessageRecipient addRecipient(Type type, String email) { return addRecipient(type, email, null); }
    
    /**
     * Creates and add a new {@code OutlookMessageRecipient} to this message.
     * 
     * @param type The type.
     * @param email The email.
     * @param name The name or null.
     * @return The created recipient.
     */
    public OutlookMessageRecipient addRecipient(Type type, String email, String name) {  
        OutlookMessageRecipient recipient = new OutlookMessageRecipient(type, email, name);
        addRecipient(recipient);
        return recipient;
    }
    
    /**
     * Add the specified {@code recipient} to this message.
     * 
     * @param recipient The recipient to add.
     */
    public void addRecipient(OutlookMessageRecipient recipient) { 
        if(recipient==null) { throw new IllegalArgumentException("recipient is not defined"); }
        List<OutlookMessageRecipient> typeRecipients = recipients.get(recipient.getType());
        if(typeRecipients==null) {
            typeRecipients = new ArrayList<>(31);
            recipients.put(recipient.getType(), typeRecipients);
        }
        typeRecipients.add(recipient);
    }
    
    /**
     * Removes the specified {@code recipient} from this message.
     * 
     * @param recipient The recipient to remove.
     */
    public void removeRecipient(OutlookMessageRecipient recipient) {
        List<OutlookMessageRecipient> typeRecipients = recipients.get(recipient.getType());
        if(typeRecipients!=null) { typeRecipients.remove(recipient); }
    }
    
    /**
     * Removes all the recipients of the given type.
     * 
     * @param type The type of recipients to remove.
     */
    public void removeAllRecipients(Type type) {
        recipients.remove(type);
    }
    
    /**
     * Removes all the recipients.
     */
    public void removeAllRecipients() {
        recipients.clear();
    }
    
    /**
     * Returns the attachments of this message. This list can be directly modified.
     * 
     * @return The attachments.
     */
    public List<OutlookMessageAttachment> getAttachments() {
        return attachments;
    }
    
    /**
     * Add a new attachment to this message.
     * <p>The data of the {@code InputStream} will be loaded into memory (see {@link MemoryInputStreamCreator}).
     * If you don't expect to invoke {@link #writeTo(java.io.OutputStream) writeTo()} or {@link #toMimeMessage() toMimeMessage()} multiple times,
     * then consider using the {@link #addAttachment(java.lang.String, java.lang.String, ch.astorm.jotlmsg.OutlookMessageAttachment.InputStreamCreator) other}
     * method, which uses a {@link InputStreamCreator}.</p>
     * <p>The <a href="https://fr.wikipedia.org/wiki/Type_de_m%C3%A9dias">MIME</a> type must be set
     * accordingly to the {@code input}.</p>
     * 
     * @param name The name.
     * @param mimeType The MIME type.
     * @param input The input data.
     * @return The created attachment.
     */
    public OutlookMessageAttachment addAttachment(String name, String mimeType, InputStream input) {
        OutlookMessageAttachment attachment = new OutlookMessageAttachment(name, mimeType, input);
        addAttachment(attachment);
        return attachment;
    }
    
    /**
     * Add a new attachment to this message. The {@code InputStreamCreator} can be
     * set to the attachment later.
     * <p>To use this method with a single-usage {@code InputStream}:</p>
     * <pre>message.addAttachment("myAttachment", "text/plain", a -&gt; myInputStream);</pre>
     * <p>The <a href="https://fr.wikipedia.org/wiki/Type_de_m%C3%A9dias">MIME</a> type must be set
     * accordingly to the {@code input}.</p>
     *
     * @param name The name.
     * @param mimeType The MIME type.
     * @param inputStreamCreator The {@code InputStream} creator or null.
     * @return The created attachment.
     */
    public OutlookMessageAttachment addAttachment(String name, String mimeType, InputStreamCreator inputStreamCreator) {
        OutlookMessageAttachment attachment = new OutlookMessageAttachment(name, mimeType, inputStreamCreator);
        addAttachment(attachment);
        return attachment;
    }
    
    /**
     * Add a new attachment to this message. 
     * 
     * @param attachment The attachment.
     */
    public void addAttachment(OutlookMessageAttachment attachment) {
        if(attachment==null) { throw new IllegalArgumentException("attachment is not defined"); }
        attachments.add(attachment);
    }
    
    /**
     * Removes the specified attachment from this message.
     * 
     * @param attachment The attachment to remove.
     */
    public void removeAttachment(OutlookMessageAttachment attachment) {
        attachments.remove(attachment);
    }
    
    /**
     * Removes all the attachments from this message.
     */
    public void removeAllAttachments() {
        attachments.clear();
    }
    
    /**
     * Creates a new {@code MimeMessage} from this {@code OutlookMessage}.
     * A new {@link Session} will be created with an empty {@code Properties} instance.
     *
     * @return A new {@code MimeMessage} instance.
     * @see #toMimeMessage(java.util.Properties)
     */
    public MimeMessage toMimeMessage() throws IOException, MessagingException {
        return toMimeMessage(new Properties());
    }
    
    /**
     * Creates a new {@code MimeMessage} from this {@code OutlookMessage}.
     * A new {@link Session} will be created with the specified {@code sessionProps}.
     * 
     * @param sessionProps The {@code Session} properties.
     * @return A new {@code MimeMessage} instance.
     * @see #toMimeMessage(javax.mail.Session) 
     */
    public MimeMessage toMimeMessage(Properties sessionProps) throws IOException, MessagingException {
        Session session = Session.getInstance(sessionProps);
        return toMimeMessage(session);
    }
    
    /**
     * Creates a new {@code MimeMessage} from this {@code OutlookMessage}.
     * This method will generate a multipart/mixed {@code MimeMessage}, with the first
     * part being the message body (named 'body').
     * 
     * @param session The {@code Session} to use for message creation.
     * @return A new {@code MimeMessage} instance.
     */
    public MimeMessage toMimeMessage(Session session) throws IOException, MessagingException {
        MimeMessage message = new MimeMessage(session);
        message.setSentDate(sentDate);
        
        String subject = getSubject();
        if(subject!=null) { message.setSubject(subject); }
        
        String from = extractEmail(getFrom());
        if(from!=null) { message.setFrom(fromName!=null ? new InternetAddress(from, fromName, StandardCharsets.UTF_8.name()) : new InternetAddress(from)); }
        
        List<String> replyTo = getReplyTo();
        if(replyTo!=null) {
            List<Address> replyAddresses = new ArrayList<>(replyTo.size());
            for(String replyToEmail : replyTo) {
                String replyToEmailExtracted = extractEmail(replyToEmail);
                if(replyToEmailExtracted!=null) { replyAddresses.add(new InternetAddress(replyToEmailExtracted)); }
            }
            message.setReplyTo(replyAddresses.toArray(new Address[replyAddresses.size()]));
        }
        
        for(OutlookMessageRecipient recipient : getAllRecipients()) {
            Address address = recipient.getAddress();
            if(address!=null) { message.addRecipient(recipient.getType().getRecipientType(), address); }
        }

        String plainText = getPlainTextBody();
        String html = getHtmlBody();

        if(plainText==null && html==null) { throw new MessagingException("missing body"); }

        final List<OutlookMessageAttachment> regularAttachments = getAttachments().stream()
                .filter(att -> att.getContentId() == null)
                .toList();

        final List<OutlookMessageAttachment> inlineAttachments = getAttachments().stream()
                .filter(att -> att.getContentId() != null)
                .toList();

        final MimeMultipart multipart = new MimeMultipart();

        final List<MimeBodyPart> bodies = new ArrayList<>();
        if(plainText!=null) {
            MimeBodyPart plainBody = new MimeBodyPart();
            plainBody.setText(plainText, StandardCharsets.UTF_8.name(), "plain");
            bodies.add(plainBody);
        }
        if(html!=null) {
            MimeBodyPart htmlBody = new MimeBodyPart();
            htmlBody.setText(getHtmlBody(), StandardCharsets.UTF_8.name(), "html");
            bodies.add(htmlBody);
        }

        final MimeBodyPart combinedBodiesPart;
        if (bodies.size() > 1) {
            final MimeMultipart alternativePart = new MimeMultipart("alternative");
            for (MimeBodyPart body : bodies) {
                alternativePart.addBodyPart(body);
            }
            combinedBodiesPart = new MimeBodyPart();
            combinedBodiesPart.setContent(alternativePart);
        } else {
            combinedBodiesPart = bodies.get(0);
        }

        if (inlineAttachments.isEmpty()) {
            multipart.addBodyPart(combinedBodiesPart);
        } else {
            final MimeMultipart relatedPart = new MimeMultipart("related");
            relatedPart.addBodyPart(combinedBodiesPart);

            for(OutlookMessageAttachment attachment : inlineAttachments) {
                String name = attachment.getName();
                String mimeType = attachment.getMimeType();
                byte[] data = readAttachement(attachment);
                String contentId = attachment.getContentId();

                MimeBodyPart part = new MimeBodyPart();
                part.setDataHandler(new DataHandler(new ByteArrayDataSource(data, mimeTypeOrDefault(mimeType))));
                part.setContentID(removeLineBreaks(contentId));
                part.setHeader("Content-Disposition", "inline");
                part.setFileName(removeLineBreaks(name));
                relatedPart.addBodyPart(part);
            }

            final MimeBodyPart relatedBodyPart = new MimeBodyPart();
            relatedBodyPart.setContent(relatedPart);
            multipart.addBodyPart(relatedBodyPart);
        }

        for(OutlookMessageAttachment attachment : regularAttachments) {
            String name = attachment.getName();
            String mimeType = attachment.getMimeType();
            byte[] data = readAttachement(attachment);
            String contentId = attachment.getContentId();

            MimeBodyPart part = new MimeBodyPart();
            part.setDataHandler(new DataHandler(new ByteArrayDataSource(data, mimeTypeOrDefault(mimeType))));
            if (contentId != null) {
                part.setContentID(removeLineBreaks(contentId));
                part.setHeader("Content-Disposition", "inline");
            }
            part.setFileName(removeLineBreaks(name));
            multipart.addBodyPart(part);
        }
        
        message.setContent(multipart);
        return message;
    }

    /**
     * Default MIME type of an attachment without MIME type.
     */
    private static final String DEFAULT_ATTACHMENT_MIME_TYPE = "application/octet-stream";

    private static String mimeTypeOrDefault(String mimeType) {
        return mimeType!=null && !mimeType.trim().isEmpty() ? mimeType : DEFAULT_ATTACHMENT_MIME_TYPE;
    }

    private static final Pattern LINE_BREAKS = Pattern.compile("[\\r\\n]+");

    /**
     * Replaces the CR and LF characters by a space. Those values are written as-is in
     * the MIME headers (Content-ID, Content-Disposition), hence line breaks coming from
     * an untrusted {@code .msg} file would allow to inject headers.
     */
    private static String removeLineBreaks(String value) {
        return value!=null ? LINE_BREAKS.matcher(value).replaceAll(" ") : null;
    }

    /**
     * Extracts the mail from a mixed mail string, for instance "John Doe &lt;john.doe@hotmail.com&gt;".
     * <p>This method uses a simple pattern to get the first string which looks like an email,
     * eg there is an @ with at least one char on each side. Spaces are considered as separators.</p>
     * <p>If there are multiple mails in {@code mixedMailStr}, only the first one will be returned.</p>
     * <p>This method does not check at all if the returned mail is valid.</p>
     * <p>The input is scanned once (linear time), so it is safe to use on untrusted data.</p>
     *
     * @param mixedMailStr A string that contains (potentially) an email address.
     * @return The first string looking like an email or null.
     */
    public static String extractEmail(String mixedMailStr) {
        if(mixedMailStr==null || mixedMailStr.trim().isEmpty()) {
            return null;
        }

        //finds the first token (delimited by whitespaces, '<', '>', ',' or '/') that contains
        //an '@' with at least one char on each side
        int length = mixedMailStr.length();
        int start = 0;
        while(start<length) {
            while(start<length && isMailSeparator(mixedMailStr.charAt(start))) { ++start; }

            int end = start;
            boolean hasAt = false;
            while(end<length && !isMailSeparator(mixedMailStr.charAt(end))) {
                if(mixedMailStr.charAt(end)=='@' && end>start && end+1<length && !isMailSeparator(mixedMailStr.charAt(end+1))) { hasAt = true; }
                ++end;
            }

            if(hasAt) { return mixedMailStr.substring(start, end); }
            start = end;
        }
        return null;
    }

    private static boolean isMailSeparator(char c) {
        //same characters as the [\s<>,/] regular expression class
        return c==' ' || c=='\t' || c=='\n' || c==0x0B || c=='\f' || c=='\r' ||
               c=='<' || c=='>' || c==',' || c=='/';
    }

    /**
     * Writes the content of this message to the specified {@code file}. The created
     * file will be in format {@code .msg} that can be open by Microsoft Outlook.
     * 
     * @param file The {@code .msg} file to create.
     * @throws IOException If an I/O error occurs.
     */
    public void writeTo(File file) throws IOException {
        try(FileOutputStream fos = new FileOutputStream(file)) {
            writeTo(fos);
        }
    }
    
    /**
     * Writes the content of this message to the specified {@code outputStream}. The
     * bytes written represent a {@code .msg} file that can be open by Microsoft Outlook.
     * The {@code outputStream} will remain open.
     * 
     * @param outputStream The stream to write to.
     * @throws IOException If an I/O error occurs.
     */
    public void writeTo(OutputStream outputStream) throws IOException {
        POIFSFileSystem fs = new POIFSFileSystem();
        
        List<OutlookMessageRecipient> recipients = getAllRecipients();
        List<OutlookMessageAttachment> attachments = getAttachments();
        List<String> replyToRecipents = getReplyTo();
        String plainTextBody = getPlainTextBody();
        String htmlBody = getHtmlBody();
        String subject = getSubject();
        String from = getFrom();
        
        //an RTF body is necessary to show an HTML body in Outlook
        String rtfBody = htmlBody!=null ? RTF_PLACEHOLDER : null;
        
        //creates the basic structure (page 17, point 2.2.3)
        DirectoryEntry nameid = fs.createDirectory(NameIdChunks.NAME);
        nameid.createDocument(PropertiesChunk.PREFIX+"00020102", new ByteArrayInputStream(new byte[0])); //GUID Stream
        nameid.createDocument(PropertiesChunk.PREFIX+"00030102", new ByteArrayInputStream(new byte[0])); //Entry Stream (mandatory, otherwise Outlook crashes)
        nameid.createDocument(PropertiesChunk.PREFIX+"00040102", new ByteArrayInputStream(new byte[0])); //String Stream
        
        //creates the top-level structure of data
        MessagePropertiesChunk topLevelChunk = new MessagePropertiesChunk();
        topLevelChunk.setAttachmentCount(attachments.size());
        topLevelChunk.setRecipientCount(recipients.size());
        topLevelChunk.setNextAttachmentId(attachments.size()); //actually indicates the next free id !
        topLevelChunk.setNextRecipientId(recipients.size()); //actually indicates the next free id !

        //constants values can be found here: https://msdn.microsoft.com/en-us/library/ee219881(v=exchg.80).aspx
        topLevelChunk.setProperty(createLongPropertyValue(MAPIProperty.STORE_SUPPORT_MASK, 0x00040000)); //all the strings will be in unicode
        topLevelChunk.setProperty(new PropertyValue(MAPIProperty.MESSAGE_CLASS, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE("IPM.Note"))); //outlook message
        topLevelChunk.setProperty(createBooleanPropertyValue(MAPIProperty.HASATTACH, !attachments.isEmpty()));
        if(sentDate==null) { topLevelChunk.setProperty(createLongPropertyValue(MAPIProperty.MESSAGE_FLAGS, 8)); } //mfUnsent - https://msdn.microsoft.com/en-us/library/ee160304(v=exchg.80).aspx
        else {
            SimpleDateFormat mdf = new SimpleDateFormat(MIME_DATE_FORMAT, Locale.ROOT);
            topLevelChunk.setProperty(createLongPropertyValue(MAPIProperty.MESSAGE_FLAGS, 2)); //mfUnmodified
            topLevelChunk.setProperty(createTimePropertyValue(MAPIProperty.CLIENT_SUBMIT_TIME, sentDate));
            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.TRANSPORT_MESSAGE_HEADERS, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE("Date: "+mdf.format(sentDate))));
        }
        if(subject!=null) { topLevelChunk.setProperty(new PropertyValue(MAPIProperty.SUBJECT, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(subject))); }
        if(plainTextBody!=null) { topLevelChunk.setProperty(new PropertyValue(MAPIProperty.BODY, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(plainTextBody))); }
        if(rtfBody!=null) {
            ByteArrayOutputStream compressedRtf = new ByteArrayOutputStream();
            try (UncompressedRtfOutputStream uncompressedRtfOutputStream = new UncompressedRtfOutputStream(compressedRtf)) {
                IOUtils.copy(new ByteArrayInputStream(rtfBody.getBytes(StandardCharsets.UTF_8)), uncompressedRtfOutputStream);
            }
            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.RTF_COMPRESSED, FLAG_READABLE | FLAG_WRITEABLE, compressedRtf.toByteArray(), Types.BINARY));
            topLevelChunk.setProperty(createBooleanPropertyValue(MAPIProperty.RTF_IN_SYNC, false));
        }
        if(htmlBody!=null) {
            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.BODY_HTML, FLAG_READABLE | FLAG_WRITEABLE, htmlBody.getBytes(StandardCharsets.UTF_8), Types.BINARY));
            topLevelChunk.setProperty(createLongPropertyValue(MAPIProperty.INTERNET_CPID, CodePageUtil.CP_UTF8));
        }
        if(fromExchangeDN!=null) {
            //sent representing with a resolved Exchange mailbox (Address Book EntryID), see [MS-OXOMSG] 2.2.1.52ff
            String representingName = fromName!=null ? fromName : from!=null ? from : fromExchangeDN;
            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.SENT_REPRESENTING_NAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(representingName)));
            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.SENT_REPRESENTING_ENTRY_ID, FLAG_READABLE | FLAG_WRITEABLE, new AddressBookEntryIDStructure(fromExchangeDN).getEntryID(), Types.BINARY));
            String fromEmail = from!=null ? extractEmail(from) : null;
            if(fromEmail!=null) {
                topLevelChunk.setProperty(new PropertyValue(MAPIProperty.SENT_REPRESENTING_ADDRTYPE, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE("SMTP")));
                topLevelChunk.setProperty(new PropertyValue(MAPIProperty.SENT_REPRESENTING_EMAIL_ADDRESS, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(fromEmail)));
            }
        } else if(from!=null) {
            //the From value may be a mixed string like 'John Doe <john@doe.com>'
            String fromEmail = extractEmail(from);
            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.SENDER_EMAIL_ADDRESS, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(fromEmail!=null ? fromEmail : from)));
            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.SENDER_NAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(from))); 
        }

        //creates the reply recipients
        if(replyToRecipents!=null) {
            FlatEntryListStructure<OneOffEntryIDStructure> fels = new FlatEntryListStructure<>();
	        String replyToRecipentNames = null;
	        boolean first = true;
	        for(String replyToRecipent : replyToRecipents) {
	            if(first) {
	                replyToRecipentNames = new String();
	                first = false;
	            } else {
	                replyToRecipentNames += ";";
	            }
	            replyToRecipentNames += replyToRecipent; 
	            //the entry must hold the address only, not a mixed string like 'John Doe <john@doe.com>'
	            String replyToEmail = extractEmail(replyToRecipent);
	            fels.addFlatEntryStructure(new OneOffEntryIDStructure(replyToEmail!=null ? replyToEmail : replyToRecipent));
	        }
	
	        if(replyToRecipentNames!=null && fels.getCount()>0) {
	            // Note: There must be responding REPLY_RECIPIENT_ENTRIES and REPLY_RECIPIENT_NAMES MAPIProperties.
	            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.REPLY_RECIPIENT_ENTRIES, FLAG_READABLE | FLAG_WRITEABLE, fels.toBytes())); 
	            topLevelChunk.setProperty(new PropertyValue(MAPIProperty.REPLY_RECIPIENT_NAMES, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(replyToRecipentNames))); 
	        }
        }

        //summary of the recipients (displayed by some clients, such as the new Outlook, instead of the recipient table)
        topLevelChunk.setProperty(new PropertyValue(MAPIProperty.DISPLAY_TO, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(createDisplayRecipients(Type.TO))));
        topLevelChunk.setProperty(new PropertyValue(MAPIProperty.DISPLAY_CC, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(createDisplayRecipients(Type.CC))));
        topLevelChunk.setProperty(new PropertyValue(MAPIProperty.DISPLAY_BCC, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(createDisplayRecipients(Type.BCC))));

        topLevelChunk.writeTo(fs.getRoot());
        
        //creates the recipients
        int recipientCounter = 0;
        for(OutlookMessageRecipient recipient : recipients) {
            if(recipientCounter>=2048) { throw new RuntimeException("too many recipients (max=2048)"); } //limitation, see page 15, point 2.2.1
            
            String name = recipient.getName();
            String email = recipient.getEmail();
            Type type = recipient.getType();
            
            int rt = type==Type.TO ? 1 :
                     type==Type.CC ? 2 :
                                     3 ;
            
            StoragePropertiesChunk recipStorage = new StoragePropertiesChunk();
            recipStorage.setProperty(createLongPropertyValue(MAPIProperty.RECIPIENT_FLAGS, TRANSMITTABLE_DISPLAY_NAME_SAME_AS_DISPLAY_NAME | RECIPIENT_FLAGS_DISPLAY_NAME_INCLUDED | RECIPIENT_FLAGS_TYPE_SMTP));
            recipStorage.setProperty(createLongPropertyValue(MAPIProperty.OBJECT_TYPE, 6)); //MAPI_MAILUSER
            recipStorage.setProperty(createLongPropertyValue(MAPIProperty.DISPLAY_TYPE, 0)); //DT_MAILUSER
            recipStorage.setProperty(createLongPropertyValue(MAPIProperty.RECIPIENT_TYPE, rt));
            recipStorage.setProperty(new PropertyValue(MAPIProperty.ADDRTYPE, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE("SMTP")));
            recipStorage.setProperty(createLongPropertyValue(MAPIProperty.ROWID, recipientCounter));
            if(name!=null) { 
                recipStorage.setProperty(new PropertyValue(MAPIProperty.DISPLAY_NAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(name))); 
                recipStorage.setProperty(new PropertyValue(MAPIProperty.TRANSMITABLE_DISPLAY_NAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(name)));
                recipStorage.setProperty(new PropertyValue(MAPIProperty.RECIPIENT_DISPLAY_NAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(name)));
            }
            if(email!=null) { 
                recipStorage.setProperty(new PropertyValue(MAPIProperty.EMAIL_ADDRESS, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(email))); 
                if(name==null) {
                    recipStorage.setProperty(new PropertyValue(MAPIProperty.DISPLAY_NAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(email))); 
                    recipStorage.setProperty(new PropertyValue(MAPIProperty.RECIPIENT_DISPLAY_NAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(email))); 
                }
            }

            final OneOffEntryIDStructure oneOffEntryIDStructure = new OneOffEntryIDStructure(name != null ? name : email != null ? email : "", email != null ? email : "");
            recipStorage.setProperty(new PropertyValue(MAPIProperty.ENTRY_ID, FLAG_READABLE | FLAG_WRITEABLE, oneOffEntryIDStructure.getEntryID()));
            recipStorage.setProperty(new PropertyValue(MAPIProperty.RECIPIENT_ENTRY_ID, FLAG_READABLE | FLAG_WRITEABLE, oneOffEntryIDStructure.getEntryID(), Types.BINARY));

            String rid = ""+Integer.toHexString(recipientCounter);
            while(rid.length()<8) { rid = "0"+rid; }
            DirectoryEntry recip = fs.createDirectory(RecipientChunks.PREFIX+rid); //page 15, point 2.2.1
            recipStorage.writeTo(recip);
            
            ++recipientCounter;
        }
        
        //creates the attachments
        int attachmentCounter = 0;
        for(OutlookMessageAttachment attachment : attachments) {
            if(attachmentCounter>=2048) { throw new RuntimeException("too many attachments (max=2048)"); } //limitation, see page 15, point 2.2.2

            String name = attachment.getName();
            String mimeType = attachment.getMimeType();
            String contentId = attachment.getContentId();
            byte[] data = readAttachement(attachment);
            
            StoragePropertiesChunk attachStorage = new StoragePropertiesChunk();
            attachStorage.setProperty(createLongPropertyValue(MAPIProperty.OBJECT_TYPE, 7)); //MAPI_ATTACH
            if(name!=null) { 
                attachStorage.setProperty(new PropertyValue(MAPIProperty.ATTACH_FILENAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(name))); 
                attachStorage.setProperty(new PropertyValue(MAPIProperty.ATTACH_LONG_FILENAME, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(name))); 
            }
            if(mimeType!=null) { attachStorage.setProperty(new PropertyValue(MAPIProperty.ATTACH_MIME_TAG, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(mimeType))); }
            if(contentId!=null) {
                attachStorage.setProperty(new PropertyValue(MAPIProperty.ATTACH_CONTENT_ID, FLAG_READABLE | FLAG_WRITEABLE, StringUtil.getToUnicodeLE(contentId), Types.UNICODE_STRING));
                attachStorage.setProperty(createLongPropertyValue(MAPIProperty.ATTACH_FLAGS, 4));
            }
            attachStorage.setProperty(createLongPropertyValue(MAPIProperty.ATTACH_NUM, attachmentCounter));
            attachStorage.setProperty(createLongPropertyValue(MAPIProperty.ATTACH_METHOD, 1)); //ATTACH_BY_VALUE
            attachStorage.setProperty(new PropertyValue(MAPIProperty.ATTACH_DATA, FLAG_READABLE | FLAG_WRITEABLE, data));
            
            String rid = ""+Integer.toHexString(attachmentCounter);
            while(rid.length()<8) { rid = "0"+rid; }
            DirectoryEntry recip = fs.createDirectory(AttachmentChunks.PREFIX+rid); //page 15, point 2.2.1
            attachStorage.writeTo(recip);
            
            ++attachmentCounter;
        }
        
        fs.writeFilesystem(outputStream);
        fs.close();
    }

    /**
     * Creates the value of the {@code PR_DISPLAY_TO}, {@code PR_DISPLAY_CC} or {@code PR_DISPLAY_BCC}
     * property: the display names (or emails if not defined) of the recipients of the given
     * {@code type}, separated by {@code "; "}, as Outlook does.
     */
    private String createDisplayRecipients(Type type) {
        StringBuilder builder = new StringBuilder(64);
        for(OutlookMessageRecipient recipient : getRecipients(type)) {
            String name = recipient.getName();
            String display = name!=null && !name.isEmpty() ? name : recipient.getEmail();
            if(display==null || display.isEmpty()) { continue; }
            if(builder.length()>0) { builder.append("; "); }
            builder.append(display);
        }
        return builder.toString();
    }

    private byte[] readAttachement(OutlookMessageAttachment attachment) throws IOException {
        try(InputStream is = attachment.getNewInputStream()) {
            if(is==null) { throw new IllegalStateException("null inputstream for attachement "+attachment.getName()+" ("+attachment.getMimeType()+")"); }
            return IOUtils.toByteArray(is);
        }
    }

    private BooleanPropertyValue createBooleanPropertyValue(MAPIProperty property, boolean value) {
        final var propertyValue = new PropertyValue.BooleanPropertyValue(property, FLAG_READABLE | FLAG_WRITEABLE, new byte[2]);
        propertyValue.setValue(value);
        return propertyValue;
    }

    private LongPropertyValue createLongPropertyValue(MAPIProperty property, int value) {
        final var propertyValue = new PropertyValue.LongPropertyValue(property, FLAG_READABLE | FLAG_WRITEABLE, new byte[4]);
        propertyValue.setValue(value);
        return propertyValue;
    }

    private TimePropertyValue createTimePropertyValue(MAPIProperty property, Date value) {
        final Calendar calendar = Calendar.getInstance();
        calendar.setTime(value);
        return createTimePropertyValue(property, calendar);
    }

    private TimePropertyValue createTimePropertyValue(MAPIProperty property, Calendar value) {
        final var propertyValue = new PropertyValue.TimePropertyValue(property, FLAG_READABLE | FLAG_WRITEABLE, new byte[8]);
        propertyValue.setValue(value);
        return propertyValue;
    }

    private void parseMAPIMessage(MAPIMessage mapiMessage) {
        silent(() -> parseHeaders(mapiMessage));
        silent(() -> parseFrom(mapiMessage));
        silent(() -> parseSentRepresenting(mapiMessage));
        silent(() -> parseReplyTo(mapiMessage));
        silent(() -> parseSubject(mapiMessage));
        silent(() -> parseTextBody(mapiMessage));
        silent(() -> parseHtmlBody(mapiMessage));
        silent(() -> parseRecipients(mapiMessage));
        silent(() -> parseAttachments(mapiMessage));
    }
    
    /**
     * Parses the From field from the {@code mapiMessage}.
     * The parsing will continue, even if a chunk is not found.
     * 
     * @param mapiMessage The message to parse.
     * @throws ChunkNotFoundException If some data is not find in the {@code mapiMessage}.
     */
    protected void parseFrom(MAPIMessage mapiMessage) throws ChunkNotFoundException {
        this.from = mapiMessage.getDisplayFrom();
        if(from!=null) { this.from = from.trim(); }
        if(from!=null && from.isEmpty()) { this.from = null; }
    }
    
    /**
     * Parses the {@code PR_SENT_REPRESENTING_*} properties from the {@code mapiMessage}.
     * If they reference an Exchange mailbox by an Address Book EntryID, the {@code fromName}
     * and {@code fromExchangeDN} fields are set (and {@code from} if not already set).
     *
     * @param mapiMessage The message to parse.
     */
    protected void parseSentRepresenting(MAPIMessage mapiMessage) {
        Map<MAPIProperty, List<Chunk>> chunks = mapiMessage.getMainChunks().getAll();
        byte[] entryID = null;
        for(Chunk chunk : chunks.getOrDefault(MAPIProperty.SENT_REPRESENTING_ENTRY_ID, List.of())) {
            if(chunk instanceof ByteChunk) { entryID = ((ByteChunk)chunk).getValue(); }
        }
        if(!AddressBookEntryIDStructure.isAddressBookEntryID(entryID)) { return; }

        this.fromExchangeDN = AddressBookEntryIDStructure.parse(entryID).getX500DN();
        this.fromName = getStringChunk(chunks, MAPIProperty.SENT_REPRESENTING_NAME);
        if(this.from==null) { this.from = getStringChunk(chunks, MAPIProperty.SENT_REPRESENTING_EMAIL_ADDRESS); }
    }

    private static String getStringChunk(Map<MAPIProperty, List<Chunk>> chunks, MAPIProperty property) {
        for(Chunk chunk : chunks.getOrDefault(property, List.of())) {
            if(chunk instanceof StringChunk) {
                String value = ((StringChunk)chunk).getValue();
                if(value!=null && !value.trim().isEmpty()) { return value.trim(); }
            }
        }
        return null;
    }

    /**
     * Parses the Reply-To field from the {@code mapiMessage}.
     * The parsing will continue, even if a chunk is not found.
     * Currently, this method does nothing.
     * 
     * @param mapiMessage The message to parse.
     * @throws ChunkNotFoundException If some data is not found in the {@code mapiMessage}.
     */
    protected void parseReplyTo(MAPIMessage mapiMessage) throws ChunkNotFoundException {
        // Note: There should be also a responding MAPIProperty.REPLY_RECIPIENT_NAMES entry.
        byte[] replyToRecipentBytes = null;
        List<Chunk> replyEntriesChunks = mapiMessage.getMainChunks().getAll().get(MAPIProperty.REPLY_RECIPIENT_ENTRIES);
        if(replyEntriesChunks!=null && !replyEntriesChunks.isEmpty()) {
            for(Chunk chunk : replyEntriesChunks) {
                if(chunk instanceof ByteChunk) {
                    ByteChunk bc = (ByteChunk)chunk;
                    replyToRecipentBytes = bc.getValue();
                }
            }
        }
        if(replyToRecipentBytes!=null) {
            FlatEntryListStructure<FlatEntryStructure> fels = new FlatEntryListStructure<>(FlatEntryStructure.class, replyToRecipentBytes);
            List<FlatEntryStructure> entries = fels.getFlatEntryStructures();

            //the names can only be mapped to the entries if their count match ([MS-OXCMAIL] 2.1.3.1.2)
            String names = getStringChunk(mapiMessage.getMainChunks().getAll(), MAPIProperty.REPLY_RECIPIENT_NAMES);
            String[] replyToNames = names!=null ? names.split(";") : null;
            if(replyToNames!=null && replyToNames.length!=entries.size()) { replyToNames = null; }

            List<String> replyToRecipents = new ArrayList<>();
            for(int i=0 ; i<entries.size() ; ++i) {
                byte[] entryID = entries.get(i).getEntryID();
                String email = null;
                if(OneOffEntryIDStructure.isOneOffEntryID(entryID)) {
                    email = OneOffEntryIDStructure.parse(entryID).getEmailAddress();
                } else if(AddressBookEntryIDStructure.isAddressBookEntryID(entryID) && replyToNames!=null) {
                    //the SMTP address of an Exchange address book entry cannot be resolved without
                    //the address book: use the name only if it contains an address
                    email = extractEmail(replyToNames[i]);
                }
                if(email!=null && !email.isEmpty()) { replyToRecipents.add(email); }
            }
            setReplyTo(replyToRecipents);
        }
    }
    
    /**
     * Parses the Subject field from the {@code mapiMessage}.
     * The parsing will continue, even if a chunk is not found.
     * 
     * @param mapiMessage The message to parse.
     * @throws ChunkNotFoundException If some data is not found in the {@code mapiMessage}.
     */
    protected void parseSubject(MAPIMessage mapiMessage) throws ChunkNotFoundException { 
        this.subject = mapiMessage.getSubject();
        if(subject!=null) { this.subject = subject.trim(); }
        if(subject!=null && subject.isEmpty()) { this.subject = null; }
    }
    
    /**
     * Parses the text body from the {@code mapiMessage}.
     * The parsing will continue, even if a chunk is not found.
     * 
     * @param mapiMessage The message to parse.
     * @throws ChunkNotFoundException If some data is not found in the {@code mapiMessage}.
     */
    protected void parseTextBody(MAPIMessage mapiMessage) throws ChunkNotFoundException {
        this.plainTextBody = mapiMessage.getTextBody();
        if(plainTextBody!=null) { this.plainTextBody = plainTextBody.trim(); }
        if(plainTextBody!=null && plainTextBody.isEmpty()) { this.plainTextBody = null; }
    }

    /**
     * Parses the HTML body from the {@code mapiMessage}.
     * The parsing will continue, even if a chunk is not found.
     *
     * @param mapiMessage The message to parse.
     * @throws ChunkNotFoundException If some data is not found in the {@code mapiMessage}.
     */
    protected void parseHtmlBody(MAPIMessage mapiMessage) throws ChunkNotFoundException {
        this.htmlBody = mapiMessage.getHtmlBody();
        if(htmlBody!=null) { this.htmlBody = htmlBody.trim(); }
        if(htmlBody!=null && htmlBody.isEmpty()) { this.htmlBody = null; }
    }
    
    /**
     * Parses the recipients from the {@code mapiMessage}.
     * The parsing will continue, even if a chunk is not found.
     * 
     * @param mapiMessage The message to parse.
     * @throws ChunkNotFoundException If some data is not found in the {@code mapiMessage}.
     */
    protected void parseRecipients(MAPIMessage mapiMessage) throws ChunkNotFoundException {
        RecipientChunks[] recipientChunks = mapiMessage.getRecipientDetailsChunks();
        for(RecipientChunks recipientChunk : recipientChunks) {
            String name = recipientChunk.getRecipientName();
            String email = recipientChunk.getRecipientEmailAddress();
            
            if(name!=null && email!=null && name.equals(email)) {
                name = null;
            }
            
            Type type = Type.TO;
            List<PropertyValue> values = recipientChunk.getProperties().get(MAPIProperty.RECIPIENT_TYPE);
            if(values!=null && !values.isEmpty()) { 
                int value = (int)values.get(0).getValue();
                if(value==1) { type = Type.TO; }
                else if(value==2) { type = Type.CC; }
                else if(value==3) { type = Type.BCC; }
            }
            
            addRecipient(type, email, name);
        }
    }
    
    /**
     * Parses the MIME headers of the {@code mapiMessage}. By default, this message will
     * only check for the {@code Date} header.
     * 
     * @param mapiMessage The message.
     * @throws ChunkNotFoundException If some data is not found in the {@code mapiMessage}.
     */
    protected void parseHeaders(MAPIMessage mapiMessage) throws ChunkNotFoundException {
        List<Chunk> headerChunks = mapiMessage.getMainChunks().getAll().get(MAPIProperty.TRANSPORT_MESSAGE_HEADERS);
        if(headerChunks!=null && !headerChunks.isEmpty()) {
            for(Chunk chunk : headerChunks) {
                if(chunk instanceof StringChunk) {
                    StringChunk sc = (StringChunk)chunk;
                    String value = sc.getValue();
                    int dateIdx = value.indexOf("Date:");
                    if(dateIdx>=0) {
                        int line = value.indexOf('\n', dateIdx+5);
                        int semiColon = value.indexOf(';', dateIdx+5);
                        int limit = line>=0 && semiColon>=0 ? Math.min(line, semiColon) :
                                    line>=0 ? line : semiColon;
                        String dateStr = value.substring(dateIdx+5, limit>=0 ? limit : value.length()).trim();
                        SimpleDateFormat mdf = new SimpleDateFormat(MIME_DATE_FORMAT);
                        try { sentDate = mdf.parse(dateStr); }
                        catch(ParseException e) { /* ignored */ }
                    }
                }
            }
        }

        if(sentDate==null) {
            //may be null if the MAPIMessage is configured to return null on missing chunks
            Calendar msgDate = mapiMessage.getMessageDate();
            this.sentDate = msgDate!=null ? msgDate.getTime() : null;
        }
    }

    /**
     * Parses the attachments from the {@code mapiMessage}.
     * The parsing will continue, even if a chunk is not found.
     * 
     * @param mapiMessage The message to parse.
     * @throws ChunkNotFoundException If some data is not found in the {@code mapiMessage}.
     */
    protected void parseAttachments(MAPIMessage mapiMessage) throws ChunkNotFoundException {
        AttachmentChunks[] attachmentChunks = mapiMessage.getAttachmentFiles();
        for(AttachmentChunks attachmentChunk : attachmentChunks) {
            StringChunk longFileName = attachmentChunk.getAttachLongFileName();
            StringChunk fileName = attachmentChunk.getAttachFileName();
            ByteChunk data = attachmentChunk.getAttachData();
            StringChunk mimeType = attachmentChunk.getAttachMimeTag();
            StringChunk contentId = attachmentChunk.getAttachContentId();

            if(data==null && attachmentChunk.isEmbeddedMessage()) {
                parseEmbeddedMessageAttachment(attachmentChunk);
                continue;
            }

            String name = firstNonBlank(longFileName, fileName);
            if(name==null) { name = attachmentChunk.getPOIFSName(); }
            InputStream dataIS = data!=null ? new ByteArrayInputStream(data.getValue()) : null;
            String mimeTypeVal = mimeType!=null ? mimeType.getValue() : null;
            OutlookMessageAttachment attachment = addAttachment(name, mimeTypeVal, dataIS);
            attachment.setContentId(contentId!=null ? contentId.getValue() : null);
        }
    }
    
    /**
     * MIME type of an embedded Outlook message.
     */
    private static final String EMBEDDED_MESSAGE_MIME_TYPE = "application/vnd.ms-outlook";

    /**
     * Parses an attachment that is an embedded Outlook message (for instance a message
     * forwarded as attachment). Such attachment has no binary data: its content is a
     * message storage. The embedded message is parsed and its content will be generated
     * as a {@code .msg} file.
     *
     * @param attachmentChunk The attachment.
     */
    private void parseEmbeddedMessageAttachment(AttachmentChunks attachmentChunk) {
        OutlookMessage embeddedMessage;
        try { embeddedMessage = new OutlookMessage(attachmentChunk.getEmbeddedMessage()); }
        catch(IOException ioe) { embeddedMessage = null; }

        String name = firstNonBlank(attachmentChunk.getAttachLongFileName(), attachmentChunk.getAttachFileName(), attachmentChunk.getAttachDisplayName());
        if(name==null && embeddedMessage!=null && embeddedMessage.getSubject()!=null && !embeddedMessage.getSubject().trim().isEmpty()) { name = embeddedMessage.getSubject(); }
        if(name==null) { name = attachmentChunk.getPOIFSName(); }
        if(!name.toLowerCase(Locale.ROOT).endsWith(".msg")) { name += ".msg"; }

        StringChunk mimeType = attachmentChunk.getAttachMimeTag();
        String mimeTypeVal = mimeType!=null && mimeType.getValue()!=null && !mimeType.getValue().trim().isEmpty() ? mimeType.getValue() : EMBEDDED_MESSAGE_MIME_TYPE;

        final OutlookMessage message = embeddedMessage;
        InputStreamCreator creator = message==null ? null : a -> {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            message.writeTo(baos);
            return new ByteArrayInputStream(baos.toByteArray());
        };
        OutlookMessageAttachment attachment = addAttachment(name, mimeTypeVal, creator);
        StringChunk contentId = attachmentChunk.getAttachContentId();
        attachment.setContentId(contentId!=null ? contentId.getValue() : null);
    }

    private static String firstNonBlank(StringChunk... chunks) {
        for(StringChunk chunk : chunks) {
            String value = chunk!=null ? chunk.getValue() : null;
            if(value!=null && !value.trim().isEmpty()) { return value; }
        }
        return null;
    }

    /**
     * Invokes the given parsing step. A missing chunk or invalid data (for instance a corrupted
     * property) only skips this step, so the rest of the message can still be read.
     */
    private boolean silent(SilentCallFailure call) {
        try { call.invoke(); }
        catch(ChunkNotFoundException | RuntimeException ignored) { return false; }
        return true;
    }

    @FunctionalInterface
    private static interface SilentCallFailure {
        void invoke() throws ChunkNotFoundException;
    }
}
