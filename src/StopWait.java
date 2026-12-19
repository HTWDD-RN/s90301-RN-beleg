import java.net.DatagramPacket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.logging.Level;
import java.util.zip.CRC32C;
import utils.Socket;
import utils.TimeoutException;

/**
 * Stop-and-Wait-Protokoll (Big-Endian):
 *   Daten: [Session 2][pNr 1][Daten]
 *   ACK:   [Session 2][ACK-Nr 1][Fenster 1](+[CRC 4] im letzten ACK)
 *
 * Sender: Paket senden, auf das ACK warten, bei Timeout wiederholen (max. 10).
 * Empfänger: nimmt nur das erwartete Paket an und bestätigt sonst das letzte
 * korrekt empfangene Paket. Damit ist er auch der Empfänger für Go-Back-N
 * (kumulative ACKs); deshalb nutzt der Server immer diese Klasse.
 */
public class StopWait extends ARQAbst {
  private boolean connected;      // Empfänger: Startpaket angenommen
  private int finalAckNr = -1;    // Empfänger: Nummer des CRC-Pakets (-1 = noch unbekannt)
  private int finalCrc;           // Empfänger: CRC für das letzte ACK

  /** Empfänger (Server) */
  public StopWait(Socket socket) {
    super(socket);
  }

  /** Sender (Client) */
  public StopWait(Socket socket, int sessionID, boolean dynamicTimeout) {
    super(socket, sessionID, dynamicTimeout);
  }

  // ******************************** Sender ********************************

  @Override
  public boolean data_req(byte[] hlData, int hlSize, boolean lastTransmission) {
    byte[] packet = generateDataPacket(hlData, hlSize);
    for (int retry = 0; retry <= maxRetries; retry++) {
      long sentAt = System.nanoTime();
      socket.sendPacket(packet);
      if (waitForAck(pNr)) {
        if (retry == 0) timeoutCalculation.recordRttSample(System.nanoTime() - sentAt);
        timeoutCalculation.onAck();
        retryCounterStat = Math.max(retryCounterStat, retry);
        logger.log(Level.FINE, "ACK " + pNr + " empfangen");
        pNr = (pNr + 1) % pNumbers;
        return true;
      }
      timeoutCalculation.onTimeout();
      if (retry < maxRetries) retransmissionCounter++;
    }
    logger.log(Level.WARNING, "Paket " + pNr + " nach " + maxRetries + " Wiederholungen nicht bestätigt");
    return false;
  }

  /** Wartet bis zum RTO auf das ACK packetNr; falsche oder fremde Pakete werden ignoriert. */
  @Override
  protected boolean waitForAck(int packetNr) {
    long deadline = deadline(timeoutCalculation.getRtoMillis());
    DatagramPacket ack;
    while ((ack = receive(deadline)) != null) {
      if (ack.getLength() >= headerSizeAck && getSessionID(ack) == sessionID
          && getPacketNr(ack) == packetNr) {
        getAckData(ack);
        return true;
      }
    }
    return false;
  }

  /** Fenstergröße des Servers und, falls vorhanden, die CRC aus dem ACK übernehmen. */
  @Override
  protected void getAckData(DatagramPacket packet) {
    byte[] d = packet.getData();
    serverWindowSize = d[3] & 0xFF;
    if (packet.getLength() >= headerSizeAck + 4) backData = ByteBuffer.wrap(d).getInt(headerSizeAck);
  }

  @Override
  protected byte[] generateDataPacket(byte[] sendData, int dataSize) {
    return ByteBuffer.allocate(headerSize + dataSize)
        .putShort((short) sessionID).put((byte) pNr).put(sendData, 0, dataSize).array();
  }

  // ******************************** Empfänger ********************************

