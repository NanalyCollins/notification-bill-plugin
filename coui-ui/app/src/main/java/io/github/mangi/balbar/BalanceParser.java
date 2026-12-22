package io.github.collins.balbar;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从运营商短信里挖「剩余话费」和「剩余流量」。 */
final class BalanceParser {

    /** 余额 / 话费余额 / 账户可用余额 = 12.34 元 */
    private static final Pattern BALANCE_WORD = Pattern.compile(
            "(?:余额|话费|账户|可用|剩余)[^0-9]{0,14}?([0-9]{1,6}(?:\\.[0-9]{1,2})?)\\s*元");

    /** 兜底：整条短信里最后一个「xx.xx 元」，只在含「余额」时使用。 */
    private static final Pattern ANY_YUAN = Pattern.compile(
            "([0-9]{1,6}(?:\\.[0-9]{1,2})?)\\s*元");

    /** 剩余流量 1.80GB / 剩余流量：512MB */
    private static final Pattern REMAIN_DATA = Pattern.compile(
            "剩余(?:流量|可用流量)[^0-9]{0,12}?([0-9]{1,6}(?:\\.[0-9]{1,2})?)\\s*"
                    + "(TB|GB|MB|KB|T|G|M|K)?");

    private BalanceParser() {
    }

    /** 返回形如 "12.34" 的余额，找不到返回 null。 */
    static String parse(String body) {
        if (body == null) return null;
        String text = body.replace('\u00A0', ' ');
        Matcher m = BALANCE_WORD.matcher(text);
        if (m.find()) return m.group(1);
        if (text.contains("余额")) {
            String last = null;
            Matcher a = ANY_YUAN.matcher(text);
            while (a.find()) last = a.group(1);
            return last;
        }
        return null;
    }

    /** 返回形如 "1.80GB" 的剩余流量，找不到返回 null。 */
    static String parseRemain(String body) {
        if (body == null) return null;
        Matcher m = REMAIN_DATA.matcher(body.replace('\u00A0', ' '));
        if (!m.find()) return null;
        String unit = m.group(2);
        return m.group(1) + (unit == null ? "" : unit);
    }

    static boolean looksLikeCarrier(String address) {
        if (address == null) return false;
        String s = address.replaceAll("[^0-9]", "");
        return s.startsWith("10010") || s.startsWith("10086") || s.startsWith("10000")
                || s.startsWith("10099") || s.startsWith("9600") || s.startsWith("95555");
    }
}