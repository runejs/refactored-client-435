package org.runejs.client;

import org.runejs.client.util.Signlink;
import org.runejs.client.util.SignlinkNode;

import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;

public class GameSocket implements Runnable {
    /**
     * The socket's input, able to take back one byte, so {@link #closedByServer()} can look for the end of the stream.
     */
    public PushbackInputStream socketInputStream;
    public OutputStream socketOutputStream;
    public Socket socket;
    public SignlinkNode signLinkNode;
    public Signlink signLink;
    public boolean socketError;

    public int queuedDataPosition = 0;
    public int dataWrittenPosition = 0;
    public boolean socketDisconnected;
    public byte[] queuedData;

    /**
     * Bytes consumed from the server since this socket was opened.
     */
    private long bytesRead = 0L;
    /**
     * Bytes handed to this socket for sending since it was opened.
     */
    private long bytesQueued = 0L;
    /**
     * Bytes actually written to the network by the writer thread.
     */
    private volatile long bytesWritten = 0L;

    public GameSocket(Socket socket, Signlink signLink) throws IOException {
        socketDisconnected = false;
        socketError = false;
        this.signLink = signLink;
        this.socket = socket;
        this.socket.setSoTimeout(30000);
        this.socket.setTcpNoDelay(true);
        socketInputStream = new PushbackInputStream(this.socket.getInputStream(), 1);
        socketOutputStream = this.socket.getOutputStream();
    }


    public void readDataToBuffer(byte[] buffer, int currentPosition, int packetSize) throws IOException {
        if (!socketDisconnected) {
            while (packetSize > 0) {
                int i = socketInputStream.read(buffer, currentPosition, packetSize);
                if (i <= 0)
                    throw new EOFException();
                packetSize -= i;
                currentPosition += i;
                bytesRead += i;
            }
        }
    }

    /**
     * Bytes consumed from the server so far.
     */
    public long bytesRead() {
        return bytesRead;
    }

    /**
     * Bytes that have arrived from the server so far, consumed or not.
     */
    public long bytesArrived() throws IOException {
        return bytesRead + inputStreamAvailable();
    }

    /**
     * Bytes handed over for sending so far.
     */
    public long bytesQueued() {
        return bytesQueued;
    }

    /**
     * Whether everything handed over for sending has reached the network.
     */
    public boolean flushed() {
        return bytesWritten >= bytesQueued;
    }

    public void kill() {
        if (!socketDisconnected) {
            synchronized (this) {
                socketDisconnected = true;
                this.notifyAll();
            }

            if (signLinkNode != null) {
                while (signLinkNode.status == SignlinkNode.Status.NOT_INITIALIZED) {
                    MovedStatics.threadSleep(1L);
                }

                if (signLinkNode.status == SignlinkNode.Status.INITIALIZED) {
                    try {
                        // Kill the signLinkNode
                        ((Thread) signLinkNode.value).join();
                    } catch (InterruptedException interruptedexception) {
                        interruptedexception.printStackTrace();
                        /* empty */
                    }
                }
            }

            signLinkNode = null;
        }
    }

    public void sendDataFromBuffer(int size, int startPos, byte[] data) throws IOException {
        if (!socketDisconnected) {
            if (socketError) {
                socketError = false;
                throw new IOException();
            }
            if (queuedData == null)
                queuedData = new byte[5000];
            synchronized (this) {
                for (int currentByte = 0; currentByte < size; currentByte++) {
                    queuedData[queuedDataPosition] = data[startPos + currentByte];
                    queuedDataPosition = (1 + queuedDataPosition) % 5000;
                    if (queuedDataPosition == (4900 + dataWrittenPosition) % 5000)
                        throw new IOException();
                }
                bytesQueued += size;
                if (signLinkNode == null)
                    signLinkNode = signLink.putThreadNode(3, this);
                this.notifyAll();
            }
        }
    }

    public void finalize() {
        kill();
    }

    public void run() {
        try {
            for (; ; ) {
                int dataSize;
                int offset;
                synchronized (this) {
                    if (queuedDataPosition == dataWrittenPosition) {
                        if (socketDisconnected) {
                            break;
                        }
                        try {
                            // Wait for new data if the written position has reached the queued position
                            this.wait();
                        } catch (InterruptedException interruptedexception) {
                            /* empty */
                            interruptedexception.printStackTrace();
                        }
                    }
                    if (queuedDataPosition >= dataWrittenPosition)
                        dataSize = queuedDataPosition - dataWrittenPosition;
                    else
                        dataSize = -dataWrittenPosition + 5000;
                    offset = dataWrittenPosition;
                }
                if (dataSize > 0) {
                    try {
                        socketOutputStream.write(queuedData, offset, dataSize);
                    } catch (IOException ioexception) {
                        socketError = true;
                    }
                    dataWrittenPosition = (dataSize + dataWrittenPosition) % 5000;
                    bytesWritten += dataSize;
                    try {
                        if (dataWrittenPosition == queuedDataPosition)
                            socketOutputStream.flush();
                    } catch (IOException ioexception) {
                        ioexception.printStackTrace();
                        socketError = true;
                    }
                }
            }
            try {
                if (socketInputStream != null)
                    socketInputStream.close();
                if (socketOutputStream != null)
                    socketOutputStream.close();
                if (socket != null)
                    socket.close();
            } catch (IOException ioexception) {
                /* empty */
                ioexception.printStackTrace();
            }
            queuedData = null;
        } catch (Exception exception) {
            MovedStatics.printException(null, exception);
        }
    }

    public int inputStreamAvailable() throws IOException {
        if (socketDisconnected)
            return 0;
        return socketInputStream.available();
    }

    /**
     * Whether the server has closed its end of the connection with nothing left unread. A socket closed by its peer
     * reports nothing available for ever, so code that waits for bytes to arrive would wait for ever: this tells it
     * to stop. Waits at most a millisecond for a byte, and puts back any byte it reads.
     */
    public boolean closedByServer() throws IOException {
        if (socketDisconnected || socketInputStream.available() > 0) {
            return false;
        }
        int timeout = socket.getSoTimeout();
        socket.setSoTimeout(1);
        try {
            int value = socketInputStream.read();
            if (value < 0) {
                return true;
            }
            socketInputStream.unread(value);
            return false;
        } catch (SocketTimeoutException nothingYet) {
            return false;
        } finally {
            socket.setSoTimeout(timeout);
        }
    }

    public int read() throws IOException {
        if (socketDisconnected)
            return 0;
        int value = socketInputStream.read();
        if (value >= 0)
            bytesRead++;
        return value;
    }
}
