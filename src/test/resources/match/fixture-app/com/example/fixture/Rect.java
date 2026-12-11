package com.example.fixture;

/** A shape with the same member shape as {@link Circle}: a candidate of class merging. */
public class Rect extends Shape {
    private final int width;

    public Rect(int width) {
        this.width = width;
    }

    @Override
    public int area() {
        return width * width / 2;
    }
}
