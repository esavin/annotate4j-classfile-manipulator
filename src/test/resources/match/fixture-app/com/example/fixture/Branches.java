package com.example.fixture;

/** Control flow the sanity test buckets separately: a catch and a switch. */
public final class Branches {
    public String grade(int score) {
        switch (score / 10) {
            case 10:
            case 9:
                return "excellent";
            case 8:
                return "good";
            case 7:
                return "ok";
            default:
                return "retry";
        }
    }

    public String safe(int dividend, int divisor) {
        try {
            return "value:" + (dividend / divisor);
        } catch (ArithmeticException e) {
            return "division by zero";
        }
    }
}
