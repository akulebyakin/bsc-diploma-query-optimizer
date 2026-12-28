package io.github.akulebyakin.qopt.api.testsupport;

import java.util.Arrays;
import java.util.stream.Stream;

import jakarta.servlet.http.Cookie;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Keeps the session of a browser between requests: the sessions are in Redis, so a MockHttpSession has no effect. */
public final class SessionCookie implements RequestPostProcessor {

    private Cookie cookie;

    @Override
    public MockHttpServletRequest postProcessRequest(MockHttpServletRequest request) {
        if (cookie != null) {
            add(request, cookie);
        }
        return request;
    }

    /** Adds a cookie to those that the request already has. */
    static void add(MockHttpServletRequest request, Cookie cookie) {
        request.setCookies(Stream.concat(request.getCookies() == null ? Stream.empty()
                : Arrays.stream(request.getCookies()), Stream.of(cookie)).toArray(Cookie[]::new));
    }

    /** Takes the cookie that an answer sets. */
    public MvcResult keep(MvcResult result) {
        Cookie set = result.getResponse().getCookie("SESSION");
        if (set != null) {
            cookie = set;
        }
        return result;
    }
}
