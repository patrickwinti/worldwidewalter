package ch.worldwidewalter.ratelimit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.Inet4Address;
import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.*;

class IpRangeTest {

    private static InetAddress ip(String literal) {
        return IpRange.parseLiteral(literal).orElseThrow();
    }

    @Test
    void containsAddressesOfAnIpv4Range() {
        var range = IpRange.parse("172.16.0.0/12");
        assertTrue(range.contains(ip("172.16.0.1")));
        assertTrue(range.contains(ip("172.31.255.255")));
        assertFalse(range.contains(ip("172.32.0.0")));
        assertFalse(range.contains(ip("8.8.8.8")));
    }

    @Test
    void containsAddressesOfAnIpv6Range() {
        var range = IpRange.parse("fc00::/7");
        assertTrue(range.contains(ip("fd12:3456::1")));
        assertFalse(range.contains(ip("2001:db8::1")));
        assertFalse(range.contains(ip("10.0.0.1")), "IPv4 never matches an IPv6 range");
    }

    @Test
    void singleAddressIsAFullLengthRange() {
        var range = IpRange.parse("::1");
        assertTrue(range.contains(ip("::1")));
        assertFalse(range.contains(ip("::2")));
        assertTrue(IpRange.parse("0.0.0.0/0").contains(ip("203.0.113.9")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"example.com/8", "10.0.0.0/33", "10.0.0.0/x", "::1/129", ""})
    void rejectsInvalidRanges(String cidr) {
        assertThrows(IllegalArgumentException.class, () -> IpRange.parse(cidr));
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "example.com", "999.1.1.1", "1.2.3.4:80", "unknown", "", " "})
    void parseLiteralAcceptsOnlyIpLiterals(String value) {
        assertTrue(IpRange.parseLiteral(value).isEmpty());
    }

    @Test
    void parseLiteralUnwrapsBracketsZonesAndMappedAddresses() {
        assertEquals(ip("2001:db8::1"), ip("[2001:db8::1]"));
        assertEquals(ip("fe80::1"), ip("fe80::1%eth0"));
        assertInstanceOf(Inet4Address.class, ip("::ffff:203.0.113.9"));
        assertTrue(IpRange.parseLiteral(null).isEmpty());
    }
}
