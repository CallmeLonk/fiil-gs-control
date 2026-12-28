package com.gscontrol.app.link;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;
import com.gscontrol.app.proto.EqDesign;
import com.gscontrol.app.proto.EqStore;
import com.gscontrol.app.proto.Frame;
import com.gscontrol.app.proto.GsState;
import com.gscontrol.app.proto.Race;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Talks to the headset. Public methods and callbacks run on the main thread. */
public final class GsLink {
    public enum Status { CONNECTING, READY, NO_PERMISSION, BT_OFF, NOT_PAIRED, NOT_CONNECTED, BUSY, WRONG_MODEL, LOST }

    public enum Result { OK, REFUSED, TIMEOUT, ONE_BUD, OFFLINE, NO_MUSIC, NO_EQ_CHANNEL, NOT_SAVED, HALF_SAVED, UNSUPPORTED }

    public interface Listener {
        void onLink(Status s);

        void onState(GsState s);
    }

    public interface Done {
        void onResult(Result r);
    }

    private static final String TAG = "GsLink";
    private static final String COMMANDS = "d52b47bc-2dea-42c4-b26d-20252fceeeb3";
    private static final String EQ = "3e48516c-47c0-4fe5-aa96-e039b51039d9";
    private static final long TIMEOUT_MS = 3000;

    private static final int[][] READS = {
        {GsState.STATUS, GsState.STATUS_BATTERY}, {GsState.STATUS, GsState.STATUS_EQ},
        {GsState.STATUS, GsState.STATUS_PROMPT}, {GsState.STATUS, GsState.STATUS_MULTIPOINT},
        {GsState.STATUS, GsState.STATUS_LATENCY}, {GsState.STATUS, GsState.STATUS_LDAC},
        {GsState.KEYS, GsState.KEYS_MAP}, {GsState.INFO, GsState.INFO_VERSION}, {GsState.INFO, GsState.INFO_CODEC},
    };

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private volatile boolean closed;
    private boolean connecting;

    // Touched by the main thread only.
    private final GsState state = new GsState();
    private Status status = Status.CONNECTING;

    // Touched by the worker thread only.
    private BluetoothDevice device;
    private volatile Channel commands, eq;

    // The request being waited for; guarded by lock.
    private final Object lock = new Object();
    private int waitCmd = -1, waitSub;
    private Frame.Reply answer;
    private int waitType = -1, waitId;
    private byte[] eqAnswer;

