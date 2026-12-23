package com.kitchensink.member;

import java.util.List;

/** One page of members. {@code previous} and {@code next} are null when there is no such page. */
public record MemberPage(List<Member> members, String previous, String next) {
}
