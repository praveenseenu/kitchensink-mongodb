package com.kitchensink.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    private static final MemberRegistrationRequest JANE =
            new MemberRegistrationRequest("Jane Doe", "jane@x.com", "2125551234");

    @Mock
    private MemberRepository repository;
    @Mock
    private MemberNumbers numbers;
    @Mock
    private MemberPageReader pages;
    private MemberService service;

    @BeforeEach
    void setUp() {
        service = new MemberService(repository, numbers, pages);
    }

    @Test
    void registersWithTheNextNumber() {
        Member stored = member(7);
        when(numbers.next()).thenReturn(7L);
        when(repository.insert(new Member(null, 7, "Jane Doe", "jane@x.com", "2125551234"))).thenReturn(stored);

        assertThat(service.register(JANE)).isEqualTo(stored);
    }

    @Test
    void rejectsKnownEmailWithoutUsingUpANumber() {
        when(repository.existsByEmail("jane@x.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(JANE)).isInstanceOf(EmailAlreadyRegisteredException.class);
        verify(numbers, never()).next();
    }

    @Test
    void reportsEmailTakenWhenAnotherRequestWinsTheRace() {
        when(repository.insert(any(Member.class))).thenThrow(
                new DuplicateKeyException("E11000 duplicate key error index: uk_members_email dup key"));

        assertThatThrownBy(() -> service.register(JANE)).isInstanceOf(EmailAlreadyRegisteredException.class);
    }

    @Test
    void takesNewNumbersWhenAnImportAlreadyUsedTheReservedOnes() {
        Member stored = member(501);
        when(numbers.next()).thenReturn(2L, 501L);
        when(repository.insert(any(Member.class)))
                .thenThrow(new DuplicateKeyException("E11000 duplicate key error index: uk_members_number dup key"))
                .thenReturn(stored);

        assertThat(service.register(JANE)).isEqualTo(stored);
        verify(numbers).discardBlock();
    }

    @Test
    void doesNotBlameTheEmailForAnotherConflict() {
        when(repository.insert(any(Member.class))).thenThrow(
                new DuplicateKeyException("E11000 duplicate key error index: _id_ dup key"));

        assertThatThrownBy(() -> service.register(JANE)).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void unknownMemberIsNotFound() {
        ObjectId id = new ObjectId();
        when(repository.findById(id)).thenReturn(Optional.empty());
        when(repository.findByNumber(99)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(id)).isInstanceOf(MemberNotFoundException.class);
        assertThatThrownBy(() -> service.findByNumber(99)).isInstanceOf(MemberNotFoundException.class);
    }

    private static Member member(long number) {
        return new Member(new ObjectId(), number, "Jane Doe", "jane@x.com", "2125551234");
    }
}
