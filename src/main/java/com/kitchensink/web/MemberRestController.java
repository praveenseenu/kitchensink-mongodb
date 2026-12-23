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

/** Same paths, status codes and JSON as the legacy {@code MemberResourceRESTService}. */
@RestController
@RequestMapping("/rest/members")
public class MemberRestController {

    private final MemberService members;

    public MemberRestController(MemberService members) {
        this.members = members;
    }

    @GetMapping
    public List<Member> listAllMembers() {
        return members.findAll();
    }

    @GetMapping("/{id:[0-9]+}")
    public Member lookupMemberById(@PathVariable long id) {
        return members.findById(id);
    }

    /** Returns 200 with an empty body, as the legacy endpoint does; 201 would break the contract. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public void createMember(@Valid @RequestBody MemberRegistrationRequest request) {
        members.register(request);
    }
}
