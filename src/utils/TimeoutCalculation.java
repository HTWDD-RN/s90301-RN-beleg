package utils;

/**
 * Dynamischer Timeout nach dem TCP-Verfahren (RFC 6298):
 * SRTT, RTTVAR und RTO = SRTT + 4 * RTTVAR. Startwert 1 s, nach einem Timeout
 * wird der RTO verdoppelt (max. 60 s); sobald wieder ein ACK Fortschritt bringt,
 * gilt wieder der berechnete RTO. Mit dynamic = false bleibt er fest bei 1 s.
 */
public class TimeoutCalculation {
  public static final int MAX_RTO_MILLIS = 60_000;   // wie TCP (RFC 6298)
  private static final int MIN_RTO_MILLIS = 100;

  private final boolean dynamic;
  private int baseRto = 1000;   // berechneter RTO ohne Verdopplung
  private int rtoMillis = 1000;  // aktueller RTO
  private double srtt = -1;     // geglättete RTT in ms, -1 = noch keine Messung
  private double rttvar;

  public TimeoutCalculation(boolean dynamic) {
    this.dynamic = dynamic;
  }

  public int getRtoMillis() {
    return rtoMillis;
  }

  public void recordRttSample(long rttNanos) {
    if (!dynamic) return;
    double rtt = rttNanos / 1_000_000.0;
    if (srtt < 0) {
      srtt = rtt;
      rttvar = rtt / 2;
    } else {
      rttvar = 0.75 * rttvar + 0.25 * Math.abs(srtt - rtt);
      srtt = 0.875 * srtt + 0.125 * rtt;
    }
    baseRto = (int) Math.min(MAX_RTO_MILLIS, Math.max(MIN_RTO_MILLIS, srtt + 4 * rttvar));
    rtoMillis = baseRto;
  }

  /** ACK mit Fortschritt: Verdopplung aus vorherigen Timeouts zurücknehmen. */
  public void onAck() {
    rtoMillis = baseRto;
  }

  public void onTimeout() {
    if (dynamic) rtoMillis = Math.min(MAX_RTO_MILLIS, 2 * rtoMillis);
  }
}
