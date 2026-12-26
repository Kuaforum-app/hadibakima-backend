package com.bunyaminbanazili.berberrandevusistemi.billing;

public final class TaxNumber {

    private TaxNumber() {
    }

    public static boolean valid(String s) {
        if (s == null || !s.matches("[0-9]{10}")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            int digit = s.charAt(i) - '0';
            int t = (digit + 9 - i) % 10;
            int contribution;
            if (t == 0) {
                contribution = 0;
            } else {
                int v = (t * (1 << (9 - i))) % 9;
                contribution = v == 0 ? 9 : v;
            }
            sum += contribution;
        }
        int check = (10 - sum % 10) % 10;
        return check == s.charAt(9) - '0';
    }
}
