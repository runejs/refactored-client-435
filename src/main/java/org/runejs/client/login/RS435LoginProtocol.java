package org.runejs.client.login;

import org.runejs.Configuration;
import org.runejs.client.LoginScreen;
import org.runejs.client.Game;
import org.runejs.client.GameSocket;
import org.runejs.client.MovedStatics;
import org.runejs.client.cache.CacheArchive;
import org.runejs.client.io.Buffer;
import org.runejs.client.language.English;
import org.runejs.client.language.Native;
import org.runejs.client.media.VertexNormal;
import org.runejs.client.message.outbound.misc.ClientReleaseOutboundMessage;
import org.runejs.client.media.renderable.actor.Player;
import org.runejs.client.message.InboundMessage;
import org.runejs.client.message.handler.MessageHandler;
import org.runejs.client.net.IncomingPackets;
import org.runejs.client.net.OutgoingPackets;
import org.runejs.client.net.codec.MessageDecoder;
import org.runejs.client.util.RSAConfiguration;
import org.runejs.client.util.SignlinkNode;
import org.runejs.client.util.TextUtils;

import java.io.IOException;
import java.net.Socket;

public class RS435LoginProtocol implements LoginProtocol {

    enum Stage {
        DESTROY,
        CONNECT,
        HANDSHAKE,
        HANDSHAKE_RESPONSE,
        SERVER_KEYS,
        LOGIN_REQUEST,
        LOGIN_RESPONSE,
        PROFILE_BEING_TRANSFERRED,
        WAIT_FOR_PROFILE_TRANSFER,
        LOGIN_ACCEPTED,
        LOGIN_ACCEPTED_BODY
    }

    /**
     * Marks the release id appended to the login block's RSA part, after the password. A stock RuneJS login server
     * stops reading at the password, so it never sees it; ours reads the id when this byte follows.
     */
    public static final int RELEASE_ID_MARKER = 0x52;

    private Stage stage = Stage.DESTROY;

    /**
     * How many times the `process` method was called without resolution
     *
     * TODO (jkm) these aren't necessarily unsuccessful, give a better name
     */
    private int unsuccessfulAttemptCount = 0;

    /**
     * The encryption keys send from the server, used to seed ISAAC.
     */
    private long serverISAACKeys = 0L;

    /**
     * How long (in client ticks) until the player's profile will be transferred
     * from its previous world.
     */
    private int timeUntilProfileTransfer = 0;

    /**
     * How many times the client has attempted switching ports due to
     * login failures
     */
    private int portChangeAttemptCount = 0;

    /**
     * The opcode of the packet to be handled immediately after login.
     *
     * Used to load the initial map.
     */
    private int postLoginPacketOpcode;

    /**
     * The size, in bytes, of the packet to be handled immediately after login.
     *
     * Used to load the initial map.
     */
    private int postLoginPacketSize;

