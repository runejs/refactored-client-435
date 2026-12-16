package org.runejs.client.sound;

import org.runejs.Configuration;
import org.runejs.client.cache.CacheArchive;
import org.runejs.client.node.CachedNode;
import org.runejs.client.node.NodeCache;

public class MusicSystem {

	public static int currentSongId = -1;
	public static int musicVolume = Configuration.isSoundMuted() ? 0 : 255;
	public static int songTimeout = 0;
	/**
	 * The jingle the server asked for last, or -1. It plays while {@link #songTimeout} runs down, and then the client
	 * goes back to {@link #currentSongId}.
	 */
	public static int currentJingleId = -1;
	/**
	 * The last song or jingle handed to the player: its archive, group, size and CRC-32. Null until one is.
	 */
	public static volatile LoadedMusic lastLoaded = null;
	

	private static boolean aBoolean1790;
	private static int anInt1806;
	private static int anInt2110;
	private static int volume3;
	private static int anInt255;
	/**
	 * TODO (jkm) rename to match correct archive naming
	 */
	private static int fileId;
	/**
	 * TODO (jkm) rename to match correct archive naming
	 */
	private static int childId;
	private static byte[] data_;
	private static boolean fetchMusic = false;
	private static boolean loop_;
	/**
	 * The MIDI player, once {@link #startPlayer} has it working; null until then, and for the session if it never
	 * comes up. Every call that plays music checks for it first, so music asked for before it arrives is not played.
	 */
	private static volatile MidiPlayer midi;
	/** Whether the music player is to be started, and whether that has begun. */
	private static volatile boolean wanted = false;
	private static volatile boolean starting = false;
	private static NodeCache musicCache;
	private static CacheArchive musicFetcher;
	private static int timer = 0;
	private static int velocity = 0;
	private static int velocity_increment = 0;
	private static int volume1;
	private static int volume2 = -1;

	public static synchronized void handleMusic() {
		prepare();
		if (musicIsntNull()) {
			if (MusicSystem.fetchMusic) {
				byte[] is = fetchMusic(MusicSystem.childId, MusicSystem.musicFetcher, MusicSystem.fileId, MusicSystem.anInt2110);
				if (is != null) {
					MusicSystem.lastLoaded = new LoadedMusic(MusicSystem.musicFetcher.cacheIndexId, MusicSystem.fileId, is, MusicSystem.aBoolean1790);
					if (MusicSystem.anInt255 < 0) {
						if (MusicSystem.anInt1806 < 0)
							method56(MusicSystem.aBoolean1790, is, MusicSystem.volume3);
						else
							method566(MusicSystem.volume3, MusicSystem.aBoolean1790, MusicSystem.anInt1806, is);
					} else
						method886(MusicSystem.volume3, MusicSystem.aBoolean1790, is, MusicSystem.anInt255);
					MusicSystem.fetchMusic = false;
					MusicSystem.musicFetcher = null;
				}
			}
			method984(0);
		}
	}

	public static boolean initialiseMusic(int size) {
		if (!musicPlayerStarted())
			return false;
		if (size > 0)
			MusicSystem.musicCache = new NodeCache(size);
		return true;
	}

	/**
	 * Called when setting volume to 0 or receiving a song of -1 via packet.
	 */
	public static synchronized void method402(boolean arg0) {
		if (musicIsntNull()) {
			MusicSystem.method308();
			MusicSystem.fetchMusic = arg0;
			MusicSystem.musicFetcher = null;
		}
	}

	public static synchronized void method405(int arg1) {
		if (musicIsntNull()) {
			MusicSystem.method557(arg1);
			MusicSystem.musicFetcher = null;
			MusicSystem.fetchMusic = false;
		}
	}

	public static synchronized void syncedStop(boolean arg0) {
		stop_();
	}

