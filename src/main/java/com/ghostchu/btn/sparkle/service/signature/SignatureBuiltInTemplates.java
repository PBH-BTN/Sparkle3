package com.ghostchu.btn.sparkle.service.signature;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class SignatureBuiltInTemplates {
    private final SignatureTemplateMapper templateMapper;
    private final SignatureSlotValidator validator;

    @PostConstruct
    public void seedMissingTemplates() {
        try {
            for (BuiltInTemplate tpl : definitions()) {
                Long count = templateMapper.selectCount(
                        new QueryWrapper<SignatureTemplateEntity>().eq("code", tpl.code()));
                if (count != null && count > 0) {
                    continue;
                }
                templateMapper.insert(toEntity(tpl));
            }
        } catch (Exception ex) {
            // Do not fail startup if tables are not yet ready in sliced test contexts.
            log.warn("Skipped built-in signature template seeding: {}", ex.getMessage());
        }
    }

    public Optional<SignatureTemplateEntity> findDefinitionAsEntity(String code) {
        return definitions().stream()
                .filter(d -> d.code().equals(code))
                .findFirst()
                .map(this::toEntity);
    }

    private SignatureTemplateEntity toEntity(BuiltInTemplate tpl) {
        OffsetDateTime now = OffsetDateTime.now();
        return new SignatureTemplateEntity()
                .setCode(tpl.code())
                .setName(tpl.name())
                .setDescription(tpl.description())
                .setWidth(tpl.width())
                .setHeight(tpl.height())
                .setScaleFactor(tpl.scaleFactor())
                .setOutputFormat("webp")
                .setSlotsSchema(validator.writeJson(tpl.slots()))
                .setHtmlTemplate(tpl.html())
                .setCssContent(tpl.css())
                .setJsContent(tpl.js())
                .setBuiltIn(true)
                .setEnabled(true)
                .setSortOrder(tpl.sortOrder())
                .setVersion(1)
                .setCreatedAt(now)
                .setUpdatedAt(now);
    }

    public List<BuiltInTemplate> definitions() {
        return List.of(classicCareer(), forumVisitorIp(), compactBadge());
    }

    private BuiltInTemplate classicCareer() {
        List<SignatureSlotSchema> slots = List.of(
                new SignatureSlotSchema("avatar", "Avatar", "Profile avatar image",
                        List.of(SignatureVariableType.IMAGE), false, "user.avatar",
                        new SignatureSlotLayout(3, 14, 15, 54)),
                new SignatureSlotSchema("title", "Primary Title", "Nickname or header text",
                        List.of(SignatureVariableType.TEXT), true, "user.nickname",
                        new SignatureSlotLayout(21, 14, 48, 22)),
                new SignatureSlotSchema("subtitle", "Subtitle", "UID or short metric",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.TEXT, SignatureVariableType.BYTES),
                        false, "user.uid",
                        new SignatureSlotLayout(71, 14, 26, 22)),
                new SignatureSlotSchema("stat1", "Metric 1", "Numeric, bytes, or duration metric",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES, SignatureVariableType.DURATION),
                        false, "user.scoreBytes",
                        new SignatureSlotLayout(21, 42, 18, 28)),
                new SignatureSlotSchema("stat2", "Metric 2", "Numeric, bytes, or duration metric",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES, SignatureVariableType.DURATION),
                        false, "career.ban",
                        new SignatureSlotLayout(41, 42, 18, 28)),
                new SignatureSlotSchema("stat3", "Metric 3", "Numeric, bytes, or duration metric",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES, SignatureVariableType.DURATION),
                        false, "career.sentTrafficOtherAck",
                        new SignatureSlotLayout(61, 42, 18, 28)),
                new SignatureSlotSchema("stat4", "Metric 4", "Numeric, bytes, or duration metric",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES, SignatureVariableType.DURATION),
                        false, "career.seeding",
                        new SignatureSlotLayout(81, 42, 16, 28)),
                new SignatureSlotSchema("footer", "Footer Stat", "Bottom-right counter or text",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.TEXT),
                        false, "signature.views",
                        new SignatureSlotLayout(68, 76, 29, 16))
        );
        String html = """
                <div class="card">
                  <div class="top">
                    <img class="avatar" id="s-avatar" alt="">
                    <div class="identity">
                      <div class="title" id="s-title"></div>
                      <div class="brand">Sparkle BTN</div>
                    </div>
                    <div class="badge" id="s-subtitle"></div>
                  </div>
                  <div class="metrics">
                    <div class="metric"><span class="m-label" id="l-stat1"></span><span class="m-val" id="s-stat1"></span></div>
                    <div class="metric"><span class="m-label" id="l-stat2"></span><span class="m-val" id="s-stat2"></span></div>
                    <div class="metric"><span class="m-label" id="l-stat3"></span><span class="m-val" id="s-stat3"></span></div>
                    <div class="metric"><span class="m-label" id="l-stat4"></span><span class="m-val" id="s-stat4"></span></div>
                  </div>
                  <div class="footer">
                    <span class="f-left">pbh-btn.com</span>
                    <span class="f-right" id="s-footer"></span>
                  </div>
                </div>
                """;
        String css = """
                .card { width: 100%; height: 100%; padding: 16px 20px; border-radius: 14px;
                  background: linear-gradient(135deg, #0f172a 0%, #1e293b 55%, #172554 100%);
                  color: #f8fafc; font-family: "Noto Sans CJK SC", "Segoe UI", system-ui, sans-serif;
                  display: flex; flex-direction: column; justify-content: space-between;
                  border: 1px solid rgba(148, 163, 184, 0.25); }
                .top { display: flex; align-items: center; gap: 14px; }
                .avatar { width: 52px; height: 52px; border-radius: 50%; object-fit: cover;
                  border: 2px solid rgba(56, 189, 248, 0.65); background: #334155; }
                .identity { flex: 1; min-width: 0; }
                .title { font-size: 20px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                .brand { font-size: 11px; color: #94a3b8; letter-spacing: 0.08em; text-transform: uppercase; margin-top: 2px; }
                .badge { padding: 4px 10px; border-radius: 999px; font-size: 12px; font-weight: 600;
                  background: rgba(56, 189, 248, 0.16); color: #7dd3fc; border: 1px solid rgba(56, 189, 248, 0.3); }
                .metrics { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; }
                .metric { background: rgba(15, 23, 42, 0.55); border: 1px solid rgba(148, 163, 184, 0.16);
                  border-radius: 10px; padding: 8px 10px; display: flex; flex-direction: column; gap: 2px; }
                .m-label { font-size: 10px; color: #94a3b8; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                .m-val { font-size: 14px; font-weight: 700; color: #e2e8f0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                .footer { display: flex; justify-content: space-between; font-size: 11px; color: #94a3b8; }
                """;
        String js = commonRenderJs();
        return new BuiltInTemplate("classic-career", "Classic Career Card",
                "Dark gradient career overview card with avatar, 4 metrics, and footer counter.",
                640, 180, BigDecimal.ONE, slots, html, css, js, 1);
    }

    private BuiltInTemplate forumVisitorIp() {
        List<SignatureSlotSchema> slots = List.of(
                new SignatureSlotSchema("avatar", "Avatar", "Owner avatar",
                        List.of(SignatureVariableType.IMAGE), false, "user.avatar",
                        new SignatureSlotLayout(3, 12, 13, 42)),
                new SignatureSlotSchema("title", "Header", "Card owner nickname",
                        List.of(SignatureVariableType.TEXT), true, "user.nickname",
                        new SignatureSlotLayout(18, 12, 46, 22)),
                new SignatureSlotSchema("stat1", "Side Stat", "Views or numeric stat",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES),
                        false, "signature.views",
                        new SignatureSlotLayout(66, 12, 31, 22)),
                new SignatureSlotSchema("visitor1", "Visitor Line 1", "IP address or text",
                        List.of(SignatureVariableType.TEXT), false, "visitor.ip",
                        new SignatureSlotLayout(3, 42, 46, 22)),
                new SignatureSlotSchema("visitor2", "Visitor Line 2", "Location or text",
                        List.of(SignatureVariableType.TEXT), false, "visitor.geo",
                        new SignatureSlotLayout(51, 42, 46, 22)),
                new SignatureSlotSchema("visitor3", "Visitor Line 3", "Browser or text",
                        List.of(SignatureVariableType.TEXT), false, "visitor.browser",
                        new SignatureSlotLayout(3, 69, 46, 22)),
                new SignatureSlotSchema("visitor4", "Visitor Line 4", "ISP/ASN or OS text",
                        List.of(SignatureVariableType.TEXT), false, "visitor.isp",
                        new SignatureSlotLayout(51, 69, 46, 22))
        );
        String html = """
                <div class="card">
                  <div class="top">
                    <img class="avatar" id="s-avatar" alt="">
                    <div class="title" id="s-title"></div>
                    <div class="stat"><span id="l-stat1"></span>: <strong id="s-stat1"></strong></div>
                  </div>
                  <div class="grid">
                    <div class="cell"><span class="k" id="l-visitor1"></span><span class="v" id="s-visitor1"></span></div>
                    <div class="cell"><span class="k" id="l-visitor2"></span><span class="v" id="s-visitor2"></span></div>
                    <div class="cell"><span class="k" id="l-visitor3"></span><span class="v" id="s-visitor3"></span></div>
                    <div class="cell"><span class="k" id="l-visitor4"></span><span class="v" id="s-visitor4"></span></div>
                  </div>
                </div>
                """;
        String css = """
                .card { width: 100%; height: 100%; padding: 14px 18px; border-radius: 12px;
                  background: linear-gradient(135deg, #111827 0%, #1f2937 60%, #0f3d3e 100%);
                  color: #f9fafb; font-family: "Noto Sans CJK SC", "Segoe UI", system-ui, sans-serif;
                  display: flex; flex-direction: column; justify-content: space-between;
                  border: 1px solid rgba(45, 212, 191, 0.35); }
                .top { display: flex; align-items: center; gap: 12px; }
                .avatar { width: 42px; height: 42px; border-radius: 10px; object-fit: cover; border: 1px solid rgba(45,212,191,.5); }
                .title { flex: 1; font-size: 18px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                .stat { font-size: 12px; color: #99f6e4; background: rgba(20, 184, 166, 0.14); padding: 4px 10px; border-radius: 8px; }
                .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 12px; }
                .cell { background: rgba(17, 24, 39, 0.65); border: 1px solid rgba(148, 163, 184, 0.18);
                  border-radius: 8px; padding: 6px 10px; display: flex; justify-content: space-between; align-items: center; gap: 8px; }
                .k { font-size: 10px; color: #94a3b8; white-space: nowrap; }
                .v { font-size: 12px; font-weight: 600; color: #e2e8f0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                """;
        return new BuiltInTemplate("forum-visitor-ip", "Forum Visitor IP Card",
                "Classic forum-style visitor IP card displaying IP, location, browser, and ISP.",
                640, 160, BigDecimal.ONE, slots, html, css, commonRenderJs(), 2);
    }

    private BuiltInTemplate compactBadge() {
        List<SignatureSlotSchema> slots = List.of(
                new SignatureSlotSchema("avatar", "Avatar", "Small avatar image",
                        List.of(SignatureVariableType.IMAGE), false, "user.avatar",
                        new SignatureSlotLayout(3, 18, 14, 64)),
                new SignatureSlotSchema("title", "Title", "User nickname",
                        List.of(SignatureVariableType.TEXT), true, "user.nickname",
                        new SignatureSlotLayout(20, 16, 76, 26)),
                new SignatureSlotSchema("stat1", "Stat 1", "Primary metric",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES, SignatureVariableType.DURATION, SignatureVariableType.TEXT),
                        false, "career.ban",
                        new SignatureSlotLayout(20, 48, 24, 34)),
                new SignatureSlotSchema("stat2", "Stat 2", "Secondary metric",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES, SignatureVariableType.DURATION, SignatureVariableType.TEXT),
                        false, "user.scoreBytes",
                        new SignatureSlotLayout(46, 48, 24, 34)),
                new SignatureSlotSchema("stat3", "Stat 3", "Tertiary metric",
                        List.of(SignatureVariableType.NUMBER, SignatureVariableType.BYTES, SignatureVariableType.DURATION, SignatureVariableType.TEXT),
                        false, "signature.totalViews",
                        new SignatureSlotLayout(72, 48, 24, 34))
        );
        String html = """
                <div class="card">
                  <img class="avatar" id="s-avatar" alt="">
                  <div class="body">
                    <div class="title" id="s-title"></div>
                    <div class="row">
                      <div class="pill"><span class="k" id="l-stat1"></span><span class="v" id="s-stat1"></span></div>
                      <div class="pill"><span class="k" id="l-stat2"></span><span class="v" id="s-stat2"></span></div>
                      <div class="pill"><span class="k" id="l-stat3"></span><span class="v" id="s-stat3"></span></div>
                    </div>
                  </div>
                </div>
                """;
        String css = """
                .card { width: 100%; height: 100%; padding: 14px 16px; border-radius: 12px;
                  background: linear-gradient(120deg, #1e1b4b 0%, #312e81 55%, #0f172a 100%);
                  color: #f8fafc; font-family: "Noto Sans CJK SC", "Segoe UI", system-ui, sans-serif;
                  display: flex; align-items: center; gap: 14px; border: 1px solid rgba(165, 180, 252, 0.3); }
                .avatar { width: 64px; height: 64px; border-radius: 12px; object-fit: cover; border: 2px solid rgba(165, 180, 252, 0.55); }
                .body { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 10px; }
                .title { font-size: 18px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                .row { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
                .pill { background: rgba(15, 23, 42, 0.5); border-radius: 8px; padding: 6px 8px;
                  display: flex; flex-direction: column; }
                .k { font-size: 9px; color: #c7d2fe; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                .v { font-size: 13px; font-weight: 700; color: #fff; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
                """;
        return new BuiltInTemplate("compact-badge", "Compact Badge",
                "Minimal horizontal badge with avatar, title, and three flexible stat slots.",
                480, 120, BigDecimal.ONE, slots, html, css, commonRenderJs(), 3);
    }

    private String commonRenderJs() {
        return """
                (function() {
                  const data = window.__SPARKLE_SIG__ || {};
                  const slots = data.slots || {};
                  const labels = data.labels || {};
                  for (const [slotKey, entry] of Object.entries(slots)) {
                    const el = document.getElementById('s-' + slotKey);
                    const lbl = document.getElementById('l-' + slotKey);
                    if (lbl && labels[entry.variableKey]) {
                      lbl.textContent = labels[entry.variableKey];
                    } else if (lbl) {
                      lbl.textContent = entry.variableKey;
                    }
                    if (!el) continue;
                    if (el.tagName === 'IMG') {
                      if (entry.displayValue) el.src = entry.displayValue;
                    } else {
                      el.textContent = entry.displayValue || '--';
                    }
                  }
                  if (typeof window.__SIG_READY__ === 'function') {
                    window.__SIG_READY__();
                  }
                })();
                """;
    }

    public record BuiltInTemplate(
            String code,
            String name,
            String description,
            int width,
            int height,
            BigDecimal scaleFactor,
            List<SignatureSlotSchema> slots,
            String html,
            String css,
            String js,
            int sortOrder
    ) {
    }
}
