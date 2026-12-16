package org.runejs.client.sound;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

import javax.sound.midi.Instrument;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.Patch;
import javax.sound.midi.Soundbank;
import javax.sound.midi.Synthesizer;

/**
 * The game's own instruments: a SoundFont (SF2) played by Java's software synthesizer, so the music sounds the same
 * on every machine instead of on whatever MIDI device the system offers.
 *
 * The soundbank the game uses was made from Old School RuneScape's instrument patches, and it carries their
 * numbering and two faults that Java's synthesizer (Gervill) cannot play past. Both are repaired in memory as it is
 * read; the file itself is never changed:
 * <ul>
 * <li>its drum kits are in bank 1 (OSRS patch 128 and up) where SF2 puts drum kits in bank 128, so channel 10 found
 * no kit and the drums were silent; they are moved to bank 128;</li>
 * <li>ten of its samples (converted OSRS synth sounds) say their sample rate is 0, which divides by zero in Gervill's
 * resampler and stops the music; OSRS plays those sounds at 22050 Hz, so that is what they are given;</li>
 * <li>its standard kit has no low tom (key 45) or high tom (key 50), and those hits were silent; they get copies of
 * the nearest toms (see {@link SoundFontKits}).</li>
 * </ul>
 * General MIDI programs the soundbank lacks (49, 84 and 110 in this one) would fall back to program 0, a piano; they
 * are played by the nearest instrument it has instead (see {@link #standIn(int, boolean[])}).
 */
public final class MusicSoundbank {
    /** The rate OSRS plays its synth sounds at, for samples that give none. */
    static final int SYNTH_SAMPLE_RATE = 22050;
    /** The SF2 bank that holds drum kits. */
    private static final int PERCUSSION_BANK = 128;
    private static final int PRESET_HEADER_SIZE = 38;
    private static final int SAMPLE_HEADER_SIZE = 46;

    /**
     * Stand-ins for General MIDI programs a soundbank may lack, by program: String Ensemble 2 by String Ensemble 1,
     * Lead 5 (charang) by Lead 2 (sawtooth), Fiddle by Violin.
     */
    private static final int[][] STAND_INS = {{49, 48}, {84, 81}, {110, 40}};

    /** Where the game's soundbank is read from, until the cache delivers it: a file path. */
    private static final String PROPERTY = "runejs.music.soundbank";

    /** Where the soundbank in use came from, and the stand-ins it was given; null while none is in use. */
    private static volatile String source;
    private static volatile String readFrom;
    private static volatile List<String> standIns = new ArrayList<>();

    private MusicSoundbank() {
    }

