package me.roundaround.trove.gametest;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Accumulates per-test outcomes and writes a single JUnit-XML {@code <testsuite>}
 * the Gradle / CI test reporters understand. Also tracks whether any test failed
 * so the runner can pick a process exit code.
 */
final class TestReport {
    private final String suiteName;
    private final List<Case> cases = new ArrayList<>();

    TestReport(String suiteName) {
        this.suiteName = suiteName;
    }

    void pass(String name, long durationMs) {
        cases.add(new Case(name, durationMs, null, null));
    }

    void fail(String name, long durationMs, Throwable error) {
        cases.add(new Case(name, durationMs, error.toString(), stackTrace(error)));
    }

    int failureCount() {
        return (int) cases.stream().filter(c -> c.failureMessage != null).count();
    }

    void write(Path reportDir) {
        StringBuilder sb = new StringBuilder();
        long totalMs = cases.stream().mapToLong(c -> c.durationMs).sum();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append(String.format(
                "<testsuite name=\"%s\" tests=\"%d\" failures=\"%d\" time=\"%.3f\">%n",
                xml(suiteName), cases.size(), failureCount(), totalMs / 1000.0));
        for (Case c : cases) {
            sb.append(String.format("  <testcase name=\"%s\" classname=\"%s\" time=\"%.3f\"",
                    xml(c.name), xml(suiteName), c.durationMs / 1000.0));
            if (c.failureMessage == null) {
                sb.append("/>\n");
            } else {
                sb.append(">\n");
                sb.append(String.format("    <failure message=\"%s\">%s</failure>%n",
                        xml(c.failureMessage), xml(c.failureDetail)));
                sb.append("  </testcase>\n");
            }
        }
        sb.append("</testsuite>\n");
        try {
            Files.createDirectories(reportDir);
            Files.writeString(reportDir.resolve("TEST-" + sanitize(suiteName) + ".xml"), sb.toString());
        } catch (IOException e) {
            System.err.println("[trove-gametest] could not write report to " + reportDir + ": " + e);
        }
    }

    private static String stackTrace(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    private static String sanitize(String s) {
        return s.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static String xml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private record Case(String name, long durationMs, String failureMessage, String failureDetail) {
    }
}
