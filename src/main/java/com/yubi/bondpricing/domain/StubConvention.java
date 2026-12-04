package com.yubi.bondpricing.domain;

/**
 * Stub period handling when issue-to-maturity span is not an exact integer multiple of coupon frequency.
 */
public enum StubConvention {
    NONE,
    SHORT_FIRST,
    LONG_FIRST,
    SHORT_LAST,
    LONG_LAST
}
