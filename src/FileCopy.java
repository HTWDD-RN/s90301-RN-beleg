import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.logging.Logger;
import utils.CustomLoggingHandler;
import utils.Socket;

/** @author Jörg Vogt */

/**
 * Programmeinstieg:
 *   server PORT
 *   client HOST PORT DATEI [FENSTERGRÖSSE 1-100] [--fixed-timeout]
 * Fenstergröße 1 (Standard) = Stop-and-Wait, sonst Go-Back-N.
 * --fixed-timeout: fester Timeout 1 s statt dynamischer Berechnung (Experiment).
 */
public class FileCopy {

  public static void main(String[] args) throws IOException {
    boolean server = args.length == 2 && args[0].equals("server");
    boolean client = args.length >= 4 && args.length <= 6 && args[0].equals("client");
    if (!server && !client) usage();

    Logger logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);
    CustomLoggingHandler.prepareLogger(logger, client);

    if (server) {
      int port = Integer.parseInt(args[1]);
      System.out.println("Server gestartet auf Port " + port);
      FileTransfer ft = new FileTransfer(new Socket(port), ".");
      while (true) ft.file_init();
    }

    boolean fixedTimeout = args[args.length - 1].equals("--fixed-timeout");
    int window = 1, port = 0;
    try {
      port = Integer.parseInt(args[2]);
      if (args.length > (fixedTimeout ? 5 : 4)) window = Integer.parseInt(args[4]);
    } catch (NumberFormatException e) {
      usage();
    }
    if (window < 1 || window > 100) usage();

    boolean ok;
    try {
      ok = new FileTransfer(new Socket(args[1], port), args[3], window, !fixedTimeout).file_req();
    } catch (NoSuchFileException e) {
      System.out.println("Datei nicht gefunden: " + args[3]);
      ok = false;
    }
    System.out.println(ok ? "Übertragung erfolgreich" : "Übertragung fehlgeschlagen");
    System.exit(ok ? 0 : 1);
  }

  private static void usage() {
    System.out.println("Aufruf: filetransfer server PORT");
    System.out.println("        filetransfer client HOST PORT DATEI [FENSTER 1-100] [--fixed-timeout]");
    System.exit(1);
  }
}
