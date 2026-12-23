package com.kitchensink.member;

public class MemberNotFoundException extends RuntimeException {

    public MemberNotFoundException(Object idOrNumber) {
        super("Member " + idOrNumber + " not found");
    }
}
