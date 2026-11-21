package org.shg.attachments.contract;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.shg.attachments.repository.EvidenceRepository;
import org.shg.attachments.service.EvidenceFileStore;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.repayments.contract.RepaymentEvidenceDirectory;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class PaymentProofDirectory {
    public record Pin(UUID evidenceId,String sha256) { }
    private final RepaymentEvidenceDirectory access;
    private final EvidenceRepository evidence;
    private final EvidenceFileStore files;
    public PaymentProofDirectory(RepaymentEvidenceDirectory access,EvidenceRepository evidence,EvidenceFileStore files) {
        this.access=access; this.evidence=evidence; this.files=files;
    }
    public List<Pin> select(Context context,UUID draft,UUID revision,List<UUID> ids) {
        access.read(context,draft);
        if(ids==null || ids.isEmpty() || ids.size()>10 || new HashSet<>(ids).size()!=ids.size()) { throw new IllegalArgumentException("Select one to ten distinct receipt files"); }
        return ids.stream().map(id -> {
            var file=evidence.get(context,draft,id);
            if(!file.revisionId().equals(revision)) { throw ApiException.missing(); }
            if(!file.status().equals("CLEAN")) { throw new ApiException(409,"PAYMENT_PROOF_REQUIRED","Selected proof must pass its security scan."); }
            files.read(id,file.byteSize(),file.sha256()); return new Pin(id,file.sha256());
        }).toList();
    }
    public void recheck(Context context,UUID draft,UUID revision,List<Pin> pins) {
        var actual=select(context,draft,revision,pins.stream().map(Pin::evidenceId).toList());
        if(!actual.equals(pins)) { throw new ApiException(409,"EVIDENCE_INTEGRITY","Submitted proof no longer matches its retained hashes."); }
    }
}
