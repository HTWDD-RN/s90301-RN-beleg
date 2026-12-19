import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Random;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.CRC32C;
import utils.Socket;
import utils.TimeoutException;

/**
 * Dateischicht: Startpaket, Datei lesen/schreiben, Dateiname, CRC32C über die
 * Datei und Anzeige der Datenrate. Die sichere Übertragung übernimmt die ARQ-Schicht.
 */
public class FileTransfer implements FT {
  private final ARQ arq;
  private final String path;   // Client: zu sendende Datei, Server: Zielverzeichnis
  private final Logger logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);

  /** Server: Empfänger für SW und GBN (StopWait bestätigt kumulativ). */
  public FileTransfer(Socket socket, String dir) {
    arq = new StopWait(socket);
    path = dir;
  }

  /** Client: Fenstergröße 1 = Stop-and-Wait, sonst Go-Back-N. */
  public FileTransfer(Socket socket, String fileName, int windowSize, boolean dynamicTimeout) {
    int sessionID = new Random().nextInt(1 << 16);
    arq = windowSize == 1
        ? new StopWait(socket, sessionID, dynamicTimeout)
        : new GoBackN(socket, sessionID, windowSize, dynamicTimeout);
    path = fileName;
  }

  /** Client: sendet Startpaket, Datei in Stücken und zuletzt die CRC; vergleicht die Server-CRC. */
  @Override
  public boolean file_req() throws IOException {
    Path file = Paths.get(path);
    String name = file.getFileName().toString();
    long length = Files.size(file);
    byte[] start = generateStartPacket(name, length);

    long startTime = System.nanoTime();
    if (!arq.data_req(start, start.length, false)) return false;

    CRC32C crc = new CRC32C();
    byte[] buffer = new byte[arq.getMTU() - 3];
    long sent = 0, sentLastSecond = 0, lastReport = startTime;
    try (InputStream in = Files.newInputStream(file)) {
      int n;
      while ((n = in.readNBytes(buffer, 0, buffer.length)) > 0) {
        crc.update(buffer, 0, n);
        if (!arq.data_req(buffer, n, false)) return false;
        sent += n;
        sentLastSecond += n;
        long now = System.nanoTime();
        if (now - lastReport >= 1_000_000_000L) {   // etwa jede Sekunde die aktuelle Rate
          double seconds = (now - lastReport) / 1e9;
          System.out.printf("%d von %d Bytes, %.1f KiB/s%n", sent, length, sentLastSecond / seconds / 1024);
          lastReport = now;
          sentLastSecond = 0;
        }
      }
    }

    byte[] crcPacket = ByteBuffer.allocate(4).putInt((int) crc.getValue()).array();
    if (!arq.data_req(crcPacket, crcPacket.length, true)) return false;

    double seconds = (System.nanoTime() - startTime) / 1e9;
    System.out.printf("%,d Bytes in %.3f s übertragen (%.1f KiB/s), Wiederholungen: %d%n",
        sent, seconds, sent / seconds / 1024, arq.getRetransmissionCounter());
    boolean ok = arq.getBackData() == (int) crc.getValue();
    System.out.println(ok ? "CRC OK" : "CRC-Fehler: Server-CRC stimmt nicht überein");
    return ok;
  }

  /** Server: empfängt eine Datei und speichert sie unter einem freien Namen. */
  @Override
  public boolean file_init() throws IOException {
    Path file = null;
    boolean ok = false;
    try {
      ByteBuffer start = ByteBuffer.wrap(arq.data_ind_req());   // Kennung und CRC prüft die ARQ-Schicht
      start.position(5);
      long length = start.getLong();
      byte[] name = new byte[start.getShort() & 0xFFFF];
      start.get(name);
      String fileName = new String(name, StandardCharsets.UTF_8);
      if (!fileName.matches("[a-zA-ZäöüßÄÖÜ0-9_.\\-]{1,255}")) {   // erlaubte Zeichen laut Protokoll
        logger.log(Level.WARNING, "Unzulässiger Dateiname: " + fileName);
        return false;
      }

      file = freeFileName(fileName);
      CRC32C crc = new CRC32C();
      try (OutputStream out = Files.newOutputStream(file)) {
        for (long received = 0; received < length; ) {
          byte[] data = arq.data_ind_req();
          out.write(data);
          crc.update(data);
          received += data.length;
        }
      }
      byte[] clientCrc = arq.data_ind_req((int) crc.getValue());   // CRC-Paket, ACK mit Server-CRC
      ok = ByteBuffer.wrap(clientCrc).getInt() == (int) crc.getValue();
      logger.log(ok ? Level.INFO : Level.WARNING,
          (ok ? "Datei empfangen: " : "CRC-Fehler: ") + file.getFileName());
      return ok;
    } catch (TimeoutException e) {
      logger.log(Level.WARNING, "Abbruch: " + e.getMessage());
      return false;
    } finally {
      if (!ok && file != null) Files.deleteIfExists(file);
      arq.closeConnection();
    }
  }

  /** Existiert die Datei schon, wird an den Basisnamen 1, 2, ... angehängt. */
  private Path freeFileName(String name) {
    int dot = name.lastIndexOf('.');
    String base = dot > 0 ? name.substring(0, dot) : name;
    String ext = dot > 0 ? name.substring(dot) : "";
    Path file = Paths.get(path, name);
    for (int i = 1; Files.exists(file); i++) file = Paths.get(path, base + i + ext);
    return file;
  }

  /** "Start" + Dateilänge (8) + Namenslänge (2) + Name (UTF-8) + CRC32C über diese Felder. */
  private byte[] generateStartPacket(String fileName, long length) {
    byte[] name = fileName.getBytes(StandardCharsets.UTF_8);
    ByteBuffer start = ByteBuffer.allocate(19 + name.length)
        .put("Start".getBytes(StandardCharsets.US_ASCII)).putLong(length)
        .putShort((short) name.length).put(name);
    CRC32C crc = new CRC32C();
    crc.update(start.array(), 0, start.position());
    return start.putInt((int) crc.getValue()).array();
  }
}
