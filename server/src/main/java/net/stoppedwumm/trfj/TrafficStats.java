package net.stoppedwumm.trfj;

import java.util.concurrent.atomic.LongAdder;
import java.time.Duration;

public final class TrafficStats {
    final long started = System.nanoTime();
    final LongAdder accepted = new LongAdder();
    final LongAdder active = new LongAdder();
    final LongAdder connected = new LongAdder();
    final LongAdder backendFailures = new LongAdder();
    final LongAdder unavailable = new LongAdder();
    final LongAdder upstream = new LongAdder();
    final LongAdder downstream = new LongAdder();

    public String report() {
        return String.format("""
                Uptime: %s
                Data connections: %d
                Active data connections: %d
                Successful backend connections: %d
                Backend connection failures: %d
                No available backend / paused: %d
                Client -> backend bytes: %d
                Backend -> client bytes: %d
                """, Duration.ofNanos(System.nanoTime() - started).toSeconds() + "s",
                accepted.sum(), active.sum(), connected.sum(), backendFailures.sum(),
                unavailable.sum(), upstream.sum(), downstream.sum());
    }
}
