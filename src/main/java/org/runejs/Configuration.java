package org.runejs;

import org.runejs.client.RSString;
import org.runejs.client.language.Native;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileWriter;
import java.io.InputStream;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;

public class Configuration {
    /**
     * What a release jar was built for ({@code ./gradlew releaseJar -PserverAddress=...}): its name, the server it
     * plays on, that server's display name and, when the server has its own key, its RSA modulus: read from the
     * jar's {@code /release.yaml}. Null in a development build. These always win over a config file, so a
     * teammate's client cannot drift to another server or key.
     */
    static final Map<String, Object> RELEASE = loadRelease();

    /** A release keeps its config and cache in a folder of its own, {@code ~/.runejs-<name>}. */
    static final String releaseFolder = RELEASE == null ? null
            : System.getProperty("user.home") + File.separator + ".runejs-" + RELEASE.get("name");

    /**
     * Where the client configuration lives. Defaults to the user's home directory, or the release's folder; the
     * system property {@code runejs.client.config} points a headless or test client at a configuration of its own.
     */
    static final String clientConfigPath = System.getProperty("runejs.client.config",
            releaseFolder != null ? releaseFolder + File.separator + "client.conf.yaml"
                    : System.getProperty("user.home") + File.separator + "client-435.conf.yaml");

    /**
     * The release's version, sent to the server after login so it can turn away a client that is too old; 0, and
     * never sent, in a development build. Bump it whenever a change needs players to update.
     */
    public static int RELEASE_VERSION = 0;

    /**
     * The release's id, YYMMDDNN: the date it was built and its patch number that day (26121801 is 2026-12-18, patch
     * 1). Sent in the login block, so a server can refuse a release older than it needs with login response 6; 0 in a
     * development build.
     */
    public static int RELEASE_ID = 0;

    /**
     * Where players get the current release, told to a player whose client the server turned away as too old; null
     * when the release was built without one.
     */
    public static String DOWNLOAD_URL = null;

    /**
     * What this client can take that the 435 client could not, as bits sent with the release version (its high 16
     * bits): {@link #FEATURE_DEFINITIONS} and {@link #FEATURE_SEQUENCES}. A server sends a feature's packets only to
     * a client that has its bit.
     */
    public static final int FEATURE_DEFINITIONS = 1;
    /**
     * Sequences in the newer format, from archive 2's group 64 when the server serves it (opcode 1's frame count is
     * a u16, and opcode 13 carries frame sounds). A server whose content needs them turns away clients without this
     * bit.
     */
    public static final int FEATURE_SEQUENCES = 2;
    public static final int FEATURES = FEATURE_DEFINITIONS | FEATURE_SEQUENCES;

    /** Whether this is a release build, made for one server by {@code ./gradlew releaseJar}. */
    public static boolean isRelease() {
        return RELEASE != null;
    }

    private static Map<String, Object> loadRelease() {
        try (InputStream release = Configuration.class.getResourceAsStream("/release.yaml")) {
            return release == null ? null : (Map<String, Object>) new Yaml().load(release);
        } catch (Exception e) {
            System.out.println("Unable to read the release settings in this jar.");
            return null;
        }
    }

    /**
     * Applies what the release was built with. Before the config file is read it sets the defaults a first run
     * writes (the release's own cache folder, a GPU renderer on macOS, no stored credentials); after, it puts the
     * server back, whatever the file says.
     */
    private static void applyRelease(boolean defaults) {
        if (RELEASE == null) {
            // A development build has no release, but a test may run it as one: -Drunejs.client.releaseId and
            // -Drunejs.client.downloadUrl, as -Drunejs.client.config points it at a configuration. Without them it
            // sends release id 0 and has no link. A release jar always uses what it was built with.
            RELEASE_ID = Integer.getInteger("runejs.client.releaseId", 0);
            String downloadUrl = System.getProperty("runejs.client.downloadUrl");
            DOWNLOAD_URL = downloadUrl == null || downloadUrl.isEmpty() ? null : downloadUrl;
            return;
        }
        if (defaults) {
            new File(releaseFolder).mkdirs();
            CACHE_NAME = releaseFolder + File.separator + "cache";
            USE_STATIC_DETAILS = false;
            DEBUG_CONTEXT = false;
            GPU_RENDERER = System.getProperty("os.name", "").toLowerCase().contains("mac");
        }
        final Map<String, Object> net = getOrDefaultMap(RELEASE, "net");
        SERVER_ADDRESS = String.valueOf(net.get("address"));
        GAME_PORT = getOrDefault(net, "game_port", GAME_PORT);
        SERVER_DISPLAY_NAME = getOrDefault(RELEASE, "serverDisplayName", SERVER_DISPLAY_NAME);
        RELEASE_VERSION = getOrDefault(RELEASE, "version", RELEASE_VERSION);
        RELEASE_ID = getOrDefault(RELEASE, "releaseId", RELEASE_ID);
        Object downloadUrl = RELEASE.get("downloadUrl");
        DOWNLOAD_URL = downloadUrl == null || String.valueOf(downloadUrl).isEmpty() ? null : String.valueOf(downloadUrl);
        // A player's menus show no ids, whatever an older release's first run wrote into the config file (it wrote
        // true); the console's debug command still shows them for the session.
        DEBUG_CONTEXT = false;
        final Map<String, Object> rsa = getOrDefaultMap(RELEASE, "rsa");
        if (rsa.get("rsaModulus") != null) {
            RSA_MODULUS = new BigInteger(String.valueOf(rsa.get("rsaModulus")));
        }
    }


