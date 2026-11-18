package ru.voboost.agents.phone;

/** Replacement for BrtPbapClient's structured N seam, never flattened display text. */
final class PhoneName {
    private PhoneName() {}

    static String format(String raw) {
        if (raw == null) return null;
        String[] parts = raw.split(";", -1);
        if (parts.length != 5) return null; // preserve OEM malformed-input contract
        boolean han = java.util.regex.Pattern.compile(".*[\u4e00-\u9fa5].*").matcher(raw).matches();
        if (han) return parts[0] + parts[2] + parts[1]; // preserve exact OEM CJK policy
        StringBuilder result = new StringBuilder();
        for (int index : new int[] {1, 2, 0}) {
            String component = parts[index].trim();
            if (component.isEmpty()) continue;
            if (result.length() != 0) result.append(' ');
            result.append(component);
        }
        return result.toString();
    }
}
