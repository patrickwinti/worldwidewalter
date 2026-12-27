package ch.worldwidewalter.ratelimit;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletRequestWrapper;
import jakarta.servlet.http.HttpServletRequest;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Works out which client a request comes from, for rate limiting.
 *
 * <p>The app runs behind Caddy, so the socket peer is the proxy and the client is in
 * {@code X-Forwarded-For}. That header is only believed when the socket peer is one of the
 * {@code rate-limit.trusted-proxies}, and it is read from the right: each proxy appends the
 * address it received the connection from, so the rightmost hop that is not a trusted proxy is
 * the address that connected to our proxy. Anything left of it was written by the client and is
 * ignored, which is what keeps the client from choosing their own rate-limit bucket.
 *
 * <p>Deliberately not {@code request.getRemoteAddr()} after Spring's {@code ForwardedHeaderFilter}
 * ({@code server.forward-headers-strategy=framework}): that filter takes the leftmost
 * {@code X-Forwarded-For} hop, and honours the RFC 7239 {@code Forwarded} header, which Caddy
 * passes through untouched. Both are client-controlled. The resolver therefore reads the
 * container's original request underneath any wrapper, whatever order the filters run in.
 */
public class ClientIpResolver {
    static final String FORWARDED_FOR = "X-Forwarded-For";
    /** An IPv6 client usually controls a whole /64, so it is limited as one. */
    private static final int IPV6_CLIENT_PREFIX_BYTES = 8;

    private final List<IpRange> trustedProxies;

    /**
     * @param trustedProxies the reverse proxies whose {@code X-Forwarded-For} is believed
     */
    public ClientIpResolver(List<IpRange> trustedProxies) {
        this.trustedProxies = List.copyOf(trustedProxies);
    }

    /**
     * The client's address as seen by the outermost trusted proxy.
     *
     * @param request the (possibly wrapped) request
     * @return the client address, or empty if the container did not report a usable socket peer
     */
    public Optional<InetAddress> resolve(HttpServletRequest request) {
        ServletRequest original = unwrap(request);
        Optional<InetAddress> peer = IpRange.parseLiteral(original.getRemoteAddr());
        if (peer.isEmpty() || !isTrusted(peer.get())) {
            return peer;
        }
        InetAddress client = peer.get();
        for (String hop : forwardedHops(original)) {
            Optional<InetAddress> address = IpRange.parseLiteral(hop);
            if (address.isEmpty()) {
                // Garbage left of a trusted hop can only come from the client: stop at the last
                // address a trusted proxy vouched for.
                break;
            }
            client = address.get();
            if (!isTrusted(client)) {
                break;
            }
        }
        return Optional.of(client);
    }

    /**
     * The key under which the client is rate limited: the IPv4 address, or the /64 network of an
     * IPv6 address. Requests whose client cannot be determined share one key.
     *
     * @param request the (possibly wrapped) request
     * @return the rate-limit key
     */
    public String clientKey(HttpServletRequest request) {
        return resolve(request).map(ClientIpResolver::keyOf).orElse("unknown");
    }

    private static String keyOf(InetAddress address) {
        if (address instanceof Inet6Address) {
            byte[] bytes = address.getAddress();
            StringBuilder key = new StringBuilder();
            for (int i = 0; i < IPV6_CLIENT_PREFIX_BYTES; i += 2) {
                key.append(Integer.toHexString(((bytes[i] & 0xFF) << 8) | (bytes[i + 1] & 0xFF))).append(':');
            }
            return key.append(":/64").toString();
        }
        return address.getHostAddress();
    }

    private boolean isTrusted(InetAddress address) {
        return trustedProxies.stream().anyMatch(range -> range.contains(address));
    }

    /** All hops of every X-Forwarded-For header, rightmost (nearest) first. */
    private static List<String> forwardedHops(ServletRequest request) {
        List<String> hops = new ArrayList<>();
        if (request instanceof HttpServletRequest http && http.getHeaders(FORWARDED_FOR) != null) {
            Collections.list(http.getHeaders(FORWARDED_FOR))
                    .forEach(header -> hops.addAll(List.of(header.split(","))));
        }
        Collections.reverse(hops);
        return hops;
    }

    private static ServletRequest unwrap(ServletRequest request) {
        ServletRequest current = request;
        while (current instanceof ServletRequestWrapper wrapper) {
            current = wrapper.getRequest();
        }
        return current;
    }
}
