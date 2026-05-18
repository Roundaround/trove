package me.roundaround.trove.util;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;

import java.io.OutputStream;

public class LoggerOutputStream extends OutputStream {
    public final Logger logger;
    public final Level level;

    private StringBuffer mem = new StringBuffer();

    public LoggerOutputStream(Logger logger, Level level) {
        this.logger = logger;
        this.level = level;
    }

    @Override
    public void write(int b) {
        if ((char) b == '\n') {
            this.flush();
            return;
        }
        this.mem.append((char) b);
    }

    @Override
    public void flush() {
        this.logger.log(this.level, this.mem);
        this.mem = new StringBuffer();
    }
}
