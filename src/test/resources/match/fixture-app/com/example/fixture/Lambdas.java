package com.example.fixture;

import java.util.Comparator;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Lambdas and one anonymous class: the optimising profiles reshape or merge them. */
public final class Lambdas {
    private Lambdas() {
    }

    public static int compute(int seed) {
        IntSupplier base = () -> seed + 40;
        Supplier<String> text = () -> "lambda:" + base.getAsInt();
        String line = text.get();
        Runnable noop = () -> {
        };
        noop.run();
        return Integer.parseInt(line.substring(line.indexOf(':') + 1));
    }

    public static Comparator<String> order() {
        return new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return a.compareTo(b);
            }
        };
    }
}
