package com.example.fixture;

/** A shape with the same member shape as {@link Rect}: a candidate of class merging. */
public class Circle extends Shape {
    private final int radius;

    public Circle(int radius) {
        this.radius = radius;
    }

    @Override
    public int area() {
        return radius * radius * 3;
    }
}
