import java.net.DatagramPacket;
import java.util.logging.Logger;
import utils.Socket;
import utils.TimeoutCalculation;
import utils.TimeoutException;

/**
 * Gemeinsame Basis der ARQ-Protokolle (Stop-and-Wait, Go-Back-N).
 * Hält den Zustand einer Verbindung (Session, Paketnummer, CRC aus dem ACK),
 * die Protokollkonstanten und die Statistik.
 */
public abstract class ARQAbst implements ARQ {
  protected int MTU = 1400;                // max. Datagrammgröße inkl. Header
  protected final int maxRetries = 10;     // max. 10 Wiederholungen pro Paket
  protected final int headerSize = 3;      // Datenpaket: Session (2) + Paketnummer (1)
  protected final int headerSizeAck = 4;   // ACK: Session (2) + ACK-Nummer (1) + Fenster (1)
  protected final int pNumbers = 256;      // Paketnummern 0..255
  protected final int receiverWindow = 100;            // Server: angekündigtes Fenster
  // Server: so lange ohne Paket der Session wird abgebrochen bzw. der Nachlauf beendet.
  // Der Client sendet spätestens nach seinem max. RTO erneut, daher max. RTO + 5 s Reserve.
  protected final int receiveTimeout = TimeoutCalculation.MAX_RTO_MILLIS + 5000;
  protected int backData;                  // CRC aus dem letzten ACK
  protected int pNr = 0;                   // aktuelle Paketnummer
  protected int sessionID;
  protected int serverWindowSize = 1;      // Client: vom Server im ACK vorgegebenes Fenster
  protected int retransmissionCounter;     // Statistik: Wiederholungen gesamt
  protected int retryCounterStat;          // Statistik: max. Wiederholungen eines Pakets
  protected final Socket socket;
  protected final TimeoutCalculation timeoutCalculation;
  protected final Logger logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);

  /** Empfänger: die Session wird aus dem Startpaket übernommen. */
  public ARQAbst(Socket socket) {
    this(socket, 0, true);
  }

  /** Sender: Session vom Client gewählt, Timeout dynamisch oder fest (1 s). */
  public ARQAbst(Socket socket, int sessionID, boolean dynamicTimeout) {
    this.socket = socket;
    this.sessionID = sessionID;
    timeoutCalculation = new TimeoutCalculation(dynamicTimeout);
  }

  /** Empfängt ein Paket, wartet aber höchstens bis deadline (System.nanoTime). null = Zeit abgelaufen. */
  protected DatagramPacket receive(long deadline) {
    long millis = (deadline - System.nanoTime()) / 1_000_000;
    if (millis <= 0) return null;
    socket.setTimeout((int) millis);
    try {
      return socket.receivePacket();
    } catch (TimeoutException e) {
      return null;
    }
  }

  protected static long deadline(int millis) {
    return System.nanoTime() + millis * 1_000_000L;
  }

  // Sender
  @Override
  public abstract boolean data_req(byte[] hlData, int hlSize, boolean lastTransmission);
  protected abstract boolean waitForAck(int packetNr);
  protected abstract void getAckData(DatagramPacket packet);
  protected abstract byte[] generateDataPacket(byte[] sendData, int dataSize);

  // Empfänger
  @Override
  public abstract byte[] data_ind_req(int... values) throws TimeoutException;
  abstract byte[] generateAckPacket(int packetNr);
  abstract void sendAck(int packetNr);
  abstract boolean checkStart(DatagramPacket packet);

  // Beide
  protected abstract int getPacketNr(DatagramPacket packet);
  protected abstract int getSessionID(DatagramPacket packet);

  @Override public int getBackData() { return backData; }
  @Override public int getRetransmissionCounter() { return retransmissionCounter; }
  @Override public int getRetryCounterStat() { return retryCounterStat; }
  @Override public int getMTU() { return MTU; }
  @Override public void setMTU(int MTU) { this.MTU = MTU; }
}
