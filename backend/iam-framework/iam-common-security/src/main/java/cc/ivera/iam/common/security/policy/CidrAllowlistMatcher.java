package cc.ivera.iam.common.security.policy;

import java.net.InetAddress;
import java.util.List;

/**
 * DEF-189: Pure Java IPv4/IPv6 CIDR allowlist evaluator (Fail-Closed on malformed CIDR or IP).
 * An empty allowlist means no IP restriction is configured.
 */
public final class CidrAllowlistMatcher {

    private CidrAllowlistMatcher() {
    }

    public static boolean isAllowed(String clientIp, List<String> allowedCidrs) {
        if (allowedCidrs == null || allowedCidrs.isEmpty()) {
            return true;
        }
        if (clientIp == null || clientIp.isBlank()) {
            return false;
        }
        byte[] addressBytes;
        try {
            addressBytes = InetAddress.getByName(clientIp.trim()).getAddress();
        } catch (Exception ex) {
            return false;
        }
        for (String rawCidr : allowedCidrs) {
            if (rawCidr == null || rawCidr.isBlank()) {
                continue;
            }
            if (matchesSingle(addressBytes, rawCidr.trim())) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesSingle(byte[] clientBytes, String cidr) {
        int slash = cidr.indexOf('/');
        String networkPart = slash >= 0 ? cidr.substring(0, slash) : cidr;
        int prefixLength;
        byte[] networkBytes;
        try {
            networkBytes = InetAddress.getByName(networkPart).getAddress();
            if (networkBytes.length != clientBytes.length) {
                return false;
            }
            int maxBits = networkBytes.length * 8;
            prefixLength = slash >= 0 ? Integer.parseInt(cidr.substring(slash + 1)) : maxBits;
            if (prefixLength < 0 || prefixLength > maxBits) {
                return false;
            }
        } catch (Exception ex) {
            return false;
        }
        int fullBytes = prefixLength / 8;
        int remainingBits = prefixLength % 8;
        for (int i = 0; i < fullBytes; i++) {
            if (clientBytes[i] != networkBytes[i]) {
                return false;
            }
        }
        if (remainingBits > 0) {
            int mask = 0xFF << (8 - remainingBits);
            return (clientBytes[fullBytes] & mask) == (networkBytes[fullBytes] & mask);
        }
        return true;
    }
}
