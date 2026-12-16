package no.law.amendment;

import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The order of numbers in a law: 5, 5a, 6, 10, 10-2. */
final class NumberOrder {
    private static final Pattern PART = Pattern.compile("\\d+|[^\\d\\s-]+");
    private static final Pattern ROMAN = Pattern.compile("([ivxlc]+?)([a-h]?)");

    static final Comparator<String> PLAIN = NumberOrder::compare;
    /** Chapters may have Roman numbers: "va" comes after "v" and before "vi". */
    static final Comparator<String> CHAPTERS = Comparator.comparing(NumberOrder::withoutRoman, PLAIN);

    private NumberOrder() {
    }

    private static int compare(String a, String b) {
        Matcher x = PART.matcher(a);
        Matcher y = PART.matcher(b);
        while (true) {
            boolean moreX = x.find();
            boolean moreY = y.find();
            if (!moreX || !moreY) {
                return Boolean.compare(moreX, moreY);
            }
            boolean numberX = Character.isDigit(x.group().charAt(0));
            boolean numberY = Character.isDigit(y.group().charAt(0));
            int order = numberX != numberY ? (numberX ? -1 : 1)
                    : numberX ? Long.compare(Long.parseLong(x.group()), Long.parseLong(y.group())) : x.group().compareTo(y.group());
            if (order != 0) {
                return order;
            }
        }
    }

    private static String withoutRoman(String number) {
        Matcher matcher = ROMAN.matcher(number);
        if (!matcher.matches()) {
            return number;
        }
        int value = 0;
        String roman = matcher.group(1);
        for (int i = 0; i < roman.length(); i++) {
            int worth = worth(roman.charAt(i));
            value += i + 1 < roman.length() && worth(roman.charAt(i + 1)) > worth ? -worth : worth;
        }
        return value + matcher.group(2);
    }

    private static int worth(char roman) {
        return new int[]{1, 5, 10, 50, 100}["ivxlc".indexOf(roman)];
    }
}
