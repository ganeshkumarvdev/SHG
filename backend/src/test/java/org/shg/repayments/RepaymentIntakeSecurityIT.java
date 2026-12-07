package org.shg.repayments;

import java.awt.image.BufferedImage;
import java.io.*;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.*;
import org.shg.authorization.domain.Permission;
import org.shg.users.service.BootstrapAccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"shg.security.login-account-limit=1000","shg.security.login-address-limit=10000"})
@AutoConfigureMockMvc @Testcontainers
class RepaymentIntakeSecurityIT {
    @Container static final PostgreSQLContainer POSTGRES=new PostgreSQLContainer("postgres:17");
    static final String PASSWORD="Repayment-Password-2026",TEMP="Initial-Repayment-2026";
    static final Path FILES=temporaryDirectory();
    static final java.util.concurrent.atomic.AtomicReference<Runnable> SCAN_HOOK=new java.util.concurrent.atomic.AtomicReference<>();
    static final ServerSocket SCANNER=scanner();
    static String encoded;
    @DynamicPropertySource static void properties(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username",POSTGRES::getUsername);
        properties.add("spring.datasource.password",POSTGRES::getPassword);
        properties.add("shg.evidence.storage-root",FILES::toString);
        properties.add("shg.evidence.scanner-host",()->"127.0.0.1");
        properties.add("shg.evidence.scanner-port",SCANNER::getLocalPort);
    }
    @Autowired org.shg.notifications.service.ScheduledReminderProcessor reminderProcessor;
    @Autowired org.shg.notifications.repository.ReminderScheduleRepository reminderSchedules;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BootstrapAccountService bootstrap;
    @Autowired PasswordEncoder passwords;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    final JsonMapper json=JsonMapper.builder().build();
    final LocalDate today=LocalDate.now(ZoneId.of("Asia/Kolkata"));
    MockHttpSession root;
    UUID rootId;
    record Loan(UUID id,UUID group,UUID terms) { }
    record Draft(UUID id,UUID revision,long version) { }
    record Actor(UUID id,MockHttpSession session) { }
    record Grant(UUID group,Set<Permission> permissions) { }
    // Only the Testcontainers owner can seed legacy closed states for pre-existing guard tests.
    private void legacyClosedFixture(UUID loan,boolean version) {
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->{
            jdbc.execute("ALTER TABLE shg_loans DISABLE TRIGGER loan_closure_transition_guard");
            jdbc.update("UPDATE shg_loans SET status='CLOSED'"+(version?",version=version+1":"")+" WHERE id=?",loan);
            jdbc.execute("SET CONSTRAINTS ALL IMMEDIATE");
            jdbc.execute("ALTER TABLE shg_loans ENABLE TRIGGER loan_closure_transition_guard");
        });
    }
    record ClosureFixture(PostedFixture posted,String bankCsv,UUID bankTransaction,UUID bankMatch) { }
    private ClosureFixture closureFixture() throws Exception {
        var f=allocationFixture(today,true);var command=allocation(f);command.put("lines",List.of(Map.of("installmentId",f.first(),"amount","0.30")));command.put("unappliedAmount","0.00");
        UUID plan=UUID.fromString(field(prepare(f,root,command,key(),201),"$.planId"));var admin=reversalAdmin(f.loan());
        UUID batch=UUID.fromString(field(finalDecision(f,admin,finalCommand(plan,"APPROVED",1),key(),201),"$.ledgerBatchId"));
        var posted=new PostedFixture(f,plan,batch,admin);String external="CLOSURE-"+key(),csv=paymentCsv(external);
        bankImport(f.loan(),csv,0,201);UUID transaction=bankTransaction(f.loan(),external);var reconciler=reconciliationAdmin(f.loan());
        UUID match=UUID.fromString(field(bankMatch(f.loan(),transaction,reconciler,bankMatchBody(batch,0),key(),201),"$.matchId"));
        return new ClosureFixture(posted,csv,transaction,match);
    }
    private Actor closureVerifier(Loan loan) throws Exception { return actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.RECONCILIATION_VIEW,Permission.LOAN_CLOSURE_VIEW,Permission.LOAN_CLOSURE_VERIFY))); }
    private Actor closureAdmin(Loan loan) throws Exception {
        var admin=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.RECONCILIATION_VIEW,Permission.LOAN_CLOSURE_VIEW)));
        organizationClosureApproval(admin.id());return admin;
    }
    private void organizationClosureApproval(UUID user) {
        UUID role=UUID.randomUUID(),assignment=UUID.randomUUID();Timestamp from=Timestamp.from(Instant.now().minusSeconds(60));
        jdbc.update("INSERT INTO roles(id,code,display_name) VALUES (?,?,'Closure Admin')",role,"R_"+key());jdbc.update("INSERT INTO role_permissions(role_id,permission_code) VALUES (?,'LOAN_CLOSURE_APPROVE')",role);
        jdbc.update("INSERT INTO user_roles(id,user_id,role_id,valid_from,granted_by) VALUES (?,?,?,?,?)",assignment,user,role,from,rootId);
        jdbc.update("INSERT INTO user_organization_assignments(id,user_role_id,valid_from,granted_by) VALUES (?,?,?,?)",UUID.randomUUID(),assignment,from,rootId);
    }
    private String closurePath(Loan loan) { return bankPath(loan)+"/closure-requests"; }
    private Map<String,Object> closureRequest(int revision) { return new HashMap<>(Map.of("expectedRequestRevision",revision,"expectedLoanVersion",4,"bankClosureReference","Synthetic bank closure letter","bankClosureDate",today.toString(),"bankOutstandingAmount","0.00","reason","Request bank-supported loan closure")); }
    private UUID requestClosure(Loan loan,int revision) throws Exception { return UUID.fromString(field(send(post(closurePath(loan)).header("Idempotency-Key",key()),root,closureRequest(revision),201),"$.requestId")); }
    private UUID closureUpload(Loan loan,UUID request,MockHttpSession actor,int expected) throws Exception {
        var result=mvc.perform(multipart(closurePath(loan)+"/"+request+"/evidence").file(new MockMultipartFile("file","bank-closure.png","image/png",png())).secure(true).session(actor)
                .header("X-CSRF-TOKEN",csrf(actor)).header("Idempotency-Key",key()).param("expectedRequestRevision","1").param("reason","Attach bank closure evidence")).andExpect(status().is(expected)).andReturn();
        return expected==202?UUID.fromString(field(result,"$.id")):null;
    }
    private UUID closureProof(Loan loan,UUID request) throws Exception {
        UUID proof=closureUpload(loan,request,root,202);send(post(closurePath(loan)+"/"+request+"/evidence/"+proof+"/security-scan"),root,Map.of(),200);return proof;
    }
    private Map<String,Object> closureVerify(int revision,String verdict,List<UUID> proof) { return new HashMap<>(Map.of("expectedRequestRevision",revision,"verdict",verdict,"bankZeroBalanceConfirmed",true,"allChargesSettled",true,"bankStatementReconciled",true,"evidenceIds",proof,"reason","Independent bank closure evidence review")); }
    private Map<String,Object> closureDecision(int revision,String verdict) { return new HashMap<>(Map.of("expectedRequestRevision",revision,"verdict",verdict,"bankZeroBalanceConfirmed",true,"allChargesSettled",true,"bankStatementReconciled",true,"reason","Final independent Admin bank closure decision")); }
    private MvcResult verifyClosure(Loan loan,UUID request,MockHttpSession actor,Map<String,Object> command,String key,int status) throws Exception { return send(post(closurePath(loan)+"/"+request+"/verification-decisions").header("Idempotency-Key",key),actor,command,status); }
    private MvcResult decideClosure(Loan loan,UUID request,MockHttpSession actor,Map<String,Object> command,String key,int status) throws Exception { return send(post(closurePath(loan)+"/"+request+"/approval-decisions").header("Idempotency-Key",key),actor,command,status); }
    @Test void closureRequiresBankProofIndependentVerifierAndFinalAdminWithoutChangingMoneyOrGroup() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();var verifier=closureVerifier(loan);var admin=closureAdmin(loan);
        var eligibility=read(bankPath(loan)+"/closure-eligibility",root,200);assertTrue(((List<?>)JsonPath.read(body(eligibility),"$.blockers")).isEmpty());
        long money=jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class);String groupStatus=jdbc.queryForObject("SELECT status FROM shg_groups WHERE id=?",String.class,loan.group());
        UUID request=requestClosure(loan,0),proof=closureProof(loan,request);String verifyKey=key(),approveKey=key();var verification=closureVerify(1,"VERIFIED",List.of(proof));
        var reviewed=verifyClosure(loan,request,verifier.session(),verification,verifyKey,201);
        assertEquals("ACTIVE",jdbc.queryForObject("SELECT status FROM shg_loans WHERE id=?",String.class,loan.id()));
        var decision=closureDecision(1,"APPROVED");var closed=decideClosure(loan,request,admin.session(),decision,approveKey,201);
        assertEquals("CLOSED",field(closed,"$.loanStatus"));assertEquals(5,jdbc.queryForObject("SELECT version FROM shg_loans WHERE id=?",Integer.class,loan.id()));
        assertEquals(body(closed),body(decideClosure(loan,request,admin.session(),decision,approveKey,201)));
        assertEquals(body(reviewed),body(verifyClosure(loan,request,verifier.session(),verification,verifyKey,201)));
        assertEquals(groupStatus,jdbc.queryForObject("SELECT status FROM shg_groups WHERE id=?",String.class,loan.group()));assertEquals(money,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class));
        var finance=read(bankPath(loan)+"/financial-summary",root,200);assertEquals("0.00",field(finance,"$.scheduledUnpaidTotal"));assertEquals(Boolean.FALSE,JsonPath.read(body(finance),"$.bankReconciled"));
        mvc.perform(get(closurePath(loan)+"/"+request+"/evidence/"+proof+"/content").secure(true).session(admin.session())).andExpect(status().isOk()).andExpect(header().string("X-Content-Type-Options","nosniff"));
        bankImport(loan,f.bankCsv()+"\n",1,409);bankUnlink(loan,f.bankTransaction(),f.bankMatch(),root,1,key(),409);
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE shg_loans SET status='ACTIVE',version=version+1 WHERE id=?",loan.id()));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM loan_closure_decisions WHERE request_id=?",request));
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO repayment_drafts(id,loan_id,created_by) VALUES (?,?,?)",UUID.randomUUID(),loan.id(),rootId));
    }
    @Test void completedVerificationRejectionDoesNotPermanentlyBlockSettledLoanClosure() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();Draft draft=draft(loan,root);
        UUID source=UUID.fromString(field(submit(draft,List.of(clean(draft)),key(),201),"$.submissionId"));
        assertTrue(((List<?>)JsonPath.read(body(read(bankPath(loan)+"/closure-eligibility",root,200)),"$.blockers")).contains("UNRESOLVED_REPAYMENT"));
        long entries=jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class);
        var rejecting=actor(new Grant(loan.group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_VERIFY,Permission.REPAYMENT_REJECT)));
        review(source,rejecting.session(),"REJECTED",2,key(),200);
        assertTrue(((List<?>)JsonPath.read(body(read(bankPath(loan)+"/closure-eligibility",root,200)),"$.blockers")).isEmpty());
        requestClosure(loan,0);
        assertEquals("REJECTED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,draft.id()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM payment_verifications WHERE submission_id=? AND verdict='REJECTED'",Integer.class,source));
        assertEquals(entries,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class));
    }
    @Test void completedFinalAdminRejectionDoesNotBlockClosureButReturnedIntakeStillDoes() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();Draft draft=draft(loan,root);
        UUID source=UUID.fromString(field(submit(draft,List.of(clean(draft)),key(),201),"$.submissionId"));
        review(source,reviewer(loan).session(),"VERIFIED",2,key(),200);
        send(post("/api/v1/repayment-submissions/"+source+"/approval-decisions").header("Idempotency-Key",key()),finalAdmin(loan).session(),finalCommand(null,"REJECTED",0),201);
        assertTrue(((List<?>)JsonPath.read(body(read(bankPath(loan)+"/closure-eligibility",root,200)),"$.blockers")).isEmpty());
        Draft pending=draft(loan,root);UUID next=UUID.fromString(field(submit(pending,List.of(clean(pending)),key(),201),"$.submissionId"));
        review(next,reviewer(loan).session(),"RETURNED_FOR_CORRECTION",2,key(),200);
        assertTrue(((List<?>)JsonPath.read(body(read(bankPath(loan)+"/closure-eligibility",root,200)),"$.blockers")).contains("UNRESOLVED_REPAYMENT"));
        send(post(closurePath(loan)).header("Idempotency-Key",key()),root,closureRequest(0),409);
    }
    @Test void closureEligibilityBlocksUnpaidUnappliedAndUnmatchedFinancialActivity() throws Exception {
        var p=postedFixture(false);var loan=p.source().loan();var eligibility=read(bankPath(loan)+"/closure-eligibility",root,200);
        var blockers=(List<?>)JsonPath.read(body(eligibility),"$.blockers");assertTrue(blockers.contains("SCHEDULE_UNPAID"));assertTrue(blockers.contains("UNAPPLIED_RECEIPTS"));assertTrue(blockers.contains("UNMATCHED_LEDGER_EVENTS"));
        send(post(closurePath(loan)).header("Idempotency-Key",key()),root,closureRequest(0),409);
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE shg_loans SET status='CLOSED',version=version+1 WHERE id=?",loan.id()));
        var f=closureFixture();var settled=f.posted().source().loan();requestReversal(f.posted());
        assertTrue(((List<?>)JsonPath.read(body(read(bankPath(settled)+"/closure-eligibility",root,200)),"$.blockers")).contains("PAYMENT_REVERSAL_PENDING"));
        send(post(closurePath(settled)).header("Idempotency-Key",key()),root,closureRequest(0),409);
    }
    @Test void closureProofQuarantineOwnershipAndThreePersonApprovalAreEnforced() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();var verifier=closureVerifier(loan);var admin=closureAdmin(loan);UUID request=requestClosure(loan,0);
        closureUpload(loan,request,verifier.session(),404);UUID proof=closureUpload(loan,request,root,202);
        verifyClosure(loan,request,root,closureVerify(1,"VERIFIED",List.of(proof)),key(),403);
        verifyClosure(loan,request,verifier.session(),closureVerify(1,"VERIFIED",List.of(proof)),key(),409);
        send(post(closurePath(loan)+"/"+request+"/evidence/"+proof+"/security-scan"),root,Map.of(),200);
        var unconfirmed=closureVerify(1,"VERIFIED",List.of(proof));unconfirmed.put("allChargesSettled",false);verifyClosure(loan,request,verifier.session(),unconfirmed,key(),409);
        verifyClosure(loan,request,verifier.session(),closureVerify(1,"VERIFIED",List.of(proof,proof)),key(),400);
        verifyClosure(loan,request,verifier.session(),closureVerify(1,"VERIFIED",List.of(proof)),key(),201);
        decideClosure(loan,request,root,closureDecision(1,"APPROVED"),key(),403);organizationClosureApproval(verifier.id());
        decideClosure(loan,request,verifier.session(),closureDecision(1,"APPROVED"),key(),403);
        var groupOnly=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.RECONCILIATION_VIEW,Permission.LOAN_CLOSURE_VIEW,Permission.LOAN_CLOSURE_APPROVE)));
        decideClosure(loan,request,groupOnly.session(),closureDecision(1,"APPROVED"),key(),403);
        var missing=closureDecision(1,"APPROVED");missing.put("bankZeroBalanceConfirmed",false);decideClosure(loan,request,admin.session(),missing,key(),409);
        var other=loan();var outsider=actor(new Grant(other.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.RECONCILIATION_VIEW,Permission.LOAN_CLOSURE_VIEW)));
        read(closurePath(loan)+"/"+request,outsider.session(),404);read(closurePath(other)+"/"+request,root,404);
    }
    @Test void closureFinancialFingerprintRejectsNewBankFactsAndRetainsRejectedRevisions() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();var verifier=closureVerifier(loan);var admin=closureAdmin(loan);
        UUID request=requestClosure(loan,0),proof=closureProof(loan,request);bankImport(loan,f.bankCsv()+"\n",1,201);
        verifyClosure(loan,request,verifier.session(),closureVerify(1,"VERIFIED",List.of(proof)),key(),409);
        verifyClosure(loan,request,verifier.session(),closureVerify(1,"REJECTED",List.of()),key(),201);
        UUID second=requestClosure(loan,1);
        var uploaded=mvc.perform(multipart(closurePath(loan)+"/"+second+"/evidence").file(new MockMultipartFile("file","new-bank-closure.png","image/png",png())).secure(true).session(root)
                .header("X-CSRF-TOKEN",csrf(root)).header("Idempotency-Key",key()).param("expectedRequestRevision","2").param("reason","Fresh bank closure evidence")).andExpect(status().isAccepted()).andReturn();
        UUID secondProof=UUID.fromString(field(uploaded,"$.id"));send(post(closurePath(loan)+"/"+second+"/evidence/"+secondProof+"/security-scan"),root,Map.of(),200);
        verifyClosure(loan,second,verifier.session(),closureVerify(2,"VERIFIED",List.of(secondProof)),key(),201);
        bankImport(loan,f.bankCsv()+"\n\n",2,201);decideClosure(loan,second,admin.session(),closureDecision(2,"APPROVED"),key(),409);
        decideClosure(loan,second,admin.session(),closureDecision(2,"REJECTED"),key(),201);
        mvc.perform(get(closurePath(loan)).secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        assertEquals("ACTIVE",jdbc.queryForObject("SELECT status FROM shg_loans WHERE id=?",String.class,loan.id()));
    }
    @Test void closureAuditFailuresRollBackVerificationApprovalAndLoanState() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();var verifier=closureVerifier(loan);var admin=closureAdmin(loan);UUID request=requestClosure(loan,0),proof=closureProof(loan,request);
        String verifyKey=key();rejectAudit("LOAN_CLOSURE_VERIFICATION_VERIFIED");
        try { verifyClosure(loan,request,verifier.session(),closureVerify(1,"VERIFIED",List.of(proof)),verifyKey,500); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM loan_closure_verifications WHERE request_id=?",Integer.class,request));
        verifyClosure(loan,request,verifier.session(),closureVerify(1,"VERIFIED",List.of(proof)),verifyKey,201);
        String approveKey=key();rejectAudit("LOAN_CLOSURE_APPROVED");
        try { decideClosure(loan,request,admin.session(),closureDecision(1,"APPROVED"),approveKey,500); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM loan_closure_decisions WHERE request_id=?",Integer.class,request));assertEquals("ACTIVE",jdbc.queryForObject("SELECT status FROM shg_loans WHERE id=?",String.class,loan.id()));
        decideClosure(loan,request,admin.session(),closureDecision(1,"APPROVED"),approveKey,201);
    }
    @Test void closureRejectsExternalDuesFutureDatesAndPendingIntakeEvenWhenScheduledDuesAreZero() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();var command=closureRequest(0);command.put("bankOutstandingAmount","0.01");
        send(post(closurePath(loan)).header("Idempotency-Key",key()),root,command,409);command=closureRequest(0);command.put("bankClosureDate",today.plusDays(1).toString());
        send(post(closurePath(loan)).header("Idempotency-Key",key()),root,command,400);command=closureRequest(0);command.put("expectedLoanVersion",3);
        send(post(closurePath(loan)).header("Idempotency-Key",key()),root,command,409);
        command=closureRequest(0);command.put("bankClosureDate",today.minusDays(1).toString());
        send(post(closurePath(loan)).header("Idempotency-Key",key()),root,command,409);
        draft(loan,root);assertTrue(((List<?>)JsonPath.read(body(read(bankPath(loan)+"/closure-eligibility",root,200)),"$.blockers")).contains("UNRESOLVED_REPAYMENT"));
        send(post(closurePath(loan)).header("Idempotency-Key",key()),root,closureRequest(0),409);
    }
    @Test void concurrentClosureDecisionsCommitExactlyOneOutcome() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();var verifier=closureVerifier(loan);var first=closureAdmin(loan);var second=closureAdmin(loan);
        UUID request=requestClosure(loan,0),proof=closureProof(loan,request);verifyClosure(loan,request,verifier.session(),closureVerify(1,"VERIFIED",List.of(proof)),key(),201);
        String firstToken=csrf(first.session()),secondToken=csrf(second.session());var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->{start.await();return mvc.perform(post(closurePath(loan)+"/"+request+"/approval-decisions").secure(true).session(first.session()).header("X-CSRF-TOKEN",firstToken).header("Idempotency-Key",key()).contentType("application/json").content(json.writeValueAsString(closureDecision(1,"APPROVED")))).andReturn().getResponse().getStatus();});
            var b=pool.submit(()->{start.await();return mvc.perform(post(closurePath(loan)+"/"+request+"/approval-decisions").secure(true).session(second.session()).header("X-CSRF-TOKEN",secondToken).header("Idempotency-Key",key()).contentType("application/json").content(json.writeValueAsString(closureDecision(1,"REJECTED")))).andReturn().getResponse().getStatus();});
            start.countDown();assertEquals(Set.of(201,409),new HashSet<>(List.of(a.get(25,TimeUnit.SECONDS),b.get(25,TimeUnit.SECONDS))));
        } finally { pool.shutdownNow(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM loan_closure_decisions WHERE request_id=?",Integer.class,request));
    }
    @Test void closureEvidenceRollbackAndPostScanReauthorizationKeepProofPrivate() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();var requester=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.RECONCILIATION_VIEW,Permission.LOAN_CLOSURE_VIEW,Permission.LOAN_CLOSURE_REQUEST)));
        UUID request=UUID.fromString(field(send(post(closurePath(loan)).header("Idempotency-Key",key()),requester.session(),closureRequest(0),201),"$.requestId"));
        long filesBefore;try(var files=Files.list(FILES)) { filesBefore=files.count(); }
        rejectAudit("CLOSURE_EVIDENCE_UPLOADED");
        try { closureUpload(loan,request,requester.session(),500); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM loan_closure_evidence WHERE request_id=?",Integer.class,request));
        try(var files=Files.list(FILES)) { assertEquals(filesBefore,files.count()); }
        UUID proof=closureUpload(loan,request,requester.session(),202);
        SCAN_HOOK.set(()->jdbc.update("UPDATE user_roles SET revoked_at=now() WHERE user_id=?",requester.id()));
        send(post(closurePath(loan)+"/"+request+"/evidence/"+proof+"/security-scan"),requester.session(),Map.of(),404);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM loan_closure_evidence_scans WHERE evidence_id=?",Integer.class,proof));
        read(closurePath(loan)+"/"+request+"/evidence/"+proof+"/content",root,409);
    }
    @Test void databaseClosureCompletenessRejectsMissingProofAndNonAtomicStatusChanges() throws Exception {
        var f=closureFixture();var loan=f.posted().source().loan();var verifier=closureVerifier(loan);var admin=closureAdmin(loan);UUID request=requestClosure(loan,0),proof=closureProof(loan,request);
        var missingProof=assertThrows(RuntimeException.class,()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->{
            jdbc.update("INSERT INTO loan_closure_verifications(id,request_id,verdict,bank_zero_confirmed,charges_settled,bank_reconciled,reviewed_by,reviewed_at,reason) VALUES (?,?,'VERIFIED',true,true,true,?,CURRENT_TIMESTAMP,'Incomplete direct SQL proof')",UUID.randomUUID(),request,verifier.id());
        }));
        assertTrue(org.springframework.core.NestedExceptionUtils.getMostSpecificCause(missingProof).getMessage().contains("proof is incomplete"));
        UUID verification=UUID.fromString(field(verifyClosure(loan,request,verifier.session(),closureVerify(1,"VERIFIED",List.of(proof)),key(),201),"$.eventId"));
        var notClosed=assertThrows(RuntimeException.class,()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->{
            jdbc.update("INSERT INTO loan_closure_decisions(id,request_id,loan_id,verification_id,verdict,bank_zero_confirmed,charges_settled,bank_reconciled,decided_by,decided_at,reason) VALUES (?,?,?,?,'APPROVED',true,true,true,?,CURRENT_TIMESTAMP,'Incomplete direct SQL closure')",UUID.randomUUID(),request,loan.id(),verification,admin.id());
        }));
        assertTrue(org.springframework.core.NestedExceptionUtils.getMostSpecificCause(notClosed).getMessage().contains("atomically close"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM loan_closure_decisions WHERE request_id=?",Integer.class,request));
        assertEquals("ACTIVE",jdbc.queryForObject("SELECT status FROM shg_loans WHERE id=?",String.class,loan.id()));
    }
    private Actor reportReader(Loan loan,boolean export) throws Exception {
        var permissions=EnumSet.of(Permission.REPORT_VIEW,Permission.GROUP_VIEW,Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW);
        if(export) { permissions.add(Permission.REPORT_EXPORT); }return actor(new Grant(loan.group(),permissions));
    }
    @Test void operationalReportsMatchNetFinancialProjectionAndCountCurrentWorkflow() throws Exception {
        var p=postedFixture(false);var loan=p.source().loan();var reader=reportReader(loan,false);
        var report=read("/api/v1/reports/loans",reader.session(),200);var finance=read(bankPath(loan)+"/financial-summary",root,200);
        assertEquals(1,((Number)JsonPath.read(body(report),"$.totalElements")).intValue());
        assertEquals(field(finance,"$.scheduledUnpaidTotal"),field(report,"$.items[0].scheduledUnpaidTotal"));
        assertEquals("0.10",field(report,"$.items[0].appliedTotal"));assertEquals("0.30",field(report,"$.items[0].netPostedReceiptTotal"));
        assertEquals(Boolean.FALSE,JsonPath.read(body(report),"$.items[0].bankBalanceCertified"));
        var summary=read("/api/v1/dashboard/operations",reader.session(),200);
        assertEquals("0.60",field(summary,"$.approvedScheduledUnpaidTotal"));assertEquals(1,((Number)JsonPath.read(body(summary),"$.groups")).intValue());
        assertEquals(0,((Number)JsonPath.read(body(summary),"$.pendingApproval")).intValue());
        var payment=read("/api/v1/reports/payments?paymentStatus=APPROVED",reader.session(),200);
        assertEquals(Boolean.TRUE,JsonPath.read(body(payment),"$.items[0].currentlyEffectivePosted"));
        UUID request=requestReversal(p),proof=cleanReversal(p,request,1);decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),key(),201);
        var reversed=read("/api/v1/reports/loans",reader.session(),200);
        assertEquals("0.70",field(reversed,"$.items[0].scheduledUnpaidTotal"));assertEquals("0.00",field(reversed,"$.items[0].netPostedReceiptTotal"));
        var history=read("/api/v1/reports/payments?paymentStatus=REVERSED",reader.session(),200);
        assertEquals(Boolean.FALSE,JsonPath.read(body(history),"$.items[0].currentlyEffectivePosted"));
    }
    @Test void operationalReportScopesCannotBorrowPermissionsFromAnotherGroup() throws Exception {
        var one=allocationFixture();var two=allocationFixture();
        var split=actor(new Grant(one.loan().group(),Set.of(Permission.REPORT_VIEW)),new Grant(two.loan().group(),Set.of(Permission.GROUP_VIEW,Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)));
        mvc.perform(get("/api/v1/reports/loans").secure(true).session(split.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        var reader=reportReader(one.loan(),false);
        mvc.perform(get("/api/v1/reports/payments?groupId="+two.loan().group()).secure(true).session(reader.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        var financialOnly=actor(new Grant(one.loan().group(),Set.of(Permission.GROUP_VIEW,Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)));
        read("/api/v1/dashboard/operations",financialOnly.session(),403);
        jdbc.update("UPDATE user_roles SET revoked_at=now() WHERE user_id=?",reader.id());read("/api/v1/reports/loans",reader.session(),403);
    }
    @Test void draftLoansExposeUnknownApprovedAmountsAndStillAppearInWorkflowCounts() throws Exception {
        var loan=loan();var reader=reportReader(loan,false);var draft=draft(loan,root);UUID proof=clean(draft);submit(draft,List.of(proof),key(),201);
        var list=read("/api/v1/reports/loans?loanStatus=DRAFT",reader.session(),200);
        assertEquals(Boolean.FALSE,JsonPath.read(body(list),"$.items[0].approvedSchedule"));
        assertNull(JsonPath.read(body(list),"$.items[0].scheduledUnpaidTotal"));assertNull(JsonPath.read(body(list),"$.items[0].sanctionedAmount"));
        var summary=read("/api/v1/dashboard/operations",reader.session(),200);
        assertEquals(1,((Number)JsonPath.read(body(summary),"$.loansWithoutApprovedSchedule")).intValue());
        assertEquals(1,((Number)JsonPath.read(body(summary),"$.pendingVerification")).intValue());
        assertEquals("0.00",field(summary,"$.approvedScheduledUnpaidTotal"));
        mvc.perform(get("/api/v1/reports/loans?overdueOnly=true").secure(true).session(reader.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }
    @Test void operationalFiltersHandleGeographyStaffDatesAndStrictOverdueBoundary() throws Exception {
        var f=allocationFixture(today.minusDays(1));var reader=reportReader(f.loan(),false);
        UUID village=jdbc.queryForObject("SELECT village_id FROM shg_groups WHERE id=?",UUID.class,f.loan().group());
        mvc.perform(get("/api/v1/reports/loans?geographyId="+village+"&overdueOnly=true&from="+today+"&to="+today).secure(true).session(reader.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].overdueScheduledTotal").value("0.20"));
        mvc.perform(get("/api/v1/reports/loans?geographyId="+UUID.randomUUID()).secure(true).session(reader.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        UUID assignment=UUID.randomUUID(),role=jdbc.queryForObject("SELECT id FROM roles WHERE code='ASSISTANT'",UUID.class);Timestamp from=Timestamp.from(Instant.now().minusSeconds(60));
        jdbc.update("INSERT INTO user_roles(id,user_id,role_id,valid_from,granted_by) VALUES (?,?,?,?,?)",assignment,reader.id(),role,from,rootId);
        jdbc.update("INSERT INTO user_group_assignments(id,user_role_id,group_id,valid_from,granted_by) VALUES (?,?,?,?,?)",UUID.randomUUID(),assignment,f.loan().group(),from,rootId);
        mvc.perform(get("/api/v1/reports/loans?assignedUserId="+reader.id()).secure(true).session(reader.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        jdbc.update("UPDATE user_roles SET revoked_at=now() WHERE id=?",assignment);
        mvc.perform(get("/api/v1/reports/loans?assignedUserId="+reader.id()).secure(true).session(reader.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        read("/api/v1/reports/loans?from="+today.plusDays(1),reader.session(),400);read("/api/v1/reports/loans?groupStatus=UNKNOWN",reader.session(),400);
        mvc.perform(get("/api/v1/reports/payments?from="+today.minusDays(1)+"&to="+today.minusDays(1)).secure(true).session(reader.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }
    @Test void reportExportsAreScopedAuditedAndNeutralizeSpreadsheetFormulas() throws Exception {
        var f=allocationFixture();var reader=reportReader(f.loan(),true);
        jdbc.update("UPDATE shg_groups SET name=? WHERE id=?","=HYPERLINK(\"https://example.invalid\")",f.loan().group());
        long before=jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class);
        var exported=send(post("/api/v1/reports/loans/exports"),reader.session(),Map.of("filters",Map.of(),"reason","Download scoped loan report"),200);
        assertTrue(body(exported).contains("'=HYPERLINK"));assertTrue(body(exported).contains("APPROVED_SCHEDULE_MINUS_NET_POSTED_ALLOCATIONS"));
        assertEquals("nosniff",exported.getResponse().getHeader("X-Content-Type-Options"));assertTrue(exported.getResponse().getHeader("Cache-Control").contains("no-store"));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE actor_id=? AND action='REPORT_EXPORTED' AND safe_changes->>'rows'='1'",Integer.class,reader.id()));
        send(post("/api/v1/reports/payments/exports"),reader.session(),Map.of("filters",Map.of(),"paymentStatus","VERIFIED","reason","Export workflow history"),200);
        assertEquals(before,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class));
        var viewOnly=reportReader(f.loan(),false);
        send(post("/api/v1/reports/loans/exports"),viewOnly.session(),Map.of("filters",Map.of(),"reason","Missing export entitlement"),403);
        rejectAudit("REPORT_EXPORTED");
        try { send(post("/api/v1/reports/loans/exports"),reader.session(),Map.of("filters",Map.of(),"reason","Audit failure cannot return data"),500); } finally { restoreAudit(); }
    }
    @Test void exportScopeIsIntersectedBeforeRowCountAndPagination() throws Exception {
        var one=allocationFixture();var two=allocationFixture();
        var permissions=EnumSet.of(Permission.REPORT_VIEW,Permission.GROUP_VIEW,Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW);
        var split=actor(new Grant(one.loan().group(),permissions),new Grant(two.loan().group(),Set.of(Permission.REPORT_EXPORT)));
        mvc.perform(get("/api/v1/reports/loans?size=1").secure(true).session(split.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        var exported=send(post("/api/v1/reports/loans/exports"),split.session(),Map.of("filters",Map.of(),"reason","Scope intersection export"),200);
        assertFalse(body(exported).contains(one.loan().id().toString()));assertFalse(body(exported).contains(two.loan().id().toString()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE actor_id=? AND action='REPORT_EXPORTED' AND safe_changes->>'rows'='0'",Integer.class,split.id()));
    }
    private Map<String,Object> scheduleBody(int revision,int policy,boolean enabled) {
        return Map.of("expectedRevision",revision,"enabled",enabled,"policyRevision",policy,"pollMinutes",60,"reason","Explicit background delivery enrolment");
    }
    private MvcResult enrol(Loan loan,UUID recipient,String category,MockHttpSession manager,Map<String,Object> command,String requestKey,int expected) throws Exception {
        return send(post(bankPath(loan)+"/reminder-schedules/"+recipient+"/"+category).header("Idempotency-Key",requestKey),manager,command,expected);
    }
    private String attemptStatus(UUID id) { return jdbc.queryForObject("SELECT status FROM reminder_schedule_attempts WHERE schedule_revision_id=? ORDER BY attempted_at DESC LIMIT 1",String.class,id); }
    @Test void scheduledDeliveryIsConcurrentSafeWithoutBrowserIdentityAndCanBeDisabled() throws Exception {
        var f=allocationFixture();var recipient=actor(new Grant(f.loan().group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)));
        send(post(bankPath(f.loan())+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,true,31),201);
        String requestKey=key();var command=scheduleBody(0,1,true);var saved=enrol(f.loan(),recipient.id(),"INSTALLMENTS",root,command,requestKey,201);
        UUID id=UUID.fromString(field(saved,"$.id"));assertEquals(body(saved),body(enrol(f.loan(),recipient.id(),"INSTALLMENTS",root,command,requestKey,201)));
        assertTrue(reminderSchedules.due(Instant.now()).contains(id));
        long before=jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try {
            var one=pool.submit(()->{start.await();reminderProcessor.process(id);return true;});
            var two=pool.submit(()->{start.await();reminderProcessor.process(id);return true;});start.countDown();
            assertTrue(one.get(20,TimeUnit.SECONDS));assertTrue(two.get(20,TimeUnit.SECONDS));
        } finally { pool.shutdownNow(); }
        assertEquals("DELIVERED",attemptStatus(id));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM reminder_schedule_attempts WHERE schedule_revision_id=?",Integer.class,id));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM in_app_notifications WHERE loan_id=? AND recipient_id=?",Integer.class,f.loan().id(),recipient.id()));
        assertEquals(before,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class));
        assertFalse(reminderSchedules.due(Instant.now()).contains(id));
        var disabled=enrol(f.loan(),recipient.id(),"INSTALLMENTS",root,scheduleBody(1,1,false),key(),201);
        reminderProcessor.process(id);reminderProcessor.process(UUID.fromString(field(disabled,"$.id")));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM reminder_schedule_attempts a JOIN reminder_schedule_revisions s ON s.id=a.schedule_revision_id WHERE s.loan_id=?",Integer.class,f.loan().id()));
        read(bankPath(f.loan())+"/reminder-schedule-attempts",root,200);
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM reminder_schedule_attempts WHERE schedule_revision_id=?",id));
    }
    @Test void backgroundEnrolmentPausesForChangedPolicyAndUnavailableRecipient() throws Exception {
        var f=allocationFixture();var recipient=actor(new Grant(f.loan().group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)));
        String base=bankPath(f.loan());send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,true,0),201);
        UUID stale=UUID.fromString(field(enrol(f.loan(),recipient.id(),"INSTALLMENTS",root,scheduleBody(0,1,true),key(),201),"$.id"));
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(1,true,0),201);
        reminderProcessor.process(stale);assertEquals("STALE_POLICY",attemptStatus(stale));
        UUID current=UUID.fromString(field(enrol(f.loan(),recipient.id(),"INSTALLMENTS",root,scheduleBody(1,2,true),key(),201),"$.id"));
        jdbc.update("UPDATE user_roles SET revoked_at=now() WHERE user_id=?",recipient.id());
        reminderProcessor.process(current);assertEquals("RECIPIENT_UNAVAILABLE",attemptStatus(current));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM in_app_notifications WHERE loan_id=?",Integer.class,f.loan().id()));
    }
    private Actor reminderManager(Loan loan) throws Exception {
        var manager=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)));
        UUID role=UUID.randomUUID(),assignment=UUID.randomUUID();Timestamp from=Timestamp.from(Instant.now().minusSeconds(60));
        jdbc.update("INSERT INTO roles(id,code,display_name) VALUES (?,?,'Reminder delegation manager')",role,"R_"+key());
        jdbc.update("INSERT INTO role_permissions(role_id,permission_code) VALUES (?,'REMINDER_SEND')",role);
        jdbc.update("INSERT INTO user_roles(id,user_id,role_id,valid_from,granted_by) VALUES (?,?,?,?,?)",assignment,manager.id(),role,from,rootId);
        jdbc.update("INSERT INTO user_organization_assignments(id,user_role_id,valid_from,granted_by) VALUES (?,?,?,?)",UUID.randomUUID(),assignment,from,rootId);
        return manager;
    }
    @Test void backgroundEnrolmentRechecksDelegatorAuthorizationVersionAndScopes() throws Exception {
        var f=allocationFixture();var manager=reminderManager(f.loan());
        send(post(bankPath(f.loan())+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,true,0),201);
        UUID id=UUID.fromString(field(enrol(f.loan(),rootId,"INSTALLMENTS",manager.session(),scheduleBody(0,1,true),key(),201),"$.id"));
        jdbc.update("UPDATE users SET authorization_version=authorization_version+1 WHERE id=?",manager.id());
        reminderProcessor.process(id);assertEquals("AUTHORIZATION_REVOKED",attemptStatus(id));
        var scoped=reminderManager(f.loan());
        UUID scope=UUID.fromString(field(enrol(f.loan(),rootId,"INSTALLMENTS",scoped.session(),scheduleBody(1,1,true),key(),201),"$.id"));
        jdbc.update("UPDATE user_group_assignments SET valid_to=now() WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",scoped.id());
        reminderProcessor.process(scope);assertEquals("AUTHORIZATION_REVOKED",attemptStatus(scope));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM in_app_notifications WHERE loan_id=?",Integer.class,f.loan().id()));
    }
    @Test void backgroundQuietHoursAndAuditRollbackRetainSafeRetryHistory() throws Exception {
        var f=allocationFixture();String base=bankPath(f.loan());
        var policy=new HashMap<String,Object>(reminderPolicy(0,true,0));var now=LocalTime.now(ZoneId.of("Asia/Kolkata")).withSecond(0).withNano(0);
        policy.put("quietStart",now.minusHours(1).toString());policy.put("quietEnd",now.plusHours(1).toString());
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,policy,201);
        UUID quiet=UUID.fromString(field(enrol(f.loan(),rootId,"INSTALLMENTS",root,scheduleBody(0,1,true),key(),201),"$.id"));
        reminderProcessor.process(quiet);assertEquals("QUIET_HOURS",attemptStatus(quiet));
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(1,true,0),201);
        UUID active=UUID.fromString(field(enrol(f.loan(),rootId,"INSTALLMENTS",root,scheduleBody(1,2,true),key(),201),"$.id"));
        rejectAudit("REMINDER_SCHEDULE_ATTEMPTED");
        try { assertThrows(DataAccessException.class,()->reminderProcessor.process(active)); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM reminder_schedule_attempts WHERE schedule_revision_id=?",Integer.class,active));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM in_app_notifications WHERE loan_id=?",Integer.class,f.loan().id()));
        reminderProcessor.recordFailure(active);assertEquals("FAILED",attemptStatus(active));
        assertFalse(reminderSchedules.due(Instant.now()).contains(active));
    }
    @Test void paymentReviewRemindersRespectIndependentApproverAndVerifierRules() throws Exception {
        var f=allocationFixture();String base=bankPath(f.loan());
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,true,0),201);
        var admin=finalAdmin(f.loan());
        // Root created/edited the payment: no final-approval notice, even with Admin permissions.
        var self=send(post(base+"/payment-reminder-runs").header("Idempotency-Key",key()),root,reminderRun(rootId,1),201);
        assertEquals(0,((Number)JsonPath.read(body(self),"$.deliveredCount")).intValue());
        var prepared=prepare(f,root,allocation(f),key(),201);
        UUID schedule=UUID.fromString(field(enrol(f.loan(),admin.id(),"PAYMENT_REVIEW",root,scheduleBody(0,1,true),key(),201),"$.id"));
        reminderProcessor.process(schedule);assertEquals("DELIVERED",attemptStatus(schedule));
        var inbox=read("/api/v1/notifications",admin.session(),200);
        assertEquals("AWAITING_APPROVAL",field(inbox,"$.items[0].kind"));assertEquals(f.submission().toString(),field(inbox,"$.items[0].submissionId"));
        assertNull(JsonPath.read(body(inbox),"$.items[0].unpaidAmountAtDelivery"));assertNull(JsonPath.read(body(inbox),"$.items[0].installmentId"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries WHERE loan_id=?",Integer.class,f.loan().id()));
        var second=send(post(base+"/payment-reminder-runs").header("Idempotency-Key",key()),root,reminderRun(admin.id(),1),201);
        assertEquals(0,((Number)JsonPath.read(body(second),"$.deliveredCount")).intValue());
        UUID plan=UUID.fromString(field(prepared,"$.planId"));finalDecision(f,admin,finalCommand(plan,"APPROVED",1),key(),201);
        var after=send(post(base+"/payment-reminder-runs").header("Idempotency-Key",key()),root,reminderRun(admin.id(),1),201);
        assertEquals(0,((Number)JsonPath.read(body(after),"$.deliveredCount")).intValue());
    }
    @Test void paymentVerificationAndCorrectionNoticesFollowCurrentSubmissionState() throws Exception {
        var loan=loan();Draft draft=draft(loan,root);UUID receipt=clean(draft);
        UUID source=UUID.fromString(field(submit(draft,List.of(receipt),key(),201),"$.submissionId"));
        String base=bankPath(loan);send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,true,0),201);
        var verifier=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.REPAYMENT_VERIFY,Permission.REPAYMENT_REJECT)));
        var run=send(post(base+"/payment-reminder-runs").header("Idempotency-Key",key()),root,reminderRun(verifier.id(),1),201);
        assertEquals(1,((Number)JsonPath.read(body(run),"$.deliveredCount")).intValue());
        assertEquals("AWAITING_VERIFY",field(read("/api/v1/notifications",verifier.session(),200),"$.items[0].kind"));
        review(source,verifier.session(),"RETURNED_FOR_CORRECTION",2,key(),200);
        var correction=send(post(base+"/payment-reminder-runs").header("Idempotency-Key",key()),root,reminderRun(rootId,1),201);
        assertEquals(1,((Number)JsonPath.read(body(correction),"$.deliveredCount")).intValue());
        assertTrue(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM in_app_notifications WHERE submission_id=? AND recipient_id=? AND kind='PAYMENT_CORRECTION')",Boolean.class,source,rootId));
    }
    private Map<String,Object> reminderPolicy(int revision,boolean enabled,int days) {
        return Map.of("expectedRevision",revision,"enabled",enabled,"intervalHours",24,"upcomingDays",days,"reason","Configure synthetic in-app reminders");
    }
    private Map<String,Object> reminderRun(UUID recipient,int revision) {
        return Map.of("expectedPolicyRevision",revision,"recipientId",recipient,"reason","Deliver synthetic installment reminders");
    }
    @Test void remindersRespectCooldownAndRecipientOwnershipWithoutPostingMoney() throws Exception {
        var f=allocationFixture();String base=bankPath(f.loan());
        var recipient=actor(new Grant(f.loan().group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)));
        long before=jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class);
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,true,31),201);
        String runKey=key();var command=reminderRun(recipient.id(),1);
        var run=send(post(base+"/reminder-runs").header("Idempotency-Key",runKey),root,command,201);
        assertEquals(2,((Number)JsonPath.read(body(run),"$.deliveredCount")).intValue());
        assertEquals(body(run),body(send(post(base+"/reminder-runs").header("Idempotency-Key",runKey),root,command,201)));
        var repeated=send(post(base+"/reminder-runs").header("Idempotency-Key",key()),root,command,201);
        assertEquals("NO_ELIGIBLE_ITEMS",field(repeated,"$.status"));
        var inbox=read("/api/v1/notifications",recipient.session(),200);
        assertEquals(2,((Number)JsonPath.read(body(inbox),"$.totalElements")).intValue());
        String notification=field(inbox,"$.items[0].id");
        mvc.perform(get("/api/v1/dashboard/notification-summary").secure(true).session(recipient.session())).andExpect(status().isOk()).andExpect(jsonPath("$.unreadNotifications").value(2));
        mvc.perform(post("/api/v1/notifications/"+notification+"/read").secure(true).session(root).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Idempotency-Key",key())).andExpect(status().isNotFound());
        for(int i=0;i<2;i++) { mvc.perform(post("/api/v1/notifications/"+notification+"/read").secure(true).session(recipient.session()).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Idempotency-Key",key())).andExpect(status().isOk()); }
        mvc.perform(get("/api/v1/notifications?unreadOnly=true").secure(true).session(recipient.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        assertEquals(before,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class));
        jdbc.update("UPDATE user_roles SET revoked_at=now() WHERE user_id=?",recipient.id());
        mvc.perform(get("/api/v1/notifications").secure(true).session(recipient.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(post("/api/v1/notifications/"+notification+"/read").secure(true).session(recipient.session()).with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Idempotency-Key",key())).andExpect(status().isNotFound());
    }
    @Test void reminderPoliciesRequireAuthorityScopeAndFreshVersions() throws Exception {
        var f=allocationFixture();var other=loan();String base=bankPath(f.loan());
        var groupOnly=actor(new Grant(f.loan().group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.REMINDER_SEND)));
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),groupOnly.session(),reminderPolicy(0,true,0),403);
        send(post(base+"/reminder-runs").header("Idempotency-Key",key()),root,reminderRun(rootId,1),409);
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,false,0),201);
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,true,0),409);
        var disabled=send(post(base+"/reminder-runs").header("Idempotency-Key",key()),root,reminderRun(rootId,1),201);
        assertEquals("DISABLED",field(disabled,"$.status"));
        var outsider=actor(new Grant(other.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)));
        send(post(base+"/reminder-runs").header("Idempotency-Key",key()),root,reminderRun(outsider.id(),1),409);
        var bad=new HashMap<String,Object>(reminderPolicy(1,true,0));bad.put("quietStart","22:00");
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,bad,400);
        rejectAudit("REMINDER_POLICY_CONFIGURED");
        try { send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(1,true,0),500); } finally { restoreAudit(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM loan_reminder_policies WHERE loan_id=?",Integer.class,f.loan().id()));
    }
    @Test void reminderDeliveryAuditFailureRollsBackRunAndInbox() throws Exception {
        var f=allocationFixture();String base=bankPath(f.loan());
        send(post(base+"/reminder-policies").header("Idempotency-Key",key()),root,reminderPolicy(0,true,0),201);
        rejectAudit("REMINDERS_RUN");
        try { send(post(base+"/reminder-runs").header("Idempotency-Key",key()),root,reminderRun(rootId,1),500); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM reminder_runs WHERE loan_id=?",Integer.class,f.loan().id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM in_app_notifications WHERE loan_id=?",Integer.class,f.loan().id()));
        var run=send(post(base+"/reminder-runs").header("Idempotency-Key",key()),root,reminderRun(rootId,1),201);
        assertEquals(1,((Number)JsonPath.read(body(run),"$.deliveredCount")).intValue());
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM in_app_notifications WHERE loan_id=?",f.loan().id()));
    }
    private Map<String,Object> followupBody(UUID staff,int revision) {
        return Map.of("expectedRevision",revision,"assignedUserId",staff,"followupDate",today.toString(),
                "method","Telephone","outcome","No payment reported","remarks","Contact observation only",
                "nextFollowupDate",today.plusDays(2).toString(),"noPaymentReported",true,"reason","Record contact");
    }
    @Test void followupsRetainCorrectionsAndNeverPostPayments() throws Exception {
        var loan=loan();var staff=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.FOLLOWUP_RECORD)));
        String path=bankPath(loan)+"/followups",requestKey=key();var command=followupBody(staff.id(),0);
        long before=jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class);
        var saved=send(post(path).header("Idempotency-Key",requestKey),staff.session(),command,201);
        UUID id=UUID.fromString(field(saved,"$.id"));
        assertEquals(body(saved),body(send(post(path).header("Idempotency-Key",requestKey),staff.session(),command,201)));
        send(post(path+"/"+id+"/revisions").header("Idempotency-Key",key()),staff.session(),followupBody(staff.id(),1),201);
        send(post(path+"/"+id+"/revisions").header("Idempotency-Key",key()),staff.session(),followupBody(staff.id(),1),409);
        mvc.perform(get(path).secure(true).session(staff.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].revision").value(2));
        mvc.perform(get(path+"/"+id+"/revisions").secure(true).session(staff.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        assertEquals(before,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries",Long.class));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM loan_followups WHERE id=?",id));
    }
    @Test void followupReplayCannotBorrowAnotherLoanAndExpiredStaffCannotReceiveCorrections() throws Exception {
        var loan=loan();var other=loan();
        var staff=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.FOLLOWUP_RECORD)),
                new Grant(other.group(),Set.of(Permission.LOAN_VIEW,Permission.FOLLOWUP_RECORD)));
        var assignee=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.FOLLOWUP_RECORD)));
        String path=bankPath(loan)+"/followups";
        var created=send(post(path).header("Idempotency-Key",key()),staff.session(),followupBody(assignee.id(),0),201);
        UUID id=UUID.fromString(field(created,"$.id"));String requestKey=key();var correction=followupBody(assignee.id(),1);
        send(post(path+"/"+id+"/revisions").header("Idempotency-Key",requestKey),staff.session(),correction,201);
        send(post(bankPath(other)+"/followups/"+id+"/revisions").header("Idempotency-Key",requestKey),staff.session(),correction,404);
        jdbc.update("UPDATE user_roles SET revoked_at=now() WHERE user_id=?",assignee.id());
        send(post(path+"/"+id+"/revisions").header("Idempotency-Key",key()),staff.session(),followupBody(assignee.id(),2),409);
        mvc.perform(get(path+"/"+id+"/revisions").secure(true).session(staff.session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        var viewOnly=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW)));
        read(path,viewOnly.session(),404);
    }
    @Test void followupsEnforceScopeAssigneeDatesAndAuditRollback() throws Exception {
        var loan=loan();var other=loan();
        var staff=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.FOLLOWUP_RECORD)));
        var outsider=actor(new Grant(other.group(),Set.of(Permission.LOAN_VIEW,Permission.FOLLOWUP_RECORD)));
        String path=bankPath(loan)+"/followups";
        read(path,outsider.session(),404);
        send(post(path).header("Idempotency-Key",key()),staff.session(),followupBody(outsider.id(),0),409);
        var invalid=new HashMap<String,Object>(followupBody(staff.id(),0));invalid.put("followupDate",today.plusDays(1).toString());
        send(post(path).header("Idempotency-Key",key()),staff.session(),invalid,400);
        rejectAudit("LOAN_FOLLOWUP_RECORDED");
        try { send(post(path).header("Idempotency-Key",key()),staff.session(),followupBody(staff.id(),0),500); }
        finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM loan_followups WHERE loan_id=?",Integer.class,loan.id()));
    }
    @BeforeEach void setup() throws Exception {
        if(Integer.valueOf(0).equals(jdbc.queryForObject("SELECT count(*) FROM users",Integer.class))) {
            bootstrap.initialize("repayment-admin",TEMP,Set.of(Permission.GEOGRAPHY_MANAGE,Permission.GROUP_CREATE,
                    Permission.BANK_MANAGE,Permission.LOAN_CREATE,Permission.LOAN_VIEW,Permission.LOAN_UPDATE,
                    Permission.REPAYMENT_RECORD,Permission.REPAYMENT_VIEW,Permission.REPAYMENT_VERIFY,Permission.REPAYMENT_REJECT,
                    Permission.LOAN_APPROVE,Permission.LOAN_SCHEDULE_MANAGE,Permission.REPAYMENT_ALLOCATE,Permission.REPAYMENT_APPROVE,Permission.REPAYMENT_REVERSE,
                    Permission.RECONCILIATION_MANAGE,Permission.RECONCILIATION_VIEW,Permission.REMINDER_SEND,Permission.LOAN_CLOSURE_VIEW,Permission.LOAN_CLOSURE_VERIFY,Permission.LOAN_CLOSURE_REQUEST,Permission.LOAN_CLOSURE_APPROVE));
            var session=login("repayment-admin",TEMP);
            send(post("/api/v1/auth/password-changes"),session,Map.of("currentPassword",TEMP,"newPassword",PASSWORD),204);
        }
        root=login("repayment-admin",PASSWORD);
        rootId=jdbc.queryForObject("SELECT id FROM users WHERE login_normalized='repayment-admin'",UUID.class);
        if(encoded==null) { encoded=passwords.encode(PASSWORD); }
    }
    @AfterAll static void cleanup() throws IOException {
        SCANNER.close();
        try(var paths=Files.list(FILES)) { for(Path path:paths.toList()) { Files.delete(path); } }
        Files.delete(FILES);
    }

    @Test void capturePinsBankContextWithoutPostingOrChangingLoanVersion() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root);
        mvc.perform(get("/api/v1/repayment-drafts/"+draft.id()).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT")).andExpect(jsonPath("$.currentRevision.facts.amount").value("0.30"))
                .andExpect(jsonPath("$.currentRevision.capturedTermsVersionId").value(loan.terms().toString()))
                .andExpect(jsonPath("$.currentRevision.captureContextChanged").value(false)).andExpect(jsonPath("$.approvedAmount").doesNotExist());
        assertEquals(1,jdbc.queryForObject("SELECT version FROM shg_loans WHERE id=?",Integer.class,loan.id()));
        assertEquals("DRAFT",jdbc.queryForObject("SELECT status FROM shg_loans WHERE id=?",String.class,loan.id()));
        String audit=jdbc.queryForObject("SELECT safe_changes::text FROM audit_logs WHERE entity_id=? AND action='REPAYMENT_DRAFT_CREATED'",String.class,draft.id());
        assertFalse(audit.contains("SECRET-BANK-REFERENCE")); assertFalse(audit.contains("PRIVATE-REMARK"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM idempotency_records WHERE result_json LIKE '%SECRET-BANK-REFERENCE%'",Integer.class));
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/submission"),root,Map.of(),404);
        send(post("/api/v1/repayments"),root,Map.of(),403);
    }
    @Test void recordPermissionShowsOnlyOwnDraftsAndExplicitViewShowsScopedGroupDrafts() throws Exception {
        Loan own=loan(),hidden=loan(); Draft administrative=draft(own,root),otherGroup=draft(hidden,root);
        Actor writer=actor(new Grant(own.group(),Set.of(Permission.REPAYMENT_RECORD)));
        Draft personal=draft(own,writer.session());
        mvc.perform(get("/api/v1/repayment-drafts?size=1").secure(true).session(writer.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].id").value(personal.id().toString()));
        read("/api/v1/repayment-drafts/"+administrative.id(),writer.session(),404);
        read("/api/v1/loans/"+hidden.id()+"/repayment-drafts",writer.session(),404);
        Actor viewer=actor(new Grant(own.group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_RECORD)));
        mvc.perform(get("/api/v1/repayment-drafts?size=1&page=1").secure(true).session(viewer.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        read("/api/v1/repayment-drafts/"+otherGroup.id(),viewer.session(),404);
        send(post("/api/v1/repayment-drafts/"+personal.id()+"/revisions").header("Idempotency-Key",key()),viewer.session(),revise(personal),404);
    }
    @Test void permissionsCannotBorrowAnotherGroupsRoleScope() throws Exception {
        Loan a=loan(),b=loan(); Draft hidden=draft(a,root);
        Actor mixed=actor(new Grant(a.group(),Set.of(Permission.REPAYMENT_RECORD)),new Grant(b.group(),Set.of(Permission.REPAYMENT_VIEW)));
        read("/api/v1/repayment-drafts/"+hidden.id(),mixed.session(),404);
        send(post("/api/v1/loans/"+b.id()+"/repayment-drafts").header("Idempotency-Key",key()),mixed.session(),create(),404);
    }
    @Test void revisionsRetainOldFactsAndFlagChangedBankContext() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root);
        send(post("/api/v1/loans/"+loan.id()+"/term-versions").header("Idempotency-Key",key()),root,
                Map.of("terms",terms(),"expectedVersion",1,"reason","Bank revised its source terms"),201);
        mvc.perform(get("/api/v1/repayment-drafts/"+draft.id()).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.currentRevision.captureContextChanged").value(true));
        var correction=revise(draft); var facts=facts(); facts.put("amount","1.25"); correction.put("facts",facts);
        var result=send(post("/api/v1/repayment-drafts/"+draft.id()+"/revisions").header("Idempotency-Key",key()),root,correction,201);
        assertEquals(2,((Number)JsonPath.read(body(result),"$.version")).intValue());
        mvc.perform(get("/api/v1/repayment-drafts/"+draft.id()+"/revisions/"+draft.revision()).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.facts.amount").value("0.30"));
        mvc.perform(get("/api/v1/repayment-drafts/"+draft.id()).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.currentRevision.facts.amount").value("1.25")).andExpect(jsonPath("$.currentRevision.captureContextChanged").value(false));
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/revisions").header("Idempotency-Key",key()),root,correction,409);
    }
    @Test void cancellationIsRetainedAndCanBeReplayedEvenAfterLoanClosure() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root);
        legacyClosedFixture(loan.id(),false);
        String key=key(); var command=Map.of("expectedVersion",draft.version(),"reason","Duplicate intake abandoned");
        var first=send(post("/api/v1/repayment-drafts/"+draft.id()+"/cancellation").header("Idempotency-Key",key),root,command,200);
        assertEquals(body(first),body(send(post("/api/v1/repayment-drafts/"+draft.id()+"/cancellation").header("Idempotency-Key",key),root,command,200)));
        read("/api/v1/repayment-drafts/"+draft.id(),root,200);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/revisions").header("Idempotency-Key",key()),root,revise(draft),409);
        send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key()),root,create(),409);
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM repayment_draft_cancellations WHERE draft_id=?",Integer.class,draft.id()));
    }
    @Test void replayReauthorizesAndRejectsChangedPayload() throws Exception {
        Loan loan=loan(); Actor writer=actor(new Grant(loan.group(),Set.of(Permission.REPAYMENT_RECORD)));
        String key=key(); var command=create(); var first=send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key),writer.session(),command,201);
        assertEquals(body(first),body(send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key),writer.session(),command,201)));
        command.put("reason","Different command"); send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key),writer.session(),command,409);
        jdbc.update("UPDATE user_group_assignments SET valid_to=CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",writer.id());
        command.put("reason","Unverified payment intake"); send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key),writer.session(),command,404);
    }
    @Test void concurrentIdenticalRequestsCreateOnlyOneDraft() throws Exception {
        Loan loan=loan(); String key=key(),token=csrf(root),payload=json.writeValueAsString(create()); var pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->raw("/api/v1/loans/"+loan.id()+"/repayment-drafts",key,token,payload));
            var second=pool.submit(()->raw("/api/v1/loans/"+loan.id()+"/repayment-drafts",key,token,payload));
            var a=first.get(); var b=second.get(); assertEquals(201,a.getResponse().getStatus()); assertEquals(201,b.getResponse().getStatus()); assertEquals(body(a),body(b));
        } finally { pool.shutdownNow(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM repayment_drafts WHERE loan_id=?",Integer.class,loan.id()));
    }
    @Test void competingCorrectionsRejectTheStaleWriter() throws Exception {
        Draft draft=draft(loan(),root); String token=csrf(root),payload=json.writeValueAsString(revise(draft)); var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->raw("/api/v1/repayment-drafts/"+draft.id()+"/revisions",key(),token,payload).getResponse().getStatus());
            var b=pool.submit(()->raw("/api/v1/repayment-drafts/"+draft.id()+"/revisions",key(),token,payload).getResponse().getStatus());
            assertEquals(Set.of(201,409),Set.of(a.get(),b.get()));
        } finally { pool.shutdownNow(); }
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM repayment_draft_revisions WHERE draft_id=?",Integer.class,draft.id()));
    }
    @Test void validationRejectsZeroNumericMoneyMassAssignmentAndMissingVersions() throws Exception {
        Loan loan=loan(); var command=create();
        for(Object bad:List.of("0.00",12.3,"1.234","-1.00")) {
            var facts=facts(); facts.put("amount",bad); command.put("facts",facts);
            send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key()),root,command,400);
        }
        command=create(); command.put("status","APPROVED"); send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key()),root,command,400);
        Draft draft=draft(loan,root);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/revisions").header("Idempotency-Key",key()),root,Map.of("facts",facts(),"reason","No expected version"),400);
        mvc.perform(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").secure(true).session(root).contentType("application/json").content(json.writeValueAsString(create()))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/repayment-drafts").secure(true)).andExpect(status().isUnauthorized());
    }
    @Test void nestedHistoryAndDatabaseIdentityLinksCannotBeSubstituted() throws Exception {
        Loan a=loan(),b=loan(); Draft first=draft(a,root),second=draft(b,root);
        read("/api/v1/repayment-drafts/"+first.id()+"/revisions/"+second.revision(),root,404);
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE repayment_drafts SET loan_id=? WHERE id=?",b.id(),first.id()));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE repayment_draft_revisions SET amount=5 WHERE id=?",first.revision()));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM repayment_drafts WHERE id=?",first.id()));
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO repayment_drafts(id,loan_id,created_by) VALUES (?,?,?)",UUID.randomUUID(),a.id(),rootId));
    }
    @Test void auditFailureRollsBackIntakeAndRetryRecords() throws Exception {
        Loan loan=loan(); long retries=jdbc.queryForObject("SELECT count(*) FROM idempotency_records",Long.class); rejectAudit("REPAYMENT_DRAFT_CREATED");
        try {
            send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key()),root,create(),500);
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_drafts WHERE loan_id=?",Integer.class,loan.id()));
            assertEquals(retries,jdbc.queryForObject("SELECT count(*) FROM idempotency_records",Long.class));
        } finally { restoreAudit(); }
    }
    @Test void proofIsMandatoryAndQuarantinedUntilScannedThenDownloadedAsPrivateAttachment() throws Exception {
        Draft draft=draft(loan(),root);
        mvc.perform(get("/api/v1/repayment-drafts/"+draft.id()+"/evidence-requirement").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.required").value(true)).andExpect(jsonPath("$.uploadRequirementSatisfied").value(false));
        byte[] data=png(); UUID id=upload(draft,root,"receipt.png","image/png",data,key(),202);
        read("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+id+"/content",root,409);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+id+"/security-scan"),root,Map.of(),200);
        mvc.perform(get("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+id+"/content").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options","nosniff")).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(header().string("Content-Disposition",org.hamcrest.Matchers.startsWith("attachment;"))).andExpect(content().bytes(data));
        mvc.perform(get("/api/v1/repayment-drafts/"+draft.id()+"/evidence-requirement").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.uploadRequirementSatisfied").value(true));
        assertEquals("DRAFT",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,draft.id()));
    }
    @Test void malformedImagesMimeSpoofingTraversalAndOversizedUploadsAreRejected() throws Exception {
        Draft draft=draft(loan(),root);
        upload(draft,root,"../receipt.png","image/png",png(),key(),400);
        upload(draft,root,"receipt.png","application/pdf",png(),key(),415);
        upload(draft,root,"receipt.svg","image/svg+xml","<svg/>".getBytes(StandardCharsets.UTF_8),key(),415);
        upload(draft,root,"receipt.png","image/png",new byte[]{(byte)137,80,78,71,13,10,26,10},key(),400);
        upload(draft,root,"receipt.pdf","application/pdf",new byte[10*1024*1024+1],key(),413);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_evidence_files WHERE draft_id=?",Integer.class,draft.id()));
    }
    @Test void failedOrRejectedScansNeverAllowDownloads() throws Exception {
        Draft draft=draft(loan(),root);
        UUID rejected=upload(draft,root,"receipt.png","image/png",marked("MALWARE_TEST_MARKER"),key(),202);
        var result=send(post("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+rejected+"/security-scan"),root,Map.of(),200);
        assertEquals("REJECTED",field(result,"$.status")); read("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+rejected+"/content",root,409);
        UUID failed=upload(draft,root,"receipt.png","image/png",marked("SCAN_ERROR_MARKER"),key(),202);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+failed+"/security-scan"),root,Map.of(),503);
        read("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+failed+"/content",root,409);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_evidence_scan_results WHERE evidence_id=?",Integer.class,failed));
    }
    @Test void evidenceMustBelongToTheRequestedDraftAndCurrentFactsNeedTheirOwnProof() throws Exception {
        Draft a=draft(loan(),root),b=draft(loan(),root); UUID id=upload(a,root,"receipt.png","image/png",png(),key(),202);
        send(post("/api/v1/repayment-drafts/"+a.id()+"/evidence/"+id+"/security-scan"),root,Map.of(),200);
        read("/api/v1/repayment-drafts/"+b.id()+"/evidence/"+id+"/content",root,404);
        send(post("/api/v1/repayment-drafts/"+a.id()+"/revisions").header("Idempotency-Key",key()),root,revise(a),201);
        mvc.perform(get("/api/v1/repayment-drafts/"+a.id()+"/evidence-requirement").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.cleanEvidenceCount").value(0)).andExpect(jsonPath("$.uploadRequirementSatisfied").value(false));
        upload(a,root,"receipt.png","image/png",png(),key(),409);
        read("/api/v1/repayment-drafts/"+a.id()+"/evidence/"+id+"/content",root,200);
    }
    @Test void evidenceUploadRetryDoesNotDuplicateBlobsAndAuditFailureCleansUncommittedFile() throws Exception {
        Draft draft=draft(loan(),root); String key=key(); byte[] data=png();
        UUID first=upload(draft,root,"receipt.png","image/png",data,key,202);
        assertEquals(first,upload(draft,root,"receipt.png","image/png",data,key,202));
        long count=fileCount(); rejectAudit("PAYMENT_EVIDENCE_UPLOADED");
        try { upload(draft,root,"another.png","image/png",data,key(),500); assertEquals(count,fileCount()); }
        finally { restoreAudit(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM repayment_evidence_files WHERE draft_id=?",Integer.class,draft.id()));
    }
    @Test void unauthorizedEvidenceReadsAndUploadsDoNotExposeOrCreateFiles() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); Actor other=actor(new Grant(loan.group(),Set.of(Permission.REPAYMENT_RECORD)));
        long count=fileCount(); upload(draft,other.session(),"receipt.png","image/png",png(),key(),404);
        read("/api/v1/repayment-drafts/"+draft.id()+"/evidence",other.session(),404); assertEquals(count,fileCount());
    }
    @Test void blobTamperingIsDetectedBeforeReturningReceiptBytes() throws Exception {
        Draft draft=draft(loan(),root); UUID id=upload(draft,root,"receipt.png","image/png",png(),key(),202);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+id+"/security-scan"),root,Map.of(),200);
        Files.writeString(FILES.resolve(id+".blob"),"tampered");
        read("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+id+"/content",root,409);
        read("/api/v1/repayment-drafts/"+draft.id()+"/evidence-requirement",root,409);
    }
    @Test void evidenceAndScanHistoryAreAppendOnly() throws Exception {
        Draft draft=draft(loan(),root); UUID id=upload(draft,root,"receipt.png","image/png",png(),key(),202);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+id+"/security-scan"),root,Map.of(),200);
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM repayment_evidence_files WHERE id=?",id));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE repayment_evidence_scan_results SET verdict='CLEAN' WHERE evidence_id=?",id));
    }
    @Test void scannerDoesNotHoldDatabaseLocksAndRechecksAuthorizationBeforeClearance() throws Exception {
        Loan loan=loan(); Actor author=actor(new Grant(loan.group(),Set.of(Permission.REPAYMENT_RECORD)));
        Draft draft=draft(loan,author.session()); UUID id=upload(draft,author.session(),"receipt.png","image/png",png(),key(),202);
        var started=new CountDownLatch(1); var release=new CountDownLatch(1); var pool=Executors.newFixedThreadPool(2);
        SCAN_HOOK.set(()->{ started.countDown(); try { release.await(20,TimeUnit.SECONDS); } catch(InterruptedException interrupted) { Thread.currentThread().interrupt(); } });
        try {
            var scanning=pool.submit(()->send(post("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+id+"/security-scan"),author.session(),Map.of(),404));
            assertTrue(started.await(5,TimeUnit.SECONDS));
            // An unrelated guarded mutation must finish while the scanner is still waiting.
            pool.submit(()->draft(loan,root)).get(5,TimeUnit.SECONDS);
            jdbc.update("UPDATE user_roles SET revoked_at=CURRENT_TIMESTAMP WHERE user_id=?",author.id());
            release.countDown(); scanning.get(5,TimeUnit.SECONDS);
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_evidence_scan_results WHERE evidence_id=?",Integer.class,id));
        } finally { release.countDown(); SCAN_HOOK.set(null); pool.shutdownNow(); }
    }

    @Test void submissionRequiresSelectedCleanProofAndFreezesTheExactFacts() throws Exception {
        Draft draft=draft(loan(),root); UUID receipt=upload(draft,root,"receipt.png","image/png",png(),key(),202);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/submissions").header("Idempotency-Key",key()),root,
                Map.of("expectedVersion",1,"evidenceIds",List.of(),"reason","Missing proof"),400);
        submit(draft,List.of(receipt),key(),409);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+receipt+"/security-scan"),root,Map.of(),200);
        var submitted=submit(draft,List.of(receipt),key(),201); UUID id=UUID.fromString(field(submitted,"$.submissionId"));
        mvc.perform(get("/api/v1/repayment-submissions/"+id).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED")).andExpect(jsonPath("$.revision.id").value(draft.revision().toString()))
                .andExpect(jsonPath("$.proof[0].evidenceId").value(receipt.toString())).andExpect(jsonPath("$.currentDraftVersion").value(2));
        var frozen=new Draft(draft.id(),draft.revision(),2);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/revisions").header("Idempotency-Key",key()),root,revise(frozen),409);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/cancellation").header("Idempotency-Key",key()),root,Map.of("expectedVersion",2,"reason","Cannot remove submitted facts"),409);
        upload(frozen,root,"another.png","image/png",png(),key(),409);
    }
    @Test void independentVerificationRetainsProofAndHasNoLedgerOrLoanBalanceEffect() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); UUID receipt=clean(draft); UUID submission=UUID.fromString(field(submit(draft,List.of(receipt),key(),201),"$.submissionId"));
        Actor verifier=reviewer(loan);
        var result=review(submission,verifier.session(),"VERIFIED",2,key(),200); assertEquals("VERIFIED",field(result,"$.status"));
        mvc.perform(get("/api/v1/repayment-submissions/"+submission).secure(true).session(verifier.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.decision.reviewedBy").value(verifier.id().toString())).andExpect(jsonPath("$.revision.facts.amount").value("0.30"));
        assertEquals("DRAFT",jdbc.queryForObject("SELECT status FROM shg_loans WHERE id=?",String.class,loan.id()));
        assertEquals(1,jdbc.queryForObject("SELECT version FROM shg_loans WHERE id=?",Integer.class,loan.id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_batches WHERE loan_id=?",Integer.class,loan.id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_allocations WHERE loan_id=?",Integer.class,loan.id()));
        send(post("/api/v1/repayment-submissions/"+submission+"/approval"),root,Map.of(),405);
    }
    @Test void evenTheAdministratorCannotReviewTheirOwnSubmission() throws Exception {
        Draft draft=draft(loan(),root); UUID submission=UUID.fromString(field(submit(draft,List.of(clean(draft)),key(),201),"$.submissionId"));
        for(String verdict:List.of("VERIFIED","RETURNED_FOR_CORRECTION","REJECTED")) { review(submission,root,verdict,2,key(),403); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_verifications WHERE submission_id=?",Integer.class,submission));
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO payment_verifications(id,submission_id,verdict,reviewed_by,reason) VALUES (?,?,'VERIFIED',?,'Attempt self review')",UUID.randomUUID(),submission,rootId));
    }
    @Test void returnedPaymentNeedsNewFactsAndNewRevisionBoundProofBeforeResubmission() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); UUID oldReceipt=clean(draft); UUID first=UUID.fromString(field(submit(draft,List.of(oldReceipt),key(),201),"$.submissionId"));
        Actor verifier=reviewer(loan); review(first,verifier.session(),"RETURNED_FOR_CORRECTION",2,key(),200);
        submit(new Draft(draft.id(),draft.revision(),3),List.of(oldReceipt),key(),409);
        var correction=send(post("/api/v1/repayment-drafts/"+draft.id()+"/revisions").header("Idempotency-Key",key()),root,revise(new Draft(draft.id(),draft.revision(),3)),201);
        var corrected=new Draft(draft.id(),UUID.fromString(field(correction,"$.revisionId")),4);
        submit(corrected,List.of(oldReceipt),key(),404);
        UUID second=UUID.fromString(field(submit(corrected,List.of(clean(corrected)),key(),201),"$.submissionId"));
        assertNotEquals(first,second); review(second,verifier.session(),"VERIFIED",5,key(),200);
        mvc.perform(get("/api/v1/repayment-submissions/"+first).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETURNED_FOR_CORRECTION")).andExpect(jsonPath("$.currentRequest").value(false));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM repayment_submissions WHERE draft_id=?",Integer.class,draft.id()));
    }
    @Test void reviewQueueFiltersGroupsBeforeCountAndPaginationAndRequiresItsOwnPermissionScope() throws Exception {
        Loan a=loan(),b=loan(); Draft own=draft(a,root),hidden=draft(b,root);
        UUID visible=UUID.fromString(field(submit(own,List.of(clean(own)),key(),201),"$.submissionId"));
        UUID invisible=UUID.fromString(field(submit(hidden,List.of(clean(hidden)),key(),201),"$.submissionId"));
        Actor mixed=actor(new Grant(a.group(),Set.of(Permission.REPAYMENT_VIEW)),new Grant(b.group(),Set.of(Permission.REPAYMENT_VERIFY)));
        mvc.perform(get("/api/v1/repayment-submissions?status=SUBMITTED&size=1").secure(true).session(mixed.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].id").value(visible.toString()));
        read("/api/v1/repayment-submissions/"+invisible,mixed.session(),404); review(visible,mixed.session(),"VERIFIED",2,key(),404);
        Actor authorOnly=actor(new Grant(a.group(),Set.of(Permission.REPAYMENT_RECORD)));
        read("/api/v1/repayment-submissions/"+visible,authorOnly.session(),404);
    }
    @Test void rejectionRequiresExplicitRejectionAuthorityAndRetainsTerminalHistory() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); UUID submission=UUID.fromString(field(submit(draft,List.of(clean(draft)),key(),201),"$.submissionId"));
        review(submission,reviewer(loan).session(),"REJECTED",2,key(),404);
        Actor rejecting=actor(new Grant(loan.group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_VERIFY,Permission.REPAYMENT_REJECT)));
        review(submission,rejecting.session(),"REJECTED",2,key(),200);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/revisions").header("Idempotency-Key",key()),root,revise(new Draft(draft.id(),draft.revision(),3)),409);
        assertEquals("REJECTED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,draft.id()));
    }
    @Test void submittedReceiptAndFactsCannotBeReplacedBySqlOrExtraProofLinks() throws Exception {
        Draft draft=draft(loan(),root); UUID selected=clean(draft),extra=clean(draft);
        UUID submission=UUID.fromString(field(submit(draft,List.of(selected),key(),201),"$.submissionId"));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM repayment_submissions WHERE id=?",submission));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE repayment_submission_evidence SET sha256=sha256 WHERE submission_id=?",submission));
        String hash=jdbc.queryForObject("SELECT sha256 FROM repayment_evidence_files WHERE id=?",String.class,extra);
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO repayment_submission_evidence(submission_id,draft_id,revision_id,evidence_id,sha256) VALUES (?,?,?,?,?)",submission,draft.id(),draft.revision(),extra,hash));
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO repayment_submissions(id,draft_id,loan_id,revision_id,submitted_by,reason) SELECT ?,id,loan_id,current_revision_id,created_by,'No proof' FROM repayment_drafts WHERE id=?",UUID.randomUUID(),draft.id()));
    }
    @Test void competingVerifiersCommitOnlyOneDecision() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); UUID submission=UUID.fromString(field(submit(draft,List.of(clean(draft)),key(),201),"$.submissionId"));
        Actor first=reviewer(loan),second=reviewer(loan); var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->reviewRaw(submission,first.session(),"VERIFIED",2,key()));
            var b=pool.submit(()->reviewRaw(submission,second.session(),"RETURNED_FOR_CORRECTION",2,key()));
            assertEquals(Set.of(200,409),Set.of(a.get(),b.get()));
        } finally { pool.shutdownNow(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM payment_verifications WHERE submission_id=?",Integer.class,submission));
    }
    @Test void retriesReplayCommittedResultsButReauthorizeTheReviewer() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); List<UUID> proof=List.of(clean(draft)); String submitKey=key();
        var first=submit(draft,proof,submitKey,201); assertEquals(body(first),body(submit(draft,proof,submitKey,201)));
        UUID submission=UUID.fromString(field(first,"$.submissionId")); Actor verifier=reviewer(loan); String reviewKey=key();
        var decided=review(submission,verifier.session(),"VERIFIED",2,reviewKey,200);
        assertEquals(body(decided),body(review(submission,verifier.session(),"VERIFIED",2,reviewKey,200)));
        review(submission,verifier.session(),"RETURNED_FOR_CORRECTION",2,reviewKey,409);
        jdbc.update("UPDATE user_group_assignments SET valid_to=CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",verifier.id());
        review(submission,verifier.session(),"VERIFIED",2,reviewKey,404);
    }
    @Test void changedBankContextOrTamperedProofBlocksVerificationButCanBeReturnedForCorrection() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); UUID receipt=clean(draft); UUID submission=UUID.fromString(field(submit(draft,List.of(receipt),key(),201),"$.submissionId"));
        send(post("/api/v1/loans/"+loan.id()+"/term-versions").header("Idempotency-Key",key()),root,Map.of("terms",terms(),"expectedVersion",1,"reason","Bank source changed"),201);
        Actor verifier=reviewer(loan); review(submission,verifier.session(),"VERIFIED",2,key(),409);
        Files.writeString(FILES.resolve(receipt+".blob"),"unavailable proof");
        review(submission,verifier.session(),"RETURNED_FOR_CORRECTION",2,key(),200);
    }
    @Test void hashIntegrityIsRecheckedAtVerification() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); UUID receipt=clean(draft); UUID submission=UUID.fromString(field(submit(draft,List.of(receipt),key(),201),"$.submissionId"));
        Files.writeString(FILES.resolve(receipt+".blob"),"tampered after submission");
        review(submission,reviewer(loan).session(),"VERIFIED",2,key(),409);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_verifications WHERE submission_id=?",Integer.class,submission));
    }
    @Test void auditFailureRollsBackSubmissionAndItsFrozenState() throws Exception {
        Draft draft=draft(loan(),root); UUID receipt=clean(draft); rejectAudit("PAYMENT_SUBMITTED");
        try {
            submit(draft,List.of(receipt),key(),500);
            assertEquals("DRAFT",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,draft.id()));
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_submissions WHERE draft_id=?",Integer.class,draft.id()));
        } finally { restoreAudit(); }
    }
    @Test void auditFailureRollsBackDecisionAndReviewState() throws Exception {
        Loan loan=loan(); Draft draft=draft(loan,root); UUID submission=UUID.fromString(field(submit(draft,List.of(clean(draft)),key(),201),"$.submissionId")); Actor verifier=reviewer(loan);
        rejectAudit("PAYMENT_VERIFIED");
        try {
            review(submission,verifier.session(),"VERIFIED",2,key(),500);
            assertEquals("SUBMITTED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,draft.id()));
            assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_verifications WHERE submission_id=?",Integer.class,submission));
        } finally { restoreAudit(); }
    }
    @Test void wrongDraftProofAndMassAssignedApprovalAreRejected() throws Exception {
        Draft a=draft(loan(),root),b=draft(loan(),root); UUID proof=clean(b);
        submit(a,List.of(proof),key(),404);
        var command=new HashMap<String,Object>(Map.of("expectedVersion",1,"evidenceIds",List.of(proof),"reason","Forged approval","status","APPROVED"));
        send(post("/api/v1/repayment-drafts/"+a.id()+"/submissions").header("Idempotency-Key",key()),root,command,400);
    }
    @Test void databaseRejectsProoflessPublicationAndDecisionsWithoutMatchingWorkflowState() throws Exception {
        Loan loan=loan(); Draft missing=draft(loan,root); UUID id=UUID.randomUUID();
        var failure=assertThrows(RuntimeException.class,()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->{
            jdbc.update("INSERT INTO repayment_submissions(id,draft_id,loan_id,revision_id,submitted_by,reason) VALUES (?,?,?,?,?,'Missing proof test')",id,missing.id(),loan.id(),missing.revision(),rootId);
            jdbc.update("UPDATE repayment_drafts SET status='SUBMITTED',latest_submission_id=?,version=version+1 WHERE id=?",id,missing.id());
        }));
        Throwable cause=failure; while(cause.getCause()!=null) { cause=cause.getCause(); }
        assertTrue(cause.getMessage().contains("Payment proof is mandatory"),cause.toString());
        assertEquals("DRAFT",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,missing.id()));
        Draft valid=draft(loan,root); UUID submission=UUID.fromString(field(submit(valid,List.of(clean(valid)),key(),201),"$.submissionId"));
        Actor independent=reviewer(loan);
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO payment_verifications(id,submission_id,verdict,reviewed_by,reason) VALUES (?,?,'VERIFIED',?,'Missing state transition')",UUID.randomUUID(),submission,independent.id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_verifications WHERE submission_id=?",Integer.class,submission));
    }

    @Test void scopedManagerCanCorrectAnotherAuthorsFactsButCannotReviewThePayment() throws Exception {
        Loan loan=loan(); Draft original=draft(loan,root);
        Actor manager=actor(new Grant(loan.group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_MANAGE,Permission.REPAYMENT_VERIFY)));
        var command=revise(original); var changed=facts(); changed.put("amount","1000.00"); command.put("facts",changed);
        String requestKey=key();
        var result=send(post("/api/v1/repayment-drafts/"+original.id()+"/revisions").header("Idempotency-Key",requestKey),manager.session(),command,201);
        assertEquals(body(result),body(send(post("/api/v1/repayment-drafts/"+original.id()+"/revisions").header("Idempotency-Key",requestKey),manager.session(),command,201)));
        UUID revision=UUID.fromString(field(result,"$.revisionId"));
        assertEquals(rootId,jdbc.queryForObject("SELECT created_by FROM repayment_drafts WHERE id=?",UUID.class,original.id()));
        assertEquals(manager.id(),jdbc.queryForObject("SELECT created_by FROM repayment_draft_revisions WHERE id=?",UUID.class,revision));
        assertEquals("0.30",jdbc.queryForObject("SELECT amount::text FROM repayment_draft_revisions WHERE id=?",String.class,original.revision()));
        Draft corrected=new Draft(original.id(),revision,2);
        UUID source=UUID.fromString(field(submit(corrected,List.of(clean(corrected)),key(),201),"$.submissionId"));
        review(source,manager.session(),"VERIFIED",3,key(),403);
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO payment_verifications(id,submission_id,verdict,reviewed_by,reason) VALUES (?,?,'VERIFIED',?,'Contributor review')",UUID.randomUUID(),source,manager.id()));
        send(post("/api/v1/repayment-drafts/"+original.id()+"/revisions").header("Idempotency-Key",key()),manager.session(),revise(new Draft(original.id(),revision,3)),409);
        review(source,reviewer(loan).session(),"VERIFIED",3,key(),200);
    }
    @Test void managementPermissionCannotBorrowViewFromAnotherGroup() throws Exception {
        Loan a=loan(),b=loan(); Draft original=draft(a,root);
        Actor mixed=actor(new Grant(a.group(),Set.of(Permission.REPAYMENT_MANAGE)),new Grant(b.group(),Set.of(Permission.REPAYMENT_VIEW)));
        send(post("/api/v1/repayment-drafts/"+original.id()+"/revisions").header("Idempotency-Key",key()),mixed.session(),revise(original),404);
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM repayment_draft_revisions WHERE draft_id=?",Integer.class,original.id()));
    }
    record AllocationFixture(Loan loan,Draft draft,UUID submission,UUID first,UUID future,UUID receipt) { }
    private AllocationFixture allocationFixture() throws Exception { return allocationFixture(today); }
    private AllocationFixture allocationFixture(LocalDate firstDue) throws Exception { return allocationFixture(firstDue,false); }
    private AllocationFixture allocationFixture(LocalDate firstDue,boolean closure) throws Exception {
        Loan loan=loan();
        UUID setting=UUID.fromString(field(send(post("/api/v1/loans/"+loan.id()+"/allocation-settings").header("Idempotency-Key",key()),root,
                Map.of("mode","MANUAL","expectedVersion",1,"reason","Synthetic bank policy"),201),"$.settingId"));
        UUID schedule=UUID.fromString(field(send(post("/api/v1/loans/"+loan.id()+"/schedule-versions").header("Idempotency-Key",key()),root,
                Map.of("termsVersionId",loan.terms(),"effectiveFrom",today.toString(),"sourceReference","Synthetic approved bank schedule","expectedVersion",2,
                        "installments",List.of(Map.of("installmentNumber",1,"dueDate",firstDue.toString(),"total",closure?"0.30":"0.20"),Map.of("installmentNumber",2,"dueDate",today.plusDays(30).toString(),"total",closure?"0.00":"0.50")),"reason","Synthetic bank schedule"),201),"$.versionId"));
        send(post("/api/v1/loans/"+loan.id()+"/approvals").header("Idempotency-Key",key()),root,Map.of("termsVersionId",loan.terms(),"scheduleVersionId",schedule,
                "allocationSettingId",setting,"expectedVersion",3,"reason","Synthetic Admin approval"),201);
        Draft draft=draft(loan,root);UUID receipt=clean(draft);UUID source=UUID.fromString(field(submit(draft,List.of(receipt),key(),201),"$.submissionId"));
        review(source,reviewer(loan).session(),"VERIFIED",2,key(),200);
        var entries=jdbc.queryForList("SELECT id FROM loan_schedules WHERE schedule_version_id=? ORDER BY installment_number",UUID.class,schedule);
        return new AllocationFixture(loan,draft,source,entries.get(0),entries.get(1),receipt);
    }
    private Map<String,Object> allocation(AllocationFixture fixture) {
        return new HashMap<>(Map.of("expectedDraftVersion",3,"expectedPlanRevision",0,"lines",List.of(Map.of("installmentId",fixture.first(),"amount","0.10")),
                "unappliedAmount","0.20","advanceRequested",false,"bankSourceReference","PRIVATE-BANK-ALLOCATION-SOURCE","reason","Propose exact manual allocation"));
    }
    private MvcResult prepare(AllocationFixture fixture,MockHttpSession actor,Map<String,Object> command,String requestKey,int status) throws Exception {
        return send(post("/api/v1/repayment-submissions/"+fixture.submission()+"/allocation-plans").header("Idempotency-Key",requestKey),actor,command,status);
    }
    @Test void allocationPreviewAndRetainedPlanNeverPostOrChangeLoanOrPaymentVersions() throws Exception {
        var f=allocationFixture();var command=allocation(f);
        mvc.perform(get("/api/v1/repayment-submissions/"+f.submission()+"/allocation-installments?size=1").secure(true).session(root))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.items[0].id").value(f.first().toString()))
                .andExpect(jsonPath("$.items[0].scheduledTotal").value("0.20")).andExpect(jsonPath("$.items[0].outstandingAmount").doesNotExist());
        var preview=send(post("/api/v1/repayment-submissions/"+f.submission()+"/allocation-previews"),root,command,200);
        assertEquals("0.10",field(preview,"$.allocatedAmount"));assertEquals("0.20",field(preview,"$.unappliedAmount"));
        assertEquals("ORIGINAL_SCHEDULE_TOTALS_ONLY",field(preview,"$.balanceBasis"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_plans WHERE submission_id=?",Integer.class,f.submission()));
        UUID plan=UUID.fromString(field(prepare(f,root,command,key(),201),"$.planId"));
        mvc.perform(get("/api/v1/repayment-submissions/"+f.submission()+"/allocation-plans/"+plan).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.officialEffect").value("NONE")).andExpect(jsonPath("$.plan.status").value("PREPARED"))
                .andExpect(jsonPath("$.plan.receiptAmount").value("0.30")).andExpect(jsonPath("$.lines[0].amount").value("0.10"))
                .andExpect(jsonPath("$.lines[0].principal").doesNotExist());
        assertEquals(3,jdbc.queryForObject("SELECT version FROM repayment_drafts WHERE id=?",Integer.class,f.draft().id()));
        assertEquals("VERIFIED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,f.draft().id()));
        assertEquals(4,jdbc.queryForObject("SELECT version FROM shg_loans WHERE id=?",Integer.class,f.loan().id()));
        assertFalse(jdbc.queryForObject("SELECT safe_changes::text FROM audit_logs WHERE entity_id=? AND action='REPAYMENT_ALLOCATION_PREPARED'",String.class,f.submission()).contains("PRIVATE-BANK"));
    }
    @Test void allocationRevisionsRetainHistoryAndReplayRechecksScope() throws Exception {
        var f=allocationFixture();Actor allocator=actor(new Grant(f.loan().group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_ALLOCATE)));
        var command=allocation(f);String requestKey=key();var first=prepare(f,allocator.session(),command,requestKey,201);
        var revised=allocation(f);revised.put("expectedPlanRevision",1);revised.put("lines",List.of(Map.of("installmentId",f.first(),"amount","0.20")));revised.put("unappliedAmount","0.10");
        prepare(f,allocator.session(),revised,key(),201);prepare(f,allocator.session(),command,key(),409);
        assertEquals(body(first),body(prepare(f,allocator.session(),command,requestKey,201)));
        mvc.perform(get("/api/v1/repayment-submissions/"+f.submission()+"/allocation-plans?size=1").secure(true).session(allocator.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.items[0].revision").value(2));
        jdbc.update("UPDATE user_group_assignments SET valid_to=CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",allocator.id());
        prepare(f,allocator.session(),command,requestKey,404);
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_plans WHERE submission_id=?",Integer.class,f.submission()));
    }
    @Test void allocationCannotBorrowAnotherGroupsPermissionOrExposeForeignPlans() throws Exception {
        var f=allocationFixture();Loan hidden=loan();Actor mixed=actor(new Grant(f.loan().group(),Set.of(Permission.REPAYMENT_VIEW)),new Grant(hidden.group(),Set.of(Permission.REPAYMENT_ALLOCATE)));
        prepare(f,mixed.session(),allocation(f),key(),404);
        send(post("/api/v1/repayment-submissions/"+f.submission()+"/allocation-previews"),mixed.session(),allocation(f),404);
        Actor outsider=actor(new Grant(hidden.group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_ALLOCATE)));
        read("/api/v1/repayment-submissions/"+f.submission()+"/allocation-plans",outsider.session(),404);
        read("/api/v1/repayment-submissions/"+f.submission()+"/allocation-installments",outsider.session(),404);
        UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));
        Draft other=draft(hidden,root);UUID otherSource=UUID.fromString(field(submit(other,List.of(clean(other)),key(),201),"$.submissionId"));
        read("/api/v1/repayment-submissions/"+otherSource+"/allocation-plans/"+plan,root,404);
    }
    @Test void allocationRequiresExactTotalsDistinctPositiveLinesAndExplicitAdvanceIntent() throws Exception {
        var f=allocationFixture();var command=allocation(f);command.put("unappliedAmount","0.19");prepare(f,root,command,key(),409);
        command=allocation(f);command.put("lines",List.of(Map.of("installmentId",f.first(),"amount","0.21")));command.put("unappliedAmount","0.09");prepare(f,root,command,key(),409);
        command=allocation(f);command.put("lines",List.of(Map.of("installmentId",f.first(),"amount","0.10"),Map.of("installmentId",f.first(),"amount","0.10")));command.put("unappliedAmount","0.10");prepare(f,root,command,key(),400);
        command=allocation(f);command.put("lines",List.of(Map.of("installmentId",f.first(),"amount","0.00")));command.put("unappliedAmount","0.30");prepare(f,root,command,key(),400);
        command=allocation(f);command.put("unappliedAmount",0.20);prepare(f,root,command,key(),400);
        command=allocation(f);command.remove("expectedPlanRevision");prepare(f,root,command,key(),400);
        command=allocation(f);command.put("lines",List.of(Map.of("installmentId",f.future(),"amount","0.10")));prepare(f,root,command,key(),409);
        command.put("advanceRequested",true);prepare(f,root,command,key(),201);
    }
    @Test void anEntireReceiptCanBeProposedAsUnappliedWithoutInventingAnInstallmentPayment() throws Exception {
        var f=allocationFixture();var command=allocation(f);command.put("lines",List.of());command.put("unappliedAmount","0.30");
        UUID plan=UUID.fromString(field(prepare(f,root,command,key(),201),"$.planId"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_plan_lines WHERE plan_id=?",Integer.class,plan));
        assertEquals("VERIFIED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,f.draft().id()));
    }
    @Test void allocationRequiresVerifiedCurrentFactsAndAnApprovedLoan() throws Exception {
        var f=allocationFixture();var stale=allocation(f);stale.put("expectedDraftVersion",2);prepare(f,root,stale,key(),409);
        Draft pending=draft(f.loan(),root);UUID source=UUID.fromString(field(submit(pending,List.of(clean(pending)),key(),201),"$.submissionId"));
        var command=allocation(f);command.put("expectedDraftVersion",2);
        send(post("/api/v1/repayment-submissions/"+source+"/allocation-plans").header("Idempotency-Key",key()),root,command,409);
        Loan unapproved=loan();Draft draft=draft(unapproved,root);UUID unapprovedSource=UUID.fromString(field(submit(draft,List.of(clean(draft)),key(),201),"$.submissionId"));
        review(unapprovedSource,reviewer(unapproved).session(),"VERIFIED",2,key(),200);
        send(post("/api/v1/repayment-submissions/"+unapprovedSource+"/allocation-plans").header("Idempotency-Key",key()),root,allocation(f),409);
        var foreign=allocation(f);foreign.put("lines",List.of(Map.of("installmentId",UUID.randomUUID(),"amount","0.10")));prepare(f,root,foreign,key(),404);
    }
    @Test void receiptIntegrityIsRecheckedForAllocationPreparation() throws Exception {
        var f=allocationFixture();Files.writeString(FILES.resolve(f.receipt()+".blob"),"changed after verification");
        prepare(f,root,allocation(f),key(),409);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_plans WHERE submission_id=?",Integer.class,f.submission()));
    }
    @Test void allocationAuditFailureRollsBackPlanLinesAndReplayRecord() throws Exception {
        var f=allocationFixture();String requestKey=key();rejectAudit("REPAYMENT_ALLOCATION_PREPARED");
        try { prepare(f,root,allocation(f),requestKey,500); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_plans WHERE submission_id=?",Integer.class,f.submission()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM idempotency_records WHERE operation=? AND request_key=?",Integer.class,"PREPARE_ALLOCATION:"+f.submission(),requestKey));
        prepare(f,root,allocation(f),requestKey,201);
    }
    @Test void allocationRevisionRaceRejectsOneStalePreparer() throws Exception {
        var f=allocationFixture();String payload=json.writeValueAsString(allocation(f)),token=csrf(root);var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->raw("/api/v1/repayment-submissions/"+f.submission()+"/allocation-plans",key(),token,payload).getResponse().getStatus());
            var b=pool.submit(()->raw("/api/v1/repayment-submissions/"+f.submission()+"/allocation-plans",key(),token,payload).getResponse().getStatus());
            assertEquals(Set.of(201,409),Set.of(a.get(),b.get()));
        } finally { pool.shutdownNow(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_plans WHERE submission_id=?",Integer.class,f.submission()));
    }
    @Test void databaseRetainsPlansFreezesLineSelectionAndEnforcesExactReconciliation() throws Exception {
        var f=allocationFixture();UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE repayment_allocation_plans SET reason='overwrite' WHERE id=?",plan));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM repayment_allocation_plan_lines WHERE plan_id=?",plan));
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO repayment_allocation_plan_lines(plan_id,loan_id,schedule_version_id,installment_id,amount) SELECT id,loan_id,schedule_version_id,?,0.01 FROM repayment_allocation_plans WHERE id=?",f.future(),plan));
        assertThrows(DataAccessException.class,()->jdbc.update("""
                INSERT INTO repayment_allocation_plans(id,submission_id,loan_id,revision_id,verification_id,loan_approval_id,schedule_version_id,
                  allocation_setting_id,revision,receipt_amount,unapplied_amount,advance_requested,bank_source_reference,reason,prepared_by,prepared_at)
                SELECT ?,submission_id,loan_id,revision_id,verification_id,loan_approval_id,schedule_version_id,allocation_setting_id,revision+1,
                  receipt_amount,0,false,bank_source_reference,'Invalid empty plan',prepared_by,CURRENT_TIMESTAMP FROM repayment_allocation_plans WHERE id=?
                """,UUID.randomUUID(),plan));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_plans WHERE submission_id=?",Integer.class,f.submission()));
    }
    private void organizationApproval(UUID user) {
        UUID role=UUID.randomUUID(),assignment=UUID.randomUUID();
        jdbc.update("INSERT INTO roles(id,code,display_name) VALUES (?,?,'Synthetic final Admin')",role,"R_"+key());
        jdbc.update("INSERT INTO role_permissions(role_id,permission_code) VALUES (?,'REPAYMENT_APPROVE')",role);
        Timestamp from=Timestamp.from(Instant.now().minusSeconds(60));
        jdbc.update("INSERT INTO user_roles(id,user_id,role_id,valid_from,granted_by) VALUES (?,?,?,?,?)",assignment,user,role,from,rootId);
        jdbc.update("INSERT INTO user_organization_assignments(id,user_role_id,valid_from,granted_by) VALUES (?,?,?,?)",UUID.randomUUID(),assignment,from,rootId);
    }
    private Actor finalAdmin(Loan loan) throws Exception {
        Actor admin=actor(new Grant(loan.group(),Set.of(Permission.REPAYMENT_VIEW,Permission.LOAN_VIEW,Permission.REPAYMENT_REJECT)));
        organizationApproval(admin.id());return admin;
    }
    private Map<String,Object> finalCommand(UUID plan,String verdict,int revision) {
        var body=new HashMap<String,Object>();body.put("verdict",verdict);if(plan!=null) { body.put("planId",plan); }
        body.put("expectedDraftVersion",3);body.put("expectedPlanRevision",revision);body.put("bankAllocationConfirmed",true);
        body.put("advanceApproved",false);body.put("reason","Independent final Admin bank receipt review");return body;
    }
    private MvcResult finalDecision(AllocationFixture f,Actor admin,Map<String,Object> command,String requestKey,int status) throws Exception {
        return send(post("/api/v1/repayment-submissions/"+f.submission()+"/approval-decisions").header("Idempotency-Key",requestKey),admin.session(),command,status);
    }
    private AllocationFixture anotherVerified(AllocationFixture existing) throws Exception {
        Draft draft=draft(existing.loan(),root);UUID receipt=clean(draft);UUID source=UUID.fromString(field(submit(draft,List.of(receipt),key(),201),"$.submissionId"));
        review(source,reviewer(existing.loan()).session(),"VERIFIED",2,key(),200);
        return new AllocationFixture(existing.loan(),draft,source,existing.first(),existing.future(),receipt);
    }
    @Test void finalAdminApprovalPostsBalancedLedgerAndOnlyAppliedMoneyReducesScheduleDues() throws Exception {
        var f=allocationFixture();UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));Actor admin=finalAdmin(f.loan());
        var result=finalDecision(f,admin,finalCommand(plan,"APPROVED",1),key(),201);
        assertEquals("APPROVED",field(result,"$.status"));assertNotNull(field(result,"$.ledgerBatchId"));
        mvc.perform(get("/api/v1/repayment-submissions/"+f.submission()).secure(true).session(admin.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.currentDraftVersion").value(4));
        read("/api/v1/repayment-submissions?status=APPROVED",admin.session(),200);
        var ledger=read("/api/v1/repayment-submissions/"+f.submission()+"/ledger",admin.session(),200);
        assertEquals(3,((List<?>)JsonPath.read(body(ledger),"$.entries")).size());
        assertEquals("0.30",jdbc.queryForObject("SELECT sum(amount)::text FROM financial_ledger_entries WHERE batch_id=? AND side='DEBIT'",String.class,UUID.fromString(field(result,"$.ledgerBatchId"))));
        assertEquals("0.30",jdbc.queryForObject("SELECT sum(amount)::text FROM financial_ledger_entries WHERE batch_id=? AND side='CREDIT'",String.class,UUID.fromString(field(result,"$.ledgerBatchId"))));
        mvc.perform(get("/api/v1/loans/"+f.loan().id()+"/financial-summary").secure(true).session(admin.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduledTotal").value("0.70")).andExpect(jsonPath("$.postedReceiptTotal").value("0.30"))
                .andExpect(jsonPath("$.appliedTotal").value("0.10")).andExpect(jsonPath("$.unappliedTotal").value("0.20"))
                .andExpect(jsonPath("$.scheduledUnpaidTotal").value("0.60")).andExpect(jsonPath("$.bankReconciled").value(false))
                .andExpect(jsonPath("$.outstandingPrincipal").doesNotExist());
        mvc.perform(get("/api/v1/loans/"+f.loan().id()+"/financial-installments?size=1").secure(true).session(admin.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.items[0].unpaidAmount").value("0.10"))
                .andExpect(jsonPath("$.items[0].state").value("DUE"));
        mvc.perform(get("/api/v1/repayment-submissions/"+f.submission()+"/allocation-plans/"+plan).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.officialEffect").value("POSTED"));
        prepare(f,root,allocation(f),key(),409);
    }
    @Test void finalApprovalRequiresOrganizationAuthorityAndAnIndependentActor() throws Exception {
        var f=allocationFixture();UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));var command=finalCommand(plan,"APPROVED",1);
        Actor groupOnly=actor(new Grant(f.loan().group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_APPROVE)));
        finalDecision(f,groupOnly,command,key(),403);finalDecision(f,new Actor(rootId,root),command,key(),403);
        UUID verifier=jdbc.queryForObject("SELECT reviewed_by FROM payment_verifications WHERE submission_id=?",UUID.class,f.submission());organizationApproval(verifier);
        String login=jdbc.queryForObject("SELECT login_normalized FROM users WHERE id=?",String.class,verifier);
        finalDecision(f,new Actor(verifier,login(login,PASSWORD)),command,key(),403);
        Actor wrongGroup=finalAdmin(loan());finalDecision(f,wrongGroup,command,key(),404);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_approvals WHERE submission_id=?",Integer.class,f.submission()));
    }
    @Test void everyRetainedAllocationPreparerIsExcludedFromFinalReview() throws Exception {
        var f=allocationFixture();Actor admin=finalAdmin(f.loan());
        UUID role=jdbc.queryForObject("SELECT ur.role_id FROM user_roles ur JOIN role_permissions p ON p.role_id=ur.role_id WHERE ur.user_id=? AND p.permission_code='REPAYMENT_VIEW'",UUID.class,admin.id());
        jdbc.update("INSERT INTO role_permissions(role_id,permission_code) VALUES (?,'REPAYMENT_ALLOCATE')",role);
        prepare(f,admin.session(),allocation(f),key(),201);
        var revised=allocation(f);revised.put("expectedPlanRevision",1);UUID plan=UUID.fromString(field(prepare(f,root,revised,key(),201),"$.planId"));
        finalDecision(f,admin,finalCommand(plan,"APPROVED",2),key(),403);
    }
    @Test void finalApprovalReplayDoesNotDoublePostAndRechecksAuthority() throws Exception {
        var f=allocationFixture();UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));Actor admin=finalAdmin(f.loan());
        var command=finalCommand(plan,"APPROVED",1);String requestKey=key();var first=finalDecision(f,admin,command,requestKey,201);
        assertEquals(body(first),body(finalDecision(f,admin,command,requestKey,201)));
        command.put("reason","Changed payload");finalDecision(f,admin,command,requestKey,409);command.put("reason","Independent final Admin bank receipt review");
        jdbc.update("UPDATE user_organization_assignments SET valid_to=CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",admin.id());
        finalDecision(f,admin,command,requestKey,403);
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_batches b JOIN payment_approvals a ON a.id=b.approval_id WHERE a.submission_id=?",Integer.class,f.submission()));
    }
    @Test void finalApprovalRejectsOldPlanAndRequiresBankAndAdvanceConfirmation() throws Exception {
        var f=allocationFixture();Actor admin=finalAdmin(f.loan());
        UUID old=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));
        var future=allocation(f);future.put("expectedPlanRevision",1);future.put("advanceRequested",true);future.put("lines",List.of(Map.of("installmentId",f.future(),"amount","0.10")));
        UUID plan=UUID.fromString(field(prepare(f,root,future,key(),201),"$.planId"));
        finalDecision(f,admin,finalCommand(old,"APPROVED",1),key(),409);
        var command=finalCommand(plan,"APPROVED",2);finalDecision(f,admin,command,key(),409);command.put("advanceApproved",true);command.put("bankAllocationConfirmed",false);
        finalDecision(f,admin,command,key(),409);command.put("bankAllocationConfirmed",true);finalDecision(f,admin,command,key(),201);
    }
    @Test void finalReceiptIntegrityFailureCanBeReturnedWithoutPostingAndCorrected() throws Exception {
        var f=allocationFixture();UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));Actor admin=finalAdmin(f.loan());
        Files.writeString(FILES.resolve(f.receipt()+".blob"),"damaged after plan preparation");
        finalDecision(f,admin,finalCommand(plan,"APPROVED",1),key(),409);
        var result=finalDecision(f,admin,finalCommand(plan,"RETURNED_FOR_CORRECTION",1),key(),201);assertNull(JsonPath.read(body(result),"$.ledgerBatchId"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_allocations a JOIN payment_approvals p ON p.id=a.approval_id WHERE p.submission_id=?",Integer.class,f.submission()));
        read("/api/v1/repayment-submissions/"+f.submission()+"/ledger",admin.session(),404);
        var correction=revise(new Draft(f.draft().id(),f.draft().revision(),4));
        var revised=send(post("/api/v1/repayment-drafts/"+f.draft().id()+"/revisions").header("Idempotency-Key",key()),root,correction,201);
        Draft next=new Draft(f.draft().id(),UUID.fromString(field(revised,"$.revisionId")),5);
        UUID resubmitted=UUID.fromString(field(submit(next,List.of(clean(next)),key(),201),"$.submissionId"));
        review(resubmitted,reviewer(f.loan()).session(),"VERIFIED",6,key(),200);
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM payment_approvals WHERE submission_id=? AND verdict='RETURNED_FOR_CORRECTION'",Integer.class,f.submission()));
    }
    @Test void finalAdminCanRejectVerifiedClaimWithoutAnAllocationPlan() throws Exception {
        var f=allocationFixture();Actor admin=finalAdmin(f.loan());finalDecision(f,admin,finalCommand(null,"REJECTED",0),key(),201);
        assertEquals("REJECTED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,f.draft().id()));
        read("/api/v1/repayment-submissions/"+f.submission()+"/ledger",admin.session(),404);
        var correction=revise(new Draft(f.draft().id(),f.draft().revision(),4));
        send(post("/api/v1/repayment-drafts/"+f.draft().id()+"/revisions").header("Idempotency-Key",key()),root,correction,409);
    }
    @Test void finalAuditFailureRollsBackStatusApprovalAllocationsLedgerAndReplayRecord() throws Exception {
        var f=allocationFixture();UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));Actor admin=finalAdmin(f.loan());String requestKey=key();
        rejectAudit("PAYMENT_FINAL_APPROVED");
        try { finalDecision(f,admin,finalCommand(plan,"APPROVED",1),requestKey,500); } finally { restoreAudit(); }
        assertEquals("VERIFIED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,f.draft().id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_approvals WHERE submission_id=?",Integer.class,f.submission()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_batches WHERE loan_id=?",Integer.class,f.loan().id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_allocations WHERE loan_id=?",Integer.class,f.loan().id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM idempotency_records WHERE operation=? AND request_key=?",Integer.class,"FINAL_PAYMENT_DECISION:"+f.submission(),requestKey));
        finalDecision(f,admin,finalCommand(plan,"APPROVED",1),requestKey,201);
    }
    @Test void twoPaymentClaimsCannotOverallocateOneInstallment() throws Exception {
        var f=allocationFixture();var second=anotherVerified(f);Actor admin=finalAdmin(f.loan());
        var one=allocation(f);one.put("lines",List.of(Map.of("installmentId",f.first(),"amount","0.20")));one.put("unappliedAmount","0.10");
        var two=allocation(second);two.put("lines",List.of(Map.of("installmentId",second.first(),"amount","0.20")));two.put("unappliedAmount","0.10");
        UUID plan1=UUID.fromString(field(prepare(f,root,one,key(),201),"$.planId")),plan2=UUID.fromString(field(prepare(second,root,two,key(),201),"$.planId"));
        String token=csrf(admin.session()),data1=json.writeValueAsString(finalCommand(plan1,"APPROVED",1)),data2=json.writeValueAsString(finalCommand(plan2,"APPROVED",1));var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->rawFinal(f.submission(),admin.session(),token,data1));var b=pool.submit(()->rawFinal(second.submission(),admin.session(),token,data2));
            assertEquals(Set.of(201,409),Set.of(a.get(),b.get()));
        } finally { pool.shutdownNow(); }
        assertEquals("0.20",jdbc.queryForObject("SELECT sum(amount)::text FROM repayment_allocations WHERE installment_id=?",String.class,f.first()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_batches WHERE loan_id=?",Integer.class,f.loan().id()));
    }
    private int rawFinal(UUID submission,MockHttpSession session,String token,String data) throws Exception {
        return mvc.perform(post("/api/v1/repayment-submissions/"+submission+"/approval-decisions").secure(true).session(session).header("X-CSRF-TOKEN",token)
                .header("Idempotency-Key",key()).contentType("application/json").content(data)).andReturn().getResponse().getStatus();
    }
    @Test void entireUnappliedApprovalBalancesLedgerWithoutReducingDues() throws Exception {
        var f=allocationFixture();var command=allocation(f);command.put("lines",List.of());command.put("unappliedAmount","0.30");
        UUID plan=UUID.fromString(field(prepare(f,root,command,key(),201),"$.planId"));Actor admin=finalAdmin(f.loan());finalDecision(f,admin,finalCommand(plan,"APPROVED",1),key(),201);
        mvc.perform(get("/api/v1/loans/"+f.loan().id()+"/financial-summary").secure(true).session(admin.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.appliedTotal").value("0.00")).andExpect(jsonPath("$.unappliedTotal").value("0.30"))
                .andExpect(jsonPath("$.scheduledUnpaidTotal").value("0.70"));
    }
    @Test void postedHistoryCannotBeEditedDeletedOrExtendedAndReadsRemainScoped() throws Exception {
        var f=allocationFixture();UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));Actor admin=finalAdmin(f.loan());
        var result=finalDecision(f,admin,finalCommand(plan,"APPROVED",1),key(),201);UUID batch=UUID.fromString(field(result,"$.ledgerBatchId"));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE payment_approvals SET reason='edited' WHERE submission_id=?",f.submission()));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM repayment_allocations WHERE loan_id=?",f.loan().id()));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE financial_ledger_entries SET amount=0.01 WHERE batch_id=?",batch));
        assertThrows(DataAccessException.class,()->jdbc.update("INSERT INTO financial_ledger_entries(id,batch_id,loan_id,side,account,amount) VALUES (?,?,?,'CREDIT','UNAPPLIED_CONTROL',0.01)",UUID.randomUUID(),batch,f.loan().id()));
        Actor hidden=finalAdmin(loan());read("/api/v1/repayment-submissions/"+f.submission()+"/approval",hidden.session(),404);
        read("/api/v1/repayment-submissions/"+f.submission()+"/ledger",hidden.session(),404);read("/api/v1/loans/"+f.loan().id()+"/financial-summary",hidden.session(),404);
        Actor view=actor(new Grant(f.loan().group(),Set.of(Permission.REPAYMENT_VIEW)));read("/api/v1/loans/"+f.loan().id()+"/financial-summary",view.session(),404);
    }
    @Test void databaseRejectsApprovalWithoutMatchingPostingOrWithoutIndependentAdmin() throws Exception {
        var f=allocationFixture();UUID plan=UUID.fromString(field(prepare(f,root,allocation(f),key(),201),"$.planId"));Actor admin=finalAdmin(f.loan());
        String sql="""
                INSERT INTO payment_approvals(id,submission_id,loan_id,revision_id,verification_id,plan_id,verdict,draft_version,plan_revision,
                    bank_allocation_confirmed,advance_approved,decided_by,decided_at,reason)
                SELECT ?,submission_id,loan_id,revision_id,verification_id,id,'APPROVED',3,revision,true,false,?,CURRENT_TIMESTAMP,'Direct SQL incomplete posting'
                  FROM repayment_allocation_plans WHERE id=?
                """;
        assertThrows(DataAccessException.class,()->jdbc.update(sql,UUID.randomUUID(),rootId,plan));
        assertThrows(DataAccessException.class,()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->{
            jdbc.update(sql,UUID.randomUUID(),admin.id(),plan);
            jdbc.update("UPDATE repayment_drafts SET status='APPROVED',version=version+1 WHERE id=?",f.draft().id());
        }));
        assertEquals("VERIFIED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,f.draft().id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_approvals WHERE submission_id=?",Integer.class,f.submission()));
    }
    record PostedFixture(AllocationFixture source,UUID plan,UUID batch,Actor admin) { }
    private Actor reversalAdmin(Loan loan) throws Exception {
        Actor admin=finalAdmin(loan);addReversalPermission(admin.id());return admin;
    }
    private void addReversalPermission(UUID user) {
        UUID role=jdbc.queryForObject("SELECT ur.role_id FROM user_roles ur JOIN role_permissions p ON p.role_id=ur.role_id WHERE ur.user_id=? AND p.permission_code='REPAYMENT_APPROVE'",UUID.class,user);
        jdbc.update("INSERT INTO role_permissions(role_id,permission_code) VALUES (?,'REPAYMENT_REVERSE')",role);
    }
    private PostedFixture postedFixture(boolean unapplied) throws Exception {
        var f=allocationFixture();var body=allocation(f);if(unapplied) { body.put("lines",List.of());body.put("unappliedAmount","0.30"); }
        UUID plan=UUID.fromString(field(prepare(f,root,body,key(),201),"$.planId"));Actor admin=reversalAdmin(f.loan());
        UUID batch=UUID.fromString(field(finalDecision(f,admin,finalCommand(plan,"APPROVED",1),key(),201),"$.ledgerBatchId"));return new PostedFixture(f,plan,batch,admin);
    }
    private String reversalPath(PostedFixture p) { return "/api/v1/repayment-submissions/"+p.source().submission()+"/reversal-requests"; }
    private Map<String,Object> reversalBody(PostedFixture p,int revision) { return Map.of("originalBatchId",p.batch(),"expectedRequestRevision",revision,"bankEvidenceReference","PRIVATE-BANK-REVERSAL-REFERENCE","reason","Bank correction supported by retained evidence"); }
    private MvcResult requestReversal(PostedFixture p,MockHttpSession actor,int revision,String requestKey,int status) throws Exception {
        return send(post(reversalPath(p)).header("Idempotency-Key",requestKey),actor,reversalBody(p,revision),status);
    }
    private UUID requestReversal(PostedFixture p) throws Exception { return UUID.fromString(field(requestReversal(p,root,0,key(),201),"$.requestId")); }
    private UUID reversalUpload(PostedFixture p,UUID request,int revision,MockHttpSession actor,byte[] bytes,String requestKey,int status) throws Exception {
        var result=mvc.perform(multipart(reversalPath(p)+"/"+request+"/evidence").file(new MockMultipartFile("file","bank-correction.png","image/png",bytes))
                .param("expectedRequestRevision",Integer.toString(revision)).param("reason","Supporting bank correction document").secure(true).session(actor)
                .header("Idempotency-Key",requestKey).header("X-CSRF-TOKEN",csrf(actor))).andExpect(status().is(status)).andReturn();
        return status==202?UUID.fromString(field(result,"$.id")):null;
    }
    private UUID cleanReversal(PostedFixture p,UUID request,int revision) throws Exception {
        UUID id=reversalUpload(p,request,revision,root,png(),key(),202);
        send(post(reversalPath(p)+"/"+request+"/evidence/"+id+"/security-scan"),root,Map.of(),200);return id;
    }
    private Map<String,Object> reversalDecision(String verdict,int revision,List<UUID> ids) {
        return new HashMap<>(Map.of("verdict",verdict,"expectedRequestRevision",revision,"evidenceIds",ids,"bankReversalConfirmed",verdict.equals("APPROVED"),"reason","Independent Admin checked bank correction and evidence"));
    }
    private MvcResult decideReversal(PostedFixture p,UUID request,Actor admin,Map<String,Object> body,String requestKey,int status) throws Exception {
        return send(post(reversalPath(p)+"/"+request+"/decisions").header("Idempotency-Key",requestKey),admin.session(),body,status);
    }
    @Test void approvedReversalCompensatesAllEntriesAndRestoresNetDuesWithoutEditingOriginals() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p),proof=cleanReversal(p,request,1);
        assertEquals("0.10",jdbc.queryForObject("SELECT sum(amount)::text FROM effective_repayment_allocations WHERE loan_id=?",String.class,p.source().loan().id()));
        var result=decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),key(),201);
        UUID counter=UUID.fromString(field(result,"$.reversalBatchId"));
        assertEquals("APPROVED",jdbc.queryForObject("SELECT status FROM repayment_drafts WHERE id=?",String.class,p.source().draft().id()));
        assertEquals(4,jdbc.queryForObject("SELECT version FROM repayment_drafts WHERE id=?",Integer.class,p.source().draft().id()));
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries WHERE batch_id=?",Integer.class,p.batch()));
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_reversal_entries WHERE reversal_id=?",Integer.class,counter));
        assertEquals("0.30",jdbc.queryForObject("SELECT sum(amount)::text FROM financial_ledger_reversal_entries WHERE reversal_id=? AND side='DEBIT'",String.class,counter));
        assertEquals("0.30",jdbc.queryForObject("SELECT sum(amount)::text FROM financial_ledger_reversal_entries WHERE reversal_id=? AND side='CREDIT'",String.class,counter));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM repayment_allocations WHERE loan_id=?",Integer.class,p.source().loan().id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM effective_repayment_allocations WHERE loan_id=?",Integer.class,p.source().loan().id()));
        mvc.perform(get("/api/v1/repayment-submissions/"+p.source().submission()).secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REVERSED"));
        mvc.perform(get("/api/v1/repayment-submissions?status=REVERSED").secure(true).session(p.admin().session())).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/repayment-submissions/"+p.source().submission()+"/ledger").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.financialEffect").value("REVERSED")).andExpect(jsonPath("$.reversalBatchId").value(counter.toString()));
        mvc.perform(get("/api/v1/repayment-submissions/"+p.source().submission()+"/allocation-plans/"+p.plan()).secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.officialEffect").value("REVERSED"));
        mvc.perform(get("/api/v1/loans/"+p.source().loan().id()+"/financial-summary").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.postedReceiptTotal").value("0.30")).andExpect(jsonPath("$.reversedReceiptTotal").value("0.30"))
                .andExpect(jsonPath("$.netReceiptTotal").value("0.00")).andExpect(jsonPath("$.appliedTotal").value("0.00"))
                .andExpect(jsonPath("$.unappliedTotal").value("0.00")).andExpect(jsonPath("$.scheduledUnpaidTotal").value("0.70"));
        mvc.perform(get("/api/v1/loans/"+p.source().loan().id()+"/financial-installments?size=1").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unpaidAmount").value("0.20")).andExpect(jsonPath("$.items[0].state").value("DUE"));
        read(reversalPath(p)+"/"+request+"/ledger",root,200);
        assertFalse(jdbc.queryForObject("SELECT safe_changes::text FROM audit_logs WHERE entity_id=? AND action='PAYMENT_REVERSAL_REQUESTED'",String.class,p.source().submission()).contains("PRIVATE-BANK"));
    }
    @Test void reversalNeedsDifferentAdminAndBothOrganizationCapabilities() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p),proof=cleanReversal(p,request,1);var command=reversalDecision("APPROVED",1,List.of(proof));
        decideReversal(p,request,new Actor(rootId,root),command,key(),403);
        decideReversal(p,request,finalAdmin(p.source().loan()),command,key(),403);
        Actor groupOnly=actor(new Grant(p.source().loan().group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_APPROVE,Permission.REPAYMENT_REVERSE)));
        organizationApproval(groupOnly.id());requestReversal(p,groupOnly.session(),0,key(),403);
        decideReversal(p,request,groupOnly,command,key(),403);
        reversalUpload(p,request,1,p.admin().session(),png(),key(),403);
        decideReversal(p,request,p.admin(),command,key(),201);
    }
    @Test void reversalRequiresCleanPinnedSupportAndExplicitBankConfirmation() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p);
        decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of()),key(),400);
        UUID id=reversalUpload(p,request,1,root,png(),key(),202);
        read(reversalPath(p)+"/"+request+"/evidence/"+id+"/content",root,409);
        decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(id)),key(),409);
        send(post(reversalPath(p)+"/"+request+"/evidence/"+id+"/security-scan"),root,Map.of(),200);
        mvc.perform(get(reversalPath(p)+"/"+request+"/evidence/"+id+"/content").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options","nosniff")).andExpect(header().string("Cache-Control","no-store"));
        var command=reversalDecision("APPROVED",1,List.of(id));command.put("bankReversalConfirmed",false);decideReversal(p,request,p.admin(),command,key(),409);
        command.put("bankReversalConfirmed",true);decideReversal(p,request,p.admin(),command,key(),201);
    }
    @Test void rejectedOrTamperedReversalEvidenceCannotRestoreBalances() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p);
        UUID rejected=reversalUpload(p,request,1,root,marked("MALWARE_TEST_MARKER"),key(),202);
        var scan=send(post(reversalPath(p)+"/"+request+"/evidence/"+rejected+"/security-scan"),root,Map.of(),200);assertEquals("REJECTED",field(scan,"$.status"));
        decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(rejected)),key(),409);
        UUID clean=cleanReversal(p,request,1);Files.writeString(FILES.resolve(clean+".blob"),"tampered supporting document");
        decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(clean)),key(),409);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_reversals WHERE original_batch_id=?",Integer.class,p.batch()));
        assertEquals("0.10",jdbc.queryForObject("SELECT sum(amount)::text FROM effective_repayment_allocations WHERE loan_id=?",String.class,p.source().loan().id()));
    }
    @Test void rejectedReversalLeavesPostingAndAllowsANewRetainedRequest() throws Exception {
        var p=postedFixture(false);UUID first=requestReversal(p);
        decideReversal(p,first,p.admin(),reversalDecision("REJECTED",1,List.of()),key(),201);
        read(reversalPath(p)+"/"+first+"/ledger",root,404);reversalUpload(p,first,1,root,png(),key(),409);
        requestReversal(p,root,0,key(),409);
        UUID next=UUID.fromString(field(requestReversal(p,root,1,key(),201),"$.requestId"));UUID proof=cleanReversal(p,next,2);
        decideReversal(p,next,p.admin(),reversalDecision("APPROVED",2,List.of(proof)),key(),201);
        mvc.perform(get(reversalPath(p)+"?size=1").secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.items[0].revision").value(2));
        mvc.perform(get(reversalPath(p)+"/"+first).secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
    }
    @Test void reversalIsIdempotentButReplayRechecksCurrentAuthority() throws Exception {
        var p=postedFixture(false);String requestKey=key();var requested=requestReversal(p,root,0,requestKey,201);
        assertEquals(body(requested),body(requestReversal(p,root,0,requestKey,201)));UUID request=UUID.fromString(field(requested,"$.requestId"));
        UUID proof=cleanReversal(p,request,1);String decisionKey=key();var command=reversalDecision("APPROVED",1,List.of(proof));
        var decided=decideReversal(p,request,p.admin(),command,decisionKey,201);assertEquals(body(decided),body(decideReversal(p,request,p.admin(),command,decisionKey,201)));
        requestReversal(p,root,1,key(),409);
        command.put("reason","Different payload");decideReversal(p,request,p.admin(),command,decisionKey,409);command.put("reason","Independent Admin checked bank correction and evidence");
        jdbc.update("UPDATE user_organization_assignments SET valid_to=CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",p.admin().id());
        decideReversal(p,request,p.admin(),command,decisionKey,403);
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_reversals WHERE original_batch_id=?",Integer.class,p.batch()));
    }
    @Test void reversalRequestsAndSupportingEvidenceStayWithinTheirSourceScope() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p),proof=cleanReversal(p,request,1);Actor outsider=reversalAdmin(loan());
        requestReversal(p,outsider.session(),0,key(),404);read(reversalPath(p),outsider.session(),404);read(reversalPath(p)+"/"+request,outsider.session(),404);
        read(reversalPath(p)+"/"+request+"/evidence",outsider.session(),404);read(reversalPath(p)+"/"+request+"/evidence/"+proof+"/content",outsider.session(),404);
        decideReversal(p,request,outsider,reversalDecision("APPROVED",1,List.of(proof)),key(),404);
        var other=postedFixture(false);UUID otherRequest=requestReversal(other),otherProof=cleanReversal(other,otherRequest,1);
        read(reversalPath(other)+"/"+request,root,404);
        decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(otherProof)),key(),404);
    }
    @Test void reversalRequestRaceCreatesOnlyOnePendingRequest() throws Exception {
        var p=postedFixture(false);String payload=json.writeValueAsString(reversalBody(p,0)),token=csrf(root);var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->raw(reversalPath(p),key(),token,payload).getResponse().getStatus());var b=pool.submit(()->raw(reversalPath(p),key(),token,payload).getResponse().getStatus());
            assertEquals(Set.of(201,409),Set.of(a.get(),b.get()));
        } finally { pool.shutdownNow(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM payment_reversal_requests WHERE original_batch_id=?",Integer.class,p.batch()));
    }
    @Test void reversalApprovalRacePostsOnlyOneCompensation() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p),proof=cleanReversal(p,request,1);Actor second=reversalAdmin(p.source().loan());
        String payload=json.writeValueAsString(reversalDecision("APPROVED",1,List.of(proof))),token1=csrf(p.admin().session()),token2=csrf(second.session());var pool=Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->rawReversalDecision(p,request,p.admin().session(),token1,payload));var b=pool.submit(()->rawReversalDecision(p,request,second.session(),token2,payload));
            assertEquals(Set.of(201,409),Set.of(a.get(),b.get()));
        } finally { pool.shutdownNow(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_reversals WHERE original_batch_id=?",Integer.class,p.batch()));
    }
    private int rawReversalDecision(PostedFixture p,UUID request,MockHttpSession actor,String token,String payload) throws Exception {
        return mvc.perform(post(reversalPath(p)+"/"+request+"/decisions").secure(true).session(actor).header("X-CSRF-TOKEN",token)
                .header("Idempotency-Key",key()).contentType("application/json").content(payload)).andReturn().getResponse().getStatus();
    }
    @Test void reversalRestoresAvailableScheduleAmountForANewApprovedClaim() throws Exception {
        var p=postedFixture(false);var next=anotherVerified(p.source());var body=allocation(next);body.put("lines",List.of(Map.of("installmentId",next.first(),"amount","0.20")));body.put("unappliedAmount","0.10");
        UUID plan=UUID.fromString(field(prepare(next,root,body,key(),201),"$.planId"));finalDecision(next,p.admin(),finalCommand(plan,"APPROVED",1),key(),409);
        UUID request=requestReversal(p),proof=cleanReversal(p,request,1);decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),key(),201);
        finalDecision(next,p.admin(),finalCommand(plan,"APPROVED",1),key(),201);
        mvc.perform(get("/api/v1/loans/"+p.source().loan().id()+"/financial-summary").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.postedReceiptTotal").value("0.60")).andExpect(jsonPath("$.reversedReceiptTotal").value("0.30"))
                .andExpect(jsonPath("$.netReceiptTotal").value("0.30")).andExpect(jsonPath("$.appliedTotal").value("0.20"))
                .andExpect(jsonPath("$.unappliedTotal").value("0.10")).andExpect(jsonPath("$.scheduledUnpaidTotal").value("0.50"));
    }
    @Test void reversalOfEntirelyUnappliedReceiptDoesNotInventAllocationCompensation() throws Exception {
        var p=postedFixture(true);UUID request=requestReversal(p),proof=cleanReversal(p,request,1);
        var result=decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),key(),201);UUID counter=UUID.fromString(field(result,"$.reversalBatchId"));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_reversal_entries WHERE reversal_id=?",Integer.class,counter));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_reversals WHERE reversal_id=?",Integer.class,counter));
        mvc.perform(get("/api/v1/loans/"+p.source().loan().id()+"/financial-summary").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.unappliedTotal").value("0.00")).andExpect(jsonPath("$.scheduledUnpaidTotal").value("0.70"));
    }
    @Test void closedLoanBlocksReversalPostingButStillAllowsIndependentRejection() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p),proof=cleanReversal(p,request,1);
        legacyClosedFixture(p.source().loan().id(),true);
        requestReversal(p,root,1,key(),409);decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),key(),409);
        decideReversal(p,request,p.admin(),reversalDecision("REJECTED",1,List.of()),key(),201);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_reversals WHERE original_batch_id=?",Integer.class,p.batch()));
    }
    @Test void reversalSupportingUploadRollsBackMetadataAndBlobWhenAuditFails() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p);long before=fileCount();rejectAudit("REVERSAL_EVIDENCE_UPLOADED");
        try { reversalUpload(p,request,1,root,png(),key(),500); } finally { restoreAudit(); }
        assertEquals(before,fileCount());assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_reversal_evidence WHERE request_id=?",Integer.class,request));
    }
    @Test void reversalScanReauthorizesAfterNetworkIo() throws Exception {
        var p=postedFixture(false);Actor owner=reversalAdmin(p.source().loan());UUID request=UUID.fromString(field(requestReversal(p,owner.session(),0,key(),201),"$.requestId"));
        UUID id=reversalUpload(p,request,1,owner.session(),png(),key(),202);
        SCAN_HOOK.set(()->jdbc.update("UPDATE user_organization_assignments SET valid_to=CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",owner.id()));
        try { send(post(reversalPath(p)+"/"+request+"/evidence/"+id+"/security-scan"),owner.session(),Map.of(),403); } finally { SCAN_HOOK.set(null); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_reversal_evidence_scans WHERE evidence_id=?",Integer.class,id));
    }
    @Test void reversalAuditFailureRollsBackDecisionCounterEntriesAndNetBalance() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p),proof=cleanReversal(p,request,1);String requestKey=key();rejectAudit("PAYMENT_REVERSAL_APPROVED");
        try { decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),requestKey,500); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM payment_reversal_decisions WHERE request_id=?",Integer.class,request));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_reversals WHERE original_batch_id=?",Integer.class,p.batch()));
        assertEquals("0.10",jdbc.queryForObject("SELECT sum(amount)::text FROM effective_repayment_allocations WHERE loan_id=?",String.class,p.source().loan().id()));
        decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),requestKey,201);
    }
    @Test void reversalSnapshotsAreImmutableAndIncompleteCompensationCannotCommit() throws Exception {
        var p=postedFixture(false);UUID request=requestReversal(p),proof=cleanReversal(p,request,1);
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE payment_reversal_requests SET reason='overwrite' WHERE id=?",request));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM payment_reversal_evidence WHERE id=?",proof));
        assertThrows(DataAccessException.class,()->new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status->{
            UUID decision=UUID.randomUUID(),counter=UUID.randomUUID();
            jdbc.update("INSERT INTO payment_reversal_decisions(id,request_id,verdict,bank_reversal_confirmed,reason,decided_by,decided_at) VALUES (?,?,'APPROVED',true,'Incomplete direct SQL compensation',?,CURRENT_TIMESTAMP)",decision,request,p.admin().id());
            jdbc.update("INSERT INTO payment_reversal_decision_evidence(decision_id,request_id,evidence_id,sha256) SELECT ?,?,id,sha256 FROM payment_reversal_evidence WHERE id=?",decision,request,proof);
            jdbc.update("INSERT INTO financial_ledger_reversals(id,decision_id,request_id,original_batch_id,loan_id,amount,posted_by,posted_at) SELECT ?,id,request_id,?,?,0.30,decided_by,decided_at FROM payment_reversal_decisions WHERE id=?",counter,p.batch(),p.source().loan().id(),decision);
        }));
        var result=decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),key(),201);UUID counter=UUID.fromString(field(result,"$.reversalBatchId"));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE financial_ledger_reversal_entries SET amount=0.01 WHERE reversal_id=?",counter));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM repayment_allocation_reversals WHERE reversal_id=?",counter));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE payment_reversal_decisions SET reason='edited' WHERE request_id=?",request));
        reversalUpload(p,request,1,root,png(),key(),409);
    }
    private Actor reconciliationAdmin(Loan loan) throws Exception {
        Actor admin=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW,Permission.RECONCILIATION_VIEW)));organizationReconciliation(admin.id());return admin;
    }
    private void organizationReconciliation(UUID user) {
        UUID role=UUID.randomUUID(),assignment=UUID.randomUUID();Timestamp from=Timestamp.from(Instant.now().minusSeconds(60));
        jdbc.update("INSERT INTO roles(id,code,display_name) VALUES (?,?,'Bank matching Admin')",role,"R_"+key());
        jdbc.update("INSERT INTO role_permissions(role_id,permission_code) VALUES (?,'RECONCILIATION_MANAGE')",role);
        jdbc.update("INSERT INTO user_roles(id,user_id,role_id,valid_from,granted_by) VALUES (?,?,?,?,?)",assignment,user,role,from,rootId);
        jdbc.update("INSERT INTO user_organization_assignments(id,user_role_id,valid_from,granted_by) VALUES (?,?,?,?)",UUID.randomUUID(),assignment,from,rootId);
    }
    private String bankRow(String id,LocalDate booking,LocalDate value,String kind,String amount,String reference) { return id+","+booking+","+value+","+kind+","+amount+",INR,"+reference+"\n"; }
    private String bankCsv(String... rows) { return org.shg.reconciliation.domain.BankStatementCsv.HEADER+"\n"+String.join("",rows); }
    private String paymentCsv(String id) { return bankCsv(bankRow(id,today,today,"PAYMENT","0.30","SECRET-BANK-REFERENCE")); }
    private String bankPath(Loan loan) { return "/api/v1/loans/"+loan.id(); }
    private MvcResult bankImport(Loan loan,MockHttpSession actor,String data,int revision,String requestKey,boolean preview,LocalDate from,LocalDate to,boolean identity,int status) throws Exception {
        return mvc.perform(multipart(bankPath(loan)+(preview?"/bank-statement-previews":"/bank-statements")).file(new MockMultipartFile("file","loan-payments.csv","text/csv",data.getBytes(StandardCharsets.UTF_8)))
                .param("periodFrom",from.toString()).param("periodTo",to.toString()).param("expectedImportRevision",Integer.toString(revision))
                .param("statementReference","PRIVATE-STATEMENT-REFERENCE").param("bankIdentityConfirmed",Boolean.toString(identity)).param("reason","Stage normalized bank payment facts")
                .secure(true).session(actor).header("X-CSRF-TOKEN",csrf(actor)).header("Idempotency-Key",requestKey)).andExpect(status().is(status)).andReturn();
    }
    private MvcResult bankImport(Loan loan,String data,int revision,int status) throws Exception { return bankImport(loan,root,data,revision,key(),false,today,today,true,status); }
    private UUID bankTransaction(Loan loan,String external) { return jdbc.queryForObject("SELECT id FROM bank_statement_transactions WHERE loan_id=? AND external_transaction_id=?",UUID.class,loan.id(),external); }
    private Map<String,Object> bankMatchBody(UUID event,int revision) { return new HashMap<>(Map.of("eventId",event,"expectedMatchRevision",revision,"bankEvidenceConfirmed",true,"reason","Checked the independent bank transaction source")); }
    private MvcResult bankMatch(Loan loan,UUID transaction,Actor actor,Map<String,Object> body,String requestKey,int status) throws Exception {
        return send(post(bankPath(loan)+"/bank-transactions/"+transaction+"/matches").header("Idempotency-Key",requestKey),actor.session(),body,status);
    }
    private MvcResult bankUnlink(Loan loan,UUID transaction,UUID match,MockHttpSession actor,int revision,String requestKey,int status) throws Exception {
        return send(post(bankPath(loan)+"/bank-transactions/"+transaction+"/matches/"+match+"/unlinks").header("Idempotency-Key",requestKey),actor,Map.of("expectedMatchRevision",revision,"reason","Withdraw an incorrect non-posting match"),status);
    }
    @Test void bankPreviewAndImportRetainSourceWithoutPostingMoneyOrCertifyingBalance() throws Exception {
        var f=allocationFixture();String source=paymentCsv("BANK-1");
        var preview=bankImport(f.loan(),root,source,0,key(),true,today,today,true,200);assertEquals(Boolean.TRUE,JsonPath.read(body(preview),"$.canImport"));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM bank_statement_imports WHERE loan_id=?",Integer.class,f.loan().id()));
        UUID id=UUID.fromString(field(bankImport(f.loan(),source,0,201),"$.importId"));
        mvc.perform(get(bankPath(f.loan())+"/bank-statements/"+id).secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.schemaVersion").value("LOAN_PAYMENTS_CSV_V1"))
                .andExpect(jsonPath("$.sourceBytes").doesNotExist());
        assertArrayEquals(source.getBytes(StandardCharsets.UTF_8),jdbc.queryForObject("SELECT source_bytes FROM bank_statement_imports WHERE id=?",byte[].class,id));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_batches WHERE loan_id=?",Integer.class,f.loan().id()));
        assertEquals(3,jdbc.queryForObject("SELECT version FROM repayment_drafts WHERE id=?",Integer.class,f.draft().id()));
        mvc.perform(get(bankPath(f.loan())+"/reconciliation-summary?from="+today+"&to="+today).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.unmatchedBankTransactions").value(1)).andExpect(jsonPath("$.internalEvents").value(0)).andExpect(jsonPath("$.bankBalanceCertified").value(false));
        assertFalse(jdbc.queryForObject("SELECT safe_changes::text FROM audit_logs WHERE entity_id=? AND action='BANK_STATEMENT_IMPORTED'",String.class,f.loan().id()).contains("PRIVATE-STATEMENT"));
    }
    @Test void bankOverlapImportsReuseExactCanonicalFactsAndOriginalProvenance() throws Exception {
        var p=postedFixture(false);UUID first=UUID.fromString(field(bankImport(p.source().loan(),paymentCsv("BANK-1"),0,201),"$.importId"));
        String overlap=bankCsv(bankRow("BANK-1",today,today,"PAYMENT","0.30","SECRET-BANK-REFERENCE"),bankRow("BANK-2",today,today,"PAYMENT","0.50","OTHER"));
        Actor admin=reconciliationAdmin(p.source().loan());
        var second=bankImport(p.source().loan(),admin.session(),overlap,1,key(),false,today,today,true,201);
        assertEquals(1,((Number)JsonPath.read(body(second),"$.duplicateTransactions")).intValue());assertEquals(1,((Number)JsonPath.read(body(second),"$.newTransactions")).intValue());
        UUID transaction=bankTransaction(p.source().loan(),"BANK-1");assertEquals(first,jdbc.queryForObject("SELECT original_import_id FROM bank_statement_transactions WHERE id=?",UUID.class,transaction));
        bankMatch(p.source().loan(),transaction,new Actor(rootId,root),bankMatchBody(p.batch(),0),key(),403);
        bankMatch(p.source().loan(),transaction,admin,bankMatchBody(p.batch(),0),key(),201);
        mvc.perform(get(bankPath(p.source().loan())+"/bank-statements/"+field(second,"$.importId")+"/rows?size=1").secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].rowNumber").value(1)).andExpect(jsonPath("$.items[0].transaction.id").value(transaction.toString()));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM bank_statement_transactions WHERE loan_id=?",Integer.class,p.source().loan().id()));
    }
    @Test void duplicateBankFileAndChangedTransactionIdentityNeverOverwriteFacts() throws Exception {
        var f=allocationFixture();String source=paymentCsv("BANK-1"),requestKey=key();
        var first=bankImport(f.loan(),root,source,0,requestKey,false,today,today,true,201);
        assertEquals(body(first),body(bankImport(f.loan(),root,source,0,requestKey,false,today,today,true,201)));
        bankImport(f.loan(),source,1,409);
        var preview=bankImport(f.loan(),root,source.replace("0.30","0.31"),1,key(),true,today,today,true,200);
        assertEquals(Boolean.FALSE,JsonPath.read(body(preview),"$.canImport"));assertEquals("BANK_TRANSACTION_ID_CONFLICT",field(preview,"$.conflicts[0].code"));
        bankImport(f.loan(),source.replace("0.30","0.31"),1,409);
        bankImport(f.loan(),root,source.replace("0.30","0.31"),0,requestKey,false,today,today,true,409);
        assertEquals("0.30",jdbc.queryForObject("SELECT amount::text FROM bank_statement_transactions WHERE loan_id=?",String.class,f.loan().id()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM bank_statement_imports WHERE loan_id=?",Integer.class,f.loan().id()));
    }
    @Test void bankCandidatesAreHintsAndIndependentMatchChangesNoFinancialRows() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();bankImport(loan,paymentCsv("BANK-1"),0,201);UUID transaction=bankTransaction(loan,"BANK-1");Actor admin=reconciliationAdmin(loan);
        mvc.perform(get(bankPath(loan)+"/bank-transactions/"+transaction+"/candidates").secure(true).session(admin.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].referenceMatches").value(true)).andExpect(jsonPath("$.items[0].valueDateMatches").value(true));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM bank_reconciliation_matches WHERE loan_id=?",Integer.class,loan.id()));
        bankMatch(loan,transaction,admin,bankMatchBody(p.batch(),0),key(),201);
        mvc.perform(get(bankPath(loan)+"/reconciliation-summary?from="+today+"&to="+today).secure(true).session(admin.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAYMENTS_MATCHED_ONLY")).andExpect(jsonPath("$.unmatchedBankTransactions").value(0)).andExpect(jsonPath("$.unmatchedInternalEvents").value(0))
                .andExpect(jsonPath("$.periodMovementDifference").value("0.00")).andExpect(jsonPath("$.bankBalanceCertified").value(false));
        mvc.perform(get(bankPath(loan)+"/financial-summary").secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.bankReconciled").value(false))
                .andExpect(jsonPath("$.appliedTotal").value("0.10")).andExpect(jsonPath("$.unappliedTotal").value("0.20"));
        assertEquals(4,jdbc.queryForObject("SELECT version FROM repayment_drafts WHERE id=?",Integer.class,p.source().draft().id()));
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM financial_ledger_entries WHERE batch_id=?",Integer.class,p.batch()));
    }
    @Test void bankMatchingRequiresOrganizationManagementAndDoesNotBorrowOtherGroupsView() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();bankImport(loan,paymentCsv("BANK-1"),0,201);UUID transaction=bankTransaction(loan,"BANK-1");
        Actor groupOnly=actor(new Grant(loan.group(),Set.of(Permission.RECONCILIATION_MANAGE,Permission.RECONCILIATION_VIEW,Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)));
        bankImport(loan,groupOnly.session(),paymentCsv("NEW"),1,key(),false,today,today,true,403);bankMatch(loan,transaction,groupOnly,bankMatchBody(p.batch(),0),key(),403);
        Loan other=loan();Actor mixed=actor(new Grant(loan.group(),Set.of(Permission.LOAN_VIEW,Permission.REPAYMENT_VIEW)),new Grant(other.group(),Set.of(Permission.RECONCILIATION_VIEW)));organizationReconciliation(mixed.id());
        read(bankPath(loan)+"/bank-transactions",mixed.session(),404);read(bankPath(loan)+"/bank-statements",mixed.session(),404);
        Actor foreign=reconciliationAdmin(other);read(bankPath(loan)+"/reconciliation-summary?from="+today+"&to="+today,foreign.session(),404);
        bankMatch(loan,transaction,foreign,bankMatchBody(p.batch(),0),key(),404);
        read(bankPath(other)+"/bank-transactions/"+transaction+"/candidates",root,404);
    }
    @Test void bankMatchingNeverAdjustsAnAmountOrIgnoresConfirmation() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();bankImport(loan,paymentCsv("BANK-1").replace("0.30","0.31"),0,201);UUID transaction=bankTransaction(loan,"BANK-1");Actor admin=reconciliationAdmin(loan);
        var command=bankMatchBody(p.batch(),0);command.put("bankEvidenceConfirmed",false);bankMatch(loan,transaction,admin,command,key(),409);
        command.put("bankEvidenceConfirmed",true);bankMatch(loan,transaction,admin,command,key(),409);
        bankMatch(loan,transaction,admin,bankMatchBody(UUID.randomUUID(),0),key(),404);
        mvc.perform(get(bankPath(loan)+"/bank-transactions/"+transaction+"/candidates").secure(true).session(root)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM bank_reconciliation_matches WHERE loan_id=?",Integer.class,loan.id()));
    }
    @Test void bankMatchCanBeUnlinkedAndRelinkedWithoutErasingHistory() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();bankImport(loan,paymentCsv("BANK-1"),0,201);UUID transaction=bankTransaction(loan,"BANK-1");Actor admin=reconciliationAdmin(loan);
        UUID match=UUID.fromString(field(bankMatch(loan,transaction,admin,bankMatchBody(p.batch(),0),key(),201),"$.matchId"));
        bankUnlink(loan,transaction,match,root,2,key(),409);String unlinkKey=key();var unlink=bankUnlink(loan,transaction,match,root,1,unlinkKey,201);
        assertEquals(body(unlink),body(bankUnlink(loan,transaction,match,root,1,unlinkKey,201)));bankUnlink(loan,transaction,match,root,1,key(),409);
        bankMatch(loan,transaction,admin,bankMatchBody(p.batch(),0),key(),409);bankMatch(loan,transaction,admin,bankMatchBody(p.batch(),1),key(),201);
        mvc.perform(get(bankPath(loan)+"/bank-transactions/"+transaction+"/matches?size=1&page=1").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.items[0].status").value("UNMATCHED"));
    }
    @Test void oneLedgerEventCannotCoverTwoDistinctBankTransactions() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();bankImport(loan,bankCsv(bankRow("BANK-1",today,today,"PAYMENT","0.30","SECRET-BANK-REFERENCE"),bankRow("BANK-2",today,today,"PAYMENT","0.30","SECRET-BANK-REFERENCE")),0,201);
        UUID first=bankTransaction(loan,"BANK-1"),second=bankTransaction(loan,"BANK-2");Actor admin=reconciliationAdmin(loan);
        bankMatch(loan,first,admin,bankMatchBody(p.batch(),0),key(),201);bankMatch(loan,second,admin,bankMatchBody(p.batch(),0),key(),409);
        mvc.perform(get(bankPath(loan)+"/bank-transactions/"+second+"/candidates").secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].alreadyMatchedTransactionId").value(first.toString()));
        mvc.perform(get(bankPath(loan)+"/reconciliation-summary?from="+today+"&to="+today).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.unmatchedBankTransactions").value(1)).andExpect(jsonPath("$.periodMovementDifference").value("0.30"));
    }
    @Test void concurrentBankMatchesCannotReuseOnePostedEvent() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();bankImport(loan,bankCsv(bankRow("BANK-1",today,today,"PAYMENT","0.30","REF"),bankRow("BANK-2",today,today,"PAYMENT","0.30","REF")),0,201);
        UUID first=bankTransaction(loan,"BANK-1"),second=bankTransaction(loan,"BANK-2");Actor a=reconciliationAdmin(loan),b=reconciliationAdmin(loan);
        String tokenA=csrf(a.session()),tokenB=csrf(b.session()),payload=json.writeValueAsString(bankMatchBody(p.batch(),0));var pool=Executors.newFixedThreadPool(2);
        try {
            var one=pool.submit(()->rawBankMatch(loan,first,a.session(),tokenA,payload));var two=pool.submit(()->rawBankMatch(loan,second,b.session(),tokenB,payload));
            assertEquals(Set.of(201,409),Set.of(one.get(),two.get()));
        } finally { pool.shutdownNow(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM active_bank_reconciliation_matches WHERE loan_id=?",Integer.class,loan.id()));
    }
    private int rawBankMatch(Loan loan,UUID transaction,MockHttpSession actor,String token,String payload) throws Exception {
        return mvc.perform(post(bankPath(loan)+"/bank-transactions/"+transaction+"/matches").secure(true).session(actor).header("X-CSRF-TOKEN",token)
                .header("Idempotency-Key",key()).contentType("application/json").content(payload)).andReturn().getResponse().getStatus();
    }
    @Test void bankStatementCanMatchBothAnOriginalPaymentAndItsFullReversal() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();
        bankImport(loan,bankCsv(bankRow("BANK-P",today,today,"PAYMENT","0.30","SECRET-BANK-REFERENCE"),bankRow("BANK-R",today,today,"PAYMENT_REVERSAL","0.30","PRIVATE-BANK-REVERSAL-REFERENCE")),0,201);
        Actor admin=reconciliationAdmin(loan);bankMatch(loan,bankTransaction(loan,"BANK-P"),admin,bankMatchBody(p.batch(),0),key(),201);
        UUID request=requestReversal(p),proof=cleanReversal(p,request,1);UUID counter=UUID.fromString(field(decideReversal(p,request,p.admin(),reversalDecision("APPROVED",1,List.of(proof)),key(),201),"$.reversalBatchId"));
        UUID bankReverse=bankTransaction(loan,"BANK-R");bankMatch(loan,bankReverse,admin,bankMatchBody(p.batch(),0),key(),404);
        bankMatch(loan,bankReverse,admin,bankMatchBody(counter,0),key(),201);
        mvc.perform(get(bankPath(loan)+"/reconciliation-summary?from="+today+"&to="+today).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.bankTransactions").value(2)).andExpect(jsonPath("$.internalEvents").value(2)).andExpect(jsonPath("$.bankNetMovement").value("0.00"))
                .andExpect(jsonPath("$.internalNetMovement").value("0.00")).andExpect(jsonPath("$.status").value("PAYMENTS_MATCHED_ONLY")).andExpect(jsonPath("$.bankBalanceCertified").value(false));
    }
    @Test void bankBookingAndInternalDatesProduceExplicitTimingDifferences() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();LocalDate yesterday=today.minusDays(1);
        bankImport(loan,root,bankCsv(bankRow("BANK-1",yesterday,today,"PAYMENT","0.30","SECRET-BANK-REFERENCE")),0,key(),false,yesterday,today,true,201);
        bankMatch(loan,bankTransaction(loan,"BANK-1"),reconciliationAdmin(loan),bankMatchBody(p.batch(),0),key(),201);
        mvc.perform(get(bankPath(loan)+"/reconciliation-summary?from="+yesterday+"&to="+yesterday).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.timingDifferences").value(1)).andExpect(jsonPath("$.status").value("PAYMENTS_MATCHED_WITH_TIMING_DIFFERENCES"))
                .andExpect(jsonPath("$.periodMovementDifference").value("0.30"));
    }
    @Test void bankImportAndMatchReplayRecheckCurrentAuthority() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();Actor importer=reconciliationAdmin(loan);String requestKey=key();
        var first=bankImport(loan,importer.session(),paymentCsv("BANK-1"),0,requestKey,false,today,today,true,201);
        assertEquals(body(first),body(bankImport(loan,importer.session(),paymentCsv("BANK-1"),0,requestKey,false,today,today,true,201)));
        jdbc.update("UPDATE user_organization_assignments SET valid_to=CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",importer.id());
        bankImport(loan,importer.session(),paymentCsv("BANK-1"),0,requestKey,false,today,today,true,403);
        UUID transaction=bankTransaction(loan,"BANK-1");Actor matcher=reconciliationAdmin(loan);String matchKey=key();var command=bankMatchBody(p.batch(),0);
        var match=bankMatch(loan,transaction,matcher,command,matchKey,201);assertEquals(body(match),body(bankMatch(loan,transaction,matcher,command,matchKey,201)));
        jdbc.update("UPDATE user_organization_assignments SET valid_to=CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id=?)",matcher.id());
        bankMatch(loan,transaction,matcher,command,matchKey,403);
    }
    @Test void bankImportAuditFailureRollsBackRawSourceAndAllOccurrences() throws Exception {
        var f=allocationFixture();String requestKey=key();rejectAudit("BANK_STATEMENT_IMPORTED");
        try { bankImport(f.loan(),root,paymentCsv("BANK-1"),0,requestKey,false,today,today,true,500); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM bank_statement_imports WHERE loan_id=?",Integer.class,f.loan().id()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM bank_statement_transactions WHERE loan_id=?",Integer.class,f.loan().id()));
        bankImport(f.loan(),root,paymentCsv("BANK-1"),0,requestKey,false,today,today,true,201);
    }
    @Test void bankMatchAndUnlinkAuditFailureRollBackTheirEffectiveState() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();bankImport(loan,paymentCsv("BANK-1"),0,201);UUID transaction=bankTransaction(loan,"BANK-1");Actor admin=reconciliationAdmin(loan);String requestKey=key();
        rejectAudit("BANK_TRANSACTION_MATCHED");try { bankMatch(loan,transaction,admin,bankMatchBody(p.batch(),0),requestKey,500); } finally { restoreAudit(); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM bank_reconciliation_matches WHERE loan_id=?",Integer.class,loan.id()));
        UUID match=UUID.fromString(field(bankMatch(loan,transaction,admin,bankMatchBody(p.batch(),0),requestKey,201),"$.matchId"));
        rejectAudit("BANK_MATCH_UNLINKED");try { bankUnlink(loan,transaction,match,root,1,key(),500); } finally { restoreAudit(); }
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM active_bank_reconciliation_matches WHERE transaction_id=?",Integer.class,transaction));
    }
    @Test void bankImportRejectsWrongPeriodMissingIdentityAndUnapprovedLoan() throws Exception {
        var f=allocationFixture();String source=paymentCsv("BANK-1");bankImport(f.loan(),root,source,0,key(),false,today,today,false,409);
        bankImport(f.loan(),root,source,0,key(),false,today.minusDays(1),today.minusDays(1),true,400);
        bankImport(f.loan(),root,source,0,key(),false,today,today.plusDays(1),true,400);
        bankImport(loan(),root,source,0,key(),false,today,today,true,409);
        bankImport(f.loan(),source.replace("PAYMENT","DEBIT"),0,400);
    }
    @Test void bankFactsAndMatchHistoryAreImmutableAndIncompleteSourceCannotCommit() throws Exception {
        var p=postedFixture(false);Loan loan=p.source().loan();UUID source=UUID.fromString(field(bankImport(loan,paymentCsv("BANK-1"),0,201),"$.importId"));UUID transaction=bankTransaction(loan,"BANK-1");Actor admin=reconciliationAdmin(loan);
        UUID match=UUID.fromString(field(bankMatch(loan,transaction,admin,bankMatchBody(p.batch(),0),key(),201),"$.matchId"));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE bank_statement_imports SET reason='changed' WHERE id=?",source));
        assertThrows(DataAccessException.class,()->jdbc.update("DELETE FROM bank_statement_transactions WHERE id=?",transaction));
        assertThrows(DataAccessException.class,()->jdbc.update("UPDATE bank_reconciliation_matches SET reason='changed' WHERE id=?",match));
        assertEquals(Boolean.TRUE,jdbc.queryForObject("SELECT source_hash=encode(sha256(source_bytes),'hex') FROM bank_statement_imports WHERE id=?",Boolean.class,source));
        byte[] raw=paymentCsv("BANK-2").getBytes(StandardCharsets.UTF_8);
        assertThrows(DataAccessException.class,()->jdbc.update("""
                INSERT INTO bank_statement_imports(id,loan_id,loan_approval_id,revision,period_from,period_to,business_date,original_name,source_bytes,source_hash,
                  statement_reference,bank_identity_confirmed,row_count,imported_by,imported_at,reason)
                SELECT ?,loan_id,loan_approval_id,revision+1,period_from,period_to,business_date,original_name,?,encode(sha256(?),'hex'),
                  statement_reference,true,1,imported_by,CURRENT_TIMESTAMP,'Missing source occurrences' FROM bank_statement_imports WHERE id=?
                """,UUID.randomUUID(),raw,raw,source));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM bank_statement_imports WHERE loan_id=?",Integer.class,loan.id()));
        bankUnlink(loan,transaction,match,root,1,key(),201);
        assertThrows(DataAccessException.class,()->jdbc.update("""
                INSERT INTO bank_reconciliation_matches(id,transaction_id,loan_id,kind,amount,currency,payment_batch_id,revision,bank_evidence_confirmed,matched_by,matched_at,reason)
                SELECT ?,id,loan_id,kind,amount,currency,?,2,true,?,CURRENT_TIMESTAMP,'Attempt importer self-match' FROM bank_statement_transactions WHERE id=?
                """,UUID.randomUUID(),p.batch(),rootId,transaction));
    }
    private Actor reviewer(Loan loan) throws Exception { return actor(new Grant(loan.group(),Set.of(Permission.REPAYMENT_VIEW,Permission.REPAYMENT_VERIFY))); }
    private UUID clean(Draft draft) throws Exception {
        UUID id=upload(draft,root,"receipt.png","image/png",png(),key(),202);
        send(post("/api/v1/repayment-drafts/"+draft.id()+"/evidence/"+id+"/security-scan"),root,Map.of(),200); return id;
    }
    private MvcResult submit(Draft draft,List<UUID> proof,String key,int expected) throws Exception {
        return send(post("/api/v1/repayment-drafts/"+draft.id()+"/submissions").header("Idempotency-Key",key),root,
                Map.of("expectedVersion",draft.version(),"evidenceIds",proof,"reason","Submit retained payment facts and receipt"),expected);
    }
    private MvcResult review(UUID id,MockHttpSession actor,String verdict,long version,String key,int expected) throws Exception {
        return send(post("/api/v1/repayment-submissions/"+id+"/verification-decisions").header("Idempotency-Key",key),actor,
                Map.of("verdict",verdict,"expectedVersion",version,"reason","Independent payment proof review"),expected);
    }
    private int reviewRaw(UUID id,MockHttpSession actor,String verdict,long version,String key) throws Exception {
        return mvc.perform(post("/api/v1/repayment-submissions/"+id+"/verification-decisions").secure(true).session(actor).header("X-CSRF-TOKEN",csrf(actor)).header("Idempotency-Key",key)
                .contentType("application/json").content(json.writeValueAsString(Map.of("verdict",verdict,"expectedVersion",version,"reason","Competing review")))).andReturn().getResponse().getStatus();
    }

    private Loan loan() throws Exception {
        UUID village=UUID.fromString(field(send(post("/api/v1/geographical-units"),root,Map.of("code","V"+key(),"name","Village","type","VILLAGE","reason","Reference"),201),"$.id"));
        UUID group=UUID.fromString(field(send(post("/api/v1/groups"),root,Map.of("code","G"+key(),"name","Repayment group","villageId",village,"reason","Reference"),201),"$.id"));
        UUID bank=UUID.fromString(field(send(post("/api/v1/banks"),root,Map.of("code","B"+key(),"name","Bank","reason","Reference"),201),"$.id"));
        UUID branch=UUID.fromString(field(send(post("/api/v1/banks/"+bank+"/branches"),root,Map.of("code","BRANCH","name","Branch","reason","Reference"),201),"$.id"));
        var result=send(post("/api/v1/groups/"+group+"/loans").header("Idempotency-Key",key()),root,
                Map.of("branchId",branch,"registrationReference",key(),"terms",terms(),"reason","Capture bank terms"),201);
        return new Loan(UUID.fromString(field(result,"$.loanId")),group,UUID.fromString(field(result,"$.versionId")));
    }
    private Map<String,Object> terms() { return new HashMap<>(Map.of("effectiveFrom",today.toString(),"sanctionedAmount","100000.00","disbursedAmount","0.00", "sanctionDate",today.toString(),"tenure","Bank term","frequency","Bank frequency","sourceReference","Bank letter")); }
    private Map<String,Object> facts() { return new HashMap<>(Map.of("paymentDate",today.toString(),"amount","0.30","paymentMode","BANK_STATED_MODE","bankReference","SECRET-BANK-REFERENCE","remarks","PRIVATE-REMARK")); }
    private Map<String,Object> create() { return new HashMap<>(Map.of("facts",facts(),"reason","Unverified payment intake")); }
    private Map<String,Object> revise(Draft draft) { return new HashMap<>(Map.of("facts",facts(),"expectedVersion",draft.version(),"reason","Correct intake facts")); }
    private Draft draft(Loan loan,MockHttpSession actor) throws Exception {
        var result=send(post("/api/v1/loans/"+loan.id()+"/repayment-drafts").header("Idempotency-Key",key()),actor,create(),201);
        Number version=JsonPath.read(body(result),"$.version"); return new Draft(UUID.fromString(field(result,"$.draftId")),UUID.fromString(field(result,"$.revisionId")),version.longValue());
    }
    private UUID upload(Draft draft,MockHttpSession session,String name,String type,byte[] data,String key,int expected) throws Exception {
        var result=mvc.perform(multipart("/api/v1/repayment-drafts/"+draft.id()+"/evidence").file(new MockMultipartFile("file",name,type,data))
                .param("expectedVersion",Long.toString(draft.version())).param("reason","Attach payment receipt").secure(true).session(session)
                .header("Idempotency-Key",key).header("X-CSRF-TOKEN",csrf(session))).andExpect(status().is(expected)).andReturn();
        return expected==202?UUID.fromString(field(result,"$.evidenceId")):null;
    }
    private Actor actor(Grant... grants) throws Exception {
        UUID id=UUID.randomUUID(); String login="intake-"+id;
        jdbc.update("INSERT INTO users(id,login_normalized,password_hash,active,must_change_password) VALUES (?,?,?,TRUE,FALSE)",id,login,encoded);
        for(Grant grant:grants) {
            UUID role=UUID.randomUUID(),assignment=UUID.randomUUID(); jdbc.update("INSERT INTO roles(id,code,display_name) VALUES (?,?,'Intake fixture')",role,"R_"+key());
            for(Permission permission:grant.permissions()) { jdbc.update("INSERT INTO role_permissions(role_id,permission_code) VALUES (?,?)",role,permission.name()); }
            Timestamp from=Timestamp.from(Instant.now().minusSeconds(60));
            jdbc.update("INSERT INTO user_roles(id,user_id,role_id,valid_from,granted_by) VALUES (?,?,?,?,?)",assignment,id,role,from,rootId);
            jdbc.update("INSERT INTO user_group_assignments(id,user_role_id,group_id,valid_from,granted_by) VALUES (?,?,?,?,?)",UUID.randomUUID(),assignment,grant.group(),from,rootId);
        }
        return new Actor(id,login(login,PASSWORD));
    }
    private static Path temporaryDirectory() { try { return Files.createTempDirectory("shg-repayment-evidence-"); } catch(IOException error) { throw new ExceptionInInitializerError(error); } }
    private static ServerSocket scanner() {
        try {
            var server=new ServerSocket(0,10,java.net.InetAddress.getLoopbackAddress());
            var thread=new Thread(()->{
                while(!server.isClosed()) {
                    try(var socket=server.accept()) {
                        var input=new DataInputStream(socket.getInputStream()); input.readNBytes(10); var received=new ByteArrayOutputStream(); int size;
                        while((size=input.readInt())>0) { received.write(input.readNBytes(size)); }
                        String data=received.toString(StandardCharsets.ISO_8859_1);
                        var hook=SCAN_HOOK.getAndSet(null); if(hook!=null) { hook.run(); }
                        String reply=data.contains("MALWARE_TEST_MARKER")?"stream: Harmless.Test.Marker FOUND":data.contains("SCAN_ERROR_MARKER")?"stream: ERROR":"stream: OK";
                        socket.getOutputStream().write((reply+'\0').getBytes(StandardCharsets.US_ASCII));
                    } catch(IOException failure) { if(server.isClosed()) { break; } }
                }
            },"test-clamav-protocol"); thread.setDaemon(true); thread.start(); return server;
        } catch(IOException error) { throw new ExceptionInInitializerError(error); }
    }
    private static byte[] png() throws IOException { var output=new ByteArrayOutputStream(); ImageIO.write(new BufferedImage(2,2,BufferedImage.TYPE_INT_RGB),"png",output); return output.toByteArray(); }
    private static byte[] marked(String marker) throws IOException { var output=new ByteArrayOutputStream(); output.write(png()); output.write(marker.getBytes(StandardCharsets.US_ASCII)); return output.toByteArray(); }
    private long fileCount() throws IOException { try(var files=Files.list(FILES)) { return files.count(); } }
    private void rejectAudit(String action) {
        jdbc.execute("CREATE FUNCTION test_reject_intake_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action='"+action+"' THEN RAISE EXCEPTION 'injected failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER test_intake_audit BEFORE INSERT ON audit_logs FOR EACH ROW EXECUTE FUNCTION test_reject_intake_audit()");
    }
    private void restoreAudit() { jdbc.execute("DROP TRIGGER test_intake_audit ON audit_logs"); jdbc.execute("DROP FUNCTION test_reject_intake_audit()"); }
    private String key() { return UUID.randomUUID().toString(); }
    private MockHttpSession login(String login,String password) throws Exception { var session=new MockHttpSession(); send(post("/api/v1/auth/login"),session,Map.of("login",login,"password",password),200); return session; }
    private String csrf(MockHttpSession session) throws Exception { return field(read("/api/v1/auth/csrf",session,200),"$.token"); }
    private MvcResult read(String path,MockHttpSession session,int expected) throws Exception { return mvc.perform(get(path).secure(true).session(session)).andExpect(status().is(expected)).andReturn(); }
    private MvcResult send(MockHttpServletRequestBuilder request,MockHttpSession session,Object payload,int expected) throws Exception {
        return mvc.perform(request.secure(true).session(session).header("X-CSRF-TOKEN",csrf(session)).contentType("application/json").content(json.writeValueAsString(payload)))
                .andExpect(status().is(expected)).andReturn();
    }
    private MvcResult raw(String path,String key,String token,String payload) throws Exception { return mvc.perform(post(path).secure(true).session(root).header("Idempotency-Key",key).header("X-CSRF-TOKEN",token).contentType("application/json").content(payload)).andReturn(); }
    private String body(MvcResult result) throws Exception { return result.getResponse().getContentAsString(StandardCharsets.UTF_8); }
    private String field(MvcResult result,String path) throws Exception { return JsonPath.read(body(result),path); }
}
