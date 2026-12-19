package com.ld.cardealer.infra.privacy;

public final class PiiMasking {

    private PiiMasking() {
    }

    public static String maskMobile(String mobile) {
        if (mobile == null || mobile.isBlank()) {
            return mobile;
        }
        String trimmed = mobile.trim();
        if (trimmed.length() < 7) {
            return "****";
        }
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }

    public static String maskIdCard(String idCardNo) {
        if (idCardNo == null || idCardNo.isBlank()) {
            return idCardNo;
        }
        String trimmed = idCardNo.trim();
        if (trimmed.length() < 10) {
            return "****";
        }
        return trimmed.substring(0, 4) + "**********" + trimmed.substring(trimmed.length() - 4);
    }
}
