package session;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/** Turns warnings and errors of the log into events with a time, and movement that the server refused into its own. */
final class LogEvents extends AbstractAppender {
    private static final int MOST = 200;
    private int written;

    private LogEvents() {
        super("session", null, null, true, Property.EMPTY_ARRAY);
    }

    static void install() {
        LogEvents appender = new LogEvents();
        appender.start();
        ((Logger) LogManager.getRootLogger()).addAppender(appender);
    }

    @Override
    public void append(LogEvent event) {
        if (!event.getLevel().isMoreSpecificThan(Level.WARN)) {
            return;
        }
        String text = event.getMessage().getFormattedMessage();
        if (text.contains("moved wrongly") || text.contains("moved too quickly")) {
            Out.event("refused-movement", "text", text);
        } else if (written++ < MOST) {
            Throwable thrown = event.getThrown();
            Out.event("log", "level", event.getLevel().name(), "logger", event.getLoggerName(), "text",
                    text.length() > 400 ? text.substring(0, 400) : text, "thrown", thrown == null ? null : thrown.toString());
        }
    }
}
