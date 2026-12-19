package utils;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.Random;

/**
 * Vorgegeben. Wird als eigener Prozess vor die Übertragung geschaltet und
 * simuliert einen schlechten Kanal. Aufruf:
 *   java -cp bin utils.ChannelProxy PROXYPORT VERLUST_HIN VERLUST_ZURÜCK DELAY_MS SERVERHOST SERVERPORT
 * Verlust ist eine Wahrscheinlichkeit (0.1 = 10 %), getrennt für beide Richtungen.
 * Der Delay ist ein Zufallswert zwischen 0 und dem Doppelten des Mittelwerts.
 * Der Client spricht den Proxy-Port an, nicht den Server.
 */
/**
 * Channel simulator proxy for UDP packets between client and server.
 * If serverHost is not specified, the server is assumed to run on the same machine
 * as the client (dynamic routing to incoming client host address).
 */
public class ChannelProxy {
  static final int MAX_PACKET_SIZE = 65507; // Maximum UDP payload size
  private static double CLIENT_TO_SERVER_LOSS_RATE = 0.0;
  private static double SERVER_TO_CLIENT_LOSS_RATE = 0.0;
  private static int AVERAGE_DELAY = 0; // Milliseconds
  private static final Random RANDOM = new Random();

  private static int proxyPort = 3340;
  private static String serverHost = null;
  private static int serverPort = 3400;
  private static InetAddress serverAddress = null;

  // Client connection state
  private static volatile InetAddress clientAddress = null;
  private static volatile int clientPort = -1;

  public static void printUsage() {
    System.out.println("Usage:");
    System.out.println("  java utils.ChannelProxy [proxyPort] [clientToServerLossRate] [serverToClientLossRate] [averageDelay] [serverHost] [serverPort]");
    System.out.println("\nDefaults:");
    System.out.println("  proxyPort:               3340");
    System.out.println("  clientToServerLossRate:  0.0");
    System.out.println("  serverToClientLossRate:  0.0");
    System.out.println("  averageDelay:            0 ms");
    System.out.println("  serverHost:              <clientHost> (same machine as client)");
    System.out.println("  serverPort:              3400");
  }

  public static void usage() {
    printUsage();
  }

  static boolean simulateWAN(double lossRate) throws InterruptedException {
    if (AVERAGE_DELAY > 0) {
      long delay = (long) (RANDOM.nextDouble() * 2 * AVERAGE_DELAY);
      Thread.sleep(delay);
    }
    return !(RANDOM.nextDouble() < lossRate);
  }

  public static void main(String[] args) throws Exception {
    if (args.length > 0 && (args[0].equals("-h") || args[0].equals("--help") || args[0].equals("-help") || args[0].equals("/?"))) {
      printUsage();
      return;
    }

    if (args.length > 6) {
      System.err.println("Error: Too many arguments.");
      printUsage();
      return;
    }

    try {
      if (args.length >= 1) proxyPort = Integer.parseInt(args[0]);
      if (args.length >= 2) CLIENT_TO_SERVER_LOSS_RATE = Double.parseDouble(args[1]);
      if (args.length >= 3) SERVER_TO_CLIENT_LOSS_RATE = Double.parseDouble(args[2]);
      if (args.length >= 4) AVERAGE_DELAY = Integer.parseInt(args[3]);
      if (args.length >= 5) {
        serverHost = args[4];
        serverAddress = InetAddress.getByName(serverHost);
      }
      if (args.length >= 6) serverPort = Integer.parseInt(args[5]);
    } catch (Exception e) {
      System.err.println("Error parsing arguments: " + e.getMessage());
      printUsage();
      return;
    }

    DatagramSocket socketServer = new DatagramSocket(proxyPort);
    DatagramSocket socketClient = new DatagramSocket();

    socketServer.setReceiveBufferSize(500000);
    socketClient.setReceiveBufferSize(500000);

    if (serverAddress != null) {
      System.out.printf("Proxy listening on port %d -> forwarding to server %s:%d%n",
          proxyPort, serverAddress.getHostAddress(), serverPort);
    } else {
      System.out.printf("Proxy listening on port %d -> forwarding to server on <clientHost>:%d%n",
          proxyPort, serverPort);
    }
    System.out.printf(
        "Loss rates: Client -> Server %.2f, Server -> Client %.2f, Average delay: %d ms%n",
        CLIENT_TO_SERVER_LOSS_RATE,
        SERVER_TO_CLIENT_LOSS_RATE,
        AVERAGE_DELAY
    );

    // Thread 1: Client -> Server
    Thread clientToServer = new Thread(() -> {
      byte[] buffer = new byte[MAX_PACKET_SIZE];
      DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
      while (!Thread.currentThread().isInterrupted()) {
        try {
          packet.setLength(buffer.length);
          socketServer.receive(packet);

          // Memorize client coordinates
          clientAddress = packet.getAddress();
          clientPort = packet.getPort();

          // Route to server (configured serverAddress or dynamic clientAddress)
          InetAddress targetServerAddress = (serverAddress != null) ? serverAddress : clientAddress;
          packet.setAddress(targetServerAddress);
          packet.setPort(serverPort);

          if (simulateWAN(CLIENT_TO_SERVER_LOSS_RATE)) {
            socketClient.send(packet);
          } else {
            System.out.println("Client -> Server packet lost (simulated)");
          }
        } catch (Exception e) {
          if (!socketServer.isClosed()) e.printStackTrace();
        }
      }
    });

    // Thread 2: Server -> Client
    Thread serverToClient = new Thread(() -> {
      byte[] buffer = new byte[MAX_PACKET_SIZE];
      DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
      while (!Thread.currentThread().isInterrupted()) {
        try {
          packet.setLength(buffer.length);
          socketClient.receive(packet);

          // Forward only if client address is known
          if (clientAddress != null && clientPort != -1) {
            packet.setAddress(clientAddress);
            packet.setPort(clientPort);

            if (simulateWAN(SERVER_TO_CLIENT_LOSS_RATE)) {
              socketServer.send(packet);
            } else {
              System.out.println("Server -> Client packet lost (simulated)");
            }
          }
        } catch (Exception e) {
          if (!socketClient.isClosed()) e.printStackTrace();
        }
      }
    });

    clientToServer.start();
    serverToClient.start();
  }
}