package org.runejs.client.cache.media;

import org.runejs.client.*;
import org.runejs.client.cache.CacheArchive;
import org.runejs.client.io.Buffer;
import org.runejs.client.media.renderable.Model;
import org.runejs.client.node.CachedNode;
import org.runejs.client.node.NodeCache;
import org.runejs.client.sound.SoundSystem;

public class AnimationSequence extends CachedNode {
    private static CacheArchive definitionArchive;
    private static NodeCache animationSequenceCache = new NodeCache(64);
    private static NodeCache skeletonCache = new NodeCache(100);
    /**
     * Archive 2's group of sequences in the 435 format: opcode 1's frame count is a u8, and there are no frame sounds.
     * Every cache has it.
     */
    public static final int CONFIG_GROUP_SEQUENCES = 12;
    /**
     * Archive 2's group of every sequence in the newer format: opcode 1's frame count is a u16, and opcode 13 carries
     * frame sounds. A server whose content needs that format (a mod's sequences) serves this group next to group 12,
     * which stays 435's own; one without such content has no such group. Its presence in the archive's reference
     * table is the server's declaration of the format: no file is ever sniffed.
     */
    public static final int CONFIG_GROUP_SEQUENCES_NEWER = 64;
    private static CacheArchive skinArchive;
    private static CacheArchive skeletonArchive;

    public int[] frameLengths;
    public int precedenceAnimating = -1;
    public int[] interleaveLeave;
    public int priority = -1;
    public int offHandModel;
    public int[] unknownArray1;
    public int replyMode = 2;
    public int[] frameIds;
    /**
     * The sound of each frame, as read from opcode 13: a 24-bit value per frame, kept but not yet played.
     * Null when the sequence has none, which every sequence read from group 12 is.
     */
    public int[] frameSounds;
    public int mainHandModel;
    public int forcedPriority;
    public int maxLoops;
    public boolean stretches;
    public int frameStep;

    public AnimationSequence() {
        offHandModel = -1;
        mainHandModel = -1;
        forcedPriority = 5;
        maxLoops = 99;
        frameStep = -1;
        stretches = false;
    }

    private static Class40_Sub5_Sub15 method960(int arg1) {
        Class40_Sub5_Sub15 skeleton = (Class40_Sub5_Sub15) skeletonCache.get((long) arg1);
        if(skeleton != null)
            return skeleton;
        skeleton = method421(skeletonArchive, arg1, skinArchive, false);
        if(skeleton != null)
            skeletonCache.put((long) arg1, skeleton);
        return skeleton;
    }

    private static Class40_Sub5_Sub15 method421(CacheArchive skeletonArchive, int arg2, CacheArchive skinArchive, boolean arg4) {
        boolean bool = true;
        int[] is = skeletonArchive.getFileIds(arg2);
        for(int i = 0; is.length > i; i++) {
            byte[] is_0_ = skeletonArchive.getFileContents(arg2, is[i]);
            if(is_0_ == null)
                bool = false;
            else {
                int i_1_ = 0xff & is_0_[1] | (0xff & is_0_[0]) << 8;
                byte[] is_2_;
                if(arg4)
                    is_2_ = skinArchive.getFileContents(0, i_1_);
                else
                    is_2_ = skinArchive.getFileContents(i_1_, 0);
                if(is_2_ == null)
                    bool = false;
            }
        }
        if(!bool)
            return null;
        try {
            return new Class40_Sub5_Sub15(skeletonArchive, skinArchive, arg2, arg4);
        } catch(Exception exception) {
            return null;
        }
    }

    public static AnimationSequence getAnimationSequence(int id) {
        AnimationSequence animationSequence = (AnimationSequence) animationSequenceCache.get((long) id);

        if(animationSequence != null)
            return animationSequence;
        boolean newerFormat = serverHasNewerFormat();
        byte[] data = definitionArchive.getFile(newerFormat ? CONFIG_GROUP_SEQUENCES_NEWER : CONFIG_GROUP_SEQUENCES, id);
        animationSequence = new AnimationSequence();
        if(data != null)
            animationSequence.decodeAllAnimationSequences(new Buffer(data), newerFormat);
        animationSequence.method591();
        animationSequenceCache.put((long) id, animationSequence);
        return animationSequence;
    }

    /**
     * Whether the server serves sequences in the newer format: archive 2's reference table, as the server last sent
     * it, lists {@link #CONFIG_GROUP_SEQUENCES_NEWER}. Asked at every lookup, so a client follows the server it is on.
     */
    /**
     * Told of each frame sound the client plays, with the actor that plays it; null when nothing listens.
     */
    public interface FrameSoundListener {
        void onFrameSound(org.runejs.client.media.renderable.actor.Actor actor, int sequenceId, int frame, int soundId, int loops, int radius);
    }

    public static FrameSoundListener frameSoundListener;

    /** Which of an actor's animations a frame sound belongs to. */
    public static final int FRAME_SOUND_ACTION = 0, FRAME_SOUND_STANCE = 1, FRAME_SOUND_GRAPHIC = 2;

    /**
     * Plays the sound of the frame an actor's animation is on, once, as the frame begins: a sequence in the newer
     * format can name one per frame (opcode 13), as OSRS does: the sound's id in the high 16 bits, how many times it
     * plays in bits 4-6, and in the low four bits how many tiles away it is heard. It is an area sound at the actor's
     * tile, which falls off with distance as one the server sends does. Sequences in the 435 format have none.
     *
     * @param channel {@link #FRAME_SOUND_ACTION}, {@link #FRAME_SOUND_STANCE} or {@link #FRAME_SOUND_GRAPHIC}
     */
    public static void playFrameSound(org.runejs.client.media.renderable.actor.Actor actor, int channel, int sequenceId, int frame) {
        if (actor.frameSoundSequence[channel] == sequenceId && actor.frameSoundFrame[channel] == frame) {
            return;
        }
        actor.frameSoundSequence[channel] = sequenceId;
        actor.frameSoundFrame[channel] = frame;
        AnimationSequence sequence = sequenceId == -1 ? null : getAnimationSequence(sequenceId);
        if (sequence == null || sequence.frameSounds == null || frame < 0 || frame >= sequence.frameSounds.length) {
            return;
        }
        int value = sequence.frameSounds[frame];
        if (value == 0) {
            return;
        }
        int soundId = value >> 8;
        int loops = value >> 4 & 0x7;
        int radius = value & 0xf;
        // An area sound of no reach would divide by zero where the client works out its volume; no sequence we
        // have names one, so it is not played rather than guessed at
        if (radius == 0) {
            return;
        }
        int tileX = actor.worldX >> 7;
        int tileY = actor.worldY >> 7;
        SoundSystem.play(soundId, loops, 0, radius + (tileY << 8) + (tileX << 16));
        if (frameSoundListener != null) {
            frameSoundListener.onFrameSound(actor, sequenceId, frame, soundId, loops, radius);
        }
    }

    public static boolean serverHasNewerFormat() {
        int[][] groups = definitionArchive.fileIds;
        return groups != null && CONFIG_GROUP_SEQUENCES_NEWER < groups.length && groups[CONFIG_GROUP_SEQUENCES_NEWER] != null;
    }

    public static void clearAnimationCache() {
        animationSequenceCache.clear();
        skeletonCache.clear();
    }

    public static void initializeAnimationCaches(CacheArchive skinArchive, CacheArchive definitionArchive, CacheArchive skeletonArchive) {
        AnimationSequence.skinArchive = skinArchive;
        AnimationSequence.skeletonArchive = skeletonArchive;
        AnimationSequence.definitionArchive = definitionArchive;
    }

