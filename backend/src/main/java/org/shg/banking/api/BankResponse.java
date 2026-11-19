package org.shg.banking.api;
import java.util.UUID;
import org.shg.banking.domain.Bank;
public record BankResponse(UUID id, String code, String name, boolean active, long version) {
    public static BankResponse from(Bank bank) { return new BankResponse(bank.getId(), bank.getCode(), bank.getName(), bank.isActive(), bank.getVersion()); }
}