    public static void read() {
        applyRelease(true);
        try {
            readFile();
        } finally {
            applyRelease(false);
        }
    }

    private static void readFile() {
        final File configFile = new File(clientConfigPath);
        if (!configFile.exists()) {
            // A first run: write the defaults where the player can find and change them.
            System.out.println("No client config yet; writing the defaults to " + clientConfigPath);
            writeDefaultConfig();
            return;
        }
        try {
            final Yaml yaml = new Yaml();
            final FileInputStream inputStream = new FileInputStream(configFile);

            final Map<String, Object> obj = yaml.load(inputStream);

            final Map<String, Object> net = getOrDefaultMap(obj, "net");
            final Map<String, Object> cache = getOrDefaultMap(obj, "cache");
            final Map<String, Object> rsa = getOrDefaultMap(obj, "rsa");
            final Map<String, Object> login = getOrDefaultMap(obj, "login");
            final Map<String, Object> game = getOrDefaultMap(obj, "game");
            final Map<String, Object> gpu = getOrDefaultMap(obj, "gpu");

            SERVER_ADDRESS = getOrDefault(net, "address", SERVER_ADDRESS);
            GAME_PORT = getOrDefault(net, "game_port", GAME_PORT);
            CACHE_NAME = getOrDefault(cache, "cacheDir", CACHE_NAME);
            RSA_PUBLIC_KEY = new BigInteger(String.valueOf(getOrDefault(rsa, "rsaPub", RSA_PUBLIC_KEY.toString())));
            RSA_MODULUS = new BigInteger(String.valueOf(getOrDefault(rsa, "rsaModulus", RSA_MODULUS.toString())));
            USE_STATIC_DETAILS = getOrDefault(login, "useStaticCredentials", USE_STATIC_DETAILS);
            // Read as text whatever YAML made of them: a password of digits alone is a number to it
            USERNAME = String.valueOf(getOrDefault(login, "username", (Object) USERNAME));
            PASSWORD = String.valueOf(getOrDefault(login, "password", (Object) PASSWORD));
            ROOFS_ENABLED = getOrDefault(game, "roofsEnabled", ROOFS_ENABLED);
            SHIFT_CLICK_MODIFIER = getOrDefault(game, "shiftClickModifier", SHIFT_CLICK_MODIFIER);
            DIALOGUE_KEYS = getOrDefault(game, "dialogueKeys", DIALOGUE_KEYS);
            SOUND_MUTED = getOrDefault(game, "soundMuted", SOUND_MUTED);
            FREE_TELEPORTS = getOrDefault(game, "freeTeleports", FREE_TELEPORTS);
            DEBUG_CONTEXT = getOrDefault(game, "debugContextMenu", DEBUG_CONTEXT);
            RESIZABLE = getOrDefault(game, "resizable", RESIZABLE);
            RENDER_FLAMES = getOrDefault(game, "renderFlames", RENDER_FLAMES);
            SERVER_DISPLAY_NAME = getOrDefault(obj, "serverDisplayName", SERVER_DISPLAY_NAME);
            GPU_RENDERER = getOrDefault(gpu, "enabled", GPU_RENDERER);
            GPU_DRAW_DISTANCE = getOrDefault(gpu, "drawDistance", GPU_DRAW_DISTANCE);
            GPU_FOG = getOrDefault(gpu, "fog", GPU_FOG);
            GPU_MIN_PITCH = getOrDefault(gpu, "minPitch", GPU_MIN_PITCH);
            GPU_EXTENDED_TERRAIN = getOrDefault(gpu, "extendedTerrain", GPU_EXTENDED_TERRAIN);

        } catch (Exception e) {
            // The player's file stays as it is: writing the defaults over it would lose every setting in it, and
            // the credentials they put there, for one value the client could not read
            System.out.println("Unable to read the client config at " + clientConfigPath + " - using defaults for the rest.");
            e.printStackTrace();
        }
    }