    /**
     * The game's soundbank, if this client has one: read and repaired, or null (no soundbank configured, or one that
     * could not be read, in which case the music plays as the 435 client's did).
     */
    static Soundbank configured() {
        String path = System.getProperty(PROPERTY);
        if (path == null || path.isEmpty()) {
            return null;
        }
        try {
            Soundbank soundbank = read(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)));
            readFrom = path;
            return soundbank;
        } catch (Exception exception) {
            return null;
        }
    }

    /** Where the soundbank in use came from, or null when the music goes to the system's MIDI receiver. */
    public static String source() {
        return source;
    }

    /** The missing programs given stand-ins, as "from=to". */
    public static List<String> standIns() {
        return standIns;
    }

    /**
     * Reads a SoundFont, repaired as described above.
     */
    public static Soundbank read(byte[] sf2) throws Exception {
        return MidiSystem.getSoundbank(new ByteArrayInputStream(repair(sf2)));
    }

    /**
     * Makes a synthesizer play this soundbank: its own instruments out, these in, and every General MIDI program the
     * soundbank lacks played by a stand-in. Returns the programs that were given one, as "from=to".
     */
    public static List<String> install(Synthesizer synthesizer, Soundbank soundbank) {
        Soundbank builtIn = synthesizer.getDefaultSoundbank();
        if (builtIn != null) {
            synthesizer.unloadAllInstruments(builtIn);
        }
        synthesizer.loadAllInstruments(soundbank);

        // A plain Patch finds melodic instruments only: Gervill matches drum kits by a flag only its own patches carry
        boolean[] present = new boolean[128];
        for (int program = 0; program < 128; program++) {
            present[program] = soundbank.getInstrument(new Patch(0, program)) != null;
        }
        List<String> standIns = new ArrayList<>();
        if (builtIn == null) {
            return standIns;
        }
        for (int program = 0; program < 128; program++) {
            if (present[program]) {
                continue;
            }
            int standIn = standIn(program, present);
            // The built-in soundbank's instrument only carries the patch number: Gervill maps it onto the stand-in
            Instrument carrier = builtIn.getInstrument(new Patch(0, program));
            Instrument target = standIn < 0 ? null : soundbank.getInstrument(new Patch(0, standIn));
            if (carrier != null && target != null && synthesizer.remapInstrument(carrier, target)) {
                standIns.add(program + "=" + standIn);
            }
        }
        MusicSoundbank.standIns = standIns;
        source = readFrom;
        return standIns;
    }

    /**
     * The program to play in place of a missing one: the listed stand-in, else the nearest present program in the
     * same General MIDI family of eight, else -1.
     */
    static int standIn(int program, boolean[] present) {
        for (int[] pair : STAND_INS) {
            if (pair[0] == program && present[pair[1]]) {
                return pair[1];
            }
        }
        int family = program & ~7;
        for (int distance = 1; distance < 8; distance++) {
            for (int candidate : new int[]{program - distance, program + distance}) {
                if (candidate >= family && candidate < family + 8 && present[candidate]) {
                    return candidate;
                }
            }
        }
        return -1;
    }

    /**
     * A copy of the SoundFont with the repairs made. The file is walked chunk by chunk (RIFF 'sfbk', LIST 'pdta',
     * then 'phdr' and 'shdr'), so nothing in the sample data is ever mistaken for a header.
     */
    static byte[] repair(byte[] sf2) {
        byte[] out = sf2.clone();
        if (out.length < 12 || !tag(out, 0, "RIFF") || !tag(out, 8, "sfbk")) {
            return out;
        }
        int end = Math.min(out.length, 8 + le32(out, 4));
        for (int at = 12; at + 8 <= end; at += 8 + pad(le32(out, at + 4))) {
            int size = le32(out, at + 4);
            if (tag(out, at, "LIST") && tag(out, at + 8, "pdta")) {
                int listEnd = Math.min(end, at + 8 + size);
                for (int sub = at + 12; sub + 8 <= listEnd; sub += 8 + pad(le32(out, sub + 4))) {
                    int subSize = le32(out, sub + 4);
                    if (tag(out, sub, "phdr")) {
                        moveDrumKits(out, sub + 8, subSize);
                    } else if (tag(out, sub, "shdr")) {
                        giveSampleRates(out, sub + 8, subSize);
                    }
                }
            }
        }
        return SoundFontKits.fill(out);
    }

    /**
     * Drum kits in bank 1 go to bank 128, when the soundbank has no bank 128 of its own (the OSRS numbering, where
     * patch 128 is the standard kit). The last record is the terminal one and is left alone.
     */
    private static void moveDrumKits(byte[] out, int start, int size) {
        int records = size / PRESET_HEADER_SIZE - 1;
        boolean hasPercussionBank = false;
        for (int i = 0; i < records; i++) {
            if (le16(out, start + i * PRESET_HEADER_SIZE + 22) == PERCUSSION_BANK) {
                hasPercussionBank = true;
            }
        }
        if (hasPercussionBank) {
            return;
        }
        for (int i = 0; i < records; i++) {
            int bank = start + i * PRESET_HEADER_SIZE + 22;
            if (le16(out, bank) == 1) {
                out[bank] = (byte) PERCUSSION_BANK;
                out[bank + 1] = 0;
            }
        }
    }

    private static void giveSampleRates(byte[] out, int start, int size) {
        int records = size / SAMPLE_HEADER_SIZE - 1;
        for (int i = 0; i < records; i++) {
            int rate = start + i * SAMPLE_HEADER_SIZE + 36;
            if (le32(out, rate) == 0) {
                out[rate] = (byte) SYNTH_SAMPLE_RATE;
                out[rate + 1] = (byte) (SYNTH_SAMPLE_RATE >> 8);
                out[rate + 2] = 0;
                out[rate + 3] = 0;
            }
        }
    }

    private static boolean tag(byte[] data, int at, String name) {
        for (int i = 0; i < 4; i++) {
            if (data[at + i] != name.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static int pad(int size) {
        return size + (size & 1);
    }

    private static int le16(byte[] data, int at) {
        return (data[at] & 0xff) | (data[at + 1] & 0xff) << 8;
    }

    private static int le32(byte[] data, int at) {
        return le16(data, at) | le16(data, at + 2) << 16;
    }
}
