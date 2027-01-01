package com.myapp.Airports.support;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Request helpers for MVC slices that intentionally disable the filter chain. */
public final class SecurityTestSupport {

    private SecurityTestSupport() {
    }

    public static RequestPostProcessor authentication(Authentication authentication) {
        return request -> {
            SecurityContextHolder.getContext().setAuthentication(authentication);
            request.setAttribute("SPRING_SECURITY_CONTEXT", SecurityContextHolder.getContext());
            request.setUserPrincipal(authentication);
            return request;
        };
    }
}
