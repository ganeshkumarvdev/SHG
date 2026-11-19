package org.shg.banking.service;

import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.banking.api.*;
import org.shg.banking.domain.*;
import org.shg.banking.repository.*;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class BankService {
    private final BankRepository banks;
    private final BankBranchRepository branches;
    private final BankQueries queries;
    private final DataAccessGuard access;
    private final AdministrationGuard administration;
    private final AuditWriter audit;
    public BankService(BankRepository banks, BankBranchRepository branches, BankQueries queries,
                       DataAccessGuard access, AdministrationGuard administration, AuditWriter audit) {
        this.banks = banks; this.branches = branches; this.queries = queries; this.access = access; this.administration = administration; this.audit = audit;
    }
    private Context reader() {
        var context = access.current(false);
        if (!administration.organizationPermissions(context.actor().userId()).contains("BANK_MANAGE") && !queries.hasLoanReferenceAccess(context)) { throw ApiException.denied(); }
        return context;
    }
    public PageResponse<BankResponse> list(boolean inactive, int page, int size) { return queries.banks(reader(), inactive, page, size); }
    public BankResponse get(UUID id) { reader(); return BankResponse.from(banks.findById(id).orElseThrow(ApiException::missing)); }
    public PageResponse<BranchResponse> branches(UUID bank, boolean inactive, int page, int size) {
        var context = reader(); if (!banks.existsById(bank)) { throw ApiException.missing(); }
        return queries.branches(context, bank, inactive, page, size);
    }
    public BranchResponse branch(UUID id) { reader(); return BranchResponse.from(branches.findById(id).orElseThrow(ApiException::missing)); }
    public BankResponse create(String code, String name, String reason) {
        var context = access.current(true); administration.require("BANK_MANAGE", false);
        var bank = banks.saveAndFlush(Bank.create(code, name, context.actor().userId(), context.now()));
        var result = BankResponse.from(bank);
        audit.appendChange(context.actor().userId(), "BANK_CREATED", "BANK", bank.getId(), reason, Map.of("after", result)); return result;
    }
    public BankResponse update(UUID id, String code, String name, boolean active, long version, String reason) {
        var context = access.current(true); administration.require("BANK_MANAGE", false);
        var bank = banks.findById(id).orElseThrow(ApiException::missing); if (bank.getVersion() != version) { throw ApiException.conflict(); }
        var before = BankResponse.from(bank); bank.update(code, name, active); banks.saveAndFlush(bank);
        var after = BankResponse.from(bank); audit.appendChange(context.actor().userId(), "BANK_UPDATED", "BANK", id, reason, Map.of("before", before, "after", after)); return after;
    }
    public BranchResponse createBranch(UUID bank, String code, String name, String routing, String address, String reason) {
        var context = access.current(true); administration.require("BANK_MANAGE", false);
        if (!banks.existsById(bank)) { throw ApiException.missing(); }
        var branch = branches.saveAndFlush(BankBranch.create(bank, code, name, routing, address, context.actor().userId(), context.now()));
        var result = BranchResponse.from(branch); audit.appendChange(context.actor().userId(), "BRANCH_CREATED", "BRANCH", branch.getId(), reason, Map.of("after", result)); return result;
    }
    public BranchResponse updateBranch(UUID id, String code, String name, String routing, String address, boolean active, long version, String reason) {
        var context = access.current(true); administration.require("BANK_MANAGE", false);
        var branch = branches.findById(id).orElseThrow(ApiException::missing); if (branch.getVersion() != version) { throw ApiException.conflict(); }
        var before = BranchResponse.from(branch); branch.update(code, name, routing, address, active); branches.saveAndFlush(branch);
        var after = BranchResponse.from(branch); audit.appendChange(context.actor().userId(), "BRANCH_UPDATED", "BRANCH", id, reason, Map.of("before", before, "after", after)); return after;
    }
}
