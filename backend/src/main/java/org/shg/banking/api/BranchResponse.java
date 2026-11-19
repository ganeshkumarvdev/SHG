package org.shg.banking.api;
import java.util.UUID;
import org.shg.banking.domain.BankBranch;
public record BranchResponse(UUID id, UUID bankId, String code, String name, String routingReference, String address, boolean active, long version) {
    public static BranchResponse from(BankBranch branch) {
        return new BranchResponse(branch.getId(), branch.getBankId(), branch.getCode(), branch.getName(),
                branch.getRoutingReference(), branch.getAddress(), branch.isActive(), branch.getVersion());
    }
}
