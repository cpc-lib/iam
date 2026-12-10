package com.enterprise.iam.workflow.domain.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-domain Fail-Closed structured route matcher.
 * Supported JSON keys in matchConditionJson:
 * - minDurationHours (int)
 * - maxDurationHours (int)
 * - targetIds (array of numeric strings or numbers)
 * - departmentIds (array of numeric strings or numbers)
 * - positionIds (array of numeric strings or numbers)
 */
public final class RouteConditionMatcher {

    private static final Pattern NUMBER_FIELD = Pattern.compile("\"([a-zA-Z0-9_]+)\"\\s*:\\s*(-?\\d+)");
    private static final Pattern ARRAY_FIELD = Pattern.compile("\"([a-zA-Z0-9_]+)\"\\s*:\\s*\\[([^\\]]*)]");
    private static final Pattern ITEM_VALUE = Pattern.compile("\"?(\\d+)\"?");

    public boolean matches(
            String matchConditionJson,
            long targetId,
            int durationHours,
            Long applicantDepartmentId,
            Long applicantPositionId) {
        if (matchConditionJson == null || matchConditionJson.isBlank()) {
            return true;
        }
        String trimmed = matchConditionJson.trim();
        if ("{}".equals(trimmed)) {
            return true;
        }
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            // Malformed condition -> Fail-Closed
            return false;
        }

        Integer minDuration = extractInt(trimmed, "minDurationHours");
        if (minDuration != null && durationHours < minDuration) {
            return false;
        }
        Integer maxDuration = extractInt(trimmed, "maxDurationHours");
        if (maxDuration != null && durationHours > maxDuration) {
            return false;
        }

        List<Long> targetIds = extractLongArray(trimmed, "targetIds");
        if (targetIds != null && !targetIds.isEmpty() && !targetIds.contains(targetId)) {
            return false;
        }

        List<Long> departmentIds = extractLongArray(trimmed, "departmentIds");
        if (departmentIds != null && !departmentIds.isEmpty()) {
            if (applicantDepartmentId == null || !departmentIds.contains(applicantDepartmentId)) {
                return false;
            }
        }

        List<Long> positionIds = extractLongArray(trimmed, "positionIds");
        if (positionIds != null && !positionIds.isEmpty()) {
            if (applicantPositionId == null || !positionIds.contains(applicantPositionId)) {
                return false;
            }
        }

        return true;
    }

    private Integer extractInt(String json, String key) {
        Matcher m = NUMBER_FIELD.matcher(json);
        while (m.find()) {
            if (key.equals(m.group(1))) {
                try {
                    return Integer.parseInt(m.group(2));
                } catch (NumberFormatException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    private List<Long> extractLongArray(String json, String key) {
        Matcher m = ARRAY_FIELD.matcher(json);
        while (m.find()) {
            if (key.equals(m.group(1))) {
                String body = m.group(2);
                List<Long> values = new ArrayList<>();
                Matcher item = ITEM_VALUE.matcher(body);
                while (item.find()) {
                    try {
                        values.add(Long.parseLong(item.group(1)));
                    } catch (NumberFormatException ignored) {
                        // ignore invalid items
                    }
                }
                return values;
            }
        }
        return null;
    }
}
