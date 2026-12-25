package com.rikkei.jobs.identity.service;

import com.rikkei.jobs.identity.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

/** Pass the refresh credential to the response advice, never to the JSON serializer. */
@Component
@RequestScope
@RequiredArgsConstructor
public class LoginSession {
    private final SessionService sessions;
    private final HttpServletRequest request;
    private SessionService.Grant issued;

    public String issue(User user) {
        issued = sessions.open(user, "1".equals(request.getHeader("X-Web-Session")));
        return issued.access();
    }

    public SessionService.Grant issued() {
        return issued;
    }
}
