package com.vaultbank.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Who is calling, from where: recorded with refresh tokens and in the audit log.
 * <p>
 * Behind a reverse proxy, getRemoteAddr() would be the proxy's IP. With
 * {@code server.forward-headers-strategy=native} (set by docker compose) Tomcat's RemoteIpValve
 * rewrites it from X-Forwarded-For before this code runs, trusting the header only when the
 * request comes from an internal proxy. Reading the header here directly would let any client
 * forge its IP, so this class deliberately never looks at it.
 */
public record ClientInfo(String ipAddress, String userAgent) {

    private static final int MAX_USER_AGENT_LENGTH = 255;

    public static ClientInfo from(HttpServletRequest request) {
        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        if (userAgent != null && userAgent.length() > MAX_USER_AGENT_LENGTH) {
            userAgent = userAgent.substring(0, MAX_USER_AGENT_LENGTH);
        }
        return new ClientInfo(request.getRemoteAddr(), userAgent);
    }

    /**
     * The caller of the HTTP request being handled on this thread, or {@link #unknown()} outside
     * a request (scheduled jobs). Lets the audit service record the IP without every service
     * method taking a ClientInfo parameter.
     */
    public static ClientInfo current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return from(attributes.getRequest());
        }
        return unknown();
    }

    public static ClientInfo unknown() {
        return new ClientInfo(null, null);
    }
}
