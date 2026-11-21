package org.shg.attachments.service;

import java.util.UUID;
import org.shg.attachments.api.EvidenceResponse;
import org.springframework.stereotype.Service;

/** Scanner network IO deliberately runs outside database transactions and policy/loan locks. */
@Service
public class EvidenceService {
    private final EvidenceTransactions transactions;
    private final EvidenceFileStore files;
    private final ClamAvScanner scanner;
    public EvidenceService(EvidenceTransactions transactions,EvidenceFileStore files,ClamAvScanner scanner) {
        this.transactions=transactions; this.files=files; this.scanner=scanner;
    }
    public EvidenceResponse scan(UUID draft,UUID id) {
        var file=transactions.forScan(draft,id);
        if(!file.status().equals("QUARANTINED")) { return file; }
        byte[] bytes=files.read(id,file.byteSize(),file.sha256());
        String verdict=scanner.scan(bytes);
        return transactions.recordScan(draft,id,file.sha256(),verdict);
    }
}
