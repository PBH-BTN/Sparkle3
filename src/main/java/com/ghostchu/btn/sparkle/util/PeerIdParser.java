package com.ghostchu.btn.sparkle.util;

import com.ghostchu.btn.sparkle.controller.admin.dto.ClientFeatureModels.Rule;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * BitTorrent Peer ID Parser
 * 基于 webtorrent/bittorrent-peerid 实现
 */
@SuppressWarnings("ALL")
public class PeerIdParser {

    public record ParsedPeerId(String peerId, int major, int minor, int patch, int hotpatch,
                               String format, String code) {}

    private final Map<String, Map<String, Rule>> formats = new HashMap<>();
    private final Map<String, Rule> requirements = new HashMap<>();
    private final List<Rule> simple;
    private final List<Rule> overrides;
    private final List<List<Rule>> combinations;

    public PeerIdParser(List<Rule> rules) {
        record Group(String client, int index) {}
        var groups = new LinkedHashMap<Group, List<Rule>>();
        for (Rule rule : rules) {
            if (rule.matchAll()) {
                groups.computeIfAbsent(new Group(rule.client(), rule.group()), ignored -> new ArrayList<>()).add(rule);
            } else {
                formats.computeIfAbsent(rule.mode(), ignored -> new HashMap<>()).put(rule.feature(), rule);
            }
            requirements.put(rule.client(), rule);
        }
        combinations = groups.values().stream()
                .sorted(Comparator.comparingInt((List<Rule> group) -> group.size()).reversed()).toList();
        var longestFirst = Comparator.comparingInt((Rule rule) -> rule.feature().length()).reversed();
        simple = rules.stream().filter(r -> r.mode().equals("SIMPLE")).sorted(longestFirst).toList();
        overrides = rules.stream().filter(r -> !r.matchAll() && (r.mode().equals("PREFIX") || r.mode().equals("NAME")))
                .sorted(Comparator.comparing((Rule rule) -> rule.mode().equals("NAME")).thenComparing(longestFirst)).toList();
    }

    private static boolean matches(Rule rule, String peer, String name, ParsedPeerId parsed) {
        return switch (rule.mode()) {
            case "PREFIX" -> peer != null && peer.startsWith(rule.feature());
            case "NAME" -> containsName(name, rule.feature());
            case "SIMPLE" -> parsed != null && parsed.format().equals("SIMPLE") && parsed.code().contains(rule.feature());
            case "AZ" -> parsed != null && parsed.format().equals("AZ") && parsed.peerId().startsWith("-" + rule.feature());
            default -> parsed != null && parsed.format().equals(rule.mode()) && parsed.code().equals(rule.feature());
        };
    }

    private static boolean containsName(String name, String part) {
        return name != null && name.toLowerCase(Locale.ROOT).contains(part.toLowerCase(Locale.ROOT));
    }

    /**
     * Collects the best match across every stage. A higher priority wins; on equal priority the
     * earlier stage (combinations, prefix/name, simple, protocol format) keeps the result.
     */
    public String classify(String peer, String name, ParsedPeerId parsed) {
        Rule best = null;
        for (var group : combinations) {
            if (group.stream().allMatch(rule -> matches(rule, peer, name, parsed)) && outranks(group.getFirst(), best)) {
                best = group.getFirst();
            }
        }
        for (Rule rule : overrides) {
            if (outranks(rule, best) && matches(rule, peer, name, parsed)) best = rule;
        }
        if (parsed != null) {
            Rule found = null;
            if (parsed.format().equals("SIMPLE")) {
                for (var rule : simple) {
                    if (!rule.matchAll() && parsed.code().contains(rule.feature())) {
                        found = rule;
                        break;
                    }
                }
            } else {
                var codes = formats.getOrDefault(parsed.format(), Map.of());
                found = codes.get(parsed.code());
                if (found == null && parsed.format().equals("AZ") && parsed.peerId().length() > 4) {
                    found = codes.get(parsed.peerId().substring(1, 4));
                }
            }
            if (found != null && outranks(found, best)) best = found;
        }
        return best == null ? null : best.client();
    }

    private static boolean outranks(Rule candidate, Rule current) {
        return current == null || candidate.priority() > current.priority();
    }
    public boolean suspicious(String client, String peer, String name) {
        Rule rule = requirements.get(client);
        if (rule == null) return false;
        return (!rule.requiredPeer().isEmpty() && (peer == null || !peer.startsWith(rule.requiredPeer())))
                || (!rule.requiredName().isEmpty() && !containsName(name, rule.requiredName()));
    }