	public static synchronized void playLoginScreenMusic(boolean always_false, CacheArchive archive, int always_zero, String songName, int always_ten, String always_empty, int volume) {
		if (musicIsntNull()) {
			int groupId = archive.getGroupIdByName(songName);
			int fileId = archive.getFileIdByName(groupId, always_empty);

			method403(volume, true, always_ten, groupId, archive, fileId, always_zero, always_false);
		}
	}

	public static void method456(int volume) {
		if (MusicSystem.musicIsntNull()) {
			if (MusicSystem.fetchMusic)
				MusicSystem.volume3 = volume;
			else
				MusicSystem.method651(volume);
		}
	}

	public static synchronized void playMusicTrack(boolean arg0, int arg1, int songid, int volume, int childId, CacheArchive arg5) {
		if (musicIsntNull()) {
			MusicSystem.fetchMusic = true;
			MusicSystem.anInt1806 = -1;
			MusicSystem.anInt255 = -1;
			MusicSystem.volume3 = volume;
			MusicSystem.childId = childId;
			MusicSystem.aBoolean1790 = arg0;
			MusicSystem.anInt2110 = arg1;
			MusicSystem.musicFetcher = arg5;
			MusicSystem.fileId = songid;
		}
	}

	public static void playSong(int songId) {
		if (songId == -1 && MusicSystem.songTimeout == 0)
			method402(false);
		else if (songId != -1 && songId != MusicSystem.currentSongId && MusicSystem.musicVolume != 0 && MusicSystem.songTimeout == 0)
			method403(MusicSystem.musicVolume, true, 10, songId, CacheArchive.musicCacheArchive, 0, 0, false);
		MusicSystem.currentSongId = songId;
	}

	public static void playSoundJingle(int songTimeout, int songId) {
		if (MusicSystem.musicVolume != 0 && songId != -1) {
			MusicSystem.playMusicTrack(false, 1, songId, MusicSystem.musicVolume, 0, CacheArchive.jingleCacheArchive);
			MusicSystem.songTimeout = songTimeout;
			MusicSystem.currentJingleId = songId;
		}
	}

	public static void processMusic() {
		if (MusicSystem.songTimeout > 0) {
			MusicSystem.songTimeout -= 20;
			if (MusicSystem.songTimeout < 0)
				MusicSystem.songTimeout = 0;
			if (MusicSystem.songTimeout == 0)
				MusicSystem.currentJingleId = -1;
			if (MusicSystem.songTimeout == 0 && MusicSystem.musicVolume != 0 && MusicSystem.currentSongId != -1)
				MusicSystem.playMusicTrack(false, 0, MusicSystem.currentSongId, MusicSystem.musicVolume, 0, CacheArchive.musicCacheArchive);
		}
	}

	static void stop_() {
		if (MusicSystem.midi != null) {
			method308();
			if (MusicSystem.timer > 0) {
				MusicSystem.midi.resetVolume(256);
				MusicSystem.timer = 0;
			}
			MusicSystem.midi.close0((byte) 101);
			MusicSystem.midi = null;
		}
	}
	
	private static byte[] fetchMusic(int childId, CacheArchive musicArchive, int fileId, int arg4) {
		long hash = (childId + 37 * fileId & 0xffff) + ((long) arg4 << 32) + (fileId << 16);
		if (MusicSystem.musicCache != null) {
			MusicData data = (MusicData) MusicSystem.musicCache.get(hash);
			if (data != null)
				return data.data;
		}
		byte[] data = musicArchive.getFile(fileId, childId);
		if (data == null)
			return null;
		if (MusicSystem.musicCache != null)
			MusicSystem.musicCache.put(hash, new MusicData(data));
		return data;
	}

	private static void method308() {
		method56(false, null, 0);
	}

	private static int method372(int arg1) {
		return (int) (0.5 + Math.log(0.00390625 * arg1) * 868.5889638065036);
	}

