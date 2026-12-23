package com.kitchensink.member;

import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface MemberRepository extends MongoRepository<Member, Long> {

    /** Id is a tie-breaker, so members sharing a name always come back in the same order. */
    List<Member> findAllByOrderByNameAscIdAsc();

    boolean existsByEmail(String email);
}
