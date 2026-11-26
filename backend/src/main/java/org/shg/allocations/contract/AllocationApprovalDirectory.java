package org.shg.allocations.contract;

import java.util.UUID;
import org.shg.allocations.api.AllocationController.Detail;
import org.shg.allocations.repository.AllocationRepository;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class AllocationApprovalDirectory {
    private final AllocationRepository plans;
    private final NamedParameterJdbcTemplate jdbc;
    public AllocationApprovalDirectory(AllocationRepository plans,NamedParameterJdbcTemplate jdbc) { this.plans=plans;this.jdbc=jdbc; }
    public void independent(Context context,UUID submission) {
        if(!isIndependent(context,submission)) {
            throw new ApiException(403,"INDEPENDENT_ADMIN_REQUIRED","A retained allocation preparer cannot finally review that payment.");
        }
    }
    public boolean isIndependent(Context context,UUID submission) {
        return !Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM repayment_allocation_plans p JOIN repayment_submissions s ON s.id=p.submission_id
                  WHERE s.draft_id=(SELECT draft_id FROM repayment_submissions WHERE id=:submission) AND p.prepared_by=:actorId)
                """,context.parameters().addValue("submission",submission),Boolean.class));
    }
    public Detail latest(Context context,UUID submission,UUID plan,int expected,boolean positive) {
        if(plans.current(context,submission)!=expected) { throw new ApiException(409,"ALLOCATION_REVISION_CHANGED","Reload the latest plan revision."); }
        if(plan==null) { if(positive) { throw new IllegalArgumentException("Select a prepared allocation plan"); }return null; }
        var detail=plans.detail(context,submission,plan);
        if(detail.plan().revision()!=expected) { throw new ApiException(409,"ALLOCATION_REVISION_CHANGED","Select the latest retained plan."); }
        return detail;
    }
}
