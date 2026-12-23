package com.kitchensink.web;

import com.kitchensink.security.Roles;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Tells the page header to link to the demo page, but only where it exists and only for admins. */
@ControllerAdvice(assignableTypes = {MemberPageController.class, BehindTheScenesController.class})
@Profile("local")
public class BehindTheScenesLink {

    @ModelAttribute("showBehindTheScenes")
    boolean showBehindTheScenes(HttpServletRequest request) {
        return request.isUserInRole(Roles.ADMIN);
    }
}
