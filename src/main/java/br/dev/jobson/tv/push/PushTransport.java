package br.dev.jobson.tv.push;

import java.net.URI;
import java.util.Map;

/** Delivers one encrypted message to a push service. Returns the HTTP status, or -1 when it could not connect. */
public interface PushTransport {

    int send(URI endpoint, Map<String, String> headers, byte[] body);
}
