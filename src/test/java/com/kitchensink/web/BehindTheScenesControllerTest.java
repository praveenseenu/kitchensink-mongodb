package com.kitchensink.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import com.kitchensink.config.WebConfig;
import com.kitchensink.insights.MongoInsights;
import com.kitchensink.insights.MongoInsights.IndexDetails;
import com.kitchensink.insights.MongoInsights.QueryPlan;
import com.kitchensink.insights.MongoInsights.StoredMember;
import com.kitchensink.member.Member;
import com.kitchensink.member.MemberOrder;
import com.kitchensink.member.MemberPage;
import com.kitchensink.member.MemberService;
import com.kitchensink.security.SecurityConfig;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({BehindTheScenesController.class, MemberPageController.class})
@Import({SecurityConfig.class, WebConfig.class})
@ActiveProfiles("local")
class BehindTheScenesControllerTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private MongoInsights insights;
    @MockitoBean
    private MemberService members;
    @MockitoBean
    private UserDetailsService users;

    @BeforeEach
    void setUp() {
        when(insights.indexes()).thenReturn(List.of(new IndexDetails("uk_members_email", "{\"email\": 1}", true)));
        when(members.findPage(MemberOrder.BY_NAME, null, null, 10)).thenReturn(new MemberPage(List.of(), null, null));
        when(insights.validationRules()).thenReturn("{}");
        when(insights.memberListPlan(10)).thenReturn(new QueryPlan(List.of("IXSCAN", "FETCH"), "by_name", 1, 1, 1));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminSeesLiveDetailsSafelyEscaped() throws Exception {
        when(insights.newestMember()).thenReturn(new StoredMember(
                new Member(new ObjectId(), 1, "<b>Jane</b>", "jane@x.com", "2125551234"), "{ \"name\": \"<b>Jane</b>\" }"));

        mvc.perform(get("/behind-the-scenes"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("uk_members_email")))
                .andExpect(content().string(containsString("IXSCAN → FETCH")))
                .andExpect(content().string(containsString("No in-memory sort")))
                .andExpect(content().string(not(containsString("<b>Jane</b>"))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void worksWithoutMembersAndWarnsAboutAnInMemorySort() throws Exception {
        when(insights.memberListPlan(10)).thenReturn(new QueryPlan(List.of("COLLSCAN", "SORT"), null, 0, 0, 0));

        mvc.perform(get("/behind-the-scenes"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No registered members.")))
                .andExpect(content().string(containsString("MongoDB is sorting in memory")));
    }

    @Test
    @WithMockUser(roles = "USER")
    void userIsRefusedAndSeesNoLink() throws Exception {
        mvc.perform(get("/behind-the-scenes")).andExpect(status().isForbidden());
        mvc.perform(get("/")).andExpect(content().string(not(containsString("behind-the-scenes"))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminSeesTheLink() throws Exception {
        mvc.perform(get("/")).andExpect(content().string(containsString("/behind-the-scenes")));
    }
}
