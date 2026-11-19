package org.shg.banking.contract;
import java.util.UUID;
import org.shg.banking.repository.BankRepository;
import org.shg.banking.repository.BankBranchRepository;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;

@Service
public class BankDirectory {
    private final BankRepository banks;
    private final BankBranchRepository branches;
    public BankDirectory(BankRepository banks, BankBranchRepository branches) { this.banks = banks; this.branches = branches; }
    public void requireActiveBranch(UUID branchId) {
        var branch = branches.findById(branchId).orElseThrow(ApiException::missing);
        if (!branch.isActive() || !banks.findById(branch.getBankId()).orElseThrow(ApiException::missing).isActive()) {
            throw new ApiException(409, "BANK_BRANCH_INACTIVE", "Select an active bank and branch for a new registration.");
        }
    }
}
