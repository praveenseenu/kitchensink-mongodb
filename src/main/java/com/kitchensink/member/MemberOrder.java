package com.kitchensink.member;

/** How the member list is sorted. Written as {@code email}, or {@code -email} for the reverse. */
public record MemberOrder(Field field, boolean descending) {

    public static final MemberOrder BY_NAME = new MemberOrder(Field.NAME, false);

    /**
     * What can be sorted by. Each has an index that already holds the members in that order, so
     * MongoDB never sorts in memory. Names can repeat and need the {@code _id} as a tie-breaker.
     */
    public enum Field {
        ID("id", "number", true),
        NAME("name", "name", false),
        EMAIL("email", "email", true);

        final String key;
        final String property;
        final boolean unique;

        Field(String key, String property, boolean unique) {
            this.key = key;
            this.property = property;
            this.unique = unique;
        }
    }

    public static MemberOrder parse(String text) {
        boolean descending = text.startsWith("-");
        String key = descending ? text.substring(1) : text;
        for (Field field : Field.values()) {
            if (field.key.equals(key)) {
                return new MemberOrder(field, descending);
            }
        }
        throw new InvalidPageException("Can only sort by id, name or email");
    }

    public String text() {
        return (descending ? "-" : "") + field.key;
    }

    /** The order after choosing this field: ascending first, then reversed if it is chosen again. */
    public String next(String key) {
        return field.key.equals(key) && !descending ? "-" + key : key;
    }

    /** The value of the {@code aria-sort} attribute, or null if the list is not sorted by this field. */
    public String ariaSort(String key) {
        if (!field.key.equals(key)) {
            return null;
        }
        return descending ? "descending" : "ascending";
    }
}
