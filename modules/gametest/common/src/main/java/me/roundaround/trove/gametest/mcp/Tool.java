package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.EnumSet;
import java.util.Set;

/**
 * One MCP tool. Built with {@link #builder}; {@link Handler#call} runs on the bridge's agent thread
 * (or its observer thread when {@link #readOnly}) and drives the game through the test driver.
 */
public final class Tool {
    /** Where a tool can do anything useful; reported in {@code tools/list} {@code _meta}. */
    public enum Availability {
        TITLE_SCREEN, IN_WORLD, CONTAINER_OPEN;

        String id() {
            return this.name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    @FunctionalInterface
    public interface Handler {
        ToolResult call(Args args, ToolEnv env) throws Exception;
    }

    private final String name;
    private final String title;
    private final String description;
    private final JsonObject inputSchema;
    private final boolean readOnly;
    private final boolean destructive;
    private final Set<Availability> availability;
    private final Handler handler;
    private final int budgetSeconds;

    private Tool(Builder builder) {
        this.name = builder.name;
        this.title = builder.title;
        this.description = builder.description;
        this.inputSchema = builder.schema.build();
        this.readOnly = builder.readOnly;
        this.destructive = builder.destructive;
        this.availability = builder.availability;
        this.handler = builder.handler;
        this.budgetSeconds = builder.budgetSeconds;
    }

    public static Builder builder(String name) {
        return new Builder(name);
    }

    public String name() {
        return this.name;
    }

    public boolean readOnly() {
        return this.readOnly;
    }

    Handler handler() {
        return this.handler;
    }

    /** Seconds the caller waits before giving up on this tool; 0 means the bridge default. */
    int budgetSeconds() {
        return this.budgetSeconds;
    }

    JsonObject toJson() {
        JsonObject out = new JsonObject();
        out.addProperty("name", this.name);
        out.addProperty("title", this.title);
        out.addProperty("description", this.description);
        out.add("inputSchema", this.inputSchema);
        JsonObject annotations = new JsonObject();
        annotations.addProperty("title", this.title);
        annotations.addProperty("readOnlyHint", this.readOnly);
        if (!this.readOnly) {
            annotations.addProperty("destructiveHint", this.destructive);
        }
        annotations.addProperty("openWorldHint", false);
        out.add("annotations", annotations);
        JsonObject meta = new JsonObject();
        JsonArray where = new JsonArray();
        this.availability.forEach(a -> where.add(a.id()));
        meta.add("me.roundaround.trove/availability", where);
        out.add("_meta", meta);
        return out;
    }

    public static final class Builder {
        private final String name;
        private String title;
        private String description = "";
        private Schema schema = Schema.object();
        private boolean readOnly;
        private boolean destructive;
        private Set<Availability> availability = EnumSet.allOf(Availability.class);
        private Handler handler;
        private int budgetSeconds;

        private Builder(String name) {
            this.name = name;
            this.title = name;
        }

        public Builder title(String title) {
            this.title = title;
            return this;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder schema(Schema schema) {
            this.schema = schema;
            return this;
        }

        public Builder readOnly() {
            this.readOnly = true;
            return this;
        }

        public Builder destructive() {
            this.destructive = true;
            return this;
        }

        public Builder availableIn(Availability first, Availability... rest) {
            this.availability = EnumSet.of(first, rest);
            return this;
        }

        public Builder budgetSeconds(int seconds) {
            this.budgetSeconds = seconds;
            return this;
        }

        public Tool handler(Handler handler) {
            this.handler = handler;
            return new Tool(this);
        }
    }
}
