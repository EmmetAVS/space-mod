package session;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;

/** Lets {@code session send} talk to a run: one JSON line in, one out, on this machine only and with the run's key. */
final class Control {
    private record Request(String line, CompletableFuture<String> answer) {}

    private final ConcurrentLinkedQueue<Request> requests = new ConcurrentLinkedQueue<>();

    Control(Path file) {
        String key = UUID.randomUUID().toString();
        try {
            ServerSocket socket = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            JsonObject where = new JsonObject();
            where.addProperty("port", socket.getLocalPort());
            where.addProperty("key", key);
            Files.writeString(file, where.toString());
            Thread.ofPlatform().daemon().name("session-control").start(() -> listen(socket, key));
        } catch (IOException e) {
            LogUtils.getLogger().error("Session: nobody can send to this run", e);
        }
    }

    private void listen(ServerSocket socket, String key) {
        while (true) {
            try (Socket client = socket.accept()) {
                client.setSoTimeout(5000);
                String line = new BufferedReader(new InputStreamReader(client.getInputStream(),
                        StandardCharsets.UTF_8)).readLine();
                JsonObject request = line == null ? new JsonObject() : Messages.parse(line);
                JsonObject answer = new JsonObject();
                if (!request.has("key") || !request.get("key").getAsString().equals(key)) {
                    answer.addProperty("error", "wrong key");
                } else {
                    CompletableFuture<String> said = new CompletableFuture<>();
                    requests.add(new Request(request.get("line").getAsString(), said));
                    try {
                        answer.addProperty("answer", said.get(30, TimeUnit.SECONDS));
                    } catch (Exception e) {
                        answer.addProperty("error", e.getCause() == null ? "the server does not answer"
                                : String.valueOf(e.getCause().getMessage()));
                    }
                }
                client.getOutputStream().write((answer + "\n").getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                LogUtils.getLogger().info("Session: a request was broken off: {}", e.toString());
            }
        }
    }

    /** On the server's thread. */
    void answer(UnaryOperator<String> with) {
        for (Request request; (request = requests.poll()) != null;) {
            try {
                request.answer.complete(with.apply(request.line));
            } catch (RuntimeException e) {
                request.answer.completeExceptionally(e);
            }
        }
    }
}
