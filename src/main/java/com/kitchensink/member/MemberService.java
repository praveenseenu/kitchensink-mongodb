package com.kitchensink.member;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Member use cases. Replaces the legacy {@code MemberRegistration} EJB and {@code MemberListProducer}.
 *
 * <p>No transaction is needed: registering writes one document, and single-document writes are
 * atomic in MongoDB.
 */
@Service
public class MemberService {

    private static final Logger log = LoggerFactory.getLogger(MemberService.class);

    private final MemberRepository repository;
    private final MemberIdGenerator idGenerator;

    public MemberService(MemberRepository repository, MemberIdGenerator idGenerator) {
        this.repository = repository;
        this.idGenerator = idGenerator;
    }

    public List<Member> findAll() {
        return repository.findAllByOrderByNameAscIdAsc();
    }

    public Member findById(long id) {
        return repository.findById(id).orElseThrow(() -> new MemberNotFoundException(id));
    }

    public Member register(MemberRegistrationRequest request) {
        // Friendly fast path only. Two simultaneous requests can both pass this check, so the
        // unique index is what actually guarantees uniqueness.
        if (repository.existsByEmail(request.email())) {
            throw new EmailAlreadyRegisteredException();
        }
        Member member = new Member(idGenerator.next(), request.name(), request.email(), request.phoneNumber());
        try {
            // insert, not save: save() on a document that already has an id is an upsert and could
            // silently overwrite another member.
            Member registered = repository.insert(member);
            log.info("Registered member id={}", registered.id());
            return registered;
        } catch (DuplicateKeyException e) {
            if (isEmailConflict(e)) {
                throw new EmailAlreadyRegisteredException();
            }
            throw e;
        }
    }

    private static boolean isEmailConflict(DuplicateKeyException e) {
        return String.valueOf(e.getMessage()).contains(MemberCollectionInitializer.EMAIL_INDEX);
    }
}
