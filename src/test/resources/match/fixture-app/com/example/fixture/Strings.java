package com.example.fixture;

/** String constants and one method no code calls: the shrinking profiles remove it. */
public final class Strings {
    public String label() {
        return "label-42";
    }

    public static String unusedHelper() {
        return "never called from Main";
    }
}
