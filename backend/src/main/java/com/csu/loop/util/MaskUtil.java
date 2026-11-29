package com.csu.loop.util;

/**
 * 敏感字段脱敏工具（IP 末段掩码、学号与联系方式中间隐藏）
 */
public final class MaskUtil {

    private MaskUtil() {
    }

    public static String maskIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return "";
        }
        int lastDot = ip.lastIndexOf('.');
        if (lastDot > 0) {
            return ip.substring(0, lastDot + 1) + "*";
        }
        int lastColon = ip.lastIndexOf(':');
        if (lastColon > 0) {
            return ip.substring(0, lastColon + 1) + "*";
        }
        return ip;
    }

    public static String maskStudentNo(String studentNo) {
        if (studentNo == null || studentNo.length() < 6) {
            return studentNo;
        }
        return studentNo.substring(0, 4) + "****" + studentNo.substring(studentNo.length() - 2);
    }

    public static String maskContact(String contact) {
        if (contact == null || contact.length() <= 4) {
            return "****";
        }
        return contact.substring(0, 2) + "****" + contact.substring(contact.length() - 2);
    }
}
