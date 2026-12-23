package com.kitchensink.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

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
    private MemberIdGenerator idGenerator;
    private MemberService service;

    @BeforeEach
    void setUp() {
        service = new MemberService(repository, idGenerator);
    }

    @Test
    void registersWithGeneratedId() {
        Member expected = new Member(7L, "Jane Doe", "jane@x.com", "2125551234");
        when(idGenerator.next()).thenReturn(7L);
        when(repository.insert(expected)).thenReturn(expected);

        assertThat(service.register(JANE)).isEqualTo(expected);
    }

    @Test
    void rejectsKnownEmailWithoutUsingUpAnId() {
        when(repository.existsByEmail("jane@x.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(JANE)).isInstanceOf(EmailAlreadyRegisteredException.class);
        verify(idGenerator, never()).next();
    }

    @Test
    void reportsEmailTakenWhenAnotherRequestWinsTheRace() {
        when(repository.insert(any(Member.class))).thenThrow(
                new DuplicateKeyException("E11000 duplicate key error index: uk_members_email dup key"));

        assertThatThrownBy(() -> service.register(JANE)).isInstanceOf(EmailAlreadyRegisteredException.class);
    }

    @Test
    void doesNotBlameTheEmailForAnIdCollision() {
        when(repository.insert(any(Member.class))).thenThrow(
                new DuplicateKeyException("E11000 duplicate key error index: _id_ dup key"));

        assertThatThrownBy(() -> service.register(JANE)).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void unknownIdIsNotFound() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99)).isInstanceOf(MemberNotFoundException.class);
    }
}
