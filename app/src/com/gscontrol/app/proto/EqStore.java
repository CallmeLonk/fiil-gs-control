package com.gscontrol.app.proto;

import java.util.Arrays;

/**
 * Stores the custom EQ inside the earbuds. It writes one memory slot only, the one EQ 16 already uses, and only when
 * the memory of both earbuds looks exactly as expected. Every write is read back; when it differs, the old content
 * is put back.
 */
public final class EqStore {
    private EqStore() {}

    public enum Outcome {
        SAVED,
        /** The second earbud is not connected; nothing was written. */
        ONE_BUD,
        /** The headset did not answer; nothing was written. */
        NO_REPLY,
        /** The memory is laid out differently than expected; nothing was written. */
        UNSUPPORTED,
        /** Saving failed and both earbuds have their previous EQ again. */
        RESTORED,
        /** Saving failed and the previous EQ could not be put back. */
        DAMAGED
    }

    /** Sends a packet and waits for the reply with this type and id; null when none came. */
    public interface Port {
        byte[] ask(byte[] packet, int type, int id);
    }

    private static final int READ = 0x0A00, WRITE = 0x0A01, RECLAIM = 0x0A03, PEERS = 0x0D00, RELAY = 0x0D01;
    private static final int PEER_TYPE = 5, MAX_READ = 1000, TRIES = 3;

    /** The list of the 16 EQs with the slots they use, and the slot of the custom one. */
    private static final int DIRECTORY = 0xE402, SLOT = 0xE42C;

    public static Outcome save(Port port, double[] gains) {
        byte[] want = EqDesign.storedBlock(gains);
        byte[] peers = port.ask(Race.request(PEERS), Race.RESPONSE, PEERS);
        if (peers == null) return Outcome.NO_REPLY;
        byte[] address = null;
        for (int i = 6; i + 1 < peers.length && address == null; i += 2)
            if (peers[i] == PEER_TYPE) address = new byte[] {peers[i], peers[i + 1]};
        if (address == null) return Outcome.ONE_BUD;

        // The vendor app also writes the second earbud first.
        Bud[] buds = {new Bud(port, address), new Bud(port, null)};
        byte[][] old = new byte[buds.length][];
        for (int i = 0; i < buds.length; i++) {
            byte[] directory = buds[i].read(DIRECTORY);
            old[i] = directory == null ? null : buds[i].read(SLOT);
            if (old[i] == null) return Outcome.NO_REPLY;
            if (!customUsesSlot(directory) || !EqDesign.isStoredBlock(old[i])) return Outcome.UNSUPPORTED;
        }

        boolean ok = true;
        for (int i = 0; i < buds.length && ok; i++) ok = buds[i].put(want, old[i]);
        if (ok) return Outcome.SAVED;

        boolean restored = true;
        for (int i = 0; i < buds.length; i++) restored &= buds[i].put(old[i], buds[i].read(SLOT));
        return restored ? Outcome.RESTORED : Outcome.DAMAGED;
    }

    /** True when the directory lists 16 EQs and the last one uses the custom slot and nothing else. */
    private static boolean customUsesSlot(byte[] d) {
        if (d.length < 2 || Race.u16(d, 0) != GsState.EQ_CUSTOM) return false;
        int at = 2;
        for (int group = 1; ; group++) {
            if (at + 2 > d.length) return false;
            int n = Race.u16(d, at);
            at += 2;
            if (at + 4 * n > d.length) return false;
            if (group == GsState.EQ_CUSTOM)
                return n == 1 && at + 4 == d.length && Race.u16(d, at) == 0 && Race.u16(d, at + 2) == SLOT;
            at += 4 * n;
        }
    }

    /** One earbud: the connected one, or the other one when an address is given. */
    private static final class Bud {
        private final Port port;
        private final byte[] address;

        Bud(Port port, byte[] address) {
            this.port = port;
            this.address = address;
        }

        private byte[] ask(int id, byte... body) {
            byte[] packet = Race.request(id, body);
            if (address == null) return port.ask(packet, Race.RESPONSE, id);
            byte[] wrapped = Arrays.copyOf(address, 2 + packet.length);
            System.arraycopy(packet, 0, wrapped, 2, packet.length);
            byte[] r = port.ask(Race.request(RELAY, wrapped), Race.NOTIFY, RELAY);
            if (r == null || r.length < 8 + 6) return null;
            byte[] inner = Arrays.copyOfRange(r, 8, r.length);
            return Race.type(inner) == Race.RESPONSE && Race.id(inner) == id ? inner : null;
        }

        /** Content of a slot, empty when it has none; null when no valid answer came. */
        byte[] read(int slot) {
            for (int i = 0; i < TRIES; i++) {
                byte[] r = ask(READ, (byte) slot, (byte) (slot >> 8), (byte) MAX_READ, (byte) (MAX_READ >> 8));
                if (r != null && r.length >= 8 && r.length == 8 + Race.u16(r, 6)) return Arrays.copyOfRange(r, 8, r.length);
            }
            return null;
        }

        /** Makes the custom slot hold this content; true only when reading it back shows exactly that. */
        boolean put(byte[] content, byte[] current) {
            if (Arrays.equals(content, current)) return true;
            byte[] r = ask(RECLAIM, (byte) content.length, (byte) (content.length >> 8));
            // Unlike the other commands, this one answers 1 when there is room.
            if (r == null || r.length < 7 || r[6] != 1) return false;
            byte[] body = new byte[2 + content.length];
            body[0] = (byte) SLOT;
            body[1] = (byte) (SLOT >> 8);
            System.arraycopy(content, 0, body, 2, content.length);
            // What counts is the content afterwards, not the reply.
            ask(WRITE, body);
            return Arrays.equals(content, read(SLOT));
        }
    }
}
