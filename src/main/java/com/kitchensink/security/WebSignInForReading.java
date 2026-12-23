package com.kitchensink.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.context.DeferredSecurityContext;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpRequestResponseHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

/**
 * Lets someone who is signed in to the web pages open the REST links on them, without the browser
 * asking for a password again. The session counts for GET only: browsers send its cookie by
 * themselves, so accepting it for a write would allow cross-site request forgery. The API never
 * creates or changes a session.
 */
class WebSignInForReading implements SecurityContextRepository {

    private final SecurityContextRepository session = new HttpSessionSecurityContextRepository();
    private final SecurityContextRepository request = new RequestAttributeSecurityContextRepository();

    @Override
    public DeferredSecurityContext loadDeferredContext(HttpServletRequest servletRequest) {
        return source(servletRequest).loadDeferredContext(servletRequest);
    }

    @Override
    @Deprecated
    public SecurityContext loadContext(HttpRequestResponseHolder holder) {
        return loadDeferredContext(holder.getRequest()).get();
    }

    @Override
    public void saveContext(SecurityContext context, HttpServletRequest servletRequest, HttpServletResponse response) {
        request.saveContext(context, servletRequest, response);
    }

    @Override
    public boolean containsContext(HttpServletRequest servletRequest) {
        return source(servletRequest).containsContext(servletRequest);
    }

    private SecurityContextRepository source(HttpServletRequest servletRequest) {
        boolean reading = HttpMethod.GET.matches(servletRequest.getMethod());
        return reading && !request.containsContext(servletRequest) ? session : request;
    }
}
