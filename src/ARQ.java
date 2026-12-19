import utils.TimeoutException;

/**
 * Schnittstelle der Zuverlässigkeitsschicht (ARQ = Automatic Repeat reQuest).
 * data_req: Sender schickt ein Paket. data_ind_req: Empfänger liefert das nächste
 * gültige Paket. getBackData: Rückkanal, hier die CRC aus dem letzten ACK.
 * closeConnection: Nachlauf beim Empfänger. Dazu Statistik und MTU.
 */
public interface ARQ {

  /**
   * Sender: Request the transmission of a data packet
   *
   * @param hlData data packet from higher layer
   * @param hlSize size of the data packet
   * @return true if Stop-and-Wait received the ACK, or Go-Back-N accepted the packet
   *         into its send window; the final packet returns true only after its CRC ACK
   */
  boolean data_req(byte[] hlData, int hlSize, boolean lastTransmission);

  /**
   * Receiver/Server: Request to receive a data packet (first packet is start)
   * @param values Optional data for the Sender/Client
   * @return DataPacket without SW-Header
   * @throws TimeoutException Timeout of utils.Socket
   */
  byte[] data_ind_req(int... values) throws TimeoutException;

  /**
   *
   * @return optional data from receiver
   * used for fetching crc data from the server in the last packet
   */
  int getBackData();

  /** Receiver waits for a repeated last packet and send ACK again */
  void closeConnection();

  /**
   *
   * @return Statistics
   */
  int getRetransmissionCounter();

  int getRetryCounterStat();

  int getMTU();

  void setMTU(int MTU);
}
