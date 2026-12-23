package com.kitchensink.member;

import java.util.List;
import java.util.Optional;

import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface MemberRepository extends MongoRepository<Member, ObjectId> {

    /** Id is a tie-breaker, so members sharing a name always come back in the same order. */
    List<Member> findAllByOrderByNameAscIdAsc();

    Optional<Member> findByNumber(long number);

    boolean existsByEmail(String email);
}