	private static synchronized void method403(int volume, boolean always_true, int always_ten, int cacheGroupId, CacheArchive archive, int cacheFileId, int always_zero, boolean always_false) {
		if (musicIsntNull()) {
			MusicSystem.aBoolean1790 = always_false;
			MusicSystem.anInt255 = always_ten;
			MusicSystem.childId = cacheFileId;
			MusicSystem.fetchMusic = always_true;
			MusicSystem.musicFetcher = archive;
			MusicSystem.anInt1806 = -1;
			MusicSystem.volume3 = volume;
			MusicSystem.anInt2110 = always_zero;
			MusicSystem.fileId = cacheGroupId;
		}
	}

	private static void method557(int arg0) {
		method886(0, false, null, arg0);
	}

	private static void method56(boolean loop, byte[] arg2, int arg3) {
		if (MusicSystem.midi != null) {
			if (MusicSystem.volume2 >= 0) {
				MusicSystem.midi.stop0();
				MusicSystem.velocity = 0;
				MusicSystem.data_ = null;
				MusicSystem.timer = 20;
				MusicSystem.volume2 = -1;
			}
			if (arg2 != null) {
				if (MusicSystem.timer > 0) {
					MusicSystem.midi.resetVolume(arg3);
					MusicSystem.timer = 0;
				}
				MusicSystem.volume2 = arg3;
				MusicSystem.midi.play(arg2, loop, arg3);
			}
		}
	}

	private static void method566(int arg0, boolean arg1, int arg2, byte[] arg3) {
		if (MusicSystem.midi != null) {
			if (MusicSystem.volume2 >= 0) {
				arg2 -= 20;
				if (arg2 < 1)
					arg2 = 1;
				MusicSystem.timer = arg2;
				if (MusicSystem.volume2 == 0)
					MusicSystem.velocity_increment = 0;
				else {
					int i = MusicSystem.method372(MusicSystem.volume2);
					i -= MusicSystem.velocity;
					MusicSystem.velocity_increment = (-1 + arg2 + 3600 + i) / arg2;
				}
				MusicSystem.data_ = arg3;
				MusicSystem.volume1 = arg0;
				MusicSystem.loop_ = arg1;
			} else if (MusicSystem.timer == 0)
				MusicSystem.method56(arg1, arg3, arg0);
			else {
				MusicSystem.volume1 = arg0;
				MusicSystem.loop_ = arg1;
				MusicSystem.data_ = arg3;
			}
		}
	}

	private static void method651(int volume) {
		if (MusicSystem.midi != null) {
			if (MusicSystem.timer != 0) {
				if (MusicSystem.data_ != null)
					MusicSystem.volume1 = volume;
			} else if (MusicSystem.volume2 >= 0) {
				MusicSystem.volume2 = volume;
				MusicSystem.midi.setVolume(volume, 0);
			}
		}
	}

	private static void method886(int volume, boolean loop, byte[] data, int velocity) {
		if (MusicSystem.midi != null) {
			if (MusicSystem.volume2 < 0) {
				if (MusicSystem.timer != 0) {
					MusicSystem.volume1 = volume;
					MusicSystem.data_ = data;
					MusicSystem.loop_ = loop;
				} else
					MusicSystem.method56(loop, data, volume);
			} else {
				MusicSystem.velocity_increment = velocity;
				if (MusicSystem.volume2 != 0) {
					int i = MusicSystem.method372(MusicSystem.volume2);
					i -= MusicSystem.velocity;
					MusicSystem.timer = (i + 3600) / velocity;
					if (MusicSystem.timer < 1)
						MusicSystem.timer = 1;
				} else
					MusicSystem.timer = 1;
				MusicSystem.volume1 = volume;
				MusicSystem.data_ = data;
				MusicSystem.loop_ = loop;
			}
		}
	}

