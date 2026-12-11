package com.example.fixture;

/** The only implementation of {@link Greeter}; its singleton field keeps the class alive. */
public final class Greeters implements Greeter {
    public static final Greeters INSTANCE = new Greeters();

    private Greeters() {
    }

    @Override
    public String greet() {
        return "hello";
    }
}
