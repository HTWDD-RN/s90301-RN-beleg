import java.net.DatagramPacket;
import java.util.ArrayDeque;
import java.util.logging.Level;
import utils.Socket;

/**
 * Go-Back-N-Sender. Es dürfen min(Client-Fenster, Server-Fenster) Pakete
 * unbestätigt unterwegs sein. ACKs sind kumulativ; bei einem Timeout wird das
 * ganze offene Fenster wiederholt. Das Startpaket wird per Stop-and-Wait
 * gesendet (dessen ACK liefert das Server-Fenster). Der Empfänger ist der von StopWait.
 */
public class GoBackN extends StopWait {
  private final int clientWindow;
  private final ArrayDeque<byte[]> window = new ArrayDeque<>();  // gesendet, noch nicht bestätigt
  private final long[] sendTime = new long[pNumbers];             // für RTT-Messung, 0 = wiederholt
  private int base;            // Nummer des ältesten unbestätigten Pakets
  private int retries;         // Timeouts in Folge ohne Fortschritt
  private boolean started;

  public GoBackN(Socket socket, int sessionID, int clientWindow, boolean dynamicTimeout) {
    super(socket, sessionID, dynamicTimeout);
    this.clientWindow = clientWindow;
  }

  @Override
  public boolean data_req(byte[] hlData, int hlSize, boolean lastTransmission) {
    if (!started) {                                   // Startpaket per Stop-and-Wait
      started = super.data_req(hlData, hlSize, false);
      base = pNr;
      return started;
    }

    // Fenster voll: auf ACKs warten
    while (window.size() >= Math.min(clientWindow, Math.max(1, serverWindowSize))) {
      if (!waitOrRetransmit()) return false;
    }

    byte[] packet = generateDataPacket(hlData, hlSize);
    sendTime[pNr] = System.nanoTime();
    socket.sendPacket(packet);
    window.addLast(packet);
    pNr = (pNr + 1) % pNumbers;

    // CRC-Paket: erst fertig, wenn alles bestätigt ist (letztes ACK enthält die Server-CRC)
    while (lastTransmission && !window.isEmpty()) {
      if (!waitOrRetransmit()) return false;
    }
    return true;
  }

  /** Wartet auf ein ACK; bei Timeout wird das ganze Fenster wiederholt. false = Abbruch. */
  private boolean waitOrRetransmit() {
    if (waitForAcks()) {
      retries = 0;
      return true;
    }
    timeoutCalculation.onTimeout();
    if (++retries > maxRetries) {
      logger.log(Level.WARNING, "Paket " + base + " nach " + maxRetries + " Wiederholungen nicht bestätigt");
      return false;
    }
    retryCounterStat = Math.max(retryCounterStat, retries);
    int nr = base;
    for (byte[] packet : window) {
      socket.sendPacket(packet);
      sendTime[nr] = 0;                               // wiederholt: keine RTT-Messung (Karn)
      nr = (nr + 1) % pNumbers;
      retransmissionCounter++;
    }
    return true;
  }

  /** Wartet bis zum RTO auf ein kumulatives ACK, das mindestens ein offenes Paket bestätigt. */
  private boolean waitForAcks() {
    long deadline = deadline(timeoutCalculation.getRtoMillis());
    DatagramPacket ack;
    while ((ack = receive(deadline)) != null) {
      if (ack.getLength() < headerSizeAck || getSessionID(ack) != sessionID) continue;
      int ackNr = getPacketNr(ack);
      int count = (ackNr - base + pNumbers) % pNumbers + 1;   // so viele Pakete bestätigt
      if (count > window.size()) continue;                     // altes oder doppeltes ACK
      getAckData(ack);
      if (sendTime[ackNr] != 0) timeoutCalculation.recordRttSample(System.nanoTime() - sendTime[ackNr]);
      timeoutCalculation.onAck();
      for (int i = 0; i < count; i++) window.removeFirst();
      base = (ackNr + 1) % pNumbers;
      logger.log(Level.FINE, "ACK " + ackNr + " empfangen");
      return true;
    }
    return false;
  }
}
