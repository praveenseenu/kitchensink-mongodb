package com.kitchensink.config;

import com.kitchensink.member.Member;
import com.kitchensink.member.MemberRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** The legacy import.sql row. Only for the "local" profile, and only when there are no members. */
@Component
@Profile("local")
public class DemoDataInitializer implements ApplicationRunner {

    private final MemberRepository members;

    public DemoDataInitializer(MemberRepository members) {
        this.members = members;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (members.count() == 0) {
            members.insert(new Member(null, 0, "John Smith", "john.smith@mailinator.com", "2125551212"));
        }
    }
}