    @Override
    public void process() {
        try {
            if (stage == Stage.DESTROY) {
                if (MovedStatics.gameServerSocket != null) {
                    MovedStatics.gameServerSocket.kill();
                    MovedStatics.gameServerSocket = null;
                }

                Game.aBoolean871 = false;
                stage = Stage.CONNECT;
                unsuccessfulAttemptCount = 0;
                MovedStatics.gameServerSignlinkNode = null;
            }

            if (stage == Stage.CONNECT) {
                if (MovedStatics.gameServerSignlinkNode == null) {
                    MovedStatics.gameServerSignlinkNode = Game.signlink.putSocketNode(Game.currentPort);
                }

                if (MovedStatics.gameServerSignlinkNode.status == SignlinkNode.Status.ERRORED) {
                    throw new IOException();
                }

                if (MovedStatics.gameServerSignlinkNode.status == SignlinkNode.Status.INITIALIZED) {
                    MovedStatics.gameServerSocket = new GameSocket((Socket) MovedStatics.gameServerSignlinkNode.value, Game.signlink);
                    stage = Stage.HANDSHAKE;
                    MovedStatics.gameServerSignlinkNode = null;
                }
            }

            if (stage == Stage.HANDSHAKE) {
                sendLoginHandshake();
            }

            if (stage == Stage.HANDSHAKE_RESPONSE && MovedStatics.gameServerSocket.inputStreamAvailable() > 0) {
                int responseCode = MovedStatics.gameServerSocket.read();
                if (responseCode != 0) {
                    LoginScreen.displayMessageForResponseCode(responseCode);
                    return;
                }
                IncomingPackets.incomingPacketBuffer.currentPosition = 0;
                stage = Stage.SERVER_KEYS;
            }

            if (stage == Stage.SERVER_KEYS) {
                receiveServerISAACKeys();
            }

            if (stage == Stage.LOGIN_REQUEST) {
                sendLoginRequest();
            }

            if (stage == Stage.HANDSHAKE_RESPONSE || stage == Stage.SERVER_KEYS || stage == Stage.LOGIN_RESPONSE || stage == Stage.PROFILE_BEING_TRANSFERRED
                    || stage == Stage.LOGIN_ACCEPTED || stage == Stage.LOGIN_ACCEPTED_BODY) {
                if (MovedStatics.gameServerSocket.closedByServer()) {
                    failServerClosed();
                    return;
                }
            }

            if (stage == Stage.LOGIN_RESPONSE && MovedStatics.gameServerSocket.inputStreamAvailable() > 0) {
                int responseCode = MovedStatics.gameServerSocket.read();

                if (responseCode != 21 || Game.gameStatusCode != 20) {
                    if (responseCode == 2) {
                        stage = Stage.LOGIN_ACCEPTED;
                    } else {
                        if (responseCode == 15 && Game.gameStatusCode == 40) {
                            MovedStatics.method434();
                            return;
                        }

                        if (responseCode == 23 && portChangeAttemptCount < 1) {
                            portChangeAttemptCount++;
                            stage = Stage.DESTROY;
                        } else {
                            LoginScreen.displayMessageForResponseCode(responseCode);
                            return;
                        }
                    }
                } else {
                    stage = Stage.PROFILE_BEING_TRANSFERRED;
                }
            }

            if (stage == Stage.PROFILE_BEING_TRANSFERRED && MovedStatics.gameServerSocket.inputStreamAvailable() > 0) {
                timeUntilProfileTransfer = 180 + MovedStatics.gameServerSocket.read() * 60;
                stage = Stage.WAIT_FOR_PROFILE_TRANSFER;
            }

            if (stage == Stage.WAIT_FOR_PROFILE_TRANSFER) {
                unsuccessfulAttemptCount = 0;
                LoginScreen.setLoginScreenMessage(English.youHaveJustLeftAnotherWorld, English.yourProfileWillBeTransferredIn, (timeUntilProfileTransfer / 60) + English.suffixSeconds);

                if (--timeUntilProfileTransfer <= 0) {
                    stage = Stage.DESTROY;
                }
            } else {
                if (stage == Stage.LOGIN_ACCEPTED && MovedStatics.gameServerSocket.inputStreamAvailable() >= 8) {
                    Configuration.USERNAME = Native.username.toString();
                    Configuration.PASSWORD = Native.password.toString();
                    Game.playerRights = MovedStatics.gameServerSocket.read();
                    Game.accountFlagged = MovedStatics.gameServerSocket.read() == 1;
                    Player.localPlayerId = MovedStatics.gameServerSocket.read();
                    Player.localPlayerId <<= 8;
                    Player.localPlayerId += MovedStatics.gameServerSocket.read();
                    MovedStatics.isLocalPlayerMember = MovedStatics.gameServerSocket.read();


                    /**
                     * read the header for a map region packet, to be used in the next stage
                     */

                    MovedStatics.gameServerSocket.readDataToBuffer(IncomingPackets.incomingPacketBuffer.buffer, 0, 1);
                    IncomingPackets.incomingPacketBuffer.currentPosition = 0;
                    postLoginPacketOpcode = IncomingPackets.incomingPacketBuffer.getPacket();

                    MovedStatics.gameServerSocket.readDataToBuffer(IncomingPackets.incomingPacketBuffer.buffer, 0, 2);
                    IncomingPackets.incomingPacketBuffer.currentPosition = 0;
                    postLoginPacketSize = IncomingPackets.incomingPacketBuffer.getUnsignedShortBE();
                    stage = Stage.LOGIN_ACCEPTED_BODY;
                }

                if (stage == Stage.LOGIN_ACCEPTED_BODY) {
                    if (MovedStatics.gameServerSocket.inputStreamAvailable() >= postLoginPacketSize) {
                        IncomingPackets.incomingPacketBuffer.currentPosition = 0;
                        MovedStatics.gameServerSocket.readDataToBuffer(IncomingPackets.incomingPacketBuffer.buffer, 0, postLoginPacketSize);
                        Game.setConfigToDefaults();
                        MovedStatics.regionX = -1;

                        MessageDecoder decoder = Game.packetCodec.getMessageDecoder(postLoginPacketOpcode);

                        if (decoder == null) {
                            throw new RuntimeException("No MessageDecoder for post-login opcode: " + postLoginPacketOpcode);
                        }

                        InboundMessage message = decoder.decode(IncomingPackets.incomingPacketBuffer);

                        MessageHandler handler = Game.handlerRegistry.getMessageHandler(message.getClass());

                        if (handler == null) {
                            throw new RuntimeException("No handler for message: " + message.getClass().getName());
                        }

                        handler.handle(message);

                        // Every build tells the server its release (0 for a development build), so an outdated one
                        // can be told to update, and in the high 16 bits what it can take, so the server never sends
                        // it a packet it cannot read. Only now: setConfigToDefaults above empties the outgoing buffer,
                        // and a message dropped there has already taken its step of the cipher, which puts every
                        // later message out of step.
                        OutgoingPackets.sendMessage(new ClientReleaseOutboundMessage(Configuration.RELEASE_VERSION | (Configuration.FEATURES << 16)));
                    }
                } else {
                    unsuccessfulAttemptCount++;

                    if (unsuccessfulAttemptCount > 2000) {
                        if (portChangeAttemptCount < 1) {
                            portChangeAttemptCount++;

                            if (Game.gameServerPort == Game.currentPort) {
                                Game.currentPort = Game.someOtherPort;
                            } else {
                                Game.currentPort = Game.gameServerPort;
                            }

                            stage = Stage.DESTROY;
                        } else {
                            LoginScreen.displayMessageForResponseCode(-3);
                        }
                    }
                }
            }
        } catch (IOException ioexception) {
            if (portChangeAttemptCount < 1) {
                if (Game.currentPort == Game.gameServerPort) {
                    Game.currentPort = Game.someOtherPort;
                } else {
                    Game.currentPort = Game.gameServerPort;
                }

                portChangeAttemptCount++;
                stage = Stage.DESTROY;
            } else {
                LoginScreen.displayMessageForResponseCode(-2);
            }
        }
    }

