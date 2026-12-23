package com.kitchensink.web;

import com.kitchensink.member.EmailAlreadyRegisteredException;
import com.kitchensink.member.MemberRegistrationRequest;
import com.kitchensink.member.MemberService;
import com.kitchensink.security.Roles;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The registration page. Replaces the legacy JSF view and its {@code MemberController} backing bean. */
@Controller
public class MemberPageController {

    private static final String FORM = "newMember";

    private final MemberService members;

    public MemberPageController(MemberService members) {
        this.members = members;
    }

    @GetMapping("/")
    public String index(Model model, HttpServletRequest request) {
        model.addAttribute(FORM, MemberRegistrationRequest.empty());
        return page(model, request);
    }

    @PostMapping("/members")
    public String register(@Valid @ModelAttribute(FORM) MemberRegistrationRequest newMember, BindingResult binding,
            Model model, HttpServletRequest request, RedirectAttributes redirect) {
        if (!binding.hasErrors()) {
            try {
                members.register(newMember);
                redirect.addFlashAttribute("registered", true);
                // Redirecting means a browser refresh cannot submit the form twice.
                return "redirect:/";
            } catch (EmailAlreadyRegisteredException e) {
                binding.rejectValue("email", "email.taken", e.getMessage());
            }
        }
        return page(model, request);
    }

    private String page(Model model, HttpServletRequest request) {
        model.addAttribute("members", members.findAll());
        model.addAttribute("canRegister", request.isUserInRole(Roles.ADMIN));
        model.addAttribute("username", request.getRemoteUser());
        return "index";
    }
}
