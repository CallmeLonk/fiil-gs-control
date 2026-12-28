package com.gscontrol.app.proto;

/** Turns ten band gains into the filter coefficients the headset's chip expects. */
public final class EqDesign {
    private EqDesign() {}

    public static final double[] FREQS = {200, 280, 400, 550, 770, 1000, 2000, 4000, 8000, 16000};
    public static final int MAX_GAIN = 10;
    private static final double Q = 2;

    /** Sampling rates in the order the vendor app stores them, and the chip's codes for them. */
    private static final double[] RATES = {96000, 88200, 48000, 44100};
    private static final int[] RATE_CODES = {6, 5, 2, 1};
    /** The codes in the slot of a headset whose custom EQ was never saved. */
    private static final int[] FACTORY_CODES = {1, 2, 6, 9};

    /** Margin on the first section, largest level allowed inside the chain, most make-up gain at the end. */
    private static final double MARGIN = 1.19, LIMIT = 4, MAX_MAKEUP = 2 * MARGIN;
    /** The chip multiplies the last value by 32. */
    private static final double OUTPUT_SHIFT = 32;

    /** One peaking filter: {b0, b1/b0, b2/b0, a1, a2}, with a0 = 1. */
    private static double[] peaking(double fs, double freq, double gainDb) {
        double a = Math.pow(10, gainDb / 40), w = 2 * Math.PI * freq / fs, alpha = Math.sin(w) / (2 * Q);
        double a0 = 1 + alpha / a, b0 = 1 + alpha * a, mid = -2 * Math.cos(w);
        return new double[] {b0 / a0, mid / b0, (1 - alpha * a) / b0, mid / a0, (1 - alpha / a) / a0};
    }

    /** Magnitude at angular frequency w, leaving out b0. */
    private static double magnitude(double[] f, double w) {
        double c = Math.cos(w), s = Math.sin(w), c2 = Math.cos(2 * w), s2 = Math.sin(2 * w);
        double nr = 1 + f[1] * c + f[2] * c2, ni = f[1] * s + f[2] * s2;
        double dr = 1 + f[3] * c + f[4] * c2, di = f[3] * s + f[4] * s2;
        return Math.sqrt((nr * nr + ni * ni) / (dr * dr + di * di));
    }

    /** Coefficients for one sampling rate, in the chip's order. */
    public static short[] coefficients(double fs, double[] gains) {
        int n = check(gains).length;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        // Largest boost first; equal gains keep their frequency order.
        java.util.Arrays.sort(order, (x, y) -> Double.compare(gains[y], gains[x]));

        double[][] f = new double[n][];
        double total = 1;
        for (int k = 0; k < n; k++) {
            f[k] = peaking(fs, FREQS[order[k]], gains[order[k]]);
            total *= f[k][0];
        }
        int points = 4000;
        double[] level = new double[points];
        java.util.Arrays.fill(level, 1);
        double[] peak = new double[n];
        for (int k = 0; k < n; k++)
            for (int p = 0; p < points; p++) {
                double w = 2 * Math.PI * 20 * Math.pow(fs / 2 / 20, p / (points - 1.0)) / fs;
                level[p] *= magnitude(f[k], w);
                peak[k] = Math.max(peak[k], level[p]);
            }

        short[] out = new short[1 + n * 10 + 2];
        out[0] = (short) n;
        double scaled = 1;
        int at = 1;
        for (int k = 0; k < n; k++) {
            double scale = 1;
            if (k == 0) scale = MARGIN * Math.max(1, peak[n - 1] * total / LIMIT);
            else if (peak[k] / scaled > LIMIT) scale = Math.max(1, 1 / f[k][0]); // only cuts have b0 < 1
            scaled *= scale;
            at = put(out, at, 1 / scale);
            at = put(out, at, f[k][1] / 2 / scale);
            at = put(out, at, f[k][2] / scale);
            at = put(out, at, f[k][3] / 2);
            at = put(out, at, f[k][4]);
        }
        put(out, at, total * Math.min(scaled, MAX_MAKEUP) / OUTPUT_SHIFT);
        return out;
    }

    /** Stores a value in [-1, 1) as 24 bits, high half first. */
    private static int put(short[] out, int at, double v) {
        long x = Math.max(-0x800000, Math.min(0x7FFFFF, Math.round(v * 0x800000))) << 8;
        out[at] = (short) (x >> 16);
        out[at + 1] = (short) x;
        return at + 2;
    }

    /** The packet that applies the gains at once. Nothing is stored in the headset. */
    public static byte[] livePacket(double[] gains) {
        byte[] block = block(gains), body = new byte[1 + block.length];
        System.arraycopy(block, 0, body, 1, block.length);
        return Race.request(0x0E03, body);
    }

    /** The content of the memory slot of the custom EQ. */
    public static byte[] storedBlock(double[] gains) {
        return block(gains);
    }

    /** True for a ten band EQ as the factory or the vendor app stores it. */
    static boolean isStoredBlock(byte[] b) {
        return hasLayout(b, RATE_CODES) || hasLayout(b, FACTORY_CODES);
    }

    private static boolean hasLayout(byte[] b, int[] codes) {
        int shorts = 1 + FREQS.length * 10 + 2, size = 4 + 2 * shorts;
        if (b.length != 4 + codes.length * size || Race.u16(b, 0) != codes.length || Race.u16(b, 2) != 0) return false;
        for (int i = 0; i < codes.length; i++) {
            int at = 4 + i * size;
            if (Race.u16(b, at) != codes[i] || Race.u16(b, at + 2) != shorts || Race.u16(b, at + 4) != FREQS.length) return false;
        }
        return true;
    }

    private static byte[] block(double[] gains) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        le16(out, RATES.length);
        le16(out, 0);
        for (int i = 0; i < RATES.length; i++) {
            short[] c = coefficients(RATES[i], gains);
            le16(out, RATE_CODES[i]);
            le16(out, c.length);
            for (short s : c) le16(out, s);
        }
        return out.toByteArray();
    }

    private static void le16(java.io.ByteArrayOutputStream o, int v) {
        o.write(v & 255);
        o.write((v >> 8) & 255);
    }

    /** Resulting gain in dB at each frequency, for drawing the curve. */
    public static double[] response(double[] gains, double[] freqs) {
        double fs = 96000;
        double[] db = new double[freqs.length];
        for (int b = 0; b < check(gains).length; b++) {
            double[] f = peaking(fs, FREQS[b], gains[b]);
            for (int i = 0; i < freqs.length; i++)
                db[i] += 20 * Math.log10(f[0] * magnitude(f, 2 * Math.PI * freqs[i] / fs));
        }
        return db;
    }

    private static double[] check(double[] gains) {
        if (gains.length != FREQS.length) throw new IllegalArgumentException("need " + FREQS.length + " gains");
        for (double g : gains)
            if (!(Math.abs(g) <= MAX_GAIN)) throw new IllegalArgumentException("gain " + g);
        return gains;
    }
}
