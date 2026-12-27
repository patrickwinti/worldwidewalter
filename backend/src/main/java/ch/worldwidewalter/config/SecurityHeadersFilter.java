package ch.worldwidewalter.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Adds the security headers to every response, so they do not depend on the reverse proxy.
 * <p>
 * The order places it right behind Spring's {@code ForwardedHeaderFilter} (highest precedence):
 * {@link HttpServletRequest#isSecure()} then reflects the scheme the browser used, and responses
 * that a later filter ends early (such as {@link HttpsRedirectFilter}) carry the headers too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    /**
     * What the built Angular app needs, and nothing else.
     * <ul>
     *   <li>{@code style-src 'unsafe-inline'}: Angular adds component styles as {@code <style>}
     *       elements at runtime, and the static {@code index.html} cannot carry a nonce.</li>
     *   <li>{@code script-src} stays without it, which is why {@code angular.json} turns off
     *       {@code inlineCritical}: that would load the stylesheet through an inline
     *       {@code onload} handler.</li>
     *   <li>{@code connect-src 'self'} covers the REST API and the {@code /ws} WebSocket.</li>
     *   <li>The Google hosts serve the web fonts (the stylesheet host only in dev builds; the
     *       production build inlines that stylesheet).</li>
     * </ul>
     */
    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
            "font-src 'self' https://fonts.gstatic.com",
            "img-src 'self' data:",
            "connect-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    /** One year, for this host only: neither {@code includeSubDomains} nor {@code preload}. */
    static final String STRICT_TRANSPORT_SECURITY = "max-age=31536000";

    @Override
    protected void doFilterInternal(HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        response.setHeader("Content-Security-Policy", CONTENT_SECURITY_POLICY);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        // The same as frame-ancestors 'none', for browsers that do not know the directive.
        response.setHeader("X-Frame-Options", "DENY");
        if (request.isSecure()) {
            response.setHeader("Strict-Transport-Security", STRICT_TRANSPORT_SECURITY);
        }
        filterChain.doFilter(request, response);
    }
}