    /**
     * Ends a login the server turned away by closing the socket, as it does with a login block it cannot decrypt.
     * A closed socket reports nothing available for ever, so without this the client would wait out its attempt
     * counter (2000 loops, some 40 seconds) on a dead socket, showing nothing and taking no input, and then try
     * another port. The server has answered, so no other port is tried: the player is told the connection failed
     * and is back on the login screen at once.
     */
    private void failServerClosed() {
        MovedStatics.gameServerSocket.kill();
        MovedStatics.gameServerSocket = null;
        LoginScreen.displayMessageForResponseCode(-2);
    }

    /**
     * Send the main login request.
     *
     * @throws IOException
     */
    private void sendLoginRequest() throws IOException {
        int[] seeds = new int[4];
        seeds[0] = (int) (Math.random() * 9.9999999E7);
        seeds[1] = (int) (Math.random() * 9.9999999E7);
        seeds[2] = (int) (serverISAACKeys >> 32);
        seeds[3] = (int) serverISAACKeys;

        LoginType connectionType =
                (Game.gameStatusCode == 40)
                        ? LoginType.RECONNECTION
                        : LoginType.NEW_CONNECTION;

        RSAConfiguration rsa =
                (Configuration.RSA_ENABLED)
                        ? new RSAConfiguration(Configuration.RSA_MODULUS, Configuration.RSA_PUBLIC_KEY)
                        : null;

        int[] crcs = new int[13];
        int crcIndex = 0;

        crcs[crcIndex++] = CacheArchive.skeletonCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.skinDefinitionCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.gameDefinitionsCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.gameInterfaceCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.soundEffectCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.gameWorldMapCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.musicCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.modelCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.gameImageCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.gameTextureCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.huffmanCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.jingleCacheArchive.crc8;
        crcs[crcIndex++] = CacheArchive.clientScriptCacheArchive.crc8;

        Buffer loginPacket = encodeRequest(
                        new LoginRequest(
                                connectionType,
                                seeds,
                                Game.signlink.uid,
                                Native.username,
                                Native.password,
                                rsa,
                                435,
                                VertexNormal.lowMemory,
                                crcs,
                                Configuration.RELEASE_ID
                        )
                );

        MovedStatics.gameServerSocket.sendDataFromBuffer(loginPacket.currentPosition, 0, loginPacket.buffer);

        OutgoingPackets.buffer.initOutCipher(seeds);

        // TODO (Jameskmonger) this is a hack to allow the packet logic to access the ISAAC generator. This should be reworked.
        OutgoingPackets.init(OutgoingPackets.buffer.outCipher);

        for (int i = 0; i < 4; i++) {
            seeds[i] += 50;
        }

        IncomingPackets.incomingPacketBuffer.initInCipher(seeds);
        stage = Stage.LOGIN_RESPONSE;
    }

