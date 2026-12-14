package com.elongatedorange.ophone.core.online;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class JdkWsTransportTest {
    @Test
    void refusedConnectionCallsOnClosed() throws IOException, InterruptedException {
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        CountDownLatch closed = new CountDownLatch(1);
        AtomicBoolean opened = new AtomicBoolean();
        JdkWsTransport t = new JdkWsTransport();
        t.connect(URI.create("ws://127.0.0.1:" + port + "/ws"), new Transport.Listener() {
            @Override
            public void onOpen() {
                opened.set(true);
            }

            @Override
            public void onText(String text) {}

            @Override
            public void onClosed() {
                closed.countDown();
            }
        });
        assertTrue(closed.await(5, TimeUnit.SECONDS));
        assertFalse(opened.get());
        t.send("ignored while not open");
        t.close();
    }

    @Test
    void framesSentWhileALargeOneIsStillBeingWrittenWaitAndArriveInOrder() throws Exception {
        try (ServerSocket server = new ServerSocket()) {
            server.setReceiveBufferSize(4096);
            server.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            CountDownLatch opened = new CountDownLatch(1);
            AtomicBoolean closed = new AtomicBoolean();
            JdkWsTransport t = new JdkWsTransport();
            t.connect(URI.create("ws://127.0.0.1:" + server.getLocalPort() + "/ws"), new Transport.Listener() {
                @Override
                public void onOpen() {
                    opened.countDown();
                }

                @Override
                public void onText(String text) {}

                @Override
                public void onClosed() {
                    closed.set(true);
                }
            });
            server.setSoTimeout(5000);
            try (Socket peer = server.accept()) {
                peer.setSoTimeout(10_000);
                InputStream in = peer.getInputStream();
                handshake(in, peer.getOutputStream());
                assertTrue(opened.await(5, TimeUnit.SECONDS), "not opened");

                String large = "x".repeat(16 * 1024 * 1024);
                t.send(large);
                t.send("second");
                t.send("third");

                List<String> received = new ArrayList<>();
                for (int i = 0; i < 3; i++) {
                    String message = readTextMessage(in);
                    if (message == null) {
                        break;
                    }
                    received.add(message);
                }
                assertEquals(3, received.size(), "messages received before the connection ended");
                assertEquals(large.length(), received.get(0).length());
                assertEquals(List.of("second", "third"), received.subList(1, 3));
                assertFalse(closed.get(), "the transport must not drop the connection");
            } finally {
                t.close();
            }
        }
    }

    @Test
    void silenceFor75SecondsWhileConnectedEndsTheConnection() throws Exception {
        java.util.concurrent.atomic.AtomicLong clock = new java.util.concurrent.atomic.AtomicLong();
        long second = TimeUnit.SECONDS.toNanos(1);
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            CountDownLatch opened = new CountDownLatch(1);
            CountDownLatch text = new CountDownLatch(1);
            CountDownLatch closed = new CountDownLatch(1);
            JdkWsTransport t = new JdkWsTransport(clock::get);
            assertFalse(t.checkLiveness(), "nothing to check before connecting");
            t.connect(URI.create("ws://127.0.0.1:" + server.getLocalPort() + "/ws"), new Transport.Listener() {
                @Override
                public void onOpen() {
                    opened.countDown();
                }

                @Override
                public void onText(String s) {
                    text.countDown();
                }

                @Override
                public void onClosed() {
                    closed.countDown();
                }
            });
            server.setSoTimeout(5000);
            try (Socket peer = server.accept()) {
                handshake(peer.getInputStream(), peer.getOutputStream());
                assertTrue(opened.await(5, TimeUnit.SECONDS));
                OutputStream out = peer.getOutputStream();

                clock.set(75 * second);
                assertFalse(t.checkLiveness(), "75 s exactly is still alive");

                clock.set(80 * second);
                out.write(new byte[] {(byte) 0x89, 0});
                out.flush();
                for (int i = 0; i < 500 && t.lastHeardNanos() != 80 * second; i++) {
                    Thread.sleep(10);
                }
                assertEquals(80 * second, t.lastHeardNanos());
                clock.set(150 * second);
                assertFalse(t.checkLiveness());

                clock.set(154 * second);
                out.write(new byte[] {(byte) 0x81, 2, 'h', 'i'});
                out.flush();
                assertTrue(text.await(5, TimeUnit.SECONDS));
                clock.set(229 * second);
                assertFalse(t.checkLiveness());
                assertEquals(1, closed.getCount());

                clock.set(229 * second + 1);
                assertTrue(t.checkLiveness(), "silent for more than 75 s");
                assertTrue(closed.await(5, TimeUnit.SECONDS));
                assertFalse(t.checkLiveness(), "already closed");
            } finally {
                t.close();
            }
        }
    }

    private static void handshake(InputStream in, OutputStream out) throws Exception {
        String key = null;
        for (String line = readLine(in); !line.isEmpty(); line = readLine(in)) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase("Sec-WebSocket-Key")) {
                key = line.substring(colon + 1).trim();
            }
        }
        assertTrue(key != null, "no Sec-WebSocket-Key");
        byte[] digest = MessageDigest.getInstance("SHA-1")
                .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII));
        String response = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + Base64.getEncoder().encodeToString(digest) + "\r\n\r\n";
        out.write(response.getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int b = in.read(); b != '\n'; b = in.read()) {
            if (b < 0) {
                throw new IOException("end of stream in the handshake");
            }
            if (b != '\r') {
                sb.append((char) b);
            }
        }
        return sb.toString();
    }

    private static String readTextMessage(InputStream in) throws IOException {
        ByteArrayOutputStream message = new ByteArrayOutputStream();
        DataInputStream data = new DataInputStream(in);
        try {
            while (true) {
                int b0 = data.readUnsignedByte();
                int b1 = data.readUnsignedByte();
                boolean fin = (b0 & 0x80) != 0;
                int opcode = b0 & 0x0F;
                long length = b1 & 0x7F;
                if (length == 126) {
                    length = data.readUnsignedShort();
                } else if (length == 127) {
                    length = data.readLong();
                }
                byte[] mask = new byte[4];
                if ((b1 & 0x80) != 0) {
                    data.readFully(mask);
                }
                byte[] payload = new byte[Math.toIntExact(length)];
                data.readFully(payload);
                for (int i = 0; i < payload.length; i++) {
                    payload[i] ^= mask[i % 4];
                }
                if (opcode == 0x8) {
                    return null;
                }
                if (opcode == 0x1 || opcode == 0x0) {
                    message.write(payload);
                    if (fin) {
                        return message.toString(StandardCharsets.UTF_8);
                    }
                }
            }
        } catch (EOFException e) {
            return null;
        }
    }
}
