package utils;

import java.io.IOException;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * Vorgegeben. Schreibt Logausgaben farbig auf die Konsole sowie in log.txt und
 * log.html im Arbeitsverzeichnis. MyHtmlFormatter erzeugt die HTML-Tabelle.
 */
public class CustomLoggingHandler extends Handler {

    public static final String ANSI_RED = "\u001B[31m";
    public static final String ANSI_GREEN = "\u001B[32m";
    public static final String ANSI_YELLOW = "\u001B[33m";
    public static final String ANSI_BLUE = "\u001B[34m";
    public static final String ANSI_RESET = "\u001B[0m";

    static private FileHandler fileTxt;
    static private SimpleFormatter formatterTxt;
    static private FileHandler fileHTML;
    static private Formatter formatterHTML;

    static public void prepareLogger(Logger logger, boolean client) throws IOException {
        logger.setUseParentHandlers(false);
        for (Handler h : logger.getHandlers()) {
            logger.removeHandler(h);
        }
        // console
        //if (client) logger.addHandler(new CustomLoggingHandler());
        logger.addHandler(new CustomLoggingHandler());

        logger.setLevel(Level.INFO);
        fileTxt = new FileHandler("log.txt");
        fileHTML = new FileHandler("log.html");

        // create a TXT formatter
        formatterTxt = new SimpleFormatter();
        fileTxt.setFormatter(formatterTxt);
        logger.addHandler(fileTxt);

        // create an HTML formatter
        formatterHTML = new MyHtmlFormatter();
        fileHTML.setFormatter(formatterHTML);
        logger.addHandler(fileHTML);
    }

    public CustomLoggingHandler() {
        Formatter formatter = new Formatter() {
            @Override
            public String format(LogRecord record) {
                String out = "";
                switch (record.getLevel().getName() ) {
                    case "FINEST":
                    case "FINER":
                    case "FINE": out += ANSI_GREEN; break;
                    case "CONFIG":
                    case "INFO": out += ANSI_BLUE; break;
                    case "WARNING": out += ANSI_RED; break;
                    case "SEVERE":
                    default:
                }
                // may be useful for checking logging levels:
                // out += record.getLevel() + ": ";
                out += record.getSourceClassName() + ": ";
                out += record.getMessage();
                out += ANSI_RESET;
                return out;
            }
        };
        this.setFormatter(formatter);
    }

    @Override
    public void publish(LogRecord record) {
        Formatter formatter = getFormatter();
        System.out.println(formatter.format(record));
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() throws SecurityException {
    }
}

