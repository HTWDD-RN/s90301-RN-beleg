package utils;

/** Wird geworfen, wenn beim Empfang die Wartezeit abgelaufen ist (Socket-Timeout). */
public class TimeoutException extends Exception {
  public TimeoutException() {
    super();
  }

public TimeoutException(String e) {
  super(e);
}
}
