package utils;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

// this custom formatter formats parts of a log record to a single line
// https://www.vogella.com/tutorials/Logging/article.html
public class MyHtmlFormatter extends Formatter {
  // this method is called for every log records
  public String format(LogRecord rec) {
    StringBuffer buf = new StringBuffer(1000);
    buf.append("<tr>\n");
    String color = "";

    // colorize any levels >= WARNING in red
    // buf.append("\t<td style=\"color:green\">"); break;
    switch (rec.getLevel().getName() ) {
      case "FINEST": break;
      case "FINER": color =" style=\"color:green\" ";break;
      case "FINE": color =" style=\"color:green\" "; break;
      case "CONFIG": color =" style=\"color:brown\" ";break;
      case "ALL":
      case "INFO": color =" style=\"color:blue\" "; break;
      case "WARNING":
      case "SEVERE": color =" style=\"color:red\" "; break;
      default:
    }

    buf.append("\t<td" + color + ">");
    buf.append(rec.getLevel());
    buf.append("</td>\n");


    buf.append("\t<td" + color + ">");
    //buf.append(calcDate(rec.getMillis()));
    buf.append(rec.getSourceClassName() );
    buf.append("</td>\n");

    buf.append("\t<td" + color + ">");
    //buf.append(rec.getSourceClassName() + ": " + formatMessage(rec));
    buf.append(formatMessage(rec));
    buf.append("</td>\n");
    buf.append("</tr>\n");

    return buf.toString();
  }

  private String calcDate(long millisecs) {
    SimpleDateFormat date_format = new SimpleDateFormat("MMM dd,yyyy HH:mm");
    Date resultdate = new Date(millisecs);
    return date_format.format(resultdate);
  }

  // this method is called just after the handler using this
  // formatter is created
  public String getHead(Handler h) {
    return "<!DOCTYPE html>\n<head>\n<style>\n"
        + "table { width: 100% }\n"
        + "th { font:bold 10pt Tahoma; }\n"
        + "td { font:normal 10pt Tahoma; }\n"
        + "h1 {font:normal 11pt Tahoma;}\n"
        + "</style>\n"
        + "</head>\n"
        + "<body>\n"
        + "<h1>" + (new Date()) + "</h1>\n"
        + "<table border=\"0\" cellpadding=\"5\" cellspacing=\"3\">\n"
        + "<tr align=\"left\">\n"
        + "\t<th style=\"width:10%\">Loglevel</th>\n"
        + "\t<th style=\"width:15%\">Class</th>\n"
        + "\t<th style=\"width:75%\">Log Message</th>\n"
        + "</tr>\n";
  }

  // this method is called just after the handler using this
  // formatter is closed
  public String getTail(Handler h) {
    return "</table>\n</body>\n</html>";
  }
}
