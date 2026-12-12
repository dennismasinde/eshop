package io.maddennis.auth;

public enum AdminRole {
    SUPER_ADMIN, ADMIN, PRODUCT_MANAGER, ORDER_MANAGER,
    /** Shop-floor staff: may use the point of sale, nothing else. */
    CASHIER,
    /** Delivery staff: sees only the orders assigned to them and records whether each delivery succeeded. */
    DELIVERY;

    public boolean canSell()           { return this == SUPER_ADMIN || this == ADMIN || this == CASHIER; }
    public boolean canManageCatalog()  { return this == SUPER_ADMIN || this == ADMIN || this == PRODUCT_MANAGER; }
    public boolean canManageStock()    { return canManageCatalog(); }
    public boolean canManageOrders()   { return this == SUPER_ADMIN || this == ADMIN || this == ORDER_MANAGER; }
    public boolean canVoidSales()      { return this == SUPER_ADMIN || this == ADMIN; }
    /** Refunding an online order moves money, so it is limited to the owners. */
    public boolean canRefund()         { return this == SUPER_ADMIN || this == ADMIN; }
    /** May be given deliveries and may record their outcome (owners can cover for a missing driver). */
    public boolean canDeliver()        { return this == SUPER_ADMIN || this == ADMIN || this == DELIVERY; }
    public boolean canViewReports()    { return this != CASHIER && this != DELIVERY; }
    /** Roles that never use the administration workspace: they are sent to their own page instead. */
    public boolean usesAdminWorkspace() { return this != CASHIER && this != DELIVERY; }
}