  /**
   * Liefert die Nutzdaten des nächsten Pakets in der richtigen Reihenfolge.
   * Das erste Paket muss ein gültiges Startpaket sein (wartet ohne Timeout).
   * @param values optional die Server-CRC: dann ist das nächste Paket das CRC-Paket
   *               und sein ACK enthält diese CRC
   * @throws TimeoutException wenn receiveTimeout lang kein Paket der Session kam
   */
  @Override
  public byte[] data_ind_req(int... values) throws TimeoutException {
    if (values.length > 0) {
      finalAckNr = pNr;
      finalCrc = values[0];
    }
    long deadline = deadline(receiveTimeout);
    while (true) {
      DatagramPacket packet;
      if (!connected) {
        socket.setTimeout(0);
        packet = socket.receivePacket();
        if (!checkStart(packet)) continue;
        sessionID = getSessionID(packet);
        connected = true;
        logger.log(Level.INFO, "Startpaket empfangen, Session " + sessionID);
      } else {
        packet = receive(deadline);
        if (packet == null) throw new TimeoutException("Keine Pakete mehr vom Client");
        if (packet.getLength() < headerSize) continue;
        if (getSessionID(packet) != sessionID) continue;   // fremde Session: ignorieren
        deadline = deadline(receiveTimeout);
      }

      int nr = getPacketNr(packet);
      if (nr != pNr) {                                   // Duplikat oder Lücke (GBN)
        sendAck((pNr + pNumbers - 1) % pNumbers);        // letztes korrektes Paket bestätigen
        continue;
      }
      sendAck(nr);
      pNr = (pNr + 1) % pNumbers;
      return Arrays.copyOfRange(packet.getData(), headerSize, packet.getLength());
    }
  }

  /**
   * Nachlauf: Wiederholungen des CRC-Pakets (letztes ACK verloren) erneut bestätigen,
   * bis receiveTimeout lang keine mehr kommen oder ein neuer Client startet.
   */
  @Override
  public void closeConnection() {
    long deadline = deadline(receiveTimeout);
    DatagramPacket packet;
    while (finalAckNr >= 0 && (packet = receive(deadline)) != null) {
      // Gültiges Startpaket einer anderen Session: Nachlauf beenden; der neue Client sendet es nach seinem RTO erneut.
      if (checkStart(packet) && getSessionID(packet) != sessionID) break;
      if (packet.getLength() >= headerSize && getSessionID(packet) == sessionID
          && getPacketNr(packet) == finalAckNr) {
        sendAck(finalAckNr);
        deadline = deadline(receiveTimeout);
      }
    }
    connected = false;
    finalAckNr = -1;
    pNr = 0;
  }

  /** ACK: Session, Nummer, Fenster; das ACK auf das CRC-Paket enthält zusätzlich die CRC. */
  @Override
  byte[] generateAckPacket(int packetNr) {
    ByteBuffer ack = ByteBuffer.allocate(headerSizeAck + (packetNr == finalAckNr ? 4 : 0))
        .putShort((short) sessionID).put((byte) packetNr).put((byte) receiverWindow);
    if (packetNr == finalAckNr) ack.putInt(finalCrc);
    return ack.array();
  }

  @Override
  void sendAck(int packetNr) {
    socket.sendPacket(generateAckPacket(packetNr));
  }

  /**
   * Startpaket: Paketnummer 0, Kennung "Start", passende Namenslänge und korrekte
   * CRC32C über alles ab der Kennung. Ein fehlerhaftes Startpaket wird nicht bestätigt.
   */
  @Override
  boolean checkStart(DatagramPacket packet) {
    byte[] d = packet.getData();
    int len = packet.getLength();
    if (len < 23 || getPacketNr(packet) != 0
        || !new String(d, 3, 5, StandardCharsets.US_ASCII).equals("Start")
        || len != 22 + (ByteBuffer.wrap(d).getShort(16) & 0xFFFF)) return false;
    CRC32C crc = new CRC32C();
    crc.update(d, 3, len - 7);
    return (int) crc.getValue() == ByteBuffer.wrap(d).getInt(len - 4);
  }

  // ******************************** Header lesen ********************************

  @Override
  protected int getSessionID(DatagramPacket packet) {
    return ByteBuffer.wrap(packet.getData()).getShort(0) & 0xFFFF;
  }

  @Override
  protected int getPacketNr(DatagramPacket packet) {
    return packet.getData()[2] & 0xFF;
  }
}