	private static void method984(int arg0) {
		if (arg0 == 0) {
			if (MusicSystem.midi != null) {
				if (MusicSystem.volume2 >= 0) {
					if (MusicSystem.timer > 0) {
						MusicSystem.velocity += MusicSystem.velocity_increment;
						MusicSystem.midi.setVolume(MusicSystem.volume2, MusicSystem.velocity);
						MusicSystem.timer--;
						if (MusicSystem.timer == 0) {
							MusicSystem.midi.stop0();
							MusicSystem.volume2 = -1;
							MusicSystem.timer = 20;
						}
					}
				} else if (MusicSystem.timer > 0) {
					MusicSystem.timer--;
					if (MusicSystem.timer == 0) {
						if (MusicSystem.data_ == null)
							MusicSystem.midi.resetVolume(256);
						else {
							MusicSystem.midi.resetVolume(MusicSystem.volume1);
							MusicSystem.volume2 = MusicSystem.volume1;
							MusicSystem.midi.play(MusicSystem.data_, MusicSystem.loop_, MusicSystem.volume1);
							MusicSystem.data_ = null;
						}
						MusicSystem.velocity = 0;
					}
				}
			}
		}
	}

	/**
	 * Whether the music player is up (null until it is, and for good when it could not start).
	 */
	public static boolean playerStarted() {
		return MusicSystem.midi != null;
	}

	/**
	 * Where starting the player stands: "off" (not asked for), "waiting" (for the soundbank to be known), "starting",
	 * or "started".
	 */
	public static String playerState() {
		if (MusicSystem.midi != null)
			return "started";
		if (MusicSystem.starting)
			return "starting";
		return MusicSystem.wanted ? "waiting" : "off";
	}

	/**
	 * Whether the player is playing a song or jingle now.
	 */
	public static boolean playing() {
		MidiPlayer player = MusicSystem.midi;
		return player != null && player.isPlaying();
	}

	private static boolean musicIsntNull() {
		return MusicSystem.midi != null;

	}

	/**
	 * Asks for the MIDI player to be started, once the game's soundbank is known (see {@link #prepare()}). Opening it
	 * loads Java Sound's native library and asks the system's audio daemon for a device, which can take a long time
	 * or never return (macOS coreaudiod hung); the game never waits for it.
	 */
	private static boolean musicPlayerStarted() {
		MusicSystem.timer = 20;
		if (!AudioOutput.available() && !MusicRecorder.enabled()) {
			return false;
		}
		MusicSystem.wanted = true;
		return true;
	}

	/**
	 * Called every client cycle: once the game's soundbank is known (a file, the server's cache archive, or none),
	 * starts the MIDI player on a thread of its own, which reads the soundbank there.
	 */
	public static void prepare() {
		if (!MusicSystem.wanted || MusicSystem.starting) {
			return;
		}
		MusicSoundbank.Delivery delivery = MusicSoundbank.poll();
		if (delivery == null) {
			return;
		}
		MusicSystem.starting = true;
		Thread starter = new Thread(() -> startPlayer(delivery), "music-start");
		starter.setDaemon(true);
		starter.start();
	}

	private static void startPlayer(MusicSoundbank.Delivery delivery) {
		try {
			MidiPlayer player = new MidiPlayer(MusicSoundbank.read(delivery));
			synchronized (MusicSystem.class) {
				MusicSystem.midi = player;
				// The song the server asked for while the player was not up yet
				if (MusicSystem.currentSongId != -1 && MusicSystem.musicVolume != 0 && MusicSystem.songTimeout == 0)
					method403(MusicSystem.musicVolume, true, 10, MusicSystem.currentSongId, CacheArchive.musicCacheArchive, 0, 0, false);
			}
		} catch (Throwable throwable) {
			// No music this session, as when the player could not be created at all.
		}
	}

	/**
	 * A song or jingle as the player received it from the cache.
	 */
	public static final class LoadedMusic {
		public final int archive;
		public final int group;
		public final int bytes;
		public final long crc;
		public final boolean loop;

		private LoadedMusic(int archive, int group, byte[] data, boolean loop) {
			java.util.zip.CRC32 crc = new java.util.zip.CRC32();
			crc.update(data);
			this.archive = archive;
			this.group = group;
			this.bytes = data.length;
			this.crc = crc.getValue();
			this.loop = loop;
		}
	}

	private static class MusicData extends CachedNode {
		private byte[] data;
		private MusicData(byte[] data) {
	        this.data = data;
	    }
	}
}
