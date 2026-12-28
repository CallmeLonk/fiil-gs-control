package com.gscontrol.app.link;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/** One RFCOMM socket with a reader thread. */
final class Channel {
    interface Sink {
        void onBytes(byte[] buf, int len);

        /** Called once, and not after close(). */
        void onLost();
    }

    private final BluetoothSocket socket;
    private volatile boolean closed;

    @SuppressLint("MissingPermission")
    Channel(BluetoothDevice device, String uuid, Sink sink) throws IOException {
        socket = device.createRfcommSocketToServiceRecord(UUID.fromString(uuid));
        try {
            socket.connect();
        } catch (IOException e) {
            close();
            throw e;
        }
        Thread t = new Thread(() -> read(sink), "gs-read");
        t.setDaemon(true);
        t.start();
    }

    private void read(Sink sink) {
        byte[] buf = new byte[1024];
        try {
            InputStream in = socket.getInputStream();
            for (int n; (n = in.read(buf)) >= 0; ) sink.onBytes(buf, n);
        } catch (IOException ignored) {
            // falls through to onLost
        }
        if (!closed) {
            close();
            sink.onLost();
        }
    }

    void write(byte[] b) throws IOException {
        socket.getOutputStream().write(b);
        socket.getOutputStream().flush();
    }

    void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // nothing left to release
        }
    }
}
