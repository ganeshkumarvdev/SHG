package org.shg.notifications.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.notifications.api.ReminderScheduleController.*;
import org.shg.shared.api.PageResponse;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReminderScheduleRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public ReminderScheduleRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static final String LATEST="NOT EXISTS(SELECT 1 FROM reminder_schedule_revisions newer WHERE newer.loan_id=s.loan_id AND newer.recipient_id=s.recipient_id AND newer.category=s.category AND newer.revision>s.revision)";
    private static final RowMapper<Schedule> ROW=(rs,n)->new Schedule(rs.getObject("id",UUID.class),rs.getObject("loan_id",UUID.class),rs.getObject("recipient_id",UUID.class),Category.valueOf(rs.getString("category")),
            rs.getInt("revision"),rs.getBoolean("enabled"),rs.getInt("policy_revision"),rs.getInt("poll_minutes"),rs.getObject("configured_by",UUID.class),rs.getLong("authorization_version"),rs.getTimestamp("configured_at").toInstant());
    public Schedule current(Context context,UUID loan,UUID recipient,Category category) {
        return jdbc.query("SELECT * FROM reminder_schedule_revisions WHERE loan_id=:loan AND recipient_id=:recipient AND category=:category ORDER BY revision DESC LIMIT 1",
                context.parameters().addValue("loan",loan).addValue("recipient",recipient).addValue("category",category.name()),ROW).stream().findFirst().orElse(null);
    }
    public Schedule insert(Context context,UUID loan,UUID recipient,Category category,int revision,Body body) {
        UUID id=UUID.randomUUID();
        jdbc.update("""
                INSERT INTO reminder_schedule_revisions(id,loan_id,recipient_id,category,revision,enabled,policy_revision,poll_minutes,configured_by,authorization_version,configured_at,reason)
                VALUES(:id,:loan,:recipient,:category,:revision,:enabled,:policy,:minutes,:actorId,:version,:now,:reason)
                """,context.parameters().addValue("id",id).addValue("loan",loan).addValue("recipient",recipient).addValue("category",category.name()).addValue("revision",revision)
                .addValue("enabled",body.enabled()).addValue("policy",body.policyRevision()).addValue("minutes",body.pollMinutes()).addValue("version",context.actor().authorizationVersion()).addValue("reason",body.reason()));
        return current(context,loan,recipient,category);
    }
    public Schedule currentById(UUID id) {
        return jdbc.query("SELECT s.* FROM reminder_schedule_revisions s WHERE s.id=:id AND "+LATEST,Map.of("id",id),ROW).stream().findFirst().orElse(null);
    }
    private static String dueClause() {
        return "s.enabled AND "+LATEST+" AND NOT EXISTS(SELECT 1 FROM reminder_schedule_attempts a WHERE a.schedule_revision_id=s.id AND a.attempted_at>CAST(:now AS timestamptz)-make_interval(mins=>s.poll_minutes))";
    }
    public List<UUID> due(Instant now) {
        return jdbc.queryForList("SELECT s.id FROM reminder_schedule_revisions s WHERE "+dueClause()
                +" ORDER BY coalesce((SELECT max(a.attempted_at) FROM reminder_schedule_attempts a WHERE a.schedule_revision_id=s.id),s.configured_at),s.id LIMIT 50",
                Map.of("now",Timestamp.from(now)),UUID.class);
    }
    public boolean due(UUID id,Instant now) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM reminder_schedule_revisions s WHERE s.id=:id AND "+dueClause()+")",Map.of("id",id,"now",Timestamp.from(now)),Boolean.class));
    }
    public void attempt(UUID schedule,Instant now,String status,UUID run) {
        jdbc.update("INSERT INTO reminder_schedule_attempts(id,schedule_revision_id,attempted_at,status,run_id) VALUES(:id,:schedule,:now,:status,:run)",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("id",UUID.randomUUID()).addValue("schedule",schedule).addValue("now",Timestamp.from(now)).addValue("status",status).addValue("run",run));
    }
    public PageResponse<Schedule> list(Context context,UUID loan,UUID recipient,Category category,int page,int size) {
        String where=" WHERE s.loan_id=:loan"+(recipient==null?" AND "+LATEST:" AND s.recipient_id=:recipient AND s.category=:category");
        var parameters=context.parameters().addValue("loan",loan).addValue("recipient",recipient).addValue("category",category==null?null:category.name()).addValue("size",size).addValue("offset",(long)page*size);
        return new PageResponse<>(jdbc.query("SELECT s.* FROM reminder_schedule_revisions s"+where+" ORDER BY s.configured_at DESC,s.id LIMIT :size OFFSET :offset",parameters,ROW),page,size,
                jdbc.queryForObject("SELECT count(*) FROM reminder_schedule_revisions s"+where,parameters,Long.class));
    }
    public PageResponse<Attempt> attempts(Context context,UUID loan,int page,int size) {
        var parameters=context.parameters().addValue("loan",loan).addValue("size",size).addValue("offset",(long)page*size);
        String from=" FROM reminder_schedule_attempts a JOIN reminder_schedule_revisions s ON s.id=a.schedule_revision_id WHERE s.loan_id=:loan";
        return new PageResponse<>(jdbc.query("SELECT a.*"+from+" ORDER BY a.attempted_at DESC,a.id LIMIT :size OFFSET :offset",parameters,
                (rs,n)->new Attempt(rs.getObject("id",UUID.class),rs.getObject("schedule_revision_id",UUID.class),rs.getTimestamp("attempted_at").toInstant(),rs.getString("status"),rs.getObject("run_id",UUID.class))),page,size,
                jdbc.queryForObject("SELECT count(*)"+from,parameters,Long.class));
    }
}
