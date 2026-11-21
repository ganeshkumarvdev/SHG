package org.shg.attachments.api;

import java.time.Instant;
import java.util.UUID;

public record EvidenceResponse(UUID id,UUID revisionId,String originalName,String mediaType,long byteSize,
        String sha256,String status,UUID createdBy,Instant createdAt,Instant scannedAt) {
    public record Uploaded(UUID evidenceId,UUID draftId,UUID revisionId,String status) { }
    public record Requirement(boolean required,UUID currentRevisionId,long cleanEvidenceCount,boolean uploadRequirementSatisfied) { }
}