    /**
     * 解析 Peer ID
     *
     * @param peerIdBytes Peer ID 字节数组（会自动处理不是20字节的情况）
     * @return ParsedPeerId 对象，如果无法解析则返回 null
     */
    public ParsedPeerId parse(byte[] peerIdBytes) {
        if (peerIdBytes == null || peerIdBytes.length == 0) {
            return null;
        }

        // 处理长度问题：截取或补齐到 20 字节
        byte[] normalizedBytes = new byte[20];
        if (peerIdBytes.length >= 20) {
            System.arraycopy(peerIdBytes, 0, normalizedBytes, 0, 20);
        } else {
            // 如果不足 20 字节，复制实际长度并用 0 填充剩余部分
            System.arraycopy(peerIdBytes, 0, normalizedBytes, 0, peerIdBytes.length);
            for (int i = peerIdBytes.length; i < 20; i++) {
                normalizedBytes[i] = 0;
            }
        }

        // 尝试 UTF-8 解码
        String peerId = new String(normalizedBytes, StandardCharsets.UTF_8);

        // 检查 Azureus style
        if (isAzStyle(peerId)) {
            return parseAzStyle(peerId, normalizedBytes);
        }

        // 检查 Shadow style
        if (isShadowStyle(peerId)) {
            return parseShadowStyle(peerId);
        }

        // 检查 Mainline style
        if (isMainlineStyle(peerId)) {
            return parseMainlineStyle(peerId);
        }

        // 检查 BitSpirit
        if (peerId.length() > 3 && peerId.substring(2, 4).equals("BS")) {
            return parseBitSpirit(peerId, normalizedBytes);
        }

        // 检查 BitComet/BitLord
        if (peerId.startsWith("exbc") || peerId.startsWith("FUTB") || peerId.startsWith("xUTB")) {
            return parseBitComet(peerId, normalizedBytes);
        }

        // 检查简单客户端
        ParsedPeerId simple = parseSimpleClient(peerId);
        if (simple != null) {
            return simple;
        }

        // 检查特殊客户端（Shareaza 等）
        ParsedPeerId awkward = identifyAwkwardClient(normalizedBytes);
        if (awkward != null) {
            return awkward;
        }

        return null;
    }

    /**
     * 便捷方法：从字符串解析
     *
     * @param peerIdString Peer ID 字符串（支持 UTF-8 或 十六进制格式）
     * @return ParsedPeerId 对象，如果无法解析则返回 null
     */
    public ParsedPeerId parse(String peerIdString) {
        if (peerIdString == null || peerIdString.isEmpty()) {
            return null;
        }

        byte[] bytes;

        // 判断是否为十六进制字符串（仅包含 0-9, a-f, A-F）
        if (isHexString(peerIdString)) {
            bytes = hexStringToByteArray(peerIdString);
        } else {
            // 作为 UTF-8 字符串处理
            bytes = peerIdString.getBytes(StandardCharsets.UTF_8);
        }

        return parse(bytes);
    }

    private static boolean isAzStyle(String peerId) {
        if (peerId.length() < 3) return false;
        if (peerId.charAt(0) != '-') return false;
        if (peerId.length() > 7 && peerId.charAt(7) == '-') return true;

        // 特殊处理某些客户端（它们不使用结尾的横杠）
        if (peerId.length() >= 3) {
            String id = peerId.substring(1, 3);
            return id.equals("FG") || id.equals("LH") || id.equals("NE") ||
                    id.equals("KT") || id.equals("SP");
        }
        return false;
    }

    private static boolean isShadowStyle(String peerId) {
        if (peerId.length() < 6) return false;
        if (peerId.charAt(5) != '-') return false;
        if (!Character.isLetter(peerId.charAt(0))) return false;

        char second = peerId.charAt(1);
        if (!(Character.isDigit(second) || second == '-')) return false;

        // 验证版本号部分
        for (int i = 1; i < 5; i++) {
            char c = peerId.charAt(i);
            if (c == '-') continue;
            if (!Character.isLetterOrDigit(c) && c != '.') return false;
        }

        return true;
    }

    private static boolean isMainlineStyle(String peerId) {
        if (peerId.length() < 8) return false;
        return peerId.charAt(2) == '-' && peerId.charAt(7) == '-' &&
                (peerId.charAt(4) == '-' || peerId.charAt(5) == '-');
    }

