package org.runejs.harness;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.sound.midi.MidiSystem;
import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.Soundbank;
import javax.sound.midi.Synthesizer;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;

import org.runejs.client.sound.MusicSoundbank;

/**
 * Plays single notes through the soundbank the client's music uses, on a synthesizer of its own opened as a stream
 * (no audio device, faster than real time), and measures each: what a player would hear from that note, with every
 * repair the client made to the soundbank. Needs {@code --add-exports java.desktop/com.sun.media.sound=ALL-UNNAMED},
 * as the music recorder does.
 */
final class SoundbankProbe {
    private static final AudioFormat FORMAT = new AudioFormat(44100f, 16, 2, true, false);
    private static final int VELOCITY = 100;
    // How long a note is measured for, and the silence let through after it so the next starts clean
    private static final float SOUND_SECONDS = 0.3f;
    private static final float TAIL_SECONDS = 0.5f;

    private SoundbankProbe() {
    }

    /**
     * Each note ({channel, program, key}) played alone at velocity 100: its RMS over the first 0.3 s, as {channel,
     * program, key, rms}.
     */
    static List<Map<String, Object>> probe(List<?> notes) throws Exception {
        Soundbank soundbank = MusicSoundbank.inUse();
        if (soundbank == null) {
            throw new IllegalStateException("The music plays through no game soundbank.");
        }
        Synthesizer synthesizer = MidiSystem.getSynthesizer();
        Class<?> audioSynthesizer = Class.forName("com.sun.media.sound.AudioSynthesizer");
        AudioInputStream stream = (AudioInputStream) audioSynthesizer.getMethod("openStream", AudioFormat.class, Map.class)
                .invoke(synthesizer, FORMAT, null);
        List<Map<String, Object>> results = new ArrayList<>();
        try {
            MusicSoundbank.apply(synthesizer, soundbank);
            Receiver receiver = synthesizer.getReceiver();
            for (Object entry : notes) {
                Map<?, ?> note = (Map<?, ?>) entry;
                int channel = ((Number) note.get("channel")).intValue();
                int program = ((Number) note.get("program")).intValue();
                int key = ((Number) note.get("key")).intValue();
                receiver.send(new ShortMessage(ShortMessage.PROGRAM_CHANGE, channel, program, 0), -1);
                receiver.send(new ShortMessage(ShortMessage.NOTE_ON, channel, key, VELOCITY), -1);
                double rms = rms(read(stream, SOUND_SECONDS));
                receiver.send(new ShortMessage(ShortMessage.NOTE_OFF, channel, key, 0), -1);
                read(stream, TAIL_SECONDS);
                Map<String, Object> result = Json.object();
                result.put("channel", channel);
                result.put("program", program);
                result.put("key", key);
                result.put("rms", Math.round(rms));
                results.add(result);
            }
        } finally {
            synthesizer.close();
        }
        return results;
    }

    private static byte[] read(AudioInputStream stream, float seconds) throws Exception {
        byte[] data = new byte[(int) (seconds * FORMAT.getFrameRate()) * FORMAT.getFrameSize()];
        int read = 0;
        while (read < data.length) {
            int n = stream.read(data, read, data.length - read);
            if (n < 0) {
                break;
            }
            read += n;
        }
        return data;
    }

    private static double rms(byte[] data) {
        double sum = 0;
        int samples = data.length / 2;
        for (int i = 0; i < samples; i++) {
            short sample = (short) ((data[2 * i] & 0xff) | (data[2 * i + 1] << 8));
            sum += sample * (double) sample;
        }
        return Math.sqrt(sum / Math.max(1, samples));
    }
}
