package com.kitchensink.member;

import java.util.List;

import org.bson.types.ObjectId;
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
    private final MemberNumbers numbers;
    private final MemberPageReader pages;

    public MemberService(MemberRepository repository, MemberNumbers numbers, MemberPageReader pages) {
        this.repository = repository;
        this.numbers = numbers;
        this.pages = pages;
    }

    /** Every member at once. Only for the legacy API, whose clients expect it; use pages elsewhere. */
    public List<Member> findAll() {
        return repository.findAllByOrderByNameAscIdAsc();
    }

    /** The page after or before a position from an earlier page, or the first page if both are null. */
    public MemberPage findPage(MemberOrder order, String after, String before, int size) {
        if (after != null) {
            return pages.after(MemberCursor.decode(after, order.field()), order, size);
        }
        return before == null ? pages.first(order, size)
                : pages.before(MemberCursor.decode(before, order.field()), order, size);
    }

    /** Sorted by name: the first page if the member is on it, otherwise the page that starts with the member. */
    public MemberPage findPageShowing(Member member, int size) {
        MemberPage first = pages.first(MemberOrder.BY_NAME, size);
        return first.members().contains(member) ? first : pages.startingAt(member, MemberOrder.BY_NAME, size);
    }

    public long count() {
        return pages.count();
    }

    public Member findById(ObjectId id) {
        return repository.findById(id).orElseThrow(() -> new MemberNotFoundException(id));
    }

    public Member findByNumber(long number) {
        return repository.findByNumber(number).orElseThrow(() -> new MemberNotFoundException(number));
    }

    public Member register(MemberRegistrationRequest request) {
        // Friendly fast path only. Two simultaneous requests can both pass this check, so the
        // unique index is what actually guarantees uniqueness.
        if (repository.existsByEmail(request.email())) {
            throw new EmailAlreadyRegisteredException();
        }
        try {
            return insert(request);
        } catch (DuplicateKeyException e) {
            if (!violates(MemberCollectionInitializer.NUMBER_INDEX, e)) {
                throw e;
            }
            // An import used numbers this instance had already reserved, so continue after them.
            numbers.discardBlock();
            return insert(request);
        }
    }

    private Member insert(MemberRegistrationRequest request) {
        Member member = new Member(null, numbers.next(), request.name(), request.email(), request.phoneNumber());
        try {
            Member registered = repository.insert(member);
            log.info("Registered member id={} number={}", registered.id(), registered.number());
            return registered;
        } catch (DuplicateKeyException e) {
            if (violates(MemberCollectionInitializer.EMAIL_INDEX, e)) {
                throw new EmailAlreadyRegisteredException();
            }
            throw e;
        }
    }

    private static boolean violates(String index, DuplicateKeyException e) {
        return String.valueOf(e.getMessage()).contains(index);
    }
}
