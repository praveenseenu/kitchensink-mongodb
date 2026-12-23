package com.kitchensink.security;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;

/** How people and API clients prove who they are. What they may then do is in {@link SecurityConfig}. */
interface SignInMethod {

    void configureApi(HttpSecurity http) throws Exception;

    void configureWeb(HttpSecurity http) throws Exception;
}
