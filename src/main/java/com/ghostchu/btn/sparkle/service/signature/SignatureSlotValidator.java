package com.ghostchu.btn.sparkle.service.signature;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.LifetimeTrafficVisibility;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class SignatureSlotValidator {
    private static final TypeReference<List<SignatureSlotSchema>> SLOT_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<Map<String, String>> BINDING_MAP_TYPE = new TypeReference<>() {};

    private final SignatureVariableRegistry registry;
    private final ObjectMapper objectMapper;

    public List<SignatureSlotSchema> parseSlotsSchema(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<SignatureSlotSchema> list = objectMapper.readValue(json, SLOT_LIST_TYPE);
            return list == null ? List.of() : list;
        } catch (Exception ex) {
            return List.of();
        }
    }

    public Map<String, String> parseBindings(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> map = objectMapper.readValue(json, BINDING_MAP_TYPE);
            return map == null ? Map.of() : map;
        } catch (Exception ex) {
            return Map.of();
        }
    }

    public void validateSlotsSchema(List<SignatureSlotSchema> slots) throws BusinessException {
        if (slots == null || slots.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Template must define at least one slot");
        }
        Set<String> seen = new LinkedHashSet<>();
        for (SignatureSlotSchema slot : slots) {
            if (slot == null || slot.slotKey() == null || slot.slotKey().isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Slot key is required");
            }
            if (!seen.add(slot.slotKey())) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Duplicate slot key: " + slot.slotKey());
            }
            if (slot.allowedTypes() == null || slot.allowedTypes().isEmpty()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "Slot " + slot.slotKey() + " must declare at least one allowed type");
            }
            if (slot.defaultVariable() != null && !slot.defaultVariable().isBlank()) {
                SignatureVariableDefinition def = registry.find(slot.defaultVariable())
                        .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST,
                                "Unknown default variable: " + slot.defaultVariable()));
                if (!slot.allowedTypes().contains(def.type())) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST,
                            "Default variable type " + def.type() + " is not allowed in slot " + slot.slotKey());
                }
            }
            if (slot.layout() != null) {
                if (slot.layout().x() < 0 || slot.layout().y() < 0
                        || slot.layout().width() <= 0 || slot.layout().height() <= 0
                        || slot.layout().x() > 100 || slot.layout().y() > 100
                        || slot.layout().width() > 100 || slot.layout().height() > 100) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST,
                            "Invalid layout coordinates for slot " + slot.slotKey());
                }
            }
        }
    }

    public Map<String, String> validateAndNormalizeBindings(
            List<SignatureSlotSchema> slots,
            Map<String, String> requestedBindings
    ) throws BusinessException {
        Map<String, SignatureSlotSchema> slotByKey = new LinkedHashMap<>();
        for (SignatureSlotSchema slot : slots) {
            slotByKey.put(slot.slotKey(), slot);
        }

        Map<String, String> normalized = new LinkedHashMap<>();
        if (requestedBindings != null) {
            for (Map.Entry<String, String> entry : requestedBindings.entrySet()) {
                String slotKey = entry.getKey() == null ? "" : entry.getKey().trim();
                String variableKey = entry.getValue() == null ? "" : entry.getValue().trim();
                if (variableKey.isEmpty()) {
                    continue;
                }
                SignatureSlotSchema slot = slotByKey.get(slotKey);
                if (slot == null) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST, "Unknown slot: " + slotKey);
                }
                SignatureVariableDefinition variable = registry.find(variableKey)
                        .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST,
                                "Unknown variable: " + variableKey));
                if (!slot.allowedTypes().contains(variable.type())) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST,
                            "Variable " + variableKey + " (" + variable.type()
                                    + ") cannot be placed in slot " + slotKey
                                    + " (allowed: " + slot.allowedTypes() + ")");
                }
                normalized.put(slotKey, variableKey);
            }
        }

        for (SignatureSlotSchema slot : slots) {
            if (slot.required() && !normalized.containsKey(slot.slotKey())) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "Required slot is empty: " + slot.slotKey());
            }
        }
        return normalized;
    }

    public List<SignaturePrivacyWarning> detectPrivacyWarnings(
            Map<String, String> bindings,
            User user,
            UserPrivacySettings privacy
    ) {
        if (bindings == null || bindings.isEmpty() || user == null || privacy == null) {
            return List.of();
        }
        List<SignaturePrivacyWarning> warnings = new ArrayList<>();
        for (Map.Entry<String, String> entry : bindings.entrySet()) {
            SignatureVariableDefinition def = registry.find(entry.getValue()).orElse(null);
            if (def == null) {
                continue;
            }
            String reason = switch (def.privacyRequirement()) {
                case NONE -> null;
                case NICKNAME_PUBLIC -> {
                    if (!user.isNicknamePubliclyVisible()) yield "NICKNAME_NOT_APPROVED";
                    if (!privacy.allowsFullUsername()) yield "NICKNAME_BLURRED";
                    yield null;
                }
                case AVATAR_PUBLIC -> {
                    if (!user.isAvatarPubliclyVisible()) yield "AVATAR_NOT_APPROVED";
                    if (privacy.hidesAvatar()) yield "AVATAR_HIDDEN";
                    if (privacy.allowsBlurredAvatar()) yield "AVATAR_BLURRED";
                    yield null;
                }
                case POINTS_PUBLIC -> privacy.showsPoints() ? null : "POINTS_HIDDEN";
                case CAREER_PUBLIC ->
                        privacy.lifetimeTrafficVisibility() == LifetimeTrafficVisibility.SHOW
                                ? null : "CAREER_HIDDEN";
            };
            if (reason != null) {
                warnings.add(new SignaturePrivacyWarning(
                        entry.getKey(),
                        def.key(),
                        def.privacyRequirement(),
                        reason
                ));
            }
        }
        return warnings;
    }

    public String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize signature JSON", ex);
        }
    }
}