    public Model method590(Model arg0, AnimationSequence animationSequence, int arg2, int arg3, byte arg4) {
        arg2 = frameIds[arg2];
        Class40_Sub5_Sub15 class40_sub5_sub15 = method960(arg2 >> 16);
        arg2 &= 0xffff;
        if(class40_sub5_sub15 == null)
            return animationSequence.method599(arg3, arg0, false);
        arg3 = animationSequence.frameIds[arg3];
        Class40_Sub5_Sub15 class40_sub5_sub15_0_ = method960(arg3 >> 16);
        arg3 &= 0xffff;
        if(class40_sub5_sub15_0_ == null) {
            Model model = arg0.method817(!class40_sub5_sub15.method737(arg2));
            model.method825(class40_sub5_sub15, arg2);
            return model;
        }
        if(arg4 != 63)
            return null;
        Model model = arg0.method817(!class40_sub5_sub15.method737(arg2) & !class40_sub5_sub15_0_.method737(arg3));
        model.method809(class40_sub5_sub15, arg2, class40_sub5_sub15_0_, arg3, interleaveLeave);
        return model;
    }

    public void method591() {
        if(priority == -1) {
            if(interleaveLeave == null)
                priority = 0;
            else
                priority = 2;
        }
        if(precedenceAnimating == -1) {
            if(interleaveLeave == null)
                precedenceAnimating = 0;
            else
                precedenceAnimating = 2;
        }
    }

    public Model method593(int arg0, boolean arg1, Model model, int arg3) {
        arg0 = frameIds[arg0];
        Class40_Sub5_Sub15 class40_sub5_sub15 = method960(arg0 >> 16);
        if(arg1)
            unknownArray1 = null;
        arg0 &= 0xffff;
        if(class40_sub5_sub15 == null)
            return model.method817(true);
        arg3 &= 0x3;
        Model newModel = model.method817(!class40_sub5_sub15.method737(arg0));
        if(arg3 == 1)
            newModel.method824();
        else if(arg3 == 2)
            newModel.method819();
        else if(arg3 == 3)
            newModel.method813();
        newModel.method825(class40_sub5_sub15, arg0);
        if(arg3 != 1) {
            if(arg3 != 2) {
                if(arg3 == 3)
                    newModel.method824();
            } else
                newModel.method819();
        } else
            newModel.method813();
        return newModel;
    }

    /**
     * @param newerFormat whether the data is in the newer format (from {@link #CONFIG_GROUP_SEQUENCES_NEWER}) rather
     *                    than the 435's (from {@link #CONFIG_GROUP_SEQUENCES})
     */
    public void decodeAllAnimationSequences(Buffer buffer, boolean newerFormat) {
        for(; ; ) {
            int i = buffer.getUnsignedByte();
            if(i == 0) {
                break;
            }
            decodeAnimationSequence(i, buffer, newerFormat);
        }
    }

