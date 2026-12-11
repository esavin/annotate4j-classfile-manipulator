package com.example.fixture;

/** Never referenced by {@code Main}: the shrinking profiles (b) and (c) remove the class. */
public final class Unused {
    private Unused() {
    }

    public static String gone() {
        return "unused";
    }
}
