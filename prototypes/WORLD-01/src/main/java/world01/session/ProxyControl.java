package world01.session;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Tells the delay proxy its delay, on its control port. From REGION-02. */
public final class ProxyControl {
    public static final int PORT = 25567;

    /** @return null on success, otherwise why not */
    public static String delay(int delay, int jitter) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 500);
            socket.setSoTimeout(1000);
            OutputStream out = socket.getOutputStream();
            out.write(("delay " + delay + " " + jitter + "\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            return socket.getInputStream().read() == 'o' ? null : "the proxy did not confirm";
        } catch (IOException e) {
            return "cannot reach the delay proxy: " + e.getMessage();
        }
    }

    private ProxyControl() {}
}
