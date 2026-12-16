package org.runejs.client.sound;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Gives a SoundFont's drum kits the keys they lack, as Roland GS synthesizers did for the game's music in 2006.
 *
 * The game's songs select drum kits (brush, electronic, 808 and others) and play the General MIDI drum keys on them.
 * A soundbank made from OSRS's patches has kits that cover only some keys: the first one's brush, electronic and 808
 * kits silenced the drums of 29 songs and 8 jingles, and its standard kit had no low tom (45) or high tom (50); a
 * second one's standard kit lacks keys 31-34 and 67. GS filled a variation kit's missing keys from the standard kit,
 * and so does this, for every kit in bank 128 (where {@link MusicSoundbank} has already put them), over the drum keys
 * 27-87:
 * <ul>
 * <li>the standard kit (program 0) takes a missing tom from its own neighbouring tom (key 43's zone plays a sample
 * whose pitch is 45; 47-48 share one), else a missing key from the lowest-numbered kit that has it;</li>
 * <li>every other kit takes a key it lacks from the standard kit.</li>
 * </ul>
 * A filled key gets a copy of the source zone limited to that key, with the source instrument's global zone merged in,
 * so it sounds as it does in its own kit; the synthesizer pitches it to the key as for every zone. A kit's own keys
 * are never touched. The SoundFont's preset data (its 'pdta' list) is rebuilt around the new zones; the samples are
 * not moved. A SoundFont whose kits lack nothing comes back unchanged, the same array.
 */
final class SoundFontKits {
    /** A missing tom of the standard kit, then the keys of the same kit whose zone stands in for it, nearest first. */
    private static final int[][] TOM_NEIGHBOURS = {{45, 43, 47}, {50, 48, 47}};
    private static final int STANDARD_KIT = 0;
    private static final int FIRST_KEY = 27;
    private static final int LAST_KEY = 87;

    private static final int PERCUSSION_BANK = 128;
    private static final int GEN_INSTRUMENT = 41;
    private static final int GEN_KEY_RANGE = 43;
    private static final int GEN_VELOCITY_RANGE = 44;
    private static final int GEN_SAMPLE = 53;
    private static final int PHDR = 38;
    private static final int INST = 22;
    private static final int BAG = 4;
    private static final int GEN = 4;

    // The preset data being rebuilt: instruments, their zones and generators
    private byte[] inst;
    private byte[] ibag;
    private byte[] igen;

    private SoundFontKits(byte[] inst, byte[] ibag, byte[] igen) {
        this.inst = inst;
        this.ibag = ibag;
        this.igen = igen;
    }

    /** The SoundFont with its kits' missing keys filled in, or the same array when nothing was missing. */
    static byte[] fill(byte[] sf2) {
        int riffEnd = Math.min(sf2.length, 8 + le32(sf2, 4));
        int listAt = -1;
        for (int at = 12; at + 12 <= riffEnd; at += 8 + pad(le32(sf2, at + 4))) {
            if (tag(sf2, at, "LIST") && tag(sf2, at + 8, "pdta")) {
                listAt = at;
            }
        }
        if (listAt < 0) {
            return sf2;
        }
        int listEnd = listAt + 8 + le32(sf2, listAt + 4);
        Map<String, byte[]> chunks = new LinkedHashMap<>();
        for (int at = listAt + 12; at + 8 <= listEnd; at += 8 + pad(le32(sf2, at + 4))) {
            chunks.put(new String(sf2, at, 4, java.nio.charset.StandardCharsets.ISO_8859_1),
                    Arrays.copyOfRange(sf2, at + 8, at + 8 + le32(sf2, at + 4)));
        }
        byte[] phdr = chunks.get("phdr"), pbag = chunks.get("pbag"), pgen = chunks.get("pgen");
        if (phdr == null || pbag == null || pgen == null || chunks.get("inst") == null || chunks.get("ibag") == null
                || chunks.get("igen") == null) {
            return sf2;
        }
        SoundFontKits kits = new SoundFontKits(chunks.get("inst"), chunks.get("ibag"), chunks.get("igen"));
        if (!kits.fillKits(kitInstruments(phdr, pbag, pgen))) {
            return sf2;
        }

        chunks.put("inst", kits.inst);
        chunks.put("ibag", kits.ibag);
        chunks.put("igen", kits.igen);
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        list.write('p');
        list.write('d');
        list.write('t');
        list.write('a');
        for (Map.Entry<String, byte[]> chunk : chunks.entrySet()) {
            writeChunk(list, chunk.getKey(), chunk.getValue());
        }
        int listSize = 8 + pad(le32(sf2, listAt + 4));
        ByteArrayOutputStream out = new ByteArrayOutputStream(sf2.length + 4096);
        out.write(sf2, 0, listAt);
        writeChunk(out, "LIST", list.toByteArray());
        out.write(sf2, listAt + listSize, sf2.length - (listAt + listSize));
        byte[] rebuilt = out.toByteArray();
        put32(rebuilt, 4, rebuilt.length - 8);
        return rebuilt;
    }

