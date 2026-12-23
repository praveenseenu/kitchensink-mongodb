package com.kitchensink.migration;

import java.util.ArrayList;
import java.util.List;

/** What a pass over the legacy table found. */
public class MigrationReport {

    long rows;
    long missing;
    long changed;
    long removed;
    final List<String> problems = new ArrayList<>();

    public List<String> problems() {
        return problems;
    }

    public boolean isIdentical() {
        return missing + changed + removed == 0;
    }

    @Override
    public String toString() {
        return "%d legacy rows: %d missing, %d changed, %d removed since".formatted(rows, missing, changed, removed);
    }
}
