package com.shine902.entry.support;

import com.shine902.entry.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientIpResolverTest {

    private static ClientIpResolver resolver(String trustedProxies) {
        AppProperties properties = new AppProperties();
        properties.getNetwork().setTrustedProxies(trustedProxies);
        return new ClientIpResolver(properties);
    }

    private static MockHttpServletRequest request(String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        return request;
    }

    @Test
    void ignoresForwardedHeadersFromUntrustedClient() {
        MockHttpServletRequest request = request("203.0.113.7");
        request.addHeader("X-Forwarded-For", "1.2.3.4");
        request.addHeader("X-Real-IP", "5.6.7.8");

        assertThat(resolver("127.0.0.1,::1").resolve(request)).isEqualTo("203.0.113.7");
    }

    @Test
    void privateNetworkClientIsNotTrustedByDefault() {
        // 局域网真机直连（例如手机 10.x）也不能伪造来源
        MockHttpServletRequest request = request("10.160.1.23");
        request.addHeader("X-Forwarded-For", "8.8.8.8");

        assertThat(resolver("127.0.0.1,::1").resolve(request)).isEqualTo("10.160.1.23");
    }

    @Test
    void usesRightmostUntrustedHopBehindTrustedProxy() {
        // 客户端伪造了 1.1.1.1，Nginx 追加了真实来源 198.51.100.9
        MockHttpServletRequest request = request("127.0.0.1");
        request.addHeader("X-Forwarded-For", "1.1.1.1, 198.51.100.9");

        assertThat(resolver("127.0.0.1").resolve(request)).isEqualTo("198.51.100.9");
    }

    @Test
    void skipsChainOfTrustedProxies() {
        MockHttpServletRequest request = request("127.0.0.1");
        request.addHeader("X-Forwarded-For", "9.9.9.9, 198.51.100.9, 10.0.3.4");

        assertThat(resolver("127.0.0.1, 10.0.0.0/8").resolve(request)).isEqualTo("198.51.100.9");
    }

    @Test
    void combinesMultipleForwardedForHeadersInOrder() {
        MockHttpServletRequest request = request("127.0.0.1");
        request.addHeader("X-Forwarded-For", "9.9.9.9");
        request.addHeader("X-Forwarded-For", "198.51.100.9");

        assertThat(resolver("127.0.0.1").resolve(request)).isEqualTo("198.51.100.9");
    }

    @Test
    void stopsAtUnparseableHopWithoutDnsLookup() {
        MockHttpServletRequest request = request("127.0.0.1");
        request.addHeader("X-Forwarded-For", "evil.example.com");

        assertThat(resolver("127.0.0.1").resolve(request)).isEqualTo("127.0.0.1");
    }

    @Test
    void usesRealIpHeaderOnlyFromTrustedProxy() {
        MockHttpServletRequest trusted = request("127.0.0.1");
        trusted.addHeader("X-Real-IP", "198.51.100.9");
        assertThat(resolver("127.0.0.1").resolve(trusted)).isEqualTo("198.51.100.9");

        MockHttpServletRequest untrusted = request("203.0.113.7");
        untrusted.addHeader("X-Real-IP", "198.51.100.9");
        assertThat(resolver("127.0.0.1").resolve(untrusted)).isEqualTo("203.0.113.7");
    }

    @Test
    void supportsIpv6LoopbackProxy() {
        MockHttpServletRequest request = request("0:0:0:0:0:0:0:1");
        request.addHeader("X-Forwarded-For", "2001:db8::42");

        assertThat(resolver("::1").resolve(request)).isEqualTo("2001:db8:0:0:0:0:0:42");
    }

    @Test
    void emptyTrustListAlwaysUsesConnectionAddress() {
        MockHttpServletRequest request = request("127.0.0.1");
        request.addHeader("X-Forwarded-For", "198.51.100.9");

        assertThat(resolver("").resolve(request)).isEqualTo("127.0.0.1");
    }

    @Test
    void matchesCidrBoundaries() {
        ClientIpResolver.Cidr cidr = ClientIpResolver.Cidr.parse("172.16.0.0/12");
        assertThat(cidr.contains(ClientIpResolver.parseLiteral("172.31.255.255"))).isTrue();
        assertThat(cidr.contains(ClientIpResolver.parseLiteral("172.32.0.0"))).isFalse();
        assertThat(cidr.contains(ClientIpResolver.parseLiteral("::1"))).isFalse();
    }

    @Test
    void rejectsInvalidTrustedProxyConfig() {
        assertThatThrownBy(() -> resolver("127.0.0.1, not-an-ip"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not-an-ip");
        assertThatThrownBy(() -> resolver("10.0.0.0/33"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void parseLiteralOnlyAcceptsIpLiterals() {
        assertThat(ClientIpResolver.parseLiteral("192.168.1.1")).isNotNull();
        assertThat(ClientIpResolver.parseLiteral("[2001:db8::1]")).isNotNull();
        assertThat(ClientIpResolver.parseLiteral("localhost")).isNull();
        assertThat(ClientIpResolver.parseLiteral("1.2.3.4:8080")).isNull();
        assertThat(ClientIpResolver.parseLiteral("256.1.1.1")).isNull();
        assertThat(ClientIpResolver.parseLiteral("unknown")).isNull();
    }
}
