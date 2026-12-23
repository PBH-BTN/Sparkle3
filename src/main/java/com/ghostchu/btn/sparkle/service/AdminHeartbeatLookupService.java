package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.HeartbeatLookupModels.ApplicationMatch;
import com.ghostchu.btn.sparkle.controller.admin.dto.HeartbeatLookupModels.IpMatch;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import com.google.common.net.InetAddresses;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AdminHeartbeatLookupService {
    private static final Pattern IP_OR_CIDR = Pattern.compile("([0-9a-fA-F:.]+)(?:/([0-9]{1,3}))?");

    private final UserAppsHeartbeatMapper mapper;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<ApplicationMatch> lookup(String ip, int page, int size) throws BusinessException {
        String scope = parseScope(ip);
        int current = Math.max(1, page);
        int limit = Math.clamp(size, 1, 100);
        long offset = (current - 1L) * limit;
        long total = mapper.countMatchingApplications(scope);
        List<ApplicationMatch> records = offset < total ? mapper.selectMatchingApplications(scope, offset, limit) : List.of();
        return new PageResult<>(records, current, limit, total, Math.ceilDiv(total, limit));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<IpMatch> lookupIps(String appId, int page, int size) throws BusinessException {
        String normalizedAppId = parseAppId(appId);
        int current = Math.max(1, page);
        int limit = Math.clamp(size, 1, 100);
        long offset = (current - 1L) * limit;
        long total = mapper.countMatchingIps(normalizedAppId);
        List<IpMatch> records = offset < total ? mapper.selectMatchingIps(normalizedAppId, offset, limit) : List.of();
        return new PageResult<>(records, current, limit, total, Math.ceilDiv(total, limit));
    }

    private static String parseAppId(String input) throws BusinessException {
        String value = input == null ? "" : input.strip();
        if (value.isEmpty() || value.length() > 128) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Enter a valid application ID");
        }
        return value;
    }

    private static String parseScope(String input) throws BusinessException {
        String value = input.strip();
        var matcher = IP_OR_CIDR.matcher(value);
        if (value.length() > 49 || !matcher.matches() || !InetAddresses.isInetAddress(matcher.group(1))) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Enter a valid IP address or CIDR");
        }
        String host = matcher.group(1);
        boolean ipv6 = host.indexOf(':') >= 0;
        int width = ipv6 ? 128 : 32;
        int prefix = matcher.group(2) == null ? width : Integer.parseInt(matcher.group(2));
        if (prefix > width) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Enter a valid IP address or CIDR");
        }
        // Heartbeats store IPv4-mapped hosts as IPv4. Convert ranges contained in the mapped block too.
        if (ipv6 && prefix >= 96 && InetAddresses.isMappedIPv4Address(host)) {
            host = InetAddresses.toAddrString(InetAddresses.forString(host));
            prefix -= 96;
            width = 32;
        }
        return prefix == width ? host : host + "/" + prefix;
    }
}
