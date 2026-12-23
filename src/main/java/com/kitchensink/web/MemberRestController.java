package com.kitchensink.web;

import java.util.List;

import com.kitchensink.member.Member;
import com.kitchensink.member.MemberRegistrationRequest;
import com.kitchensink.member.MemberService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Same paths, status codes and JSON as the legacy {@code MemberResourceRESTService}, including a list
 * that is never split into pages. New clients should use {@link MemberRestControllerV2}.
 */
@RestController
@RequestMapping("/rest/members")
public class MemberRestController {

    private final MemberService members;

    public MemberRestController(MemberService members) {
        this.members = members;
    }

    @GetMapping
    public List<LegacyMember> listAllMembers() {
        return members.findAll().stream().map(LegacyMember::of).toList();
    }

    @GetMapping("/{id:[0-9]+}")
    public LegacyMember lookupMemberById(@PathVariable long id) {
        return LegacyMember.of(members.findByNumber(id));
    }

    /** Returns 200 with an empty body, as the legacy endpoint does; 201 would break the contract. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public void createMember(@Valid @RequestBody MemberRegistrationRequest request) {
        members.register(request);
    }

    /** What legacy clients call the id is the member number. */
    record LegacyMember(long id, String name, String email, String phoneNumber) {

        static LegacyMember of(Member member) {
            return new LegacyMember(member.number(), member.name(), member.email(), member.phoneNumber());
        }
    }
}
