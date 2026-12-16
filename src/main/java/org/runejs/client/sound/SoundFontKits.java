package org.runejs.client.sound;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Gives a SoundFont's drum kits the toms they lack.
 *
 * The game's soundbank (made from OSRS's patches) has no zone for General MIDI keys 45 (low tom) and 50 (high tom) in
 * its standard kit, so those hits are silent, and 151 of the game's songs use key 45. The kit has the toms around them:
 * its key 43 plays a sample whose own pitch is 45, and keys 47-48 share one at 47. Each missing key gets a copy of its
 * nearest tom's zone, limited to that key; the synthesizer then pitches the sample to the key as it does for every
 * zone, so 45 plays its sample at its own pitch and 50 a tone and a half above the mid tom.
 *
 * Only kits are touched (presets in bank 128, which {@link MusicSoundbank} has already moved them to), only keys no
 * zone covers, and only when a neighbour exists. The SoundFont's preset data (its 'pdta' list) is rebuilt around the
 * new zones; the samples are not moved.
 */
final class SoundFontKits {
    /** A missing key, then the keys whose zone stands in for it, nearest first. */
    private static final int[][] FILLS = {{45, 43, 47}, {50, 48, 47}};

    private static final int PERCUSSION_BANK = 128;
    private static final int GEN_INSTRUMENT = 41;
    private static final int GEN_KEY_RANGE = 43;
    private static final int GEN_SAMPLE = 53;
    private static final int PHDR = 38;
    private static final int INST = 22;
    private static final int BAG = 4;
    private static final int GEN = 4;

    private SoundFontKits() {
    }

    /** The SoundFont with its kits' missing toms filled in, or the same array when nothing was missing. */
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
        byte[] inst = chunks.get("inst"), ibag = chunks.get("ibag"), igen = chunks.get("igen");
        if (phdr == null || pbag == null || pgen == null || inst == null || ibag == null || igen == null) {
            return sf2;
        }

        // The instruments the kits play
        TreeSet<Integer> kits = new TreeSet<>();
        int presets = phdr.length / PHDR - 1;
        for (int p = 0; p < presets; p++) {
            if (le16(phdr, p * PHDR + 22) != PERCUSSION_BANK) {
                continue;
            }
            int bagEnd = le16(phdr, (p + 1) * PHDR + 24);
            for (int bag = le16(phdr, p * PHDR + 24); bag < bagEnd; bag++) {
                for (int g = le16(pbag, bag * BAG); g < le16(pbag, (bag + 1) * BAG); g++) {
                    if (le16(pgen, g * GEN) == GEN_INSTRUMENT) {
                        kits.add(le16(pgen, g * GEN + 2));
                    }
                }
            }
        }

        boolean changed = false;
        for (int instrument : kits) {
            for (int[] fill : FILLS) {
                if (zoneFor(inst, ibag, igen, instrument, fill[0]) >= 0) {
                    continue;
                }
                for (int k = 1; k < fill.length; k++) {
                    int source = zoneFor(inst, ibag, igen, instrument, fill[k]);
                    if (source < 0) {
                        continue;
                    }
                    byte[] generators = withKeyRange(Arrays.copyOfRange(igen, le16(ibag, source * BAG) * GEN,
                            le16(ibag, (source + 1) * BAG) * GEN), fill[0]);
                    // The new zone goes last in the instrument: its bag before the next instrument's first, its
                    // generators where that bag's begin
                    int bagAt = le16(inst, (instrument + 1) * INST + 20);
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
                    for (int i = instrument + 1; i < inst.length / INST; i++) {
                        put16(inst, i * INST + 20, le16(inst, i * INST + 20) + 1);
                    }
                    changed = true;
                    break;
                }
            }
        }
        if (!changed) {
            return sf2;
        }

        chunks.put("inst", inst);
        chunks.put("ibag", ibag);
        chunks.put("igen", igen);
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        list.write('p');
        list.write('d');
        list.write('t');
        list.write('a');
        for (Map.Entry<String, byte[]> chunk : chunks.entrySet()) {
            writeChunk(list, chunk.getKey(), chunk.getValue());
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(sf2.length + 1024);
        out.write(sf2, 0, listAt);
        writeChunk(out, "LIST", list.toByteArray());
        out.write(sf2, listAt + 8 + pad(le32(sf2, listAt + 4)), sf2.length - (listAt + 8 + pad(le32(sf2, listAt + 4))));
        byte[] rebuilt = out.toByteArray();
        put32(rebuilt, 4, rebuilt.length - 8);
        return rebuilt;
    }

    /** The instrument's zone that plays this key (one with a sample, not the global zone), or -1. */
    private static int zoneFor(byte[] inst, byte[] ibag, byte[] igen, int instrument, int key) {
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

    /** A zone's generators limited to one key: its key range replaced, or put first (where SF2 wants it). */
    private static byte[] withKeyRange(byte[] generators, int key) {
        List<byte[]> out = new ArrayList<>();
        byte[] range = new byte[GEN];
        put16(range, 0, GEN_KEY_RANGE);
        range[2] = (byte) key;
        range[3] = (byte) key;
        out.add(range);
        for (int g = 0; g < generators.length / GEN; g++) {
            if (le16(generators, g * GEN) != GEN_KEY_RANGE) {
                out.add(Arrays.copyOfRange(generators, g * GEN, (g + 1) * GEN));
            }
        }
        byte[] joined = new byte[out.size() * GEN];
        for (int i = 0; i < out.size(); i++) {
            System.arraycopy(out.get(i), 0, joined, i * GEN, GEN);
        }
        return joined;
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
