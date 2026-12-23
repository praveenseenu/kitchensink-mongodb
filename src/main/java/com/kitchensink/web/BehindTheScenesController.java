package com.kitchensink.web;

import com.kitchensink.insights.MongoInsights;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Demo page showing what the migration changed under the covers. Exists only in the "local" profile. */
@Controller
@Profile("local")
public class BehindTheScenesController {

    private final MongoInsights insights;

    public BehindTheScenesController(MongoInsights insights) {
        this.insights = insights;
    }

    @GetMapping("/behind-the-scenes")
    public String behindTheScenes(Model model, HttpServletRequest request) {
        model.addAttribute("username", request.getRemoteUser());
        model.addAttribute("newest", insights.newestMember());
        model.addAttribute("indexes", insights.indexes());
        model.addAttribute("validationRules", insights.validationRules());
        model.addAttribute("plan", insights.memberListPlan(MemberPageController.PAGE_SIZE));
        return "behind-the-scenes";
    }
}
