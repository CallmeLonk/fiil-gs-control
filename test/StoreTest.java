import com.gscontrol.app.proto.EqDesign;
import com.gscontrol.app.proto.EqStore;
import com.gscontrol.app.proto.Race;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class StoreTest {
    static final int DIRECTORY = 0xE402, SLOT = 0xE42C;
    static final double[] GAINS = {6, 5, 4, 2, 0, 0, -1, -3, 2, 1};
    /** The EQ that was set in the vendor app when vendor-save.txt was read from the headset. */
    static final double[] VENDOR_GAINS = {10, -10, 6, -6, 5, -5, 4, -4, 4, 0};
    static int checks;

    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    static byte[] hex(String s) {
        byte[] r = new byte[s.length() / 2];
        for (int i = 0; i < r.length; i++) r[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return r;
    }

    /** Behaves like the two earbuds: one is connected, the other is reached through the relay. */
    static final class Headset implements EqStore.Port {
        static byte[] start;
        final Map<Integer, byte[]> agent = new HashMap<>(), peer = new HashMap<>();
        boolean peerPresent = true, room = true;
        int writes, failWriteFrom = Integer.MAX_VALUE, failWriteTo = Integer.MAX_VALUE;
        int corruptWrite = -1, silentWrite = -1;

        Headset(String file) throws Exception {
            for (String l : Files.readAllLines(Paths.get(file))) {
                String[] p = l.split(" ");
                (p[0].equals("A") ? agent : peer).put(Integer.parseInt(p[1], 16), hex(p[3]));
            }
            if (start != null) {
                agent.put(SLOT, start);
                peer.put(SLOT, start);
            }
        }

        @Override public byte[] ask(byte[] packet, int type, int id) {
            List<byte[]> in = new Race.Parser().feed(packet, packet.length);
            check(in.size() == 1 && in.get(0).length == packet.length, "one whole packet per request");
            check(packet[1] == 0x5A, "request type");
            int cmd = Race.id(packet);
            byte[] body = Arrays.copyOfRange(packet, 6, packet.length);
            if (cmd == 0x0D00) return packet(0x5B, cmd, peerPresent ? new byte[] {0, 0, 5, 6} : new byte[] {0, 0});
            if (cmd == 0x0D01) {
                check(body[0] == 5 && body[1] == 6, "relay address");
                byte[] inner = serve(peer, Arrays.copyOfRange(body, 2, body.length));
                if (inner == null) return null;
                byte[] out = new byte[inner.length + 2];
                out[0] = 5;
                out[1] = 6;
                System.arraycopy(inner, 0, out, 2, inner.length);
                return packet(0x5D, cmd, out);
            }
            return serve(agent, packet);
        }

        byte[] serve(Map<Integer, byte[]> nv, byte[] p) {
            int cmd = Race.id(p);
            if (cmd == 0x0A03) return packet(0x5B, cmd, new byte[] {(byte) (room ? 1 : 0)});
            int key = (p[6] & 255) | (p[7] & 255) << 8;
            if (cmd == 0x0A00) {
                byte[] v = nv.getOrDefault(key, new byte[0]), r = new byte[v.length + 2];
                r[0] = (byte) v.length;
                r[1] = (byte) (v.length >> 8);
                System.arraycopy(v, 0, r, 2, v.length);
                return packet(0x5B, cmd, r);
            }
            check(cmd == 0x0A01, "unexpected command " + Integer.toHexString(cmd));
            check(key == SLOT, "wrote outside the custom EQ slot: " + Integer.toHexString(key));
            check(p.length == 8 + 844, "slot size must not change");
            int n = writes++;
            if (n >= failWriteFrom && n < failWriteTo) return packet(0x5B, cmd, new byte[] {1});
            byte[] v = Arrays.copyOfRange(p, 8, p.length);
            if (n == corruptWrite) v[100] ^= 1;
            nv.put(key, v);
            return n == silentWrite ? null : packet(0x5B, cmd, new byte[] {0});
        }

        static byte[] packet(int type, int id, byte[] body) {
            byte[] r = Race.request(id, body);
            r[1] = (byte) type;
            return r;
        }

        boolean both(byte[] v) {
            return Arrays.equals(agent.get(SLOT), v) && Arrays.equals(peer.get(SLOT), v);
        }
    }

    public static void main(String[] a) throws Exception {
        byte[] vendor = new Headset(a[1]).agent.get(SLOT);
        check(Arrays.equals(EqDesign.storedBlock(VENDOR_GAINS), vendor), "must equal what the vendor app stored for the same EQ");
        run(a[0], null);
        run(a[0], vendor);
        System.out.println("StoreTest OK, " + checks + " checks");
    }

    /** All cases, starting from the given content of the slot, or from the factory content. */
    static void run(String file, byte[] start) throws Exception {
        Headset.start = start;
        byte[] first = new Headset(file).agent.get(SLOT), want = EqDesign.storedBlock(GAINS);
        check(want.length == 844 && !Arrays.equals(want, first), "stored block");

        Headset h = new Headset(file);
        check(EqStore.save(h, GAINS) == EqStore.Outcome.SAVED && h.both(want), "save to both buds");
        check(h.writes == 2, "one write per bud");
        check(EqStore.save(h, GAINS) == EqStore.Outcome.SAVED && h.writes == 2, "saving the same again writes nothing");
        check(EqStore.save(h, new double[10]) == EqStore.Outcome.SAVED && h.both(EqDesign.storedBlock(new double[10])), "all at 0");

        h = new Headset(file);
        h.peerPresent = false;
        check(EqStore.save(h, GAINS) == EqStore.Outcome.ONE_BUD && h.writes == 0, "second bud missing");

        h = new Headset(file);
        h.room = false;
        check(EqStore.save(h, GAINS) == EqStore.Outcome.RESTORED && h.writes == 0 && h.both(first), "no room for the write");

        for (int bad = 0; bad < 2; bad++) {
            h = new Headset(file);
            h.failWriteFrom = bad;
            h.failWriteTo = bad + 1;
            check(EqStore.save(h, GAINS) == EqStore.Outcome.RESTORED && h.both(first), "refused write " + bad);
            h = new Headset(file);
            h.corruptWrite = bad;
            check(EqStore.save(h, GAINS) == EqStore.Outcome.RESTORED && h.both(first), "corrupted write " + bad);
        }
        h = new Headset(file);
        h.silentWrite = 0;
        check(EqStore.save(h, GAINS) == EqStore.Outcome.SAVED && h.both(want), "lost reply but the data is there");
        h = new Headset(file);
        h.failWriteFrom = 1;
        check(EqStore.save(h, GAINS) == EqStore.Outcome.DAMAGED, "cannot restore must be reported");

        unsupported(file, DIRECTORY, true);
        unsupported(file, DIRECTORY, false);
        unsupported(file, SLOT, true);
        unsupported(file, SLOT, false);
    }

    /** An unknown memory layout on either bud must stop everything before the first write. */
    static void unsupported(String file, int key, boolean onAgent) throws Exception {
        for (int kind = 0; kind < 3; kind++) {
            Headset h = new Headset(file);
            Map<Integer, byte[]> nv = onAgent ? h.agent : h.peer;
            byte[] v = nv.get(key).clone();
            if (kind == 0) nv.remove(key);
            else if (kind == 1) nv.put(key, Arrays.copyOf(v, v.length - 4));
            else {
                // Directory: group 16 points elsewhere. Slot: a different number of bands.
                if (key == DIRECTORY) v[v.length - 2] = 0x2D; else v[8] = 9;
                nv.put(key, v);
            }
            check(EqStore.save(h, GAINS) == EqStore.Outcome.UNSUPPORTED && h.writes == 0, "unknown layout " + Integer.toHexString(key) + " " + kind);
        }
    }
}
