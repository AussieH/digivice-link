package com.teatime.digivicelink;

import com.fazecast.jSerialComm.SerialPort;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** DMComm over USB serial: 9600 baud, newline-ended commands. */
public final class SerialComLink implements ComLink {
    private static final int ESPRESSIF = 0x303A;

    private final SerialPort port;
    private final StringBuilder partial = new StringBuilder();

    private SerialComLink(SerialPort port) {
        this.port = port;
    }

    /** Opening an ESP32's port can reset it, and no D-Com or A-Com uses one, so those are refused by default. */
    public static boolean isEsp32(SerialPort port) {
        return port.getVendorID() == ESPRESSIF;
    }

    public static SerialComLink open(String name, boolean allowEsp32) throws IOException {
        SerialPort port = null;
        for (SerialPort p : SerialPort.getCommPorts()) {
            if (p.getSystemPortName().equalsIgnoreCase(name)) port = p;
        }
        if (port == null) throw new IOException(name + " is not connected.");
        if (isEsp32(port) && !allowEsp32) {
            throw new IOException(name + " is an ESP32 board, not a D-Com or A-Com, so it was not opened.");
        }
        port.setComPortParameters(9600, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY);
        port.setComPortTimeouts(SerialPort.TIMEOUT_NONBLOCKING, 0, 0);
        if (!port.openPort()) throw new IOException("Could not open " + name + ". Is another program using it?");
        try {
            Thread.sleep(2500); // an Arduino restarts when its port is opened
        } catch (InterruptedException e) {
            port.closePort();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
        return new SerialComLink(port);
    }

    @Override
    public void send(String line) throws IOException {
        byte[] bytes = (line + "\n").getBytes(StandardCharsets.US_ASCII);
        if (port.writeBytes(bytes, bytes.length) != bytes.length) throw new IOException("The com unit was disconnected.");
    }

    @Override
    public String readLine(long timeoutMillis) throws IOException {
        long end = System.nanoTime() + timeoutMillis * 1_000_000L;
        byte[] one = new byte[1];
        while (true) {
            int n = port.readBytes(one, 1);
            if (n < 0) throw new IOException("The com unit was disconnected.");
            if (n == 1) {
                if (one[0] == '\n') {
                    String line = partial.toString();
                    partial.setLength(0);
                    return line;
                }
                if (one[0] != '\r') partial.append((char) (one[0] & 0xFF));
                continue;
            }
            if (System.nanoTime() >= end) return null;
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted", e);
            }
        }
    }

    @Override
    public void close() {
        port.closePort();
    }
}
