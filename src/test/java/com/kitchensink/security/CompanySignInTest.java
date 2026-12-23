package com.kitchensink.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.kitchensink.config.WebConfig;
import com.kitchensink.member.MemberPage;
import com.kitchensink.member.MemberService;
import com.kitchensink.web.MemberPageController;
import com.kitchensink.web.MemberRestController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({MemberPageController.class, MemberRestController.class})
@Import({SecurityConfig.class, WebConfig.class, CompanySignInTest.Provider.class})
@ActiveProfiles("oidc")
@TestPropertySource(properties = {"COMPANY_ISSUER_URI=https://id.example.com/realms/x", "COMPANY_CLIENT_ID=web",
        "COMPANY_CLIENT_SECRET=secret"})
class CompanySignInTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private InMemoryClientRegistrationRepository registrations;
    @MockitoBean
    private MemberService members;
    @MockitoBean
    private JwtDecoder tokens;

    @Test
    void loginPageLeadsToTheCompanyAndHasNoPasswordField() throws Exception {
        mvc.perform(get("/")).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(content().string(containsString("/oauth2/authorization/company")))
                .andExpect(content().string(not(containsString("type=\"password\""))));
        mvc.perform(get("/oauth2/authorization/company"))
                .andExpect(header().string("Location", startsWith("https://id.example.com/auth?")))
                .andExpect(header().string("Location", containsString("code_challenge_method=S256")));
    }

    @Test
    void signingOutAlsoSignsOutAtTheCompany() throws Exception {
        var company = registrations.findByRegistrationId("company");
        mvc.perform(post("/logout").with(oidcLogin().clientRegistration(company)).with(csrf()))
                .andExpect(header().string("Location", startsWith("https://id.example.com/logout?")));
        mvc.perform(get("/login")).andExpect(header().string("Content-Security-Policy",
                endsWith("form-action 'self' https://id.example.com")));
    }

    @Test
    void onlyKnownRolesFromTheIdTokenCount() {
        OidcIdToken idToken = new OidcIdToken("token", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("sub", "1", "roles", List.of("ADMIN", "SOMETHING_ELSE")));
        OidcIdToken withoutRoles = new OidcIdToken("token", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("sub", "1"));

        assertThat(CompanySignIn.webAuthorities(Set.of(new OidcUserAuthority(idToken),
                new SimpleGrantedAuthority("SCOPE_openid")))).containsExactly(new SimpleGrantedAuthority("ROLE_ADMIN"));
        assertThat(CompanySignIn.webAuthorities(Set.of(new OidcUserAuthority(withoutRoles)))).isEmpty();
    }

    @Test
    void pagesStillFollowRoles() throws Exception {
        when(members.findPage(any(), any(), any(), anyInt())).thenReturn(new MemberPage(List.of(), null, null));
        var viewer = oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_USER"));

        mvc.perform(get("/").with(viewer)).andExpect(status().isOk());
        mvc.perform(post("/members").with(viewer).with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    void apiAcceptsTokensAndAppliesTheirRoles() throws Exception {
        when(tokens.decode("viewer")).thenReturn(token(List.of("USER")));
        when(tokens.decode("nobody")).thenReturn(token(List.of()));
        when(tokens.decode("forged")).thenThrow(new BadJwtException("bad signature"));

        mvc.perform(get("/rest/members").header("Authorization", "Bearer viewer")).andExpect(status().isOk());
        mvc.perform(post("/rest/members").header("Authorization", "Bearer viewer")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(get("/rest/members").header("Authorization", "Bearer nobody")).andExpect(status().isForbidden());
        mvc.perform(get("/rest/members").header("Authorization", "Bearer forged"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void webSignInIsEnoughForReadingButNotForWriting() throws Exception {
        String key = HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
        var signedIn = new SecurityContextImpl(new TestingAuthenticationToken("admin", null, "ROLE_ADMIN"));

        mvc.perform(get("/rest/members").sessionAttr(key, signedIn)).andExpect(status().isOk());
        mvc.perform(post("/rest/members").sessionAttr(key, signedIn)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }

    @Test
    void apiNoLongerAcceptsPasswords() throws Exception {
        mvc.perform(get("/rest/members").with(httpBasic("admin", "admin-local-only")))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer realm=\"kitchensink\""));
    }

    private static Jwt token(List<String> roles) {
        return Jwt.withTokenValue("token").header("alg", "RS256").claim("preferred_username", "someone")
                .claim("roles", roles).build();
    }

    /** Fixed addresses, so the test does not need a running provider. */
    @TestConfiguration(proxyBeanMethods = false)
    static class Provider {

        @Bean
        InMemoryClientRegistrationRepository registrations() {
            return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("company")
                    .clientId("web").clientSecret("secret").scope("openid")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                    .authorizationUri("https://id.example.com/auth").tokenUri("https://id.example.com/token")
                    .jwkSetUri("https://id.example.com/keys").userNameAttributeName("preferred_username")
                    .providerConfigurationMetadata(Map.of("end_session_endpoint", "https://id.example.com/logout"))
                    .build());
        }
    }
}
