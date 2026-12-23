package com.kitchensink.member;

public class MemberNotFoundException extends RuntimeException {

    public MemberNotFoundException(long id) {
        super("Member " + id + " not found");
    }
}
