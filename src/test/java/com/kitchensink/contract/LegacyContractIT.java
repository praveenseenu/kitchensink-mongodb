package com.kitchensink.contract;

import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** Runs only when pointed at a running legacy app: -Dlegacy.url=http://localhost:18080/kitchensink */
@EnabledIfSystemProperty(named = "legacy.url", matches = "http.+")
class LegacyContractIT extends MemberApiContract {

    @Override
    String baseUrl() {
        return System.getProperty("legacy.url");
    }
}
