package org.shg.roles.contract;

import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class FollowupStaffDirectory {
    private final NamedParameterJdbcTemplate jdbc;
    public FollowupStaffDirectory(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public void require(Context context,UUID group,UUID user) {
        var values=context.parameters().addValue("actorId",user).addValue("group",group)
                .addValue("followupPermission","FOLLOWUP_RECORD").addValue("loanPermission","LOAN_VIEW");
        Boolean allowed=jdbc.queryForObject(ScopeSql.TREE+"SELECT EXISTS(SELECT 1 FROM shg_groups g JOIN users u ON u.id=:actorId AND u.active AND NOT u.must_change_password WHERE g.id=:group AND "
                +ScopeSql.group("g","followupPermission")+" AND "+ScopeSql.group("g","loanPermission")+")",values,Boolean.class);
        if(!Boolean.TRUE.equals(allowed)) { throw new ApiException(409,"FOLLOWUP_ASSIGNEE_UNAVAILABLE","Choose an active staff account with current follow-up and loan access for this group."); }
    }
}
