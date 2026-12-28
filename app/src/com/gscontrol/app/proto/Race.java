package com.gscontrol.app.proto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Packets of the EQ channel: 05 [type] [length, 2 bytes] [id, 2 bytes] [body]; the length counts id and body. */
public final class Race {
    private Race() {}

    public static final int REQUEST = 0x5A, RESPONSE = 0x5B, NOTIFY = 0x5D;

    public static byte[] request(int id, byte... body) {
        byte[] r = new byte[6 + body.length];
        r[0] = 0x05;
        r[1] = REQUEST;
        r[2] = (byte) (body.length + 2);
        r[3] = (byte) ((body.length + 2) >> 8);
        r[4] = (byte) id;
        r[5] = (byte) (id >> 8);
        System.arraycopy(body, 0, r, 6, body.length);
        return r;
    }

    public static int type(byte[] packet) {
        return packet[1] & 255;
    }

    public static int id(byte[] packet) {
        return u16(packet, 4);
    }

    static int u16(byte[] b, int at) {
        return (b[at] & 255) | (b[at + 1] & 255) << 8;
    }

    /** Cuts the incoming bytes into whole packets. */
    public static final class Parser {
        private byte[] got = new byte[0];

        public List<byte[]> feed(byte[] buf, int len) {
            byte[] all = Arrays.copyOf(got, got.length + len);
            System.arraycopy(buf, 0, all, got.length, len);
            List<byte[]> out = new ArrayList<>();
            int at = 0;
            while (all.length - at >= 4) {
                int n = u16(all, at + 2);
                if ((all[at] & 0x0F) != 5 || n < 2) {
                    at++;
                    continue;
                }
                if (all.length - at < 4 + n) break;
                out.add(Arrays.copyOfRange(all, at, at + 4 + n));
                at += 4 + n;
            }
            got = Arrays.copyOfRange(all, at, all.length);
            return out;
        }
    }
}
