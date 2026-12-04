// The packet layout and the offset formula follow OM-Kamera CameraClock.ntp / readTs / writeTs
// (MIT, (c) 2026 Dennis Deutschkämer, app/licenses/om-kamera.txt). Changed: split from the socket
// code so it runs on the JVM, explicit validation result, round-trip check moved here, readTs rounds.
package pmca.superapp.core;

/**
 * SNTP (RFC 4330) without the network: builds the request, checks the reply and computes how far a
 * local clock is off. Plain JVM, tested in CoreTests. The socket lives in the app (needs Wi-Fi and the
 * INTERNET permission, which come with the network layer, 07 G7).
 *
 * The result is used as an offset to the camera clock for the session (OffsetWallClock); the body's
 * own clock is never set (the a6000 has no public setter, and a persistent write needs the user's OK).
 */
public final class Sntp {
    private Sntp() {}

    public static final long NTP_1900_TO_1970 = 2208988800L;
    public static final int PACKET = 48;
    /** Replies with a longer round trip are too uncertain to use (offset error up to rtt/2). */
    public static final long MAX_RTT_MS = 2000;

    /** Request packet: version 3, client mode, our transmit time at bytes 40..47. */
    public static byte[] request(long localMs) {
        byte[] b = new byte[PACKET];
        b[0] = 0x1B;
        writeTs(b, 40, localMs);
        return b;
    }

    /** Offset and accuracy of one exchange. offsetMs: add it to the local clock to get true UTC. */
    public static final class Result {
        public final long offsetMs, rttMs;
        public final int stratum;
        Result(long offsetMs, long rttMs, int stratum) { this.offsetMs = offsetMs; this.rttMs = rttMs; this.stratum = stratum; }
    }

    /**
     * Checks a reply and computes the offset. t1 = our send time, t4 = our receive time, both on the
     * local clock; the reply holds t2 (server receive) and t3 (server transmit). Throws
     * IllegalArgumentException with the reason when the reply is not usable.
     */
    public static Result parse(byte[] r, long t1, long t4) {
        if (r == null || r.length < PACKET) throw new IllegalArgumentException("short reply");
        int mode = r[0] & 7, stratum = r[1] & 0xFF;
        if (mode != 4 && mode != 5) throw new IllegalArgumentException("not a server reply (mode " + mode + ")");
        if (stratum == 0 || stratum > 15) throw new IllegalArgumentException("unsynchronised server (stratum " + stratum + ")");
        if (Math.abs(readTs(r, 24) - t1) > 2) throw new IllegalArgumentException("reply does not match the request");
        long t2 = readTs(r, 32), t3 = readTs(r, 40);
        long rtt = (t4 - t1) - (t3 - t2);
        if (rtt < 0 || rtt > MAX_RTT_MS) throw new IllegalArgumentException("round trip " + rtt + " ms");
        long offset = ((t2 - t1) + (t3 - t4)) / 2;
        return new Result(offset, rtt, stratum);
    }

    public static long readTs(byte[] b, int o) {
        long sec = 0, frac = 0;
        for (int i = 0; i < 4; i++) {
            sec = (sec << 8) | (b[o + i] & 0xFF);
            frac = (frac << 8) | (b[o + 4 + i] & 0xFF);
        }
        return (sec - NTP_1900_TO_1970) * 1000 + ((frac * 1000L + (1L << 31)) >> 32); // rounded: writeTs truncates
    }

    public static void writeTs(byte[] b, int o, long ms) {
        long sec = ms / 1000 + NTP_1900_TO_1970;
        long frac = ((ms % 1000) << 32) / 1000;
        for (int i = 3; i >= 0; i--) {
            b[o + i] = (byte) sec;
            b[o + 4 + i] = (byte) frac;
            sec >>= 8;
            frac >>= 8;
        }
    }
}
