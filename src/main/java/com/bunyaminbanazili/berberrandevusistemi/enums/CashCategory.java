package com.bunyaminbanazili.berberrandevusistemi.enums;

public enum CashCategory {
    PRODUCT_SALE(CashEntryType.INCOME),
    PACKAGE_PAYMENT(CashEntryType.INCOME),
    OTHER_INCOME(CashEntryType.INCOME),

    SUPPLIES(CashEntryType.EXPENSE),
    RENT(CashEntryType.EXPENSE),
    BILLS(CashEntryType.EXPENSE),
    SALARY(CashEntryType.EXPENSE),
    EQUIPMENT(CashEntryType.EXPENSE),
    OTHER_EXPENSE(CashEntryType.EXPENSE);

    private final CashEntryType entryType;

    CashCategory(CashEntryType entryType) {
        this.entryType = entryType;
    }

    public CashEntryType entryType() {
        return entryType;
    }
}
