package com.kitchensink.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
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
import com.kitchensink.member.Member;
import com.kitchensink.member.MemberRegistrationRequest;
import com.kitchensink.member.MemberService;
import com.kitchensink.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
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

    @Test
    void anonymousIsSentToLogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/login")).andExpect(status().isOk()).andExpect(content().string(containsString("Sign in")));
    }

    @Test
    @WithMockUser(roles = "USER")
    void userSeesMembersButNoForm() throws Exception {
        when(members.findAll()).thenReturn(List.of(new Member(1L, "<b>Jane</b>", "jane@x.com", "2125551234")));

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
        mvc.perform(register("Jane Doe").with(csrf()))
                .andExpect(redirectedUrl("/")).andExpect(flash().attribute("registered", true));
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

    private static MockHttpServletRequestBuilder register(String name) {
        return post("/members").param("name", name).param("email", "jane@x.com").param("phoneNumber", "2125551234");
    }
}
