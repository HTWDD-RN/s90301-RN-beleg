import java.io.IOException;

/**
 * Schnittstelle der Dateischicht: file_req() für den Client (Datei senden),
 * file_init() für den Server (Datei empfangen). Gibt true bei Erfolg zurück.
 */
public interface FT {

  /**
   * Client: request to send a whole file
   *
   * @return true if file exists and can be sent
   * @throws IOException
   */
  boolean file_req() throws IOException;

  /**
   * Server: request to receive a whole file (using an ARQ-protocol)
   *
   * @return true if file received correctly
   * @throws IOException
   */
  boolean file_init() throws IOException;
}
