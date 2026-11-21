package org.shg.repayments;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.shg.attachments.service.EvidenceFileStore;
import org.shg.shared.error.ApiException;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;

class EvidenceValidationTest {
    @TempDir Path directory;
    @Test void supportedReceiptFormatsPreserveBytesAndHaveServerComputedHashes() throws Exception {
        var store=new EvidenceFileStore(directory.toString()); var image=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2,2,BufferedImage.TYPE_INT_RGB),"jpeg",image);
        byte[] jpeg=image.toByteArray(),pdf="%PDF-1.4\n% receipt transport fixture\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        var a=store.validate(new MockMultipartFile("file","receipt.jpeg","image/jpeg",jpeg));
        var b=store.validate(new MockMultipartFile("file","receipt.pdf","application/pdf",pdf));
        assertArrayEquals(jpeg,a.bytes()); assertArrayEquals(pdf,b.bytes()); assertEquals(64,a.hash().length());
    }
    @Test void existingImmutableBlobIsNeverDeletedWhenAnotherWriteCollides() throws Exception {
        var store=new EvidenceFileStore(directory.toString()); UUID id=UUID.randomUUID(); byte[] original="original".getBytes(StandardCharsets.US_ASCII);
        store.write(id,original); assertThrows(ApiException.class,()->store.write(id,"replacement".getBytes(StandardCharsets.US_ASCII)));
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
        assertArrayEquals(original,store.read(id,original.length,hash));
    }
    @Test void absentPrivateStorageAndEmptyReceiptsFailClosed() {
        var store=new EvidenceFileStore("");
        assertEquals(503,assertThrows(ApiException.class,()->store.write(UUID.randomUUID(),new byte[]{1})).status());
        assertEquals(413,assertThrows(ApiException.class,()->store.validate(new MockMultipartFile("file","empty.pdf","application/pdf",new byte[0]))).status());
    }
}
