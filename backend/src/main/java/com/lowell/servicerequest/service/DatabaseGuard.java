package com.lowell.servicerequest.service;

public interface DatabaseGuard {

    String LOCAL_PROFILE = "(" + D6DatabaseGuard.PROFILE + ") | (" + D10DatabaseGuard.PROFILE + ")"
            + " | (" + D12DemoDatabaseGuard.PROFILE + ")"
            + " | (" + D12WriterDatabaseGuard.PROFILE + ")";

    void requireIsolatedDatabase();

    class Rejected extends RuntimeException {
        public Rejected(String message) {
            super(message);
        }
    }
}