    /**
     * Send the handshake request to the server.
     *
     * This is believed to route the player to the correct login server based on
     * some discriminator from their username.
     *
     * @throws IOException
     */
    private void sendLoginHandshake() throws IOException {
        long l = MovedStatics.localUsernameId = TextUtils.nameToLong(Native.username.toString());
        OutgoingPackets.buffer.currentPosition = 0;
        OutgoingPackets.buffer.putByte(14);
        int i = (int) (0x1fL & l >> 16);
        OutgoingPackets.buffer.putByte(i);
        MovedStatics.gameServerSocket.sendDataFromBuffer(2, 0, OutgoingPackets.buffer.buffer);
        stage = Stage.HANDSHAKE_RESPONSE;
        IncomingPackets.incomingPacketBuffer.currentPosition = 0;
    }

    /**
     * Receive the ISAAC keys from the server.
     *
     * @throws IOException
     */
    private void receiveServerISAACKeys() throws IOException {
        if (IncomingPackets.incomingPacketBuffer.currentPosition < 8) {
            int i = MovedStatics.gameServerSocket.inputStreamAvailable();

            if (i > 8 - IncomingPackets.incomingPacketBuffer.currentPosition) {
                i = 8 - IncomingPackets.incomingPacketBuffer.currentPosition;
            }

            if (i > 0) {
                MovedStatics.gameServerSocket.readDataToBuffer(IncomingPackets.incomingPacketBuffer.buffer, IncomingPackets.incomingPacketBuffer.currentPosition, i);
                IncomingPackets.incomingPacketBuffer.currentPosition += i;
            }
        }
        if (IncomingPackets.incomingPacketBuffer.currentPosition == 8) {
            IncomingPackets.incomingPacketBuffer.currentPosition = 0;
            serverISAACKeys = IncomingPackets.incomingPacketBuffer.getLongBE();
            stage = Stage.LOGIN_REQUEST;
        }
    }

    @Override
    public void reset() {
        stage = Stage.DESTROY;
        unsuccessfulAttemptCount = 0;
        portChangeAttemptCount = 0;
        // Every attempt starts on the game server's own port, whichever port the last attempt failed on
        Game.currentPort = Game.gameServerPort;
    }

    /**
     * Encode the overall login request into a buffer, including the
     * RSA-encrypted secret block.
     *
     * @param message The login request
     * @return a Buffer containing the entire encoded request
     */
    private Buffer encodeRequest(LoginRequest request) {
        // TODO (jkm) maybe size can be lessened
        Buffer buffer = new Buffer(200);

        /**
         * TODO (jkm) we could probably use `putPacket` here and treat 16/18 as opcodes
         *            but first we would need to make ISAAC optional
         */
        if (request.type == LoginType.RECONNECTION) {
            buffer.putByte(18);
        } else if (request.type == LoginType.NEW_CONNECTION) {
            buffer.putByte(16);
        } else {
            throw new RuntimeException("Unrecognised connection type");
        }

        // the encrypted part of the buffer must be prepared in advance so we can write the length
        Buffer encryptedLoginBuffer = getEncryptedLoginBuffer(request);
        buffer.putByte(57 + encryptedLoginBuffer.currentPosition);

        buffer.putIntBE(request.clientVersion);
        buffer.putByte(request.lowMemory ? 1 : 0);

        if (request.crcs.length != 13) {
            throw new RuntimeException("Unexpected CRC collection length of " + request.crcs.length + ", expected 13");
        }

        for (int i = 0; i < request.crcs.length; i++) {
            buffer.putIntBE(request.crcs[i]);
        }

        buffer.putBytes(0, encryptedLoginBuffer.currentPosition, encryptedLoginBuffer.buffer);

        return buffer;
    }

    /**
     * Prepare the secret part of the login request and apply RSA to it.
     *
     * @param message The login request
     * @return the RSA-encrypted buffer for the secret part of the request
     */
    private Buffer getEncryptedLoginBuffer(LoginRequest message) {
        // TODO (jkm) maybe size can be lessened
        Buffer buffer = new Buffer(140);
        buffer.putByte(10);
        buffer.putIntBE(message.seeds[0]);
        buffer.putIntBE(message.seeds[1]);
        buffer.putIntBE(message.seeds[2]);
        buffer.putIntBE(message.seeds[3]);
        buffer.putIntBE(message.uid);
        buffer.putLongBE(TextUtils.nameToLong(message.username.toString()));
        buffer.method505(message.password);
        // The revision above stays 435, which a stock login server insists on; what release this is goes here
        buffer.putByte(RELEASE_ID_MARKER);
        buffer.putIntBE(message.releaseId);

        if (message.rsa != null) {
            buffer.applyRSA(message.rsa.modulus, message.rsa.publicKey);
        }

        return buffer;
    }
}
