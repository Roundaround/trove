package me.roundaround.trove.gametest.mcp;

/**
 * Adds a mod's own tools to the MCP bridge. Implement it in the mod's gametest source set and name the class
 * in {@code META-INF/services/me.roundaround.trove.gametest.mcp.McpToolProvider}; Allay relocates the service
 * file with the harness, so this works on every loader. Tools are built with {@link Tool#builder}.
 */
public interface McpToolProvider {
    void register(ToolRegistry tools);
}
