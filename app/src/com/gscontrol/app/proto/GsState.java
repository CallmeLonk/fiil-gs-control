package com.gscontrol.app.proto;

/** What the headset has reported so far. -1 or null means not known. */
public final class GsState {
    public static final int PRODUCT_ID = 43;

    public static final int INFO = 0x0901, STATUS = 0x0902, SETTING = 0x0904, SOUND = 0x0907, KEYS = 0x0908;
    public static final int INFO_PRODUCT = 0x83, INFO_VERSION = 0x85, INFO_CODEC = 0x95;
    public static final int STATUS_BATTERY = 2, STATUS_EQ = 3, STATUS_PROMPT = 4, STATUS_MULTIPOINT = 0x10,
            STATUS_LATENCY = 0x11, STATUS_LDAC = 0x12, KEYS_MAP = 3;
    public static final int SET_RESET = 1, SET_MULTIPOINT = 2, SET_LATENCY = 3;
    public static final int SOUND_EQ = 1, SOUND_PROMPT = 2, SOUND_KEYS = 3;
    public static final int EQ_CUSTOM = 16;

    /** Battery percent; -1 when absent or not reported yet. */
    public int left = -1, right = -1, box = -1;
    public boolean leftPresent, rightPresent;
    public int productId = -1, codec = -1, eq = -1, promptVolume = -1, multipoint = -1, lowLatency = -1, ldac = -1;
    public String firmware;
    /** Bytes 0-4 are the left earbud, 5-9 the right one. */
    public byte[] keys;

    public boolean bothConnected() {
        return leftPresent && rightPresent;
    }

    private static int percent(byte b) {
        int v = b & 255;
        return v <= 100 ? v : -1;
    }

    /** Returns true when the reply carried a value this class knows. */
    public boolean apply(Frame.Reply r) {
        if (r.status != 0 || r.data.length == 0) return false;
        int v = r.data[0] & 255;
        if (r.cmd == INFO) {
            switch (r.sub) {
                case INFO_PRODUCT: productId = v; return true;
                case INFO_CODEC: codec = v; return true;
                case INFO_VERSION:
                    StringBuilder s = new StringBuilder();
                    for (byte b : r.data) s.append(s.length() > 0 ? "." : "").append(b & 255);
                    firmware = s.toString();
                    return true;
            }
        } else if (r.cmd == STATUS) {
            switch (r.sub) {
                case STATUS_BATTERY:
                    if (r.data.length < 3) return false;
                    left = percent(r.data[0]);
                    right = percent(r.data[1]);
                    box = percent(r.data[2]);
                    leftPresent = v != 0xFF;
                    rightPresent = (r.data[1] & 255) != 0xFF;
                    return true;
                case STATUS_EQ: eq = v; return true;
                case STATUS_PROMPT: promptVolume = v; return true;
                case STATUS_MULTIPOINT: multipoint = v; return true;
                case STATUS_LATENCY: lowLatency = v; return true;
                case STATUS_LDAC: ldac = v; return true;
            }
        } else if (r.cmd == KEYS && r.sub == KEYS_MAP && r.data.length >= 10) {
            keys = java.util.Arrays.copyOf(r.data, 10);
            return true;
        }
        return false;
    }
}