    public void decodeAnimationSequence(int opcode, Buffer buffer, boolean newerFormat) {
        if(opcode == 1) {
            int frameCount = newerFormat ? buffer.getUnsignedShortBE() : buffer.getUnsignedByte();
            frameLengths = new int[frameCount];
            for(int i = 0; frameCount > i; i++) {
                frameLengths[i] = buffer.getUnsignedShortBE();
            }

            frameIds = new int[frameCount];
            for(int i = 0; frameCount > i; i++) {
                frameIds[i] = buffer.getUnsignedShortBE();
            }
            for(int i = 0; i < frameCount; i++) {
                frameIds[i] = (buffer.getUnsignedShortBE() << 16) + frameIds[i];
            }
        } else if(opcode == 2) {
            frameStep = buffer.getUnsignedShortBE();
        } else if(opcode == 3) {
            int interleaveCount = buffer.getUnsignedByte();
            interleaveLeave = new int[1 + interleaveCount];
            for(int i = 0; interleaveCount > i; i++) {
                interleaveLeave[i] = buffer.getUnsignedByte();
            }
            interleaveLeave[interleaveCount] = 9999999;
        } else if(opcode == 4) {
            stretches = true;
        } else if(opcode == 5) {
            forcedPriority = buffer.getUnsignedByte();
        } else if(opcode == 6) {
            offHandModel = buffer.getUnsignedShortBE();
        } else if(opcode == 7) {
            mainHandModel = buffer.getUnsignedShortBE();
        } else if(opcode == 8) {
            maxLoops = buffer.getUnsignedByte();
        } else if(opcode == 9) {
            precedenceAnimating = buffer.getUnsignedByte();
        } else if(opcode == 10) {
            priority = buffer.getUnsignedByte();
        } else if(opcode == 11) {
            replyMode = buffer.getUnsignedByte();
        } else if(opcode == 12) {
            int unknownArray1Count = buffer.getUnsignedByte();
            unknownArray1 = new int[unknownArray1Count];
            for(int i = 0; i < unknownArray1Count; i++) {
                unknownArray1[i] = buffer.getUnsignedShortBE();
            }
            for(int i = 0; unknownArray1Count > i; i++) {
                unknownArray1[i] = (buffer.getUnsignedShortBE() << 16) + unknownArray1[i];
            }
        } else if(opcode == 13 && newerFormat) {
            int frameSoundCount = buffer.getUnsignedByte();
            frameSounds = new int[frameSoundCount];
            for(int i = 0; i < frameSoundCount; i++) {
                frameSounds[i] = buffer.getMediumBE();
            }
        }
    }

    public Model method597(byte arg0, Model arg1, int arg2) {
        arg2 = frameIds[arg2];
        Class40_Sub5_Sub15 class40_sub5_sub15 = method960(arg2 >> 16);
        arg2 &= 0xffff;
        if(class40_sub5_sub15 == null)
            return arg1.method806(true);
        if(arg0 != -87)
            return null;
        Model class40_sub5_sub17_sub5 = arg1.method806(!class40_sub5_sub15.method737(arg2));
        class40_sub5_sub17_sub5.method825(class40_sub5_sub15, arg2);
        return class40_sub5_sub17_sub5;
    }

    public Model method598(int arg0, Model arg1) {
        int i = frameIds[arg0];
        Class40_Sub5_Sub15 class40_sub5_sub15 = method960(i >> 16);
        i &= 0xffff;
        if(class40_sub5_sub15 == null)
            return arg1.method817(true);
        Class40_Sub5_Sub15 class40_sub5_sub15_20_ = null;
        int i_21_ = 0;
        if(unknownArray1 != null && arg0 < unknownArray1.length) {
            i_21_ = unknownArray1[arg0];
            class40_sub5_sub15_20_ = method960(i_21_ >> 16);
            i_21_ &= 0xffff;
        }
        if(class40_sub5_sub15_20_ == null || i_21_ == 65535) {
            Model class40_sub5_sub17_sub5 = arg1.method817(!class40_sub5_sub15.method737(i));
            class40_sub5_sub17_sub5.method825(class40_sub5_sub15, i);
            return class40_sub5_sub17_sub5;
        }
        Model class40_sub5_sub17_sub5 = arg1.method817(!class40_sub5_sub15.method737(i) & !class40_sub5_sub15_20_.method737(i_21_));
        class40_sub5_sub17_sub5.method825(class40_sub5_sub15, i);
        class40_sub5_sub17_sub5.method825(class40_sub5_sub15_20_, i_21_);
        return class40_sub5_sub17_sub5;
    }

    public Model method599(int arg0, Model arg1, boolean arg2) {
        if(arg2)
            method591();
        arg0 = frameIds[arg0];
        Class40_Sub5_Sub15 class40_sub5_sub15 = method960(arg0 >> 16);
        arg0 &= 0xffff;
        if(class40_sub5_sub15 == null)
            return arg1.method817(true);
        Model class40_sub5_sub17_sub5 = arg1.method817(!class40_sub5_sub15.method737(arg0));
        class40_sub5_sub17_sub5.method825(class40_sub5_sub15, arg0);
        return class40_sub5_sub17_sub5;
    }
}
