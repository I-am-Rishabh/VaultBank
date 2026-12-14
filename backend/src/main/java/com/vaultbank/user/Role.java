package com.vaultbank.user;

public enum Role {
    CUSTOMER,
    ADMIN;

    /** Spring Security's convention: hasRole("ADMIN") checks the authority "ROLE_ADMIN". */
    public String authority() {
        return "ROLE_" + name();
    }
}
