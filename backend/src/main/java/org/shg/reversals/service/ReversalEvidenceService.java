package org.shg.reversals.service;

import java.util.UUID;
import org.shg.attachments.contract.PrivateEvidenceFiles;
import org.shg.reversals.api.ReversalEvidenceController.File;
import org.springframework.stereotype.Service;

/** Scanner transport runs outside locks/transactions, followed by fresh authorization. */
@Service
public class ReversalEvidenceService {
    private final ReversalEvidenceTransactions transactions;
    private final PrivateEvidenceFiles files;
    public ReversalEvidenceService(ReversalEvidenceTransactions transactions,PrivateEvidenceFiles files) { this.transactions=transactions;this.files=files; }
    public File scan(UUID submission,UUID request,UUID id) {
        var file=transactions.forScan(submission,request,id);if(!"QUARANTINED".equals(file.status())) { return file; }
        String verdict=files.scan(files.read(id,file.byteSize(),file.sha256()));return transactions.recordScan(submission,request,id,file.sha256(),verdict);
    }
}
