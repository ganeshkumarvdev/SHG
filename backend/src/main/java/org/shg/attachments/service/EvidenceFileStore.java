package org.shg.attachments.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.shg.shared.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** Private immutable blobs. Filenames/paths from HTTP never select a disk path. */
@Component
public class EvidenceFileStore {
    public static final int MAX_BYTES=10*1024*1024;
    public record Validated(String name,String mediaType,byte[] bytes,String hash) { }
    private final Path root;
    public EvidenceFileStore(@Value("${shg.evidence.storage-root:}") String directory) {
        root=directory.isBlank()?null:Path.of(directory).toAbsolutePath().normalize();
    }
    public Validated validate(MultipartFile file) {
        if(file.isEmpty() || file.getSize()>MAX_BYTES) { throw new ApiException(413,"EVIDENCE_SIZE","Evidence must be nonempty and no larger than 10 MiB."); }
        String name=file.getOriginalFilename();
        if(name==null || name.isBlank() || name.length()>200 || name.indexOf('/')>=0 || name.indexOf('\\')>=0 || name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Invalid evidence filename");
        }
        try {
            byte[] bytes=file.getBytes(); String lower=name.toLowerCase(Locale.ROOT); String type;
            if(lower.endsWith(".pdf") && starts(bytes,new byte[]{'%','P','D','F','-'})
                    && new String(bytes,Math.max(0,bytes.length-1024),Math.min(bytes.length,1024),java.nio.charset.StandardCharsets.ISO_8859_1).contains("%%EOF")) { type="application/pdf"; }
            else if(lower.endsWith(".png") && starts(bytes,new byte[]{(byte)137,80,78,71,13,10,26,10})) { type="image/png"; image(bytes); }
            else if((lower.endsWith(".jpg") || lower.endsWith(".jpeg")) && starts(bytes,new byte[]{(byte)255,(byte)216,(byte)255})) { type="image/jpeg"; image(bytes); }
            else { throw new ApiException(415,"EVIDENCE_TYPE","Use a PDF, PNG or JPEG payment receipt."); }
            if(!type.equals(file.getContentType())) { throw new ApiException(415,"EVIDENCE_TYPE","The evidence type and content do not match."); }
            return new Validated(name,type,bytes,hash(bytes));
        } catch(IOException invalid) { throw new IllegalArgumentException("Invalid evidence file",invalid); }
    }
    private static boolean starts(byte[] data,byte[] prefix) {
        if(data.length<prefix.length) { return false; } for(int i=0;i<prefix.length;i++) { if(data[i]!=prefix[i]) { return false; } } return true;
    }
    private static void image(byte[] bytes) throws IOException {
        try(var input=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers=ImageIO.getImageReaders(input); if(!readers.hasNext()) { throw new IllegalArgumentException("Invalid image"); }
            var reader=readers.next();
            try {
                reader.setInput(input,true,true); int width=reader.getWidth(0),height=reader.getHeight(0);
                if(width<1 || height<1 || (long)width*height>16_000_000L || reader.read(0)==null) { throw new IllegalArgumentException("Invalid or oversized image dimensions"); }
            } finally { reader.dispose(); }
        }
    }
    private Path path(UUID id) {
        if(root==null) { throw new ApiException(503,"EVIDENCE_STORAGE_UNAVAILABLE","Private evidence storage is not configured."); }
        return root.resolve(id+".blob");
    }
    public void write(UUID id,byte[] bytes) {
        Path target=path(id); boolean created=false;
        try {
            boolean posix=root.getFileSystem().supportedFileAttributeViews().contains("posix");
            java.nio.file.attribute.FileAttribute<?>[] directoryMode=posix?new java.nio.file.attribute.FileAttribute<?>[]{
                    java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))}:new java.nio.file.attribute.FileAttribute<?>[0];
            java.nio.file.attribute.FileAttribute<?>[] fileMode=posix?new java.nio.file.attribute.FileAttribute<?>[]{
                    java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))}:new java.nio.file.attribute.FileAttribute<?>[0];
            Files.createDirectories(root,directoryMode);
            try(var output=FileChannel.open(target,java.util.Set.of(StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE),fileMode)) {
                created=true;
                var buffer=ByteBuffer.wrap(bytes); while(buffer.hasRemaining()) { output.write(buffer); } output.force(true);
            }
        } catch(IOException failed) {
            if(created) { remove(id); } throw new ApiException(503,"EVIDENCE_STORAGE_UNAVAILABLE","Evidence could not be stored.");
        }
    }
    public byte[] read(UUID id,long expectedSize,String expectedHash) {
        try(var input=Files.newInputStream(path(id),StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes=input.readNBytes(MAX_BYTES+1);
            if(bytes.length!=expectedSize || !hash(bytes).equals(expectedHash)) { throw new ApiException(409,"EVIDENCE_INTEGRITY","Evidence integrity could not be confirmed."); }
            return bytes;
        } catch(IOException unavailable) { throw new ApiException(503,"EVIDENCE_STORAGE_UNAVAILABLE","Evidence is unavailable."); }
    }
    public void remove(UUID id) {
        try { Files.deleteIfExists(path(id)); }
        catch(IOException failure) { org.slf4j.LoggerFactory.getLogger(getClass()).error("Uncommitted evidence cleanup requires reconciliation: evidenceId={}",id); }
    }
    private static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch(java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
