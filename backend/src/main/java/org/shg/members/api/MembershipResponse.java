package org.shg.members.api;
import java.time.LocalDate;
import java.util.UUID;
public record MembershipResponse(UUID id, UUID memberId, UUID groupId, LocalDate startDate, LocalDate endDate,
                                 String state, long version) { }
