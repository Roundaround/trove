package me.roundaround.trove.gametest.mcp;

/**
 * A tool failure the model should read and act on. Becomes a tool result with {@code isError: true} and a
 * structured {@code {code, retryable}}, never a JSON-RPC error.
 */
public final class ToolException extends RuntimeException {
    private final String code;
    private final boolean retryable;

    public ToolException(String code, boolean retryable, String message) {
        super(message);
        this.code = code;
        this.retryable = retryable;
    }

    public static ToolException invalid(String message) {
        return new ToolException("INVALID_ARGUMENT", false, message);
    }

    public static ToolException notInWorld() {
        return new ToolException("NOT_IN_WORLD", false, "no world is loaded; call create_world, open_world or connect_server first");
    }

    public static ToolException noScreen() {
        return new ToolException("NO_SCREEN", false, "no screen is open");
    }

    public String code() {
        return this.code;
    }

    public boolean retryable() {
        return this.retryable;
    }
}
