package com.example.fixture;

/** The common base of the two shapes the program draws; itself never instantiated. */
public abstract class Shape {
    public abstract int area();

    public String describe() {
        return getClass().getSimpleName() + ":" + area();
    }
}
