package bench;

import io.temporal.testserver.TestServer;

/** The in-memory server of the Temporal SDK as its own process: {@code TemporalServer <port>}. */
public class TemporalServer {

    public static void main(String[] args) throws InterruptedException {
        TestServer.createPortBoundServer(Integer.parseInt(args[0]), false);
        Thread.currentThread().join();
    }
}
