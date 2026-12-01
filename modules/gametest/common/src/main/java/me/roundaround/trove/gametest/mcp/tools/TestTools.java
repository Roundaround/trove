package me.roundaround.trove.gametest.mcp.tools;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.roundaround.trove.gametest.ClientTestContext;
import me.roundaround.trove.gametest.DriverAccess;
import me.roundaround.trove.gametest.TestOutcome;
import me.roundaround.trove.gametest.mcp.Args;
import me.roundaround.trove.gametest.mcp.Schema;
import me.roundaround.trove.gametest.mcp.Tool;
import me.roundaround.trove.gametest.mcp.ToolEnv;
import me.roundaround.trove.gametest.mcp.ToolException;
import me.roundaround.trove.gametest.mcp.ToolRegistry;
import me.roundaround.trove.gametest.mcp.ToolResult;

import java.util.ArrayList;
import java.util.List;

/** run_tests: the mod's compiled client game tests, run inside the live session. */
public final class TestTools {
    private static final int TEST_TIMEOUT_SECONDS = 300;

    private TestTools() {
    }

    public static void register(ToolRegistry tools, List<String> available) {
        tools.add(Tool.builder("run_tests")
                .title("Run game tests")
                .description("Run the mod's compiled client game tests in this session and report each result; "
                        + "with no tests or filter, runs them all. Leaves any world first. stop_on_failure stops "
                        + "at the first failure and leaves its world open so the other tools can look at it. "
                        + "Code changes still need a relaunch; this reruns what was compiled. The session is not a fresh "
                        + "launch: options and state the agent changed carry over, so a golden screenshot can "
                        + "differ from a clean runClientGameTests.")
                .destructive()
                .budgetSeconds(1800)
                .schema(Schema.object()
                        .prop("tests", Schema.arrayOf("Test class names, full or simple.", Schema.string("A test class.")))
                        .prop("filter", Schema.string("Only tests whose name contains this."))
                        .prop("stop_on_failure", Schema.bool("Stop at the first failure and keep its world. Default false.")))
                .handler((args, env) -> runTests(args, env, available)));
    }

    private static ToolResult runTests(Args args, ToolEnv env, List<String> available) {
        if (available.isEmpty()) {
            throw new ToolException("NO_TESTS", false, "no client game tests were passed to this run "
                    + "(-Dtrove.mcp.tests); launch with a current Allay and -Pallay.mcp");
        }
        List<String> selected = new ArrayList<>();
        List<String> wanted = args.strings("tests");
        String filter = args.string("filter", null);
        for (String test : available) {
            String simple = test.substring(test.lastIndexOf('.') + 1);
            boolean named = wanted.isEmpty() || wanted.contains(test) || wanted.contains(simple);
            boolean filtered = filter == null || test.contains(filter);
            if (named && filtered) {
                selected.add(test);
            }
        }
        if (selected.isEmpty()) {
            throw ToolException.invalid("no test matches; available: " + String.join(", ", available));
        }
        if (env.client(mc -> mc.level != null || mc.getConnection() != null)) {
            env.context().returnToTitle();
        }
        // Toasts left from the session (tutorial hints, advancements) would end up in golden screenshots.
        env.client(mc -> {
            mc.gui.toastManager().clear();
            return null;
        });
        ClientTestContext context = DriverAccess.openClientContext(TEST_TIMEOUT_SECONDS);
        List<TestOutcome> outcomes;
        try {
            outcomes = DriverAccess.runClientTests(context, selected, args.bool("stop_on_failure", false));
        } finally {
            DriverAccess.closeClientContext(context);
        }
        JsonArray results = new JsonArray();
        int failed = 0;
        for (TestOutcome outcome : outcomes) {
            JsonObject result = new JsonObject();
            result.addProperty("test", outcome.test());
            result.addProperty("passed", outcome.passed());
            result.addProperty("ms", outcome.millis());
            if (!outcome.passed()) {
                result.addProperty("failure", outcome.failure());
                failed++;
            }
            results.add(result);
        }
        JsonObject out = new JsonObject();
        out.add("results", results);
        out.addProperty("passed", outcomes.size() - failed);
        out.addProperty("failed", failed);
        out.addProperty("not_run", selected.size() - outcomes.size());
        String summary = (outcomes.size() - failed) + " passed, " + failed + " failed"
                + (selected.size() > outcomes.size() ? ", " + (selected.size() - outcomes.size()) + " not run (stopped at the failure; its world is still open)" : "")
                + ".";
        return ToolResult.structured(summary, out);
    }
}
