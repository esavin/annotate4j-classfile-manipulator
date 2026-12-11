package annotate4j.classfile.manipulator.handler;

import java.util.ArrayList;
import java.util.List;

/**
 * The failure classification and byte comparison helpers of the sweep tools, shared by
 * the renaming sweep of the manipulator without changing the model's
 * {@code annotate4j.classfile.handler.ImageSweep}.
 *
 * @author Eugene Savin
 */
final class SweepSupport {

    private final static int MAX_MESSAGE = 200;

    /** A number on its own; a digit inside an identifier such as {@code annotate4j} is part of the name. */
    private final static String NUMBER = "(?<![\\p{L}_])\\d+(?![\\p{L}_])";

    private SweepSupport() {
    }

    /**
     * The kind of a failure: the classes of its chain of causes and the message of its root
     * cause — with the numbers taken out of the message and the message cut to a fixed
     * length, so that the same failure met in different class files falls into one kind.
     */
    static String kindOf(Throwable failure) {
        List<Throwable> chain = causes(failure);
        String message = rootMessage(chain);
        return message == null ? chainOf(chain) : chainOf(chain) + ": " + normalize(message.replaceAll(NUMBER, "N"));
    }

    /** The failure and its causes up to a depth of 16, a cause that is already in the chain ends it. */
    private static List<Throwable> causes(Throwable failure) {
        List<Throwable> chain = new ArrayList<>();
        for (Throwable cause = failure; cause != null && chain.size() < 16 && !chain.contains(cause); cause = cause.getCause()) {
            chain.add(cause);
        }
        return chain;
    }

    private static String chainOf(List<Throwable> chain) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < chain.size(); i++) {
            if (i > 0) {
                text.append(" <- ");
            }
            text.append(chain.get(i).getClass().getSimpleName());
        }
        return text.toString();
    }

    /** The message of the root cause; when it has none, the message of the nearest cause that has one. */
    private static String rootMessage(List<Throwable> chain) {
        for (int i = chain.size() - 1; i >= 0; i--) {
            if (chain.get(i).getMessage() != null) {
                return chain.get(i).getMessage();
            }
        }
        return null;
    }

    /** The message on one line, cut to {@link #MAX_MESSAGE} characters. */
    static String normalize(String message) {
        String normalized = message.replaceAll("\\s+", " ").trim();
        return normalized.length() > MAX_MESSAGE ? normalized.substring(0, MAX_MESSAGE) + "..." : normalized;
    }

    static int firstDifference(byte[] first, byte[] second) {
        int common = Math.min(first.length, second.length);
        for (int i = 0; i < common; i++) {
            if (first[i] != second[i]) {
                return i;
            }
        }
        return common;
    }
}