    public GsLink(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    public GsState state() {
        return state;
    }

    public Status status() {
        return status;
    }

    public void connect() {
        if (connecting || closed) return;
        connecting = true;
        report(Status.CONNECTING);
        run(() -> {
            Status s = open();
            main.post(() -> {
                connecting = false;
                report(s);
            });
            if (s == Status.READY) readAll();
        });
    }

    public void close() {
        closed = true;
        run(this::drop);
        work.shutdown();
    }

    public void refresh() {
        if (status == Status.READY) run(this::readAll);
    }

    /** Writes a setting, then reads it back so the screen shows what the headset really has. */
    public void set(int cmd, int sub, byte[] payload, int readCmd, int readSub, Done done) {
        Result early = blocked();
        if (early != null) {
            done.onResult(early);
            return;
        }
        run(() -> {
            Result r = write(cmd, sub, payload);
            if (readCmd != 0) ask(readCmd, readSub);
            finish(done, r);
        });
    }

    public void applyEq(double[] gains, Done done) {
        Result early = blocked();
        if (early == null && !audio().isMusicActive()) early = Result.NO_MUSIC;
        if (early != null) {
            done.onResult(early);
            return;
        }
        byte[] packet = EqDesign.livePacket(gains);
        run(() -> {
            // The channel comes first, so a failure here leaves the current sound as it is.
            Result r = openEq() ? selectCustom() : Result.NO_EQ_CHANNEL;
            if (r == Result.OK) r = sendEq(packet);
            ask(GsState.STATUS, GsState.STATUS_EQ);
            finish(done, r);
        });
    }

    /** Stores the gains in both earbuds and switches to them. */
    public void saveEq(double[] gains, Done done) {
        Result early = blocked();
        if (early != null) {
            done.onResult(early);
            return;
        }
        byte[] packet = EqDesign.livePacket(gains);
        boolean playing = audio().isMusicActive();
        run(() -> {
            Result r = openEq() ? result(EqStore.save(this::askEq, gains)) : Result.NO_EQ_CHANNEL;
            if (r == Result.OK) r = selectCustom();
            // Already stored at this point; this only makes the sound change at once.
            if (r == Result.OK && playing) sendEq(packet);
            ask(GsState.STATUS, GsState.STATUS_EQ);
            finish(done, r);
        });
    }

    private Result result(EqStore.Outcome o) {
        Log.i(TAG, "save " + o);
        switch (o) {
            case SAVED: return Result.OK;
            case ONE_BUD: return Result.ONE_BUD;
            case NO_REPLY: return Result.TIMEOUT;
            case UNSUPPORTED: return Result.UNSUPPORTED;
            case RESTORED: return Result.NOT_SAVED;
            default: return Result.HALF_SAVED;
        }
    }

    private Result selectCustom() {
        return write(GsState.SOUND, GsState.SOUND_EQ, new byte[] {GsState.EQ_CUSTOM});
    }

    private Result blocked() {
        if (status != Status.READY) return Result.OFFLINE;
        return state.bothConnected() ? null : Result.ONE_BUD;
    }

    private AudioManager audio() {
        return (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
    }

    private void run(Runnable r) {
        try {
            work.execute(r);
        } catch (RejectedExecutionException ignored) {
            // closed meanwhile
        }
    }

    private void finish(Done done, Result r) {
        main.post(() -> {
            if (!closed) done.onResult(r);
        });
    }

    private void report(Status s) {
        status = s;
        Log.i(TAG, "status " + s);
        if (!closed) listener.onLink(s);
    }

    // ---- worker thread ----

    @SuppressLint("MissingPermission")
    private Status open() {
        drop();
        if (Build.VERSION.SDK_INT >= 31
                && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            return Status.NO_PERMISSION;
        BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
        if (adapter == null || !adapter.isEnabled()) return Status.BT_OFF;
        List<BluetoothDevice> found = new ArrayList<>();
        for (BluetoothDevice d : adapter.getBondedDevices()) if (looksRight(d)) found.add(d);
        if (found.isEmpty()) return Status.NOT_PAIRED;
        if (!bluetoothAudio()) return Status.NOT_CONNECTED;

        boolean wrong = false;
        for (BluetoothDevice d : found) {
            commands = dial(d, COMMANDS, new CommandSink());
            if (commands == null) continue;
            device = d;
            Frame.Reply r = ask(GsState.INFO, GsState.INFO_PRODUCT);
            if (r != null && r.data.length > 0 && (r.data[0] & 255) == GsState.PRODUCT_ID) return Status.READY;
            wrong |= r != null;
            drop();
        }
        return wrong ? Status.WRONG_MODEL : Status.BUSY;
    }

    /** Opens a channel, or returns null. The headset often turns down the first try and takes the next one. */
    private Channel dial(BluetoothDevice d, String uuid, Channel.Sink sink) {
        for (int attempt = 0; attempt < 3 && !closed; attempt++) {
            try {
                if (attempt > 0) Thread.sleep(700);
                return new Channel(d, uuid, sink);
            } catch (IOException e) {
                Log.i(TAG, "connect failed: " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    @SuppressLint("MissingPermission")
    private static boolean looksRight(BluetoothDevice d) {
        ParcelUuid[] ids = d.getUuids();
        if (ids != null) for (ParcelUuid u : ids) if (COMMANDS.equalsIgnoreCase(u.toString())) return true;
        String n = d.getName();
        return n != null && n.toUpperCase(Locale.ROOT).contains("FIIL");
    }

    private boolean bluetoothAudio() {
        for (AudioDeviceInfo i : audio().getDevices(AudioManager.GET_DEVICES_OUTPUTS))
            if (i.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || i.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
                return true;
        return false;
    }

    private void drop() {
        if (commands != null) commands.close();
        if (eq != null) eq.close();
        commands = null;
        eq = null;
    }

    private void readAll() {
        for (int[] r : READS) if (commands != null && !closed) ask(r[0], r[1]);
    }

    private Result write(int cmd, int sub, byte[] payload) {
        if (commands == null) return Result.OFFLINE;
        Frame.Reply r = ask(cmd, sub, payload);
        Result result = r == null ? Result.TIMEOUT : r.accepted() ? Result.OK : Result.REFUSED;
        Log.i(TAG, String.format("write %04x/%02x %s %s", cmd, sub, java.util.Arrays.toString(payload), result));
        return result;
    }

    /** Sends one request and waits for its reply; null when none came. */
    private Frame.Reply ask(int cmd, int sub, byte... payload) {
        Channel c = commands;
        if (c == null) return null;
        synchronized (lock) {
            answer = null;
            waitCmd = cmd;
            waitSub = sub;
            try {
                c.write(Frame.request(cmd, sub, payload));
                long end = android.os.SystemClock.uptimeMillis() + TIMEOUT_MS;
                for (long left = TIMEOUT_MS; answer == null && left > 0 && commands == c;
                        left = end - android.os.SystemClock.uptimeMillis()) lock.wait(left);
            } catch (IOException e) {
                Log.i(TAG, "write failed: " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            waitCmd = -1;
            return answer;
        }
    }

    private boolean openEq() {
        if (eq == null && device != null) eq = dial(device, EQ, new EqSink());
        return eq != null;
    }

    private Result sendEq(byte[] packet) {
        byte[] r = askEq(packet, Race.RESPONSE, Race.id(packet));
        Log.i(TAG, "eq status " + (r == null ? "none" : r[6]));
        if (r == null) return eq == null ? Result.NO_EQ_CHANNEL : Result.TIMEOUT;
        return r[6] == 0 ? Result.OK : Result.REFUSED;
    }

    /** Sends a packet on the EQ channel and waits for the reply with this type and id; null when none came. */
    private byte[] askEq(byte[] packet, int type, int id) {
        Channel c = eq;
        if (c == null) return null;
        synchronized (lock) {
            eqAnswer = null;
            waitType = type;
            waitId = id;
            try {
                c.write(packet);
                long end = android.os.SystemClock.uptimeMillis() + TIMEOUT_MS;
                for (long left = TIMEOUT_MS; eqAnswer == null && left > 0 && eq == c;
                        left = end - android.os.SystemClock.uptimeMillis()) lock.wait(left);
            } catch (IOException e) {
                Log.i(TAG, "eq channel: " + e.getMessage());
                c.close();
                eq = null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            waitType = -1;
            Log.i(TAG, "eq channel " + head(packet) + " -> " + head(eqAnswer));
            return eqAnswer;
        }
    }

    /** The first bytes of a packet, enough to see the command and its status. */
    private static String head(byte[] p) {
        if (p == null) return "no answer";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(p.length, 20); i++) b.append(String.format("%02X ", p[i]));
        return b + "(" + p.length + ")";
    }

    // ---- reader threads ----

    private final class CommandSink implements Channel.Sink {
        private final Frame.Parser parser = new Frame.Parser();

        @Override public void onBytes(byte[] buf, int len) {
            for (Frame.Reply r : parser.feed(buf, len)) {
                main.post(() -> {
                    if (state.apply(r) && !closed) listener.onState(state);
                });
                synchronized (lock) {
                    if (r.cmd == waitCmd && (r.sub == waitSub || r.sub < 0)) {
                        answer = r;
                        lock.notifyAll();
                    }
                }
            }
        }

        @Override public void onLost() {
            synchronized (lock) {
                commands = null;
                lock.notifyAll();
            }
            main.post(() -> {
                if (!connecting && status == Status.READY) report(Status.LOST);
            });
        }
    }

    private final class EqSink implements Channel.Sink {
        private final Race.Parser parser = new Race.Parser();

        @Override public void onBytes(byte[] buf, int len) {
            for (byte[] p : parser.feed(buf, len))
                synchronized (lock) {
                    if (p.length > 6 && Race.type(p) == waitType && Race.id(p) == waitId) {
                        eqAnswer = p;
                        lock.notifyAll();
                    }
                }
        }

        @Override public void onLost() {
            synchronized (lock) {
                eq = null;
                lock.notifyAll();
            }
        }
    }
}
