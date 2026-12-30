package com.teatime.digivicelink;

import java.io.Closeable;
import java.io.IOException;

/** A line-based connection to a DMComm unit. */
public interface ComLink extends Closeable {
    void send(String line) throws IOException;

    /** Returns the next full line, or null when none arrived in time. */
    String readLine(long timeoutMillis) throws IOException;
}