    private static Map<String, Object> getOrDefaultMap(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return (value instanceof Map) ? (Map<String, Object>) value : new HashMap<>();
    }

    private static <T> T getOrDefault(Map<String, Object> map, String key, T defaultValue) {
        Object value = map.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (defaultValue instanceof Boolean) {
            return (T) Boolean.valueOf(String.valueOf(value));
        }
        if (defaultValue instanceof Integer) {
            return (T) Integer.valueOf(String.valueOf(value));
        }
        return (T) value;
    }

    private static void writeDefaultConfig() {
        final File configFile = new File(clientConfigPath);
        Map<String, Object> clientConfig = new HashMap<>();

        Map<String, Object> net = new HashMap<>();
        net.put("address", SERVER_ADDRESS);
        net.put("game_port", GAME_PORT);

        Map<String, Object> cache = new HashMap<>();
        cache.put("cacheDir", CACHE_NAME);

        Map<String, Object> rsa = new HashMap<>();
        rsa.put("rsaPub", RSA_PUBLIC_KEY.toString());
        rsa.put("rsaModulus", RSA_MODULUS.toString());

        Map<String, Object> login = new HashMap<>();
        login.put("useStaticCredentials", USE_STATIC_DETAILS);
        login.put("username", USERNAME);
        // A password goes into the file only when the player asked for stored credentials; one they typed never does
        login.put("password", USE_STATIC_DETAILS ? PASSWORD : "");

        Map<String, Object> game = new HashMap<>();
        game.put("roofsEnabled", ROOFS_ENABLED);
        game.put("shiftClickModifier", SHIFT_CLICK_MODIFIER);
        game.put("dialogueKeys", DIALOGUE_KEYS);
        game.put("freeTeleports", FREE_TELEPORTS);
        game.put("debugContextMenu", DEBUG_CONTEXT);
        game.put("soundMuted", SOUND_MUTED);
        game.put("resizable", RESIZABLE);
        game.put("renderFlames", RENDER_FLAMES);

        clientConfig.put("serverDisplayName", SERVER_DISPLAY_NAME);
        clientConfig.put("net", net);
        clientConfig.put("cache", cache);
        clientConfig.put("rsa", rsa);
        clientConfig.put("login", login);
        clientConfig.put("game", game);

        Map<String, Object> gpu = new HashMap<>();
        gpu.put("enabled", GPU_RENDERER);
        gpu.put("drawDistance", GPU_DRAW_DISTANCE);
        gpu.put("fog", GPU_FOG);
        gpu.put("minPitch", GPU_MIN_PITCH);
        gpu.put("extendedTerrain", GPU_EXTENDED_TERRAIN);
        clientConfig.put("gpu", gpu);

        final DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        Yaml yaml = new Yaml(options);
        try {
            FileWriter writer = new FileWriter(configFile);
            yaml.dump(clientConfig, writer);
        } catch (Exception writeException) {
            System.out.println("Failed to write default configuration to disk.");
        }
    }

    /**
     * IP Address or Hostname of the server to establish a connection.
     */
    public static String SERVER_ADDRESS = "127.0.0.1";

    /**
     * Name of the cache folder located in the users home directory.
     */
    public static String CACHE_NAME = ".filestore_435";

    /**
     * Port for establishing a connection to the game server.
     */
    public static int GAME_PORT = 43594;

    /**
     * Port for establishing a connection to the on demand service.
     */
    public static int ONDEMAND_PORT = 43594;

    /**
     * Port for establishing a connection to the update server.
     */
    public static int JAGGRAB_PORT = 43595;

    /**
     * Port for establishing a backup connection to the update
     * server in case the initial JAGGRAB connection fails.
     */
    public static int HTTP_PORT = 80;

    /**
     * Whether or not the update server should be used.
     */
    public static boolean JAGGRAB_ENABLED = false;

    /**
     * Whether or not the network packets should be encrypted.
     */
    public static boolean RSA_ENABLED = true;

