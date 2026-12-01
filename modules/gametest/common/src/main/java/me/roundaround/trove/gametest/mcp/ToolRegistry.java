package me.roundaround.trove.gametest.mcp;

import com.google.gson.JsonArray;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** The tools {@code tools/list} reports, in registration order. */
public final class ToolRegistry {
    private final Map<String, Tool> tools = new LinkedHashMap<>();

    public void add(Tool tool) {
        if (this.tools.putIfAbsent(tool.name(), tool) != null) {
            throw new IllegalStateException("duplicate MCP tool " + tool.name());
        }
    }

    Tool get(String name) {
        return this.tools.get(name);
    }

    Collection<Tool> all() {
        return this.tools.values();
    }

    JsonArray toJson(boolean onlyReadOnly) {
        JsonArray out = new JsonArray();
        this.tools.values().stream()
                .filter(tool -> !onlyReadOnly || tool.readOnly())
                .forEach(tool -> out.add(tool.toJson()));
        return out;
    }
}
