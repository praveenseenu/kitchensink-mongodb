package com.kitchensink.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import com.kitchensink.config.WebConfig;
import com.kitchensink.member.EmailAlreadyRegisteredException;
import com.kitchensink.member.InvalidPageException;
import com.kitchensink.member.Member;
import com.kitchensink.member.MemberOrder;
import com.kitchensink.member.MemberPage;
import com.kitchensink.member.MemberRegistrationRequest;
import com.kitchensink.member.MemberService;
import com.kitchensink.security.SecurityConfig;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(MemberPageController.class)
@Import({SecurityConfig.class, WebConfig.class})
class MemberPageControllerTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private MemberService members;
    @MockitoBean
    private UserDetailsService users;

    @BeforeEach
    void noMembers() {
        when(members.findPage(MemberOrder.BY_NAME, null, null, 10)).thenReturn(new MemberPage(List.of(), null, null));
    }

    @Test
    void anonymousIsSentToLogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/login")).andExpect(status().isOk()).andExpect(content().string(containsString("Sign in")));
    }

    @Test
    @WithMockUser(roles = "USER")
    void userSeesMembersButNoForm() throws Exception {
        when(members.findPage(MemberOrder.BY_NAME, null, null, 10)).thenReturn(page(member(1, "<b>Jane</b>"), null, null));

        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("&lt;b&gt;Jane&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("id=\"reg\""))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void pageIsLocalized() throws Exception {
        mvc.perform(get("/").header("Accept-Language", "fr-FR"))
                .andExpect(content().string(containsString("Inscription des Membres")));
        mvc.perform(get("/").header("Accept-Language", "de"))
                .andExpect(content().string(containsString("Member Registration")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void registersAndRedirects() throws Exception {
        when(members.register(any())).thenReturn(member(7, "Jane Doe"));

        mvc.perform(register("Jane Doe").with(csrf()))
                .andExpect(redirectedUrl("/")).andExpect(flash().attribute("registeredNumber", 7L));
        verify(members).register(new MemberRegistrationRequest("Jane Doe", "jane@x.com", "2125551234"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void showsValidationErrorsAndKeepsInput() throws Exception {
        mvc.perform(register("J4ne").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("must contain only letters and spaces")))
                .andExpect(content().string(containsString("value=\"J4ne\"")));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void showsTakenEmailNextToTheField() throws Exception {
        when(members.register(any())).thenThrow(new EmailAlreadyRegisteredException());

        mvc.perform(register("Jane Doe").with(csrf())).andExpect(content().string(containsString("Email taken")));
    }

    @Test
    @WithMockUser(roles = "USER")
    void userCannotRegister() throws Exception {
        mvc.perform(register("Jane Doe").with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(members);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void rejectsFormWithoutCsrfToken() throws Exception {
        mvc.perform(register("Jane Doe")).andExpect(status().isForbidden());
        verifyNoInteractions(members);
    }

    @Test
    @WithMockUser(roles = "USER")
    void legacyPageAddressStillWorks() throws Exception {
        mvc.perform(get("/index.jsf")).andExpect(redirectedUrl("/"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void demoPageDoesNotExistOutsideTheLocalProfile() throws Exception {
        mvc.perform(get("/")).andExpect(content().string(not(containsString("behind-the-scenes"))));
        mvc.perform(get("/behind-the-scenes")).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void showsTheStoredDocumentAfterRegistering() throws Exception {
        Member jane = member(7, "Jane Doe");
        when(members.findByNumber(7)).thenReturn(jane);
        when(members.findPageShowing(jane, 10)).thenReturn(page(jane, null, null));

        mvc.perform(get("/").flashAttr("registeredNumber", 7L))
                .andExpect(content().string(containsString("Successfully registered!")))
                .andExpect(content().string(containsString(jane.id().toHexString())))
                .andExpect(content().string(containsString("class=\"badge\"")));
    }

    @Test
    @WithMockUser(roles = "USER")
    void linksToTheNeighbouringPages() throws Exception {
        when(members.findPage(MemberOrder.BY_NAME, "here", null, 10)).thenReturn(page(member(1, "Jane"), "back", "on"));

        mvc.perform(get("/").param("after", "here"))
                .andExpect(content().string(containsString("?before=back")))
                .andExpect(content().string(containsString("?after=on")));
        mvc.perform(get("/")).andExpect(content().string(not(containsString("?after="))));
    }

    @Test
    @WithMockUser(roles = "USER")
    void headingsSortAndPagesKeepTheOrder() throws Exception {
        when(members.findPage(MemberOrder.parse("email"), null, null, 10)).thenReturn(page(member(1, "Jane"), null, "on"));

        mvc.perform(get("/").param("sort", "email"))
                .andExpect(content().string(containsString("aria-sort=\"ascending\"")))
                .andExpect(content().string(containsString("?sort=-email\"")))
                .andExpect(content().string(containsString("?sort=id\"")))
                .andExpect(content().string(containsString("?after=on&amp;sort=email\"")));
        mvc.perform(get("/").param("sort", "phoneNumber")).andExpect(redirectedUrl("/"));
    }

    @Test
    @WithMockUser(roles = "USER")
    void anUnavailableDatabaseIsNotReportedAsABug() throws Exception {
        when(members.findPage(any(), any(), any(), anyInt()))
                .thenThrow(new DataAccessResourceFailureException("mongo1:27017 timed out"));

        mvc.perform(get("/")).andExpect(status().isServiceUnavailable());
    }

    @Test
    @WithMockUser(roles = "USER")
    void brokenPageLinkGoesToTheFirstPage() throws Exception {
        when(members.findPage(MemberOrder.BY_NAME, "broken", null, 10)).thenThrow(new InvalidPageException("Unknown page position"));

        mvc.perform(get("/").param("after", "broken")).andExpect(redirectedUrl("/"));
    }

    private static Member member(long number, String name) {
        return new Member(new ObjectId(), number, name, "jane@x.com", "2125551234");
    }

    private static MemberPage page(Member member, String previous, String next) {
        return new MemberPage(List.of(member), previous, next);
    }

    private static MockHttpServletRequestBuilder register(String name) {
        return post("/members").param("name", name).param("email", "jane@x.com").param("phoneNumber", "2125551234");
    }
}
