package com.kitchensink.security;

import org.springframework.boot.security.autoconfigure.web.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import jakarta.servlet.DispatcherType;

/**
 * The legacy app had no security. Members are personal data, so nothing about them is public here:
 * USER can read, ADMIN can also register. API clients and browsers need different protection, hence
 * two filter chains. How they sign in depends on the profile; see {@link SignInMethod}.
 */
@Configuration(proxyBeanMethods = false)
@Import({AccountSignIn.class, CompanySignIn.class})
public class SecurityConfig {

    static final String CONTENT_SECURITY_POLICY = "default-src 'self'; frame-ancestors 'none'; form-action 'self'";

    /**
     * REST API: credentials on every request, except that a web session is enough for reading. CSRF
     * tokens are off because writes ignore the session cookie and accept only application/json, which
     * a cross-site form cannot send.
     */
    @Bean
    @Order(1)
    SecurityFilterChain apiSecurity(HttpSecurity http, SignInMethod signIn) throws Exception {
        signIn.configureApi(http);
        return http
                .securityMatcher("/rest/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/rest/**").hasAnyRole(Roles.USER, Roles.ADMIN)
                        .anyRequest().hasRole(Roles.ADMIN))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(new WebSignInForReading()))
                .csrf(AbstractHttpConfigurer::disable)
                .build();
    }

    /** Web pages: a session after signing in. CSRF protection stays on (the default). */
    @Bean
    @Order(2)
    SecurityFilterChain webSecurity(HttpSecurity http, SignInMethod signIn) throws Exception {
        signIn.configureWeb(http);
        return http
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                        .requestMatchers(PathRequest.toStaticResources().atCommonLocations()).permitAll()
                        .requestMatchers("/login", "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/members").hasRole(Roles.ADMIN)
                        .requestMatchers("/behind-the-scenes").hasRole(Roles.ADMIN)
                        .anyRequest().authenticated())
                .build();
    }

    /** BCrypt today; the stored {id} prefix allows moving to another algorithm later. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