    /** Each kit's instrument by the kit's program: the first instrument of every preset in bank 128. */
    private static TreeMap<Integer, Integer> kitInstruments(byte[] phdr, byte[] pbag, byte[] pgen) {
        TreeMap<Integer, Integer> kits = new TreeMap<>();
        int presets = phdr.length / PHDR - 1;
        for (int p = 0; p < presets; p++) {
            if (le16(phdr, p * PHDR + 22) != PERCUSSION_BANK) {
                continue;
            }
            int program = le16(phdr, p * PHDR + 20);
            int bagEnd = le16(phdr, (p + 1) * PHDR + 24);
            for (int bag = le16(phdr, p * PHDR + 24); bag < bagEnd && !kits.containsKey(program); bag++) {
                for (int g = le16(pbag, bag * BAG); g < le16(pbag, (bag + 1) * BAG); g++) {
                    if (le16(pgen, g * GEN) == GEN_INSTRUMENT) {
                        kits.put(program, le16(pgen, g * GEN + 2));
                        break;
                    }
                }
            }
        }
        return kits;
    }

    /** Fills every kit as the class says; whether anything was added. */
    private boolean fillKits(TreeMap<Integer, Integer> kits) {
        boolean changed = false;
        Integer standard = kits.get(STANDARD_KIT);
        if (standard != null) {
            for (int key = FIRST_KEY; key <= LAST_KEY; key++) {
                if (zoneFor(standard, key) >= 0) {
                    continue;
                }
                int[] source = tomNeighbour(standard, key);
                if (source == null) {
                    for (Map.Entry<Integer, Integer> kit : kits.entrySet()) {
                        int zone = kit.getKey() == STANDARD_KIT ? -1 : zoneFor(kit.getValue(), key);
                        if (zone >= 0) {
                            source = new int[]{kit.getValue(), zone};
                            break;
                        }
                    }
                }
                if (source != null) {
                    copyZone(source[0], source[1], standard, key);
                    changed = true;
                }
            }
        }
        List<Integer> done = new ArrayList<>();
        if (standard != null) {
            done.add(standard);
        }
        for (Map.Entry<Integer, Integer> kit : kits.entrySet()) {
            int instrument = kit.getValue();
            // Kits that share an instrument are filled once
            if (done.contains(instrument)) {
                continue;
            }
            done.add(instrument);
            for (int key = FIRST_KEY; key <= LAST_KEY; key++) {
                if (zoneFor(instrument, key) >= 0) {
                    continue;
                }
                int[] source;
                if (standard != null) {
                    int zone = zoneFor(standard, key);
                    source = zone >= 0 ? new int[]{standard, zone} : null;
                } else {
                    // Without a standard kit, only a tom from the kit's own neighbour
                    source = tomNeighbour(instrument, key);
                }
                if (source != null) {
                    copyZone(source[0], source[1], instrument, key);
                    changed = true;
                }
            }
        }
        return changed;
    }

    /** The zone of a neighbouring tom in the same kit that stands in for a missing tom, as {instrument, zone}. */
    private int[] tomNeighbour(int instrument, int key) {
        for (int[] toms : TOM_NEIGHBOURS) {
            if (toms[0] != key) {
                continue;
            }
            for (int k = 1; k < toms.length; k++) {
                int zone = zoneFor(instrument, toms[k]);
                if (zone >= 0) {
                    return new int[]{instrument, zone};
                }
            }
        }
        return null;
    }

    /** The instrument's zone that plays this key (one with a sample, not the global zone), or -1. */
    private int zoneFor(int instrument, int key) {
        int bagEnd = le16(inst, (instrument + 1) * INST + 20);
        for (int bag = le16(inst, instrument * INST + 20); bag < bagEnd; bag++) {
            int low = 0, high = 127;
            boolean sample = false;
            for (int g = le16(ibag, bag * BAG); g < le16(ibag, (bag + 1) * BAG); g++) {
                int op = le16(igen, g * GEN);
                if (op == GEN_KEY_RANGE) {
                    low = igen[g * GEN + 2] & 0xff;
                    high = igen[g * GEN + 3] & 0xff;
                } else if (op == GEN_SAMPLE) {
                    sample = true;
                }
            }
            if (sample && key >= low && key <= high) {
                return bag;
            }
        }
        return -1;
    }

