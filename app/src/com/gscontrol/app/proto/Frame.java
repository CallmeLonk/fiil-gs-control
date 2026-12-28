package com.gscontrol.app.proto;

import java.util.ArrayList;
import java.util.List;

/** Builds and parses the headset's command frames. */
public final class Frame {
    private Frame() {}

    /** FF 01 00 [n] 02 34 [cmd] [sub] [len] [payload], where n = len + 2. */
    public static byte[] request(int cmd, int sub, byte... payload) {
        byte[] f = new byte[10 + payload.length];
        f[0] = (byte) 0xFF;
        f[1] = 1;
        f[3] = (byte) (payload.length + 2);
        f[4] = 2;
        f[5] = 0x34;
        f[6] = (byte) (cmd >> 8);
        f[7] = (byte) cmd;
        f[8] = (byte) sub;
        f[9] = (byte) payload.length;
        System.arraycopy(payload, 0, f, 10, payload.length);
        return f;
    }

    public static final class Reply {
        /** Command as it was requested, without the reply bit. */
        public final int cmd;
        public final int status;
        /** -1 when the reply carries a status only. */
        public final int sub;
        public final byte[] data;

        Reply(int cmd, int status, int sub, byte[] data) {
            this.cmd = cmd;
            this.status = status;
            this.sub = sub;
            this.data = data;
        }

        /** For writes: the headset took the new value. */
        public boolean accepted() {
            return status == 0 && (data.length == 0 || data[0] == 0);
        }
    }

    /** Reassembles replies from a byte stream that may split or join them. */
    public static final class Parser {
        private byte[] buf = new byte[1024];
        private int size;

        public List<Reply> feed(byte[] in, int len) {
            if (size + len > buf.length) buf = java.util.Arrays.copyOf(buf, size + len + 1024);
            System.arraycopy(in, 0, buf, size, len);
            size += len;
            List<Reply> out = new ArrayList<>();
            int at = 0;
            while (at < size) {
                if ((buf[at] & 255) != 0xFF || (at + 1 < size && buf[at + 1] != 1)) {
                    at++;
                    continue;
                }
                if (size - at < 8) break;
                int n = buf[at + 3] & 255;
                if (size - at < 8 + n) break;
                Reply r = parse(at, n);
                if (r != null) out.add(r);
                at += 8 + n;
            }
            System.arraycopy(buf, at, buf, 0, size - at);
            size -= at;
            return out;
        }

        private Reply parse(int at, int n) {
            int hi = buf[at + 6] & 255;
            if ((hi & 0x80) == 0 || n < 1) return null;
            int cmd = (hi & 0x7F) << 8 | (buf[at + 7] & 255);
            int status = buf[at + 8] & 255;
            if (n < 3) return new Reply(cmd, status, -1, new byte[0]);
            int len = Math.min(buf[at + 10] & 255, n - 3);
            byte[] data = new byte[len];
            System.arraycopy(buf, at + 11, data, 0, len);
            return new Reply(cmd, status, buf[at + 9] & 255, data);
        }
    }
}
