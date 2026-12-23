package com.kitchensink.web;

import com.kitchensink.member.EmailAlreadyRegisteredException;
import com.kitchensink.member.InvalidPageException;
import com.kitchensink.member.Member;
import com.kitchensink.member.MemberOrder;
import com.kitchensink.member.MemberPage;
import com.kitchensink.member.MemberRegistrationRequest;
import com.kitchensink.member.MemberService;
import com.kitchensink.security.Roles;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The registration page. Replaces the legacy JSF view and its {@code MemberController} backing bean. */
@Controller
public class MemberPageController {

    static final int PAGE_SIZE = 10;

    private static final String REGISTERED_NUMBER = "registeredNumber";
    private static final String FORM = "newMember";

    private final MemberService members;

    public MemberPageController(MemberService members) {
        this.members = members;
    }

    @GetMapping("/")
    public String index(@RequestParam(defaultValue = "name") String sort,
            @RequestParam(required = false) String after, @RequestParam(required = false) String before,
            Model model, HttpServletRequest request) {
        model.addAttribute(FORM, MemberRegistrationRequest.empty());
        if (model.getAttribute(REGISTERED_NUMBER) instanceof Long number) {
            Member registered = members.findByNumber(number);
            model.addAttribute("registered", registered);
            return page(members.findPageShowing(registered, PAGE_SIZE), MemberOrder.BY_NAME, model, request);
        }
        MemberOrder order = MemberOrder.parse(sort);
        return page(members.findPage(order, after, before, PAGE_SIZE), order, model, request);
    }

    /** A mistyped or outdated page link leads back to the first page. */
    @ExceptionHandler(InvalidPageException.class)
    String unknownPage() {
        return "redirect:/";
    }

    @PostMapping("/members")
    public String register(@Valid @ModelAttribute(FORM) MemberRegistrationRequest newMember, BindingResult binding,
            Model model, HttpServletRequest request, RedirectAttributes redirect) {
        if (!binding.hasErrors()) {
            try {
                Member member = members.register(newMember);
                redirect.addFlashAttribute(REGISTERED_NUMBER, member.number());
                // Redirecting means a browser refresh cannot submit the form twice.
                return "redirect:/";
            } catch (EmailAlreadyRegisteredException e) {
                binding.rejectValue("email", "email.taken", e.getMessage());
            }
        }
        return page(members.findPage(MemberOrder.BY_NAME, null, null, PAGE_SIZE), MemberOrder.BY_NAME, model, request);
    }

    private String page(MemberPage page, MemberOrder order, Model model, HttpServletRequest request) {
        model.addAttribute("page", page);
        model.addAttribute("order", order);
        model.addAttribute("total", members.count());
        model.addAttribute("canRegister", request.isUserInRole(Roles.ADMIN));
        model.addAttribute("username", request.getRemoteUser());
        return "index";
    }
}
