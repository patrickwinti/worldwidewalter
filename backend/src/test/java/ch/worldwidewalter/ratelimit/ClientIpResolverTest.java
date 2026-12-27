package ch.worldwidewalter.ratelimit;

import jakarta.servlet.http.HttpServletRequestWrapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ClientIpResolverTest {
    private static final String CADDY = "172.18.0.2";
    private final ClientIpResolver resolver = new ClientIpResolver(
            List.of(IpRange.parse("127.0.0.0/8"), IpRange.parse("10.0.0.0/8"), IpRange.parse("172.16.0.0/12"),
                    IpRange.parse("fc00::/7")));

    private static MockHttpServletRequest request(String peer, String... forwardedFor) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(peer);
        for (String header : forwardedFor) {
            request.addHeader(ClientIpResolver.FORWARDED_FOR, header);
        }
        return request;
    }

    @Test
    void directClientIsItsSocketPeer() {
        assertEquals("203.0.113.9", resolver.identify(request("203.0.113.9")).key());
    }

    @Test
    void untrustedPeerCannotClaimAnotherAddress() {
        assertEquals("203.0.113.9", resolver.identify(request("203.0.113.9", "198.51.100.1")).key());
    }

    @Test
    void trustedProxyNamesTheClient() {
        assertEquals("203.0.113.9", resolver.identify(request(CADDY, "203.0.113.9")).key());
    }

    @Test
    void addressesTheClientPrependedAreIgnored() {
        // The client sent "X-Forwarded-For: 198.51.100.1", Caddy appended the real peer.
        assertEquals("203.0.113.9", resolver.identify(request(CADDY, "198.51.100.1, 203.0.113.9")).key());
        assertEquals("203.0.113.9", resolver.identify(request(CADDY, "198.51.100.1", "203.0.113.9")).key());
    }

    @Test
    void trustedHopsAreSkipped() {
        // Two proxies in a row: the nearest untrusted hop is the client.
        assertEquals("203.0.113.9", resolver.identify(request(CADDY, "198.51.100.1, 203.0.113.9, 10.0.0.5")).key());
        // Only trusted hops: the outermost of them is the best we know.
        assertEquals("10.0.0.5", resolver.identify(request(CADDY, "10.0.0.5")).key());
    }

    @Test
    void garbageNextToTheProxyFallsBackToTheProxy() {
        assertEquals(CADDY, resolver.identify(request(CADDY, "not-an-ip")).key());
        assertEquals("203.0.113.9", resolver.identify(request(CADDY, "garbage, 203.0.113.9")).key());
    }

    @Test
    void trustedPeerWithoutHeaderIsTheClient() {
        assertEquals("127.0.0.1", resolver.identify(request("127.0.0.1")).key());
    }

    @Test
    void ipv6ClientsAreLimitedPerSlash64() {
        assertEquals("2001:db8:1:2::/64", resolver.identify(request("2001:db8:1:2:aaaa::1")).key());
        assertEquals("2001:db8:1:2::/64", resolver.identify(request(CADDY, "2001:db8:1:2:ffff::9")).key());
    }

    @Test
    void unusablePeerSharesOneKey() {
        assertEquals("unknown", resolver.identify(request("")).key());
    }

    @Test
    void readsTheOriginalRequestUnderneathWrappers() {
        // What ForwardedHeaderFilter hands on: a wrapper that reports the leftmost, client-chosen
        // X-Forwarded-For hop as the remote address and hides the header.
        var original = request(CADDY, "198.51.100.1, 203.0.113.9");
        var wrapped = new HttpServletRequestWrapper(original) {
            @Override
            public String getRemoteAddr() {
                return "198.51.100.1";
            }

            @Override
            public String getHeader(String name) {
                return null;
            }
        };
        assertEquals("203.0.113.9", resolver.identify(wrapped).key());
    }

    @Test
    void aPublicAddressIsOneClient() {
        assertFalse(resolver.identify(request(CADDY, "203.0.113.9")).shared());
        assertFalse(resolver.identify(request(CADDY, "2001:db8:1:2:ffff::9")).shared());
    }

    @Test
    void aGatewayOrUnknownAddressStandsForManyClients() {
        // An IPv6 visitor relayed into the IPv4-only Docker network: Caddy sees the gateway.
        assertEquals(new ClientIpResolver.Client("172.19.0.1", true),
                resolver.identify(request("172.19.0.3", "172.19.0.1")));
        assertTrue(resolver.identify(request("")).shared());
    }
}
