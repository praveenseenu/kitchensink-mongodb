package com.kitchensink.security;

import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

/**
 * The company's identity provider, over OpenID Connect: people are sent there to sign in, and API
 * clients send an access token it issued. This application never sees a password. Roles come from the
 * {@code roles} claim; anything other than the roles known here is ignored.
 */
@Profile("oidc")
class CompanySignIn implements SignInMethod {

    private static final String ROLES_CLAIM = "roles";
    private static final Set<String> KNOWN_ROLES = Set.of(Roles.USER, Roles.ADMIN);

    private final ClientRegistrationRepository registrations;
    private final URI issuer;

    CompanySignIn(ClientRegistrationRepository registrations,
            @Value("${spring.security.oauth2.client.provider.company.issuer-uri}") URI issuer) {
        this.registrations = registrations;
        this.issuer = issuer;
    }

    @Override
    public void configureApi(HttpSecurity http) throws Exception {
        var converter = new JwtAuthenticationConverter();
        converter.setPrincipalClaimName("preferred_username");
        converter.setJwtGrantedAuthoritiesConverter(token -> authorities(token.getClaimAsStringList(ROLES_CLAIM)));
        var entryPoint = new RestAuthenticationEntryPoint("Bearer realm=\"kitchensink\"");
        http.oauth2ResourceServer(server -> server
                        .authenticationEntryPoint(entryPoint)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(entryPoint));
    }

    @Override
    public void configureWeb(HttpSecurity http) throws Exception {
        // Also signs out at the provider; otherwise the next sign-in would not ask who you are.
        var logoutAtProvider = new OidcClientInitiatedLogoutSuccessHandler(registrations);
        logoutAtProvider.setPostLogoutRedirectUri("{baseUrl}/login?logout");
        http.oauth2Login(login -> login
                        .loginPage("/login")
                        .defaultSuccessUrl("/")
                        .userInfoEndpoint(user -> user.userAuthoritiesMapper(CompanySignIn::webAuthorities)))
                .logout(logout -> logout.logoutSuccessHandler(logoutAtProvider))
                // The sign-out form is redirected to the provider, so it has to be an allowed target.
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                        SecurityConfig.CONTENT_SECURITY_POLICY + " " + issuer.getScheme() + "://"
                                + issuer.getAuthority())));
    }

    static Collection<GrantedAuthority> webAuthorities(Collection<? extends GrantedAuthority> granted) {
        return granted.stream()
                .filter(OidcUserAuthority.class::isInstance)
                .map(authority -> ((OidcUserAuthority) authority).getIdToken().getClaimAsStringList(ROLES_CLAIM))
                .flatMap(roles -> authorities(roles).stream())
                .collect(Collectors.toSet());
    }

    private static Collection<GrantedAuthority> authorities(List<String> roles) {
        return roles == null ? Set.of() : roles.stream()
                .filter(KNOWN_ROLES::contains)
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .collect(Collectors.toSet());
    }
}