    private ParsedPeerId parseAzStyle(String peerId, byte[] bytes) {
        if (peerId.length() < 3) return null;

        String clientId = peerId.substring(1, 3);
        // 提取 PeerID 特征部分：-XX####- (8个字符)
        // 如果第7位是横杠，就取前8位；否则取前7位（某些客户端没有结尾横杠）
        String peerIdPrefix;
        if (peerId.length() >= 8 && peerId.charAt(7) == '-') {
            peerIdPrefix = peerId.substring(0, 8);  // 例如：-qB4520-
        } else if (peerId.length() >= 7) {
            peerIdPrefix = peerId.substring(0, 7);  // 例如：-FG1234（FlashGet 等）
        } else {
            peerIdPrefix = peerId.substring(0, Math.min(peerId.length(), 8));
        }

        // 解析版本号 (位置 3-6)，4个字符对应 major/minor/patch/hotpatch
        int major = 0, minor = 0, patch = 0, hotpatch = 0;

        try {
            if (peerId.length() >= 7) {
                String versionStr = peerId.substring(3, 7);

                // 标准格式：4个字符，每个字符表示一个版本号部分 (0-Z，其中 F=16)
                major = parseVersionChar(versionStr.charAt(0));
                minor = parseVersionChar(versionStr.charAt(1));
                patch = parseVersionChar(versionStr.charAt(2));
                hotpatch = parseVersionChar(versionStr.charAt(3));
            }
        } catch (Exception e) {
            // 版本解析失败，保持为 0
        }

        return new ParsedPeerId(peerIdPrefix, major, minor, patch, hotpatch, "AZ", clientId);
    }

    private ParsedPeerId parseShadowStyle(String peerId) {
        String clientId = peerId.substring(0, 1);

        // 提取 PeerID 特征部分：X####- (6个字符)
        String peerIdPrefix = peerId.substring(0, 6);  // 例如：T03---

        // 尝试解析版本号 (Shadow style 通常是4个字符的版本号)
        int major = 0, minor = 0, patch = 0, hotpatch = 0;
        try {
            if (peerId.length() > 1 && Character.isLetterOrDigit(peerId.charAt(1))) {
                major = parseVersionChar(peerId.charAt(1));
            }
            if (peerId.length() > 2 && Character.isLetterOrDigit(peerId.charAt(2))) {
                minor = parseVersionChar(peerId.charAt(2));
            }
            if (peerId.length() > 3 && Character.isLetterOrDigit(peerId.charAt(3))) {
                patch = parseVersionChar(peerId.charAt(3));
            }
            if (peerId.length() > 4 && Character.isLetterOrDigit(peerId.charAt(4))) {
                hotpatch = parseVersionChar(peerId.charAt(4));
            }
        } catch (Exception e) {
            // 忽略解析错误
        }

        return new ParsedPeerId(peerIdPrefix, major, minor, patch, hotpatch, "SHADOW", clientId);
    }

    private ParsedPeerId parseMainlineStyle(String peerId) {
        String clientId = peerId.substring(0, 1);

        // 提取 PeerID 特征部分：M#-#-#-- 或 M#-##-#- (8个字符)
        String peerIdPrefix = peerId.substring(0, 8);  // 例如：M7-0-2--

        // Mainline 格式: Mx-y-z-- 或 Mx-yy-z- (保留原有格式，hotpatch 为 0)
        int major = 0, minor = 0, patch = 0, hotpatch = 0;
        try {
            major = parseVersionChar(peerId.charAt(1));
            if (peerId.charAt(4) == '-') {
                // Mx-y-z-- 格式
                minor = parseVersionChar(peerId.charAt(3));
                patch = parseVersionChar(peerId.charAt(5));
            } else {
                // Mx-yy-z- 格式
                minor = Integer.parseInt(peerId.substring(3, 5));
                patch = parseVersionChar(peerId.charAt(6));
            }
        } catch (Exception e) {
            // 忽略解析错误
        }

        return new ParsedPeerId(peerIdPrefix, major, minor, patch, hotpatch, "MAINLINE", clientId);
    }

    private ParsedPeerId parseBitSpirit(String peerId, byte[] peerIdBytes) {
        // BitSpirit 格式：通常前6个字符
        String peerIdPrefix = peerId.substring(0, Math.min(6, peerId.length()));  // 例如：--BS12

        int major = (peerIdBytes.length > 1) ? (peerIdBytes[1] & 0xFF) : 0;
        if (major == 0) major = 1;

        return new ParsedPeerId(peerIdPrefix, major, 0, 0, 0, "SPECIAL", "BitSpirit");
    }

