package ch.worldwidewalter.ratelimit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Wires the flood protection: the HTTP {@link RateLimitFilter} and the
 * {@link StompRateLimitInterceptor} that {@code WebSocketConfig} adds to the inbound channel.
 * {@code rate-limit.enabled=false} leaves both out.
 */
@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
@ConditionalOnProperty(name = "rate-limit.enabled", havingValue = "true")
public class RateLimitConfiguration {

    /**
     * @param properties the configured trusted proxies
     * @return the resolver shared by the HTTP limits
     */
    @Bean
    public ClientIpResolver clientIpResolver(RateLimitProperties properties) {
        return new ClientIpResolver(properties.trustedProxies().stream().map(IpRange::parse).toList());
    }

    /**
     * The filter itself, as a bean of its own so its scheduled eviction runs.
     *
     * @param properties       the limits
     * @param clientIpResolver the client IP resolver
     * @return the filter
     */
    @Bean
    public RateLimitFilter rateLimitFilter(RateLimitProperties properties, ClientIpResolver clientIpResolver) {
        return new RateLimitFilter(properties, clientIpResolver);
    }

    /**
     * Registers the filter ahead of everything expensive, but behind Spring's
     * {@code ForwardedHeaderFilter}, so it matches the same path as the controllers do, and behind
     * {@code SecurityHeadersFilter}, so a refusal carries the security headers too.
     *
     * @param filter the filter
     * @return the filter registration
     */
    @Bean
    public FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(RateLimitFilter filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return registration;
    }

    /**
     * @param properties the limits
     * @return the per-session STOMP frame limit
     */
    @Bean
    public StompRateLimitInterceptor stompRateLimitInterceptor(RateLimitProperties properties) {
        return new StompRateLimitInterceptor(properties);
    }
}
