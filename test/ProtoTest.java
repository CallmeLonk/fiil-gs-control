import com.gscontrol.app.proto.Frame;
import com.gscontrol.app.proto.GsState;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ProtoTest {
    static int checks;

    static void eq(String what, Object want, Object got) {
        checks++;
        if (!String.valueOf(want).equals(String.valueOf(got)))
            throw new AssertionError(what + ": want " + want + ", got " + got);
    }

    static byte[] hex(String s) {
        String[] p = s.trim().split("\\s+");
        byte[] r = new byte[p.length];
        for (int i = 0; i < r.length; i++) r[i] = (byte) Integer.parseInt(p[i], 16);
        return r;
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(s.length() > 0 ? " " : "").append(String.format("%02X", x));
        return s.toString();
    }

    static GsState state(String... frames) {
        GsState st = new GsState();
        Frame.Parser p = new Frame.Parser();
        for (String f : frames) {
            byte[] b = hex(f);
            for (Frame.Reply r : p.feed(b, b.length)) st.apply(r);
        }
        return st;
    }

    static final String PRODUCT = "FF 01 00 04 02 34 89 01 00 83 01 2B";
    static final String BATTERY = "FF 01 00 06 02 34 89 02 00 02 03 FF 63 64";
    static final String KEYS = "FF 01 00 0D 02 34 89 08 00 03 0A 00 05 00 00 00 00 05 00 00 00";

    public static void main(String[] a) {
        requests();
        decode();
        reassembly();
        writes();
        System.out.println("ProtoTest OK, " + checks + " checks");
    }

    static void requests() {
        eq("read product", "FF 01 00 02 02 34 09 01 83 00", hex(Frame.request(0x0901, 0x83)));
        eq("write eq", "FF 01 00 03 02 34 09 07 01 01 05", hex(Frame.request(0x0907, 1, (byte) 5)));
    }

    static void decode() {
        eq("product", 43, state(PRODUCT).productId);
        GsState b = state(BATTERY);
        eq("left absent", -1, b.left);
        eq("right", 99, b.right);
        eq("box", 100, b.box);
        eq("one bud", false, b.bothConnected());
        GsState t = state("FF 01 00 06 02 34 89 02 00 02 03 7F 4F FF");
        eq("7F is unknown", -1, t.left);
        eq("4F", 79, t.right);
        eq("7F bud is still present", true, t.bothConnected());
        GsState k = state(KEYS);
        eq("left double tap", 5, k.keys[1]);
        eq("right double tap", 5, k.keys[6]);
        eq("firmware", "0.4.0.2", state("FF 01 00 07 02 34 89 01 00 85 04 00 04 00 02").firmware);
        eq("codec", 2, state("FF 01 00 04 02 34 89 01 00 95 01 02").codec);
        GsState s = state("FF 01 00 04 02 34 89 02 00 03 01 07", "FF 01 00 04 02 34 89 02 00 04 01 02",
                "FF 01 00 04 02 34 89 02 00 10 01 01", "FF 01 00 04 02 34 89 02 00 11 01 01",
                "FF 01 00 05 02 34 89 02 00 12 02 01 01");
        eq("eq", 7, s.eq);
        eq("prompt", 2, s.promptVolume);
        eq("multipoint", 1, s.multipoint);
        eq("latency", 1, s.lowLatency);
        eq("ldac", 1, s.ldac);
        eq("unknown until read", -1, new GsState().multipoint);
        GsState bad = state("FF 01 00 04 02 34 89 02 01 03 01 07");
        eq("error status changes nothing", -1, bad.eq);
        eq("short battery ignored", -1, state("FF 01 00 04 02 34 89 02 00 02 01 63").right);
    }

    static void reassembly() {
        List<Byte> all = new ArrayList<>();
        for (String s : Arrays.asList("00 13 FF", PRODUCT, BATTERY, KEYS)) for (byte x : hex(s)) all.add(x);
        GsState st = new GsState();
        Frame.Parser p = new Frame.Parser();
        int n = 0;
        for (byte x : all) for (Frame.Reply r : p.feed(new byte[] {x}, 1)) { st.apply(r); n++; }
        eq("byte by byte count", 3, n);
        eq("byte by byte product", 43, st.productId);
        eq("byte by byte box", 100, st.box);
        byte[] joined = new byte[all.size()];
        for (int i = 0; i < joined.length; i++) joined[i] = all.get(i);
        eq("one buffer", 3, new Frame.Parser().feed(joined, joined.length).size());
    }

    static void writes() {
        byte[] ok = hex("FF 01 00 04 02 34 89 07 00 01 01 00");
        Frame.Reply r = new Frame.Parser().feed(ok, ok.length).get(0);
        eq("cmd", 0x0907, r.cmd);
        eq("sub", 1, r.sub);
        eq("accepted", true, r.accepted());
        byte[] no = hex("FF 01 00 04 02 34 89 07 00 01 01 01");
        eq("refused", false, new Frame.Parser().feed(no, no.length).get(0).accepted());
        GsState st = new GsState();
        st.apply(r);
        eq("write reply is not a value", -1, st.eq);
    }
}