    private ParsedPeerId parseBitComet(String peerId, byte[] peerIdBytes) {
        boolean isBitlord = peerId.length() >= 10 && peerId.substring(6, 10).equals("LORD");
        String client = isBitlord ? "BitLord" : "BitComet";

        // BitComet/BitLord 格式：前10个字符包含标识
        String peerIdPrefix = peerId.substring(0, Math.min(10, peerId.length()));  // 例如：exbc.. LORD

        int major = (peerIdBytes.length > 4) ? (peerIdBytes[4] & 0xFF) : 0;
        int minor = (peerIdBytes.length > 5) ? (peerIdBytes[5] & 0xFF) : 0;

        return new ParsedPeerId(peerIdPrefix, major, minor, 0, 0, "SPECIAL", client);
    }

    private ParsedPeerId parseSimpleClient(String peerId) {
        for (Rule entry : simple) {
            String key = entry.feature();
            if (peerId.contains(key)) {
                // 使用匹配到的特征字符串作为 PeerID 前缀
                return new ParsedPeerId(key, 0, 0, 0, 0, "SIMPLE", peerId);
            }
        }
        return null;
    }

    private ParsedPeerId identifyAwkwardClient(byte[] buffer) {
        // 查找第一个非零字节
        int firstNonZeroIndex = 20;
        for (int i = 0; i < buffer.length && i < 20; i++) {
            if (buffer[i] != 0) {
                firstNonZeroIndex = i;
                break;
            }
        }

        // Shareaza 检测
        if (firstNonZeroIndex == 0 && buffer.length >= 20) {
            boolean isShareaza = true;
            for (int i = 0; i < 16; i++) {
                if (buffer[i] == 0) {
                    isShareaza = false;
                    break;
                }
            }

            if (isShareaza) {
                for (int i = 16; i < 20; i++) {
                    if (buffer[i] != (buffer[i % 16] ^ buffer[15 - (i % 16)])) {
                        isShareaza = false;
                        break;
                    }
                }

                if (isShareaza) {
                    // Shareaza 使用前16个字节作为标识
                    String prefix = bytesToHex(buffer, 0, 8);  // 取前8字节的十六进制表示
                    return new ParsedPeerId(prefix, 0, 0, 0, 0, "SPECIAL", "Shareaza");
                }
            }
        }

        // I2PSnark 检测
        if (firstNonZeroIndex == 9 && buffer.length >= 12 &&
                buffer[9] == 3 && buffer[10] == 3 && buffer[11] == 3) {
            return new ParsedPeerId("I2P", 0, 0, 0, 0, "SPECIAL", "I2PSnark");
        }

        // Mainline 特殊检测
        if (firstNonZeroIndex == 12 && buffer.length >= 14) {
            if (buffer[12] == 97 && buffer[13] == 97) {
                return new ParsedPeerId("Exp", 3, 2, 1, 0, "SPECIAL", "Experimental");
            }
            if (buffer[12] == 0 && buffer[13] == 0) {
                return new ParsedPeerId("Exp", 3, 1, 0, 0, "SPECIAL", "Experimental");
            }
            return new ParsedPeerId("ML", 0, 0, 0, 0, "SPECIAL", "Mainline");
        }

        return null;
    }

    private static int parseVersionChar(char c) {
        if (Character.isDigit(c)) {
            return c - '0';
        }
        // 处理字母版本号 (如 Deluge 的 'A' = 10, 'B' = 11, ...)
        if (Character.isUpperCase(c)) {
            return c - 'A' + 10;
        }
        if (Character.isLowerCase(c)) {
            return c - 'a' + 10;
        }
        return 0;
    }

    private static boolean isHexString(String s) {
        if (s.length() % 2 != 0) return false;
        for (char c : s.toCharArray()) {
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) {
                return false;
            }
        }
        return true;
    }

    private static byte[] hexStringToByteArray(String s) {
        try {
            int len = s.length();
            byte[] data = new byte[len / 2];
            for (int i = 0; i < len; i += 2) {
                data[i / 2] = (byte) ((Character.digit(s.charAt(i), 16) << 4)
                        + Character.digit(s.charAt(i + 1), 16));
            }
            return data;
        } catch (Exception e) {
            return new byte[0];
        }
    }

    private static String bytesToHex(byte[] bytes, int offset, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = offset; i < offset + length && i < bytes.length; i++) {
            sb.append(String.format("%02X", bytes[i]));
        }
        return sb.toString();
    }
}
