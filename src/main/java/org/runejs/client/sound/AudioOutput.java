package org.runejs.client.sound;

/**
 * Whether this client may open the machine's audio devices at all.
 *
 * Opening them goes through Java Sound ({@code MidiSystem.getReceiver}, {@code AudioSystem.getLine}), which loads
 * the platform's native sound library and talks to the system's audio daemon. A client that nobody listens to, the
 * headless harness above all, has no use for that, and it can hang there before ever connecting when the daemon is
 * stuck (macOS coreaudiod). Without audio output the music and sound systems keep all their bookkeeping (what is
 * playing, what the server asked for) and simply have no player to hand samples to, which every one of their calls
 * already allows for.
 */
public final class AudioOutput {
    private static volatile boolean disabled = false;

    private AudioOutput() {
    }

    /**
     * Never open the audio devices in this JVM. Call before the client starts up.
     */
    public static void disable() {
        disabled = true;
    }

    /**
     * False once {@link #disable()} has been called, and in any JVM running with {@code java.awt.headless=true}.
     */
    public static boolean available() {
        return !disabled && !Boolean.getBoolean("java.awt.headless");
    }
}
