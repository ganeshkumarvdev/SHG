package org.shg.attachments.contract;

import java.util.UUID;
import org.shg.attachments.service.ClamAvScanner;
import org.shg.attachments.service.EvidenceFileStore;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/** Internal blob/scanner boundary; the owning business module authorizes every operation. */
@Component
public class PrivateEvidenceFiles {
    public record Validated(String name,String mediaType,byte[] bytes,String hash) { }
    private final EvidenceFileStore files;
    private final ClamAvScanner scanner;
    public PrivateEvidenceFiles(EvidenceFileStore files,ClamAvScanner scanner) { this.files=files;this.scanner=scanner; }
    public Validated validate(MultipartFile part) { var file=files.validate(part);return new Validated(file.name(),file.mediaType(),file.bytes(),file.hash()); }
    public void writeInTransaction(UUID id,byte[] bytes) {
        if(!TransactionSynchronizationManager.isSynchronizationActive()) { throw new IllegalStateException("Evidence write requires a transaction"); }
        files.write(id,bytes);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int status) {
                if(status==STATUS_ROLLED_BACK) { files.remove(id); }
                else if(status!=STATUS_COMMITTED) { org.slf4j.LoggerFactory.getLogger(PrivateEvidenceFiles.class).warn("Uncertain evidence commit; retained evidenceId={}",id); }
            }
        });
    }
    public byte[] read(UUID id,long size,String hash) { return files.read(id,size,hash); }
    public String scan(byte[] bytes) {
        if(TransactionSynchronizationManager.isActualTransactionActive()) { throw new IllegalStateException("Scanner must run outside a transaction"); }
        return scanner.scan(bytes);
    }
}
