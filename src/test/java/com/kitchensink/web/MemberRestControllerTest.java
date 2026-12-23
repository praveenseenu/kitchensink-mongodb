package com.kitchensink.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;

import java.util.List;

import com.kitchensink.config.WebConfig;
import com.kitchensink.member.EmailAlreadyRegisteredException;
import com.kitchensink.member.Member;
import com.kitchensink.member.InvalidPageException;
import com.kitchensink.member.MemberNotFoundException;
import com.kitchensink.member.MemberOrder;
import com.kitchensink.member.MemberPage;
import com.kitchensink.member.MemberService;
import com.kitchensink.security.SecurityConfig;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest({MemberRestController.class, MemberRestControllerV2.class})
@Import({SecurityConfig.class, WebConfig.class})
class MemberRestControllerTest {

    private static final String VALID = """
            {"name":"Jane Doe","email":"jane@x.com","phoneNumber":"2125551234"}""";

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private MemberService members;
    @MockitoBean
    private UserDetailsService users;

    @Test
    void anonymousIsRejected() throws Exception {
        mvc.perform(get("/rest/members"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Basic realm=\"kitchensink\""));
        verifyNoInteractions(members);
    }

    @Test
    void webSignInIsEnoughForReadingButNotForWriting() throws Exception {
        when(members.findAll()).thenReturn(List.of());
        String key = HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
        var signedIn = new SecurityContextImpl(new TestingAuthenticationToken("admin", null, "ROLE_ADMIN"));

        mvc.perform(get("/rest/members").sessionAttr(key, signedIn)).andExpect(status().isOk());
        mvc.perform(post("/rest/members").sessionAttr(key, signedIn)
                .contentType(MediaType.APPLICATION_JSON).content(VALID)).andExpect(status().isUnauthorized());
        verify(members, never()).register(any());
    }

    @Test
    void databaseOutageDuringLoginIsNotReportedAsBadPassword() throws Exception {
        when(users.loadUserByUsername("admin")).thenThrow(new DataAccessResourceFailureException("down"));

        mvc.perform(get("/rest/members").with(httpBasic("admin", "secret")))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    @WithMockUser(roles = "USER")
    void userCanRead() throws Exception {
        when(members.findAll()).thenReturn(List.of(new Member(new ObjectId(), 1, "Jane Doe", "jane@x.com", "2125551234")));

        mvc.perform(get("/rest/members"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"id":1,"name":"Jane Doe","email":"jane@x.com","phoneNumber":"2125551234"}]"""));
    }

    @Test
    @WithMockUser(roles = "USER")
    void userCannotRegister() throws Exception {
        mvc.perform(register(VALID)).andExpect(status().isForbidden());
        verifyNoInteractions(members);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanRegister() throws Exception {
        mvc.perform(register(VALID)).andExpect(status().isOk()).andExpect(content().string(""));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void validationMessagesFollowTheRequestLanguage() throws Exception {
        String badName = VALID.replace("Jane", "J4ne");

        mvc.perform(register(badName))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.name").value("must contain only letters and spaces"));
        mvc.perform(register(badName).header("Accept-Language", "fr"))
                .andExpect(jsonPath("$.name").value("ne doit contenir que des lettres et des espaces"));
        verifyNoInteractions(members);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void takenEmailIsAConflict() throws Exception {
        when(members.register(any())).thenThrow(new EmailAlreadyRegisteredException());

        mvc.perform(register(VALID)).andExpect(status().isConflict())
                .andExpect(content().json("{\"email\":\"Email taken\"}"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void malformedJsonIsABadRequest() throws Exception {
        mvc.perform(register("{\"name\":")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Request body is missing or is not valid JSON"));
    }

    @Test
    @WithMockUser(roles = "USER")
    void unknownAndImpossibleIdsAreNotFound() throws Exception {
        when(members.findByNumber(999)).thenThrow(new MemberNotFoundException(999));

        mvc.perform(get("/rest/members/999")).andExpect(status().isNotFound());
        mvc.perform(get("/rest/members/abc")).andExpect(status().isNotFound());
        mvc.perform(get("/rest/members/99999999999999999999")).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "USER")
    void databaseOutageIsServiceUnavailable() throws Exception {
        when(members.findAll()).thenThrow(new DataAccessResourceFailureException("mongo-host:27017 refused"));

        mvc.perform(get("/rest/members")).andExpect(status().isServiceUnavailable())
                .andExpect(content().json("{\"error\":\"Service temporarily unavailable\"}"));
    }

    @Test
    @WithMockUser(roles = "USER")
    void unexpectedErrorsDoNotLeakDetails() throws Exception {
        when(members.findAll()).thenThrow(new IllegalStateException("internal secret"));

        mvc.perform(get("/rest/members")).andExpect(status().isInternalServerError())
                .andExpect(content().json("{\"error\":\"Unexpected error\"}"));
    }

    @Test
    @WithMockUser(roles = "USER")
    void versionTwoReturnsPages() throws Exception {
        Member jane = new Member(new ObjectId(), 1, "Jane Doe", "jane@x.com", "2125551234");
        when(members.findPage(MemberOrder.BY_NAME, "here", null, 20)).thenReturn(new MemberPage(List.of(jane), "back", null));
        when(members.findPage(MemberOrder.BY_NAME, null, null, 100)).thenReturn(new MemberPage(List.of(), null, null));
        when(members.findPage(MemberOrder.BY_NAME, "broken", null, 20)).thenThrow(new InvalidPageException("Unknown page position"));

        mvc.perform(get("/rest/v2/members").param("after", "here")).andExpect(status().isOk())
                .andExpect(content().json("""
                        {"members":[{"id":"%s","number":1,"name":"Jane Doe","email":"jane@x.com",
                         "phoneNumber":"2125551234"}],"previous":"back","next":null}""".formatted(jane.id())));
        // Nobody can ask for everything at once.
        mvc.perform(get("/rest/v2/members").param("size", "1000000")).andExpect(jsonPath("$.members").isEmpty());
        mvc.perform(get("/rest/v2/members").param("sort", "phoneNumber")).andExpect(status().isBadRequest());
        mvc.perform(get("/rest/v2/members").param("size", "many")).andExpect(status().isBadRequest());
        mvc.perform(get("/rest/v2/members").param("after", "broken")).andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void versionTwoRegistersAndSaysWhere() throws Exception {
        ObjectId id = new ObjectId();
        Member jane = new Member(id, 1, "Jane Doe", "jane@x.com", "2125551234");
        when(members.register(any())).thenReturn(jane);
        when(members.findById(id)).thenReturn(jane);

        mvc.perform(post("/rest/v2/members").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/rest/v2/members/" + id));
        mvc.perform(get("/rest/v2/members/" + id)).andExpect(jsonPath("$.number").value(1));
    }

    @Test
    @WithMockUser(roles = "USER")
    void versionTwoNeedsTheAdminRoleToRegister() throws Exception {
        mvc.perform(post("/rest/v2/members").contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden());
        verifyNoInteractions(members);
    }

    private static MockHttpServletRequestBuilder register(String json) {
        return post("/rest/members").contentType(MediaType.APPLICATION_JSON).content(json);
    }
}
