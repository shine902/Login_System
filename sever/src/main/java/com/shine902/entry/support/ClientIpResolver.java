package com.shine902.entry.support;

import com.shine902.entry.config.AppProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 解析请求的真实客户端 IP，用于限流与审计。
 *
 * <p>X-Forwarded-For / X-Real-IP 是客户端可以随意填写的请求头，直接信任会让攻击者
 * 每次换一个伪造 IP 绕过限流、污染审计日志。因此：</p>
 * <ul>
 *   <li>只有 TCP 连接来源属于 {@code app.network.trusted-proxies}（可信反向代理）时才读取转发头；</li>
 *   <li>X-Forwarded-For 从右往左解析，跳过可信代理，取第一个不可信地址——
 *       最右侧是代理自己追加的真实来源，左侧部分可能是客户端伪造的；</li>
 *   <li>只接受 IP 字面量，绝不对请求头内容做 DNS 解析；</li>
 *   <li>其余情况一律使用 TCP 连接地址。</li>
 * </ul>
 */
@Component
public class ClientIpResolver {

    private static final Logger log = LoggerFactory.getLogger(ClientIpResolver.class);

    private static final String FORWARDED_FOR = "X-Forwarded-For";
    private static final String REAL_IP = "X-Real-IP";
    private static final Pattern IPV4 = Pattern.compile(
            "^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$");
    private static final Pattern IPV6_CHARS = Pattern.compile("^[0-9a-fA-F:.]+$");

    private final List<Cidr> trustedProxies;

    public ClientIpResolver(AppProperties properties) {
        this.trustedProxies = parseTrustedProxies(properties.getNetwork().getTrustedProxies());
        if (trustedProxies.isEmpty()) {
            log.info("未配置可信反向代理，客户端 IP 一律取 TCP 连接地址");
        } else {
            log.info("可信反向代理：{}", trustedProxies.stream().map(Cidr::text).toList());
            if (trustedProxies.stream().anyMatch(cidr -> cidr.prefix() == 0)) {
                log.warn("可信反向代理包含 /0 网段，任何客户端都能伪造 X-Forwarded-For，请仅用于调试");
            }
        }
    }

    public String resolve(HttpServletRequest request) {
        String rawRemote = request.getRemoteAddr();
        InetAddress remote = parseLiteral(rawRemote);
        if (remote == null) {
            return rawRemote;
        }
        if (!isTrusted(remote)) {
            return remote.getHostAddress();
        }

        List<String> hops = forwardedHops(request);
        if (!hops.isEmpty()) {
            InetAddress candidate = remote;
            for (int i = hops.size() - 1; i >= 0; i--) {
                InetAddress hop = parseLiteral(hops.get(i));
                if (hop == null) {
                    // 无法识别的值不可信，停在最近一个已确认的地址上
                    break;
                }
                candidate = hop;
                if (!isTrusted(hop)) {
                    break;
                }
            }
            return candidate.getHostAddress();
        }

        InetAddress realIp = parseLiteral(request.getHeader(REAL_IP));
        return (realIp != null ? realIp : remote).getHostAddress();
    }

    private boolean isTrusted(InetAddress address) {
        for (Cidr cidr : trustedProxies) {
            if (cidr.contains(address)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> forwardedHops(HttpServletRequest request) {
        Enumeration<String> headers = request.getHeaders(FORWARDED_FOR);
        if (headers == null) {
            return Collections.emptyList();
        }
        List<String> hops = new ArrayList<>();
        while (headers.hasMoreElements()) {
            String header = headers.nextElement();
            if (header == null) {
                continue;
            }
            for (String part : header.split(",")) {
                String hop = part.trim();
                if (!hop.isEmpty()) {
                    hops.add(hop);
                }
            }
        }
        return hops;
    }

    /**
     * 只解析 IP 字面量。IPv6 包上方括号再交给 InetAddress，确保非法值直接失败而不会触发 DNS 查询。
     */
    static InetAddress parseLiteral(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.startsWith("[") && text.endsWith("]")) {
            text = text.substring(1, text.length() - 1);
        }
        if (text.isEmpty() || text.length() > 64) {
            return null;
        }
        try {
            if (IPV4.matcher(text).matches()) {
                return InetAddress.getByName(text);
            }
            if (text.indexOf(':') >= 0 && IPV6_CHARS.matcher(text).matches()) {
                return InetAddress.getByName("[" + text + "]");
            }
        } catch (UnknownHostException ex) {
            return null;
        }
        return null;
    }

    static List<Cidr> parseTrustedProxies(String config) {
        List<Cidr> result = new ArrayList<>();
        if (config == null || config.isBlank()) {
            return result;
        }
        for (String entry : config.split(",")) {
            String text = entry.trim();
            if (!text.isEmpty()) {
                result.add(Cidr.parse(text));
            }
        }
        return List.copyOf(result);
    }

    record Cidr(byte[] network, int prefix, String text) {

        static Cidr parse(String text) {
            String[] parts = text.split("/", -1);
            if (parts.length > 2) {
                throw invalid(text);
            }
            InetAddress address = parseLiteral(parts[0]);
            if (address == null) {
                throw invalid(text);
            }
            byte[] bytes = address.getAddress();
            int maxPrefix = bytes.length * 8;
            int prefix = maxPrefix;
            if (parts.length == 2) {
                try {
                    prefix = Integer.parseInt(parts[1].trim());
                } catch (NumberFormatException ex) {
                    throw invalid(text);
                }
                if (prefix < 0 || prefix > maxPrefix) {
                    throw invalid(text);
                }
            }
            return new Cidr(bytes, prefix, text);
        }

        boolean contains(InetAddress address) {
            byte[] bytes = address.getAddress();
            if (bytes.length != network.length) {
                return false;
            }
            int fullBytes = prefix / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (bytes[i] != network[i]) {
                    return false;
                }
            }
            int remainingBits = prefix % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = (0xFF << (8 - remainingBits)) & 0xFF;
            return (bytes[fullBytes] & mask) == (network[fullBytes] & mask);
        }

        private static IllegalStateException invalid(String text) {
            return new IllegalStateException(
                    "app.network.trusted-proxies（APP_TRUSTED_PROXIES）包含无效的 IP 或网段：" + text);
        }
    }
}
