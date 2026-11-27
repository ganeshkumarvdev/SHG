package org.shg.closure.service;

import java.util.*;
import org.shg.attachments.contract.PrivateEvidenceFiles;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.contract.LoanClosureDirectory;
import org.shg.closure.api.ClosureEvidenceController.File;
import org.shg.closure.api.ClosureEvidenceController.Uploaded;
import org.shg.closure.repository.ClosureEvidenceRepository;
import org.shg.closure.repository.ClosureRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service @Transactional
public class ClosureEvidenceTransactions {
    public record Download(File metadata,byte[] bytes) { }
    public record Pin(UUID id,String hash) { }
    private record Fingerprint(int revision,String name,String type,int size,String hash,String reason) { }
    private final DataAccessGuard access;
    private final ClosureAccess authority;
    private final ClosureRepository requests;
    private final LoanClosureDirectory loans;
    private final ClosureEvidenceRepository evidence;
    private final PrivateEvidenceFiles files;
    private final AuditWriter audit;
    private final IdempotencyStore idempotency;
    public ClosureEvidenceTransactions(DataAccessGuard access,ClosureAccess authority,ClosureRepository requests,LoanClosureDirectory loans,
            ClosureEvidenceRepository evidence,PrivateEvidenceFiles files,AuditWriter audit,IdempotencyStore idempotency) {
        this.access=access;this.authority=authority;this.requests=requests;this.loans=loans;this.evidence=evidence;this.files=files;this.audit=audit;this.idempotency=idempotency;
    }
    public Uploaded upload(UUID loan,UUID request,int revision,String key,String reason,MultipartFile part) {
        var context=access.current(true);authority.owner(context,loan,request);var file=files.validate(part);String operation="CLOSURE_EVIDENCE:"+request;
        var fingerprint=new Fingerprint(revision,file.name(),file.mediaType(),file.bytes().length,file.hash(),reason);
        var replay=idempotency.replay(context.actor().userId(),operation,key,fingerprint,Uploaded.class);if(replay.isPresent()) { return replay.get(); }
        loans.snapshot(context,loan,true);requests.requirePending(context,loan,request,revision);
        if(evidence.count(context,request)>=10) { throw new ApiException(409,"EVIDENCE_LIMIT","This closure request has reached its ten-file limit."); }
        UUID id=UUID.randomUUID();files.writeInTransaction(id,file.bytes());evidence.insert(context,request,id,file);var result=new Uploaded(id,request,"QUARANTINED");
        audit.appendChange(context.actor().userId(),"CLOSURE_EVIDENCE_UPLOADED","LOAN_CLOSURE_REQUEST",request,reason,Map.of("evidenceId",id,"sha256",file.hash(),"byteSize",file.bytes().length));
        idempotency.complete(context.actor().userId(),operation,key,fingerprint,result);return result;
    }
    public File forScan(UUID loan,UUID request,UUID id) {
        var context=access.current(false);var owner=authority.owner(context,loan,request);requests.requirePending(context,loan,request,owner.revision());return evidence.get(context,request,id);
    }
    public File recordScan(UUID loan,UUID request,UUID id,String hash,String verdict) {
        var context=access.current(true);var owner=authority.owner(context,loan,request);loans.snapshot(context,loan,true);requests.requirePending(context,loan,request,owner.revision());
        var file=evidence.get(context,request,id);if(!file.sha256().equals(hash)) { throw ApiException.conflict(); }files.read(id,file.byteSize(),hash);
        if(evidence.scan(context,file,verdict)) { audit.appendChange(context.actor().userId(),"CLOSURE_EVIDENCE_SCANNED","LOAN_CLOSURE_REQUEST",request,"Security scanner completed",Map.of("evidenceId",id,"sha256",hash,"verdict",verdict)); }
        return evidence.get(context,request,id);
    }
    public PageResponse<File> list(UUID loan,UUID request,int page,int size) {
        var context=access.current(false);authority.read(context,loan);requests.get(context,loan,request);return evidence.list(context,request,page,size);
    }
    public Download download(UUID loan,UUID request,UUID id) {
        var context=access.current(false);authority.read(context,loan);requests.get(context,loan,request);var file=evidence.get(context,request,id);
        if(!"CLEAN".equals(file.status())) { throw new ApiException(409,"EVIDENCE_QUARANTINED","Supporting evidence requires successful security clearance before download."); }
        return new Download(file,files.read(id,file.byteSize(),file.sha256()));
    }
    public List<Pin> select(Context context,UUID loan,UUID request,List<UUID> ids) {
        authority.read(context,loan);requests.get(context,loan,request);
        if(ids.isEmpty() || ids.size()>10 || new HashSet<>(ids).size()!=ids.size()) { throw new IllegalArgumentException("Select one to ten distinct supporting evidence files"); }
        return ids.stream().map(id->{var file=evidence.get(context,request,id);
            if(!"CLEAN".equals(file.status())) { throw new ApiException(409,"CLOSURE_PROOF_REQUIRED","Closure support must pass its security scan."); }
            files.read(id,file.byteSize(),file.sha256());return new Pin(id,file.sha256());}).toList();
    }
}
