package com.kitchensink.web;

import java.net.URI;
import java.util.List;

import com.kitchensink.member.Member;
import com.kitchensink.member.MemberOrder;
import com.kitchensink.member.MemberPage;
import com.kitchensink.member.MemberRegistrationRequest;
import com.kitchensink.member.MemberService;
import jakarta.validation.Valid;
import org.bson.types.ObjectId;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** The API for new clients: pages instead of the whole list, and {@code ObjectId}s in the addresses. */
@RestController
@RequestMapping("/rest/v2/members")
public class MemberRestControllerV2 {

    static final int MAX_PAGE_SIZE = 100;

    private final MemberService members;

    public MemberRestControllerV2(MemberService members) {
        this.members = members;
    }

    @GetMapping
    public PageResource list(@RequestParam(defaultValue = "name") String sort,
            @RequestParam(required = false) String after, @RequestParam(required = false) String before,
            @RequestParam(defaultValue = "20") int size) {
        return PageResource.of(members.findPage(MemberOrder.parse(sort), after, before,
                Math.clamp(size, 1, MAX_PAGE_SIZE)));
    }

    @GetMapping("/{id:[0-9a-f]{24}}")
    public MemberResource find(@PathVariable String id) {
        return MemberResource.of(members.findById(new ObjectId(id)));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MemberResource> register(@Valid @RequestBody MemberRegistrationRequest request) {
        MemberResource registered = MemberResource.of(members.register(request));
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(registered.id()).toUri();
        return ResponseEntity.created(location).body(registered);
    }

    record MemberResource(String id, long number, String name, String email, String phoneNumber) {

        static MemberResource of(Member member) {
            return new MemberResource(member.id().toHexString(), member.number(), member.name(), member.email(),
                    member.phoneNumber());
        }
    }

    /** Pass {@code next} as {@code ?after=} or {@code previous} as {@code ?before=} to move between pages, with the same sort. */
    record PageResource(List<MemberResource> members, String previous, String next) {

        static PageResource of(MemberPage page) {
            return new PageResource(page.members().stream().map(MemberResource::of).toList(), page.previous(),
                    page.next());
        }
    }
}