    /**
     * Adds to the target instrument a copy of a zone, limited to one key, as its last zone: its bag before the next
     * instrument's first, its generators where that bag's begin.
     */
    private void copyZone(int sourceInstrument, int sourceZone, int target, int key) {
        byte[] generators = zoneGenerators(sourceInstrument, sourceZone, sourceInstrument != target, key);
        int bagAt = le16(inst, (target + 1) * INST + 20);
        int genAt = le16(ibag, bagAt * BAG);
        int modAt = le16(ibag, bagAt * BAG + 2);
        int count = generators.length / GEN;
        for (int b = bagAt; b < ibag.length / BAG; b++) {
            put16(ibag, b * BAG, le16(ibag, b * BAG) + count);
        }
        byte[] newBag = new byte[BAG];
        put16(newBag, 0, genAt);
        put16(newBag, 2, modAt);
        ibag = insert(ibag, bagAt * BAG, newBag);
        igen = insert(igen, genAt * GEN, generators);
        for (int i = target + 1; i < inst.length / INST; i++) {
            put16(inst, i * INST + 20, le16(inst, i * INST + 20) + 1);
        }
    }

    /**
     * A zone's generators for one key, in the order SF2 wants: the key range first, then the velocity range, the
     * rest, and the sample last. From another instrument, its global zone's generators come along where the zone does
     * not set them.
     */
    private byte[] zoneGenerators(int instrument, int zone, boolean withGlobal, int key) {
        Map<Integer, byte[]> merged = new LinkedHashMap<>();
        if (withGlobal) {
            int first = le16(inst, instrument * INST + 20);
            if (first != zone && !hasSample(first)) {
                generatorsOf(first, merged);
            }
        }
        generatorsOf(zone, merged);
        byte[] range = new byte[2];
        range[0] = (byte) key;
        range[1] = (byte) key;
        merged.remove(GEN_KEY_RANGE);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeGenerator(out, GEN_KEY_RANGE, range);
        if (merged.containsKey(GEN_VELOCITY_RANGE)) {
            writeGenerator(out, GEN_VELOCITY_RANGE, merged.remove(GEN_VELOCITY_RANGE));
        }
        byte[] sample = merged.remove(GEN_SAMPLE);
        for (Map.Entry<Integer, byte[]> generator : merged.entrySet()) {
            writeGenerator(out, generator.getKey(), generator.getValue());
        }
        writeGenerator(out, GEN_SAMPLE, sample);
        return out.toByteArray();
    }

    private void generatorsOf(int bag, Map<Integer, byte[]> into) {
        for (int g = le16(ibag, bag * BAG); g < le16(ibag, (bag + 1) * BAG); g++) {
            into.put(le16(igen, g * GEN), Arrays.copyOfRange(igen, g * GEN + 2, g * GEN + 4));
        }
    }

    private boolean hasSample(int bag) {
        for (int g = le16(ibag, bag * BAG); g < le16(ibag, (bag + 1) * BAG); g++) {
            if (le16(igen, g * GEN) == GEN_SAMPLE) {
                return true;
            }
        }
        return false;
    }

    private static void writeGenerator(ByteArrayOutputStream out, int op, byte[] amount) {
        out.write(op & 0xff);
        out.write((op >> 8) & 0xff);
        out.write(amount, 0, 2);
    }

    private static byte[] insert(byte[] array, int at, byte[] part) {
        byte[] out = new byte[array.length + part.length];
        System.arraycopy(array, 0, out, 0, at);
        System.arraycopy(part, 0, out, at, part.length);
        System.arraycopy(array, at, out, at + part.length, array.length - at);
        return out;
    }

    private static void writeChunk(ByteArrayOutputStream out, String name, byte[] body) {
        for (int i = 0; i < 4; i++) {
            out.write(name.charAt(i));
        }
        byte[] size = new byte[4];
        put32(size, 0, body.length);
        out.write(size, 0, 4);
        out.write(body, 0, body.length);
        if ((body.length & 1) != 0) {
            out.write(0);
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

    private static void put16(byte[] data, int at, int value) {
        data[at] = (byte) value;
        data[at + 1] = (byte) (value >> 8);
    }

    private static void put32(byte[] data, int at, int value) {
        put16(data, at, value);
        put16(data, at + 2, value >> 16);
    }
}