    /**
     * Public key to be used in RSA network encryption.
     */
    public static BigInteger RSA_PUBLIC_KEY = new BigInteger("65537");

    /**
     * Modulus to be used in the RSA network encryption.
     */
    public static BigInteger RSA_MODULUS = new BigInteger("119568088839203297999728368933573315070738693395974011872885408638642676871679245723887367232256427712869170521351089799352546294030059890127723509653145359924771433131004387212857375068629466435244653901851504845054452735390701003613803443469723435116497545687393297329052988014281948392136928774011011998343");

    /**
     * Whether the config file's username and password fill the login screen (login.useStaticCredentials), so the
     * player only presses Log in. A release's first run writes false; a development build's default is true.
     */
    public static boolean USE_STATIC_DETAILS = true;

    /**
     * Static username and password
     */

    public static String USERNAME = "a";
    public static String PASSWORD = "aaaaa";

    /**
     * Do you want to render roofs
     */
    public static boolean ROOFS_ENABLED = true;

    /**
     * If true, the shift key will cause the second-highest menu item to be
     * shown instead of the first, and if there is a "Drop" value present, it
     * will be prioritized.
     */
    public static boolean SHIFT_CLICK_MODIFIER = true;

    /**
     * Space and digits answer the dialogues in the chatbox. Ours, not the game's of 2006.
     */
    public static boolean DIALOGUE_KEYS = true;

    /**
     * Always light up teleports
     */
    public static boolean FREE_TELEPORTS = true;

    /**
     * Enable resizable mode
     */
    public static boolean RESIZABLE = false;

    /**
     * Toggle rendering frames to reduce wasted processing power on the login
     * screen
     */
    public static boolean RENDER_FLAMES = true;

    /**
     * When rightclicking objects show id and location. A development build only: a release never does unless the
     * console's debug command is used.
     */
    public static boolean DEBUG_CONTEXT = true;

    /**
     * The display name of the game server to use within the client
     */
    public static String SERVER_DISPLAY_NAME = "Build 435";

    /**
     * When hovering over widgets, show useful information
     */
    public static boolean DEBUG_WIDGETS = false;

    /**
     * Draw the 3D scene with OpenGL instead of the software rasterizer. Falls back to software if no offscreen
     * context can be created on this machine.
     */
    public static boolean GPU_RENDERER = false;

    /**
     * How far, in tiles, the GPU renderer keeps the world visible before fog takes it. The loaded region is 104
     * tiles across, so anything from about 52 upwards shows all of it.
     */
    public static int GPU_DRAW_DISTANCE = 104;

    /**
     * Whether the GPU renderer fades distant geometry into the background instead of cutting it off.
     */
    public static boolean GPU_FOG = true;

    /**
     * The lowest camera pitch, in the client's 2048-step angle units, while the GPU renderer draws. The client
     * never goes below 128 on its own; a lower value lets the camera look further toward the horizon, which is
     * only worth having when the whole region is drawn.
     */
    public static int GPU_MIN_PITCH = 128;

    /**
     * How many tiles of ground the GPU renderer draws beyond each edge of the loaded region, decoded from the map
     * files in the cache. Only the ground floor, without objects; 0 stops at the region edge.
     */
    public static int GPU_EXTENDED_TERRAIN = 128;

    /**
     * Should music be muted, overridden when logged in
     */
    private static boolean SOUND_MUTED = true;

    public static boolean isSoundMuted() {
        return SOUND_MUTED;
    }

    public static void setSoundMuted(boolean soundMuted) {
        SOUND_MUTED = soundMuted;
        final File configFile = new File(clientConfigPath);
        final DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        final Yaml yaml = new Yaml(options);
        try {
            final FileInputStream inputStream = new FileInputStream(configFile);
            final Map<String, Object> obj = yaml.load(inputStream);
            final Map<String, Object> game = (Map<String, Object>) obj.get("game");
            game.put("soundMuted", SOUND_MUTED);
            obj.put("game", game);
            FileWriter writer = new FileWriter(configFile);
            yaml.dump(obj, writer);

        } catch (Exception e) {
            System.out.println("Could not write client config.");
        }


    }

    public static RSString getUsername() {
        if (USE_STATIC_DETAILS) {
            return RSString.CreateString(USERNAME);
        } else {
            return Native.string_blank;
        }
    }


    public static RSString getPassword() {
        if (USE_STATIC_DETAILS) {
            return RSString.CreateString(PASSWORD);
        } else {
            return Native.string_blank;
        }
    }
}
