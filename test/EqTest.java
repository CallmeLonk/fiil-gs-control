import com.gscontrol.app.proto.EqDesign;
import java.nio.file.Files;
import java.nio.file.Paths;

public class EqTest {
    public static void main(String[] a) throws Exception {
        int n = 0;
        long worst = 0;
        for (String line : Files.readAllLines(Paths.get(a[0]))) {
            String[] p = line.split(";");
            String[] gs = p[1].split(","), want = p[2].split(" ");
            double[] g = new double[gs.length];
            for (int i = 0; i < g.length; i++) g[i] = Double.parseDouble(gs[i]);
            short[] got = EqDesign.coefficients(Double.parseDouble(p[0]), g);
            if (got.length != want.length) throw new AssertionError(line + " length " + got.length);
            if (got[0] != Short.parseShort(want[0])) throw new AssertionError("band count");
            for (int i = 1; i < got.length; i += 2) {
                long w = (Long.parseLong(want[i]) << 16) | (Long.parseLong(want[i + 1]) & 0xffff);
                long v = ((long) got[i] << 16) | (got[i + 1] & 0xffff);
                long d = Math.abs(w - v);
                worst = Math.max(worst, d);
                // 2^31 is full scale; the chip keeps the top 24 bits
                if (d > (1L << 31) / 10000) throw new AssertionError(p[0] + " " + p[1] + " value " + (i / 2) + " want " + w + " got " + v);
            }
            n++;
        }
        if (n < 200) throw new AssertionError("only " + n + " references");

        byte[] pkt = EqDesign.livePacket(new double[10]);
        int len = 2 + 5 + 4 * (4 + 206);
        check(pkt.length == 4 + len, "packet length " + pkt.length);
        int[] head = {0x05, 0x5A, len & 255, len >> 8, 0x03, 0x0E, 0, 4, 0, 0, 0, 6, 0, 103, 0, 10, 0};
        for (int i = 0; i < head.length; i++) check((pkt[i] & 255) == head[i], "packet byte " + i);
        check((pkt[11 + 210] & 255) == 5 && (pkt[11 + 420] & 255) == 2 && (pkt[11 + 630] & 255) == 1, "rate codes");

        double[] g = new double[10];
        g[5] = 6;
        double[] r = EqDesign.response(g, new double[] {1000, 30});
        check(Math.abs(r[0] - 6) < 0.05 && Math.abs(r[1]) < 0.2, "curve");
        boolean refused = false;
        try { EqDesign.livePacket(new double[] {99, 0, 0, 0, 0, 0, 0, 0, 0, 0}); } catch (IllegalArgumentException e) { refused = true; }
        check(refused, "gain outside +-10 must be refused");
        System.out.println("EqTest OK, " + n + " references, worst difference " + worst / (double) (1L << 31));
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
