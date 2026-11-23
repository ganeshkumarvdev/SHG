package org.shg.reversals.repository;

import java.util.UUID;
import org.shg.attachments.contract.PrivateEvidenceFiles.Validated;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.reversals.api.ReversalEvidenceController.File;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReversalEvidenceRepository {
    private static final String SELECT="SELECT e.*,coalesce(s.verdict,'QUARANTINED') AS status FROM payment_reversal_evidence e LEFT JOIN payment_reversal_evidence_scans s ON s.evidence_id=e.id ";
    private final NamedParameterJdbcTemplate jdbc;
    public ReversalEvidenceRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static File row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new File(rs.getObject("id",UUID.class),rs.getObject("request_id",UUID.class),rs.getString("original_name"),rs.getString("media_type"),rs.getLong("byte_size"),
                rs.getString("sha256"),rs.getString("status"),rs.getObject("uploaded_by",UUID.class),rs.getTimestamp("uploaded_at").toInstant());
    }
    public File get(Context context,UUID request,UUID id) {
        return jdbc.query(SELECT+"WHERE e.request_id=:request AND e.id=:id",context.parameters().addValue("request",request).addValue("id",id),(rs,n)->row(rs))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<File> list(Context context,UUID request,int page,int size) {
        var params=context.parameters().addValue("request",request).addValue("size",size).addValue("offset",(long)page*size);
        return new PageResponse<>(jdbc.query(SELECT+"WHERE e.request_id=:request ORDER BY e.uploaded_at,e.id LIMIT :size OFFSET :offset",params,(rs,n)->row(rs)),page,size,
                jdbc.queryForObject("SELECT count(*) FROM payment_reversal_evidence WHERE request_id=:request",params,Long.class));
    }
    public long count(Context context,UUID request) { return jdbc.queryForObject("SELECT count(*) FROM payment_reversal_evidence WHERE request_id=:request",context.parameters().addValue("request",request),Long.class); }
    public File insert(Context context,UUID request,UUID id,Validated file) {
        jdbc.update("INSERT INTO payment_reversal_evidence(id,request_id,original_name,media_type,byte_size,sha256,uploaded_by,uploaded_at) VALUES (:id,:request,:name,:type,:size,:hash,:actorId,:now)",
                context.parameters().addValue("id",id).addValue("request",request).addValue("name",file.name()).addValue("type",file.mediaType()).addValue("size",file.bytes().length).addValue("hash",file.hash()));
        return get(context,request,id);
    }
    public boolean scan(Context context,File file,String verdict) {
        return jdbc.update("INSERT INTO payment_reversal_evidence_scans(evidence_id,sha256,verdict,scanned_at) VALUES (:id,:hash,:verdict,:now) ON CONFLICT(evidence_id) DO NOTHING",
                context.parameters().addValue("id",file.id()).addValue("hash",file.sha256()).addValue("verdict",verdict))==1;
    }
}
