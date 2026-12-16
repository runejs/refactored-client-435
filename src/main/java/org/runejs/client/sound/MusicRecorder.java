package org.runejs.client.sound;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Map;

import javax.sound.midi.MidiSystem;
import javax.sound.midi.Synthesizer;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;

/**
 * Plays the client's music into a WAV file instead of the speakers: a test harness's ears.
 *
 * With {@code -Drunejs.music.record=<file.wav>} the MIDI player gets this recorder's receiver in place of the system's
 * default one. The receiver is Java's own software synthesizer (Gervill, with the soundbank it would load anyway),
 * opened as a stream rather than on an audio device, so it works headless and never touches the system's audio
 * daemon. A thread pulls the stream at the pace of the wall clock, as a sound card would, and appends it to the file,
 * whose header is kept current so the file can be played back even if the client is killed.
 *
 * Opening the synthesizer as a stream uses Gervill's {@code AudioSynthesizer} interface, which is not exported: the
 * JVM needs {@code --add-exports java.desktop/com.sun.media.sound=ALL-UNNAMED}.
 */
public final class MusicRecorder {
    private static final String PROPERTY = "runejs.music.record";
    private static final AudioFormat FORMAT = new AudioFormat(44100f, 16, 2, true, false);
    private static final int CHUNK_FRAMES = 441;
    private static final int HEADER_BYTES = 44;

    private static volatile File recording;

    private MusicRecorder() {
    }

    /** Whether this JVM records its music instead of playing it. */
    public static boolean enabled() {
        return System.getProperty(PROPERTY) != null;
    }

    /** The file being written, once the recorder has started. */
    public static File recording() {
        return recording;
    }

    /**
     * Opens the synthesizer as a stream and starts the thread that writes it to the file. The synthesizer is open
     * when this returns, with its built-in soundbank; the caller may swap that for the game's.
     */
    static Synthesizer openSynthesizer() throws Exception {
        File file = new File(System.getProperty(PROPERTY));
        Synthesizer synthesizer = MidiSystem.getSynthesizer();
        Class<?> audioSynthesizer = Class.forName("com.sun.media.sound.AudioSynthesizer");
        AudioInputStream stream = (AudioInputStream) audioSynthesizer.getMethod("openStream", AudioFormat.class, Map.class)
                .invoke(synthesizer, FORMAT, null);

        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        RandomAccessFile out = new RandomAccessFile(file, "rw");
        out.setLength(0);
        writeHeader(out, 0);
        recording = file;

        Thread writer = new Thread(() -> pump(stream, out), "music-record");
        writer.setDaemon(true);
        writer.start();
        return synthesizer;
    }

    private static void pump(AudioInputStream stream, RandomAccessFile out) {
        int frameBytes = FORMAT.getFrameSize();
        byte[] chunk = new byte[CHUNK_FRAMES * frameBytes];
        long started = System.nanoTime();
        long frames = 0;
        try {
            while (true) {
                long due = started + frames * 1_000_000_000L / (long) FORMAT.getFrameRate();
                long wait = due - System.nanoTime();
                if (wait > 0) {
                    Thread.sleep(wait / 1_000_000L, (int) (wait % 1_000_000L));
                }
                int read = 0;
                while (read < chunk.length) {
                    int n = stream.read(chunk, read, chunk.length - read);
                    if (n < 0) {
                        return;
                    }
                    read += n;
                }
                out.seek(HEADER_BYTES + frames * frameBytes);
                out.write(chunk, 0, read);
                frames += read / frameBytes;
                writeHeader(out, frames * frameBytes);
            }
        } catch (InterruptedException | IOException e) {
            // The recording ends here; what was written stays playable.
        }
    }

    private static void writeHeader(RandomAccessFile out, long dataBytes) throws IOException {
        int channels = FORMAT.getChannels();
        int rate = (int) FORMAT.getSampleRate();
        int bits = FORMAT.getSampleSizeInBits();
        byte[] header = new byte[HEADER_BYTES];
        put(header, 0, "RIFF");
        le32(header, 4, (int) (36 + dataBytes));
        put(header, 8, "WAVE");
        put(header, 12, "fmt ");
        le32(header, 16, 16);
        le16(header, 20, 1);
        le16(header, 22, channels);
        le32(header, 24, rate);
        le32(header, 28, rate * channels * bits / 8);
        le16(header, 32, channels * bits / 8);
        le16(header, 34, bits);
        put(header, 36, "data");
        le32(header, 40, (int) dataBytes);
        out.seek(0);
        out.write(header);
    }

    private static void put(byte[] to, int at, String text) {
        for (int i = 0; i < text.length(); i++) {
            to[at + i] = (byte) text.charAt(i);
        }
    }

    private static void le16(byte[] to, int at, int value) {
        to[at] = (byte) value;
        to[at + 1] = (byte) (value >> 8);
    }

    private static void le32(byte[] to, int at, int value) {
        le16(to, at, value);
        le16(to, at + 2, value >> 16);
    }
}
