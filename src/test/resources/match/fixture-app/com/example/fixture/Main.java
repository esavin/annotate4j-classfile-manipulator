package com.example.fixture;

/** The entry point; kept by the fixture rules, so its name survives every profile. */
public class Main {
    public static void main(String[] args) {
        Shape c = new Circle(3);
        Shape r = new Rect(4);
        int n = Lambdas.compute(args.length);
        Strings s = new Strings();
        Branches b = new Branches();
        System.out.println(Greeters.INSTANCE.greet() + ";" + c.describe() + ";" + r.describe()
                + ";" + n + ";" + s.label() + ";" + Lambdas.order().compare("a", "b")
                + ";" + b.grade(n) + ";" + b.safe(n, 1));
    }
}
