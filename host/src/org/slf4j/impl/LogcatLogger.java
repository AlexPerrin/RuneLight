package org.slf4j.impl;

import android.util.Log;
import org.slf4j.helpers.FormattingTuple;
import org.slf4j.helpers.MarkerIgnoringBase;
import org.slf4j.helpers.MessageFormatter;

/**
 * slf4j logger writing to logcat under tag "rl." + the logger's simple class name (max 23 chars). What is written is the
 * device's word for the tag: INFO and above, as RuneLite's own logback.xml has it, and less after `setprop log.tag.<tag>
 * DEBUG` (or VERBOSE, for trace). Every line goes through write, which asks for it before the message is formatted.
 */
final class LogcatLogger extends MarkerIgnoringBase {
    private final String tag;

    LogcatLogger(String name) {
        this.name = name;
        String simple = name.substring(name.lastIndexOf('.') + 1);
        String t = "rl." + simple;
        this.tag = t.length() > 23 ? t.substring(0, 23) : t;
    }

    private void write(int level, String msg, Throwable t) {
        if (!Log.isLoggable(tag, level)) return;
        switch (level) {   // not Log.println: it cuts a long stack trace
            case Log.VERBOSE: Log.v(tag, msg, t); break;
            case Log.DEBUG: Log.d(tag, msg, t); break;
            case Log.INFO: Log.i(tag, msg, t); break;
            case Log.WARN: Log.w(tag, msg, t); break;
            default: Log.e(tag, msg, t);
        }
    }

    private void format(int level, String f, Object... a) {
        if (!Log.isLoggable(tag, level)) return;
        FormattingTuple t = MessageFormatter.arrayFormat(f, a);
        write(level, t.getMessage(), t.getThrowable());
    }

    @Override public boolean isTraceEnabled() { return Log.isLoggable(tag, Log.VERBOSE); }
    @Override public void trace(String msg) { write(Log.VERBOSE, msg, null); }
    @Override public void trace(String f, Object a) { format(Log.VERBOSE, f, a); }
    @Override public void trace(String f, Object a, Object b) { format(Log.VERBOSE, f, a, b); }
    @Override public void trace(String f, Object... a) { format(Log.VERBOSE, f, a); }
    @Override public void trace(String msg, Throwable t) { write(Log.VERBOSE, msg, t); }

    @Override public boolean isDebugEnabled() { return Log.isLoggable(tag, Log.DEBUG); }
    @Override public void debug(String msg) { write(Log.DEBUG, msg, null); }
    @Override public void debug(String f, Object a) { format(Log.DEBUG, f, a); }
    @Override public void debug(String f, Object a, Object b) { format(Log.DEBUG, f, a, b); }
    @Override public void debug(String f, Object... a) { format(Log.DEBUG, f, a); }
    @Override public void debug(String msg, Throwable t) { write(Log.DEBUG, msg, t); }

    @Override public boolean isInfoEnabled() { return Log.isLoggable(tag, Log.INFO); }
    @Override public void info(String msg) { write(Log.INFO, msg, null); }
    @Override public void info(String f, Object a) { format(Log.INFO, f, a); }
    @Override public void info(String f, Object a, Object b) { format(Log.INFO, f, a, b); }
    @Override public void info(String f, Object... a) { format(Log.INFO, f, a); }
    @Override public void info(String msg, Throwable t) { write(Log.INFO, msg, t); }

    @Override public boolean isWarnEnabled() { return Log.isLoggable(tag, Log.WARN); }
    @Override public void warn(String msg) { write(Log.WARN, msg, null); }
    @Override public void warn(String f, Object a) { format(Log.WARN, f, a); }
    @Override public void warn(String f, Object a, Object b) { format(Log.WARN, f, a, b); }
    @Override public void warn(String f, Object... a) { format(Log.WARN, f, a); }
    @Override public void warn(String msg, Throwable t) { write(Log.WARN, msg, t); }

    @Override public boolean isErrorEnabled() { return Log.isLoggable(tag, Log.ERROR); }
    @Override public void error(String msg) { write(Log.ERROR, msg, null); }
    @Override public void error(String f, Object a) { format(Log.ERROR, f, a); }
    @Override public void error(String f, Object a, Object b) { format(Log.ERROR, f, a, b); }
    @Override public void error(String f, Object... a) { format(Log.ERROR, f, a); }
    @Override public void error(String msg, Throwable t) { write(Log.ERROR, msg, t); }
}
