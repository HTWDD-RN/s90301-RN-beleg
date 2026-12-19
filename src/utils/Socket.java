package utils;

import static java.net.InetAddress.getByName;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.logging.Level;
import java.util.logging.Logger;

/** @author Jörg Vogt */

/**
 * Vorgegeben, unverändert benutzen. Dünne Hülle um einen UDP-Socket.
 * Client: Socket(host, port). Server: Socket(port).
 * sendPacket schickt an die gemerkte Gegenstelle. Der Server merkt sich die Adresse
 * des zuletzt empfangenen Pakets, seine Antwort geht also dorthin.
 * receivePacket blockiert; setTimeout begrenzt das, danach TimeoutException.
 * Achtung: Jedes empfangene Paket liegt in einem 65536-Byte-Puffer, die echte
 * Länge steht in getLength().
 */
public class Socket {
  private static final int MTU_max = 65536; // for receiver
  private static boolean isServer;
  private InetAddress peerAddress;
  private int port;
  private final DatagramSocket socket;
  private static final Logger logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);

  /**
   * Client usage
   * @param host Host to connect
   * @param port Port to connect
   * @throws SocketException in case of problems
   * @throws UnknownHostException as the exception says
   */
  public Socket(String host, int port) throws SocketException, UnknownHostException {
    isServer = false;
    this.port = port;
    peerAddress = getByName(host);
    socket = new DatagramSocket();
    // Linux default Receive buffer: 208 kB -> about 150 packets
    // sysctl -a | grep udp
    // sysctl -w net.core.rmem_max=8388608
    logger.log(Level.FINER, "C: Rcv Buffer Size: " + socket.getReceiveBufferSize());
  }

  /**
   * Server usage.
   * Network loss and delay are handled externally by ChannelProxy.
   * @param port Port for the connection from clients
   * @throws SocketException in case of socket problems
   */
  public Socket(int port) throws SocketException {
    isServer = true;
    socket = new DatagramSocket(port);
    logger.log(Level.FINER, "Rcv Buffer Size: " + socket.getReceiveBufferSize());
  }

  /**
   * Client/server: sends a packet to fixed destination
   * @param sendData DataPacket to send
   */
  public void sendPacket(byte[] sendData) {
    DatagramPacket packet = new DatagramPacket(sendData, sendData.length, peerAddress, port);
    try {
      socket.send(packet);
    } catch (IOException e) {
      e.printStackTrace();
    }
  }

  /**
   * Client: get a packet from Server
   * Server: get a packet from Client and saves address
   * @return Data
   * @throws TimeoutException socket timeout
   */
  public DatagramPacket receivePacket() throws TimeoutException {
    DatagramPacket dataPacket = new DatagramPacket(new byte[MTU_max], MTU_max);
    try {
      socket.receive(dataPacket);
    } catch (SocketTimeoutException e) {
      throw new TimeoutException();
    } catch (IOException e) {
      e.printStackTrace();
    }

    if (isServer) {
      peerAddress = dataPacket.getAddress();
      port = dataPacket.getPort();
    }
    return dataPacket;
  }

  /**
   * Sets the timeout for receiving a packet
   * @param timeout the value to set for the receiving socket
   */
  public void setTimeout(int timeout) {
    try {
      socket.setSoTimeout(timeout);
    } catch (SocketException e) {
      e.printStackTrace();
    }
  }
}