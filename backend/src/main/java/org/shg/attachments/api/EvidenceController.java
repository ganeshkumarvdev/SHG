package org.shg.attachments.api;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import jakarta.validation.constraints.*;
import org.shg.attachments.service.EvidenceService;
import org.shg.attachments.service.EvidenceTransactions;
import org.shg.shared.api.PageResponse;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController @RequestMapping("/api/v1/repayment-drafts/{draft}")
public class EvidenceController {
    private final EvidenceTransactions transactions;
    private final EvidenceService service;
    public EvidenceController(EvidenceTransactions transactions,EvidenceService service) { this.transactions=transactions; this.service=service; }
    @PostMapping(value="/evidence",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<EvidenceResponse.Uploaded> upload(@PathVariable UUID draft,@RequestHeader("Idempotency-Key") String key,
            @RequestParam @Min(0) long expectedVersion,@RequestParam @NotBlank @Size(max=1000) String reason,@RequestPart("file") MultipartFile file) {
        var result=transactions.upload(draft,expectedVersion,key,reason,file);
        return ResponseEntity.accepted().location(URI.create("/api/v1/repayment-drafts/"+draft+"/evidence")).body(result);
    }
    @GetMapping("/evidence") PageResponse<EvidenceResponse> list(@PathVariable UUID draft,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return transactions.list(draft,page,size); }
    @PostMapping("/evidence/{id}/security-scan") EvidenceResponse scan(@PathVariable UUID draft,@PathVariable UUID id) { return service.scan(draft,id); }
    @GetMapping("/evidence/{id}/content") ResponseEntity<byte[]> download(@PathVariable UUID draft,@PathVariable UUID id) {
        var result=transactions.download(draft,id); var file=result.metadata();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(file.mediaType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.originalName(),StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options","nosniff").contentLength(file.byteSize()).body(result.bytes());
    }
    @GetMapping("/evidence-requirement") EvidenceResponse.Requirement requirement(@PathVariable UUID draft) { return transactions.requirement(draft); }
}
