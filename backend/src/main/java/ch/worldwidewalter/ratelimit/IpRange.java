package ch.worldwidewalter.ratelimit;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.Optional;

/**
 * A block of IP addresses in CIDR notation ({@code 10.0.0.0/8}, {@code fc00::/7}), or a single
 * address. Parsing never triggers a DNS lookup: only IP literals are accepted.
 */
public final class IpRange {
    private final byte[] network;
    private final int prefixLength;

    private IpRange(byte[] network, int prefixLength) {
        this.network = network;
        this.prefixLength = prefixLength;
    }

    /**
     * Parses a range such as {@code 172.16.0.0/12} or a single address such as {@code ::1}.
     *
     * @param cidr the range
     * @return the range
     * @throws IllegalArgumentException if it is not an IP literal with a valid prefix length
     */
    public static IpRange parse(String cidr) {
        String[] parts = cidr.trim().split("/", 2);
        InetAddress address = parseLiteral(parts[0])
                .orElseThrow(() -> new IllegalArgumentException("Not an IP address range: " + cidr));
        int maxPrefix = address.getAddress().length * 8;
        int prefix;
        try {
            prefix = parts.length == 2 ? Integer.parseInt(parts[1]) : maxPrefix;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not an IP address range: " + cidr, e);
        }
        if (prefix < 0 || prefix > maxPrefix) {
            throw new IllegalArgumentException("Invalid prefix length in " + cidr);
        }
        return new IpRange(address.getAddress(), prefix);
    }

    /**
     * Parses an IP literal (IPv4, IPv6, optionally in brackets) without ever resolving a host name.
     * IPv4-mapped IPv6 addresses come back as their IPv4 address.
     *
     * @param value the text to parse, e.g. a hop of {@code X-Forwarded-For}
     * @return the address, or empty if the text is not an IP literal
     */
    public static Optional<InetAddress> parseLiteral(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String literal = value.trim();
        if (literal.startsWith("[") && literal.endsWith("]")) {
            literal = literal.substring(1, literal.length() - 1);
        }
        int zone = literal.indexOf('%');
        if (zone >= 0) {
            literal = literal.substring(0, zone);
        }
        try {
            // ofLiteral, unlike getByName, never falls back to a DNS lookup.
            return Optional.of(InetAddress.ofLiteral(literal));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * @param address the address to test
     * @return true if the address lies in this range (an IPv4 address never matches an IPv6
     * range and vice versa)
     */
    public boolean contains(InetAddress address) {
        byte[] candidate = address.getAddress();
        if (candidate.length != network.length) {
            return false;
        }
        int fullBytes = prefixLength / 8;
        if (!Arrays.equals(candidate, 0, fullBytes, network, 0, fullBytes)) {
            return false;
        }
        int remainingBits = prefixLength % 8;
        if (remainingBits == 0) {
            return true;
        }
        int mask = 0xFF << (8 - remainingBits);
        return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
    }
}
