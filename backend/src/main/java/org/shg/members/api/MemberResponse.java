package org.shg.members.api;
import java.util.UUID;
public record MemberResponse(UUID id, String name, String status, long version, boolean contactsVisible, Contacts contacts) {
    public record Contacts(String mobile, String alternateMobile, String address, UUID villageId) { }
}
