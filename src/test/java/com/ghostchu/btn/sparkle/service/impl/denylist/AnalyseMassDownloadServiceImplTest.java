package com.ghostchu.btn.sparkle.service.impl.denylist;

import com.ghostchu.btn.sparkle.util.IPAddressUtil;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnalyseMassDownloadServiceImplTest {
    private final AnalyseMassDownloadServiceImpl service =
            new AnalyseMassDownloadServiceImpl();

    @Test
    void formatsIpv4HostWithoutPrefixAndKeepsSubnets() {
        assertEquals(
                "192.0.2.1",
                service.formatRuleAddress(IPAddressUtil.getIPAddress("192.0.2.1/32"))
        );
        assertEquals(
                "192.0.2.0/24",
                service.formatRuleAddress(IPAddressUtil.getIPAddress("192.0.2.0/24"))
        );
        assertEquals(
                "2001:db8::/56",
                service.formatRuleAddress(IPAddressUtil.getIPAddress("2001:db8::/56"))
        );
    }

    @Test
    void computesInetRangeBoundsForHostsAndSubnets() {
        var helper = new AnalyseMassDownloadServiceImpl() {
            Pair<String, String> bounds(String ip) {
                return toInetRangeBounds(IPAddressUtil.getIPAddress(ip));
            }
        };
        assertEquals(Pair.of("192.0.2.1", "192.0.2.1"), helper.bounds("192.0.2.1/32"));
        assertEquals(Pair.of("192.0.2.0", "192.0.2.255"), helper.bounds("192.0.2.0/24"));
        assertEquals(
                Pair.of("2001:db8::", "2001:db8::ff:ffff:ffff:ffff:ffff"),
                helper.bounds("2001:db8::/56")
        );
    }
}
