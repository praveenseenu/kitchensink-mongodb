package com.kitchensink.security;

import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;

/** Accounts stored in MongoDB: a login form for people and HTTP Basic for the API. */
@Profile("!oidc")
class AccountSignIn implements SignInMethod {

    @Override
    public void configureApi(HttpSecurity http) throws Exception {
        var entryPoint = new RestAuthenticationEntryPoint("Basic realm=\"kitchensink\"");
        http.httpBasic(basic -> basic.authenticationEntryPoint(entryPoint))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(entryPoint));
    }

    @Override
    public void configureWeb(HttpSecurity http) throws Exception {
        http.formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/"))
                .logout(logout -> logout.logoutSuccessUrl("/login?logout"))
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                        SecurityConfig.CONTENT_SECURITY_POLICY)));
    }
}
