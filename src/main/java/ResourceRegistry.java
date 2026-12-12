import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import java.io.IOException;

/**
 * Cache für die Ressourcen-Liste ({@code resources/list}), die die
 * Notes-Datenbank bereitstellt.
 *
 * <p>Spiegelbild von {@link ToolRegistry}: Die Servlet fragt die Ressourcen
 * über den Agent ({@code op=reslist}) ab und merkt sich das Ergebnis für die
 * übergebene TTL (Default der Servlet: 60 s). Unbekannte bzw. ausgeblendete
 * URIs werden von der Servlet direkt an den Agent weitergeleitet (v2.5.0);
 * ein {@code RESOURCE_NOT_FOUND} des Agents wird als {@code -32602} gemeldet.
 *
 * <p>Das Parsing ist bewusst tolerant: Der Agent darf entweder
 * {@code {"status":"ok","resources":[...]}} oder direkt ein JSON-Array
 * liefern.
 */
public class ResourceRegistry {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private volatile ArrayNode cached;
    private volatile long cachedAtMs;

    /**
     * Liefert die Ressourcen-Liste (als {@link ArrayNode}); ruft den Agent
     * nur auf, wenn der Cache leer oder abgelaufen ist.
     *
     * @param client       Agent-Client
     * @param agentBaseUrl Basis-URL des Agents ohne Query-String
     * @param timeoutMs    Connect/Read-Timeout in Millisekunden
     * @param ttlMs        Gültigkeitsdauer des Caches in Millisekunden
     * @throws IOException Agent nicht erreichbar oder Antwort nicht parsebar
     */
    public ArrayNode getResources(NotesAgentClient client, String agentBaseUrl,
                                  int timeoutMs, long ttlMs) throws IOException {
        long now = System.currentTimeMillis();
        if (cached != null && (now - cachedAtMs) < ttlMs) {
            return cached;
        }
        ArrayNode fresh = parse(client.fetchResourceList(agentBaseUrl, timeoutMs));
        cached = fresh;
        cachedAtMs = System.currentTimeMillis();
        return fresh;
    }

    /**
     * Liefert den aktuell gemerkten Cache (null, wenn noch kein Cache
     * existiert). Dient als Fallback, wenn der Agent gerade nicht erreichbar ist.
     */
    public ArrayNode getCached() {
        return cached;
    }

    /** Cache verwerfen (Ressourcen-Liste). */
    public synchronized void invalidate() {
        cached = null;
        cachedAtMs = 0L;
    }

    /**
     * Parst die Agent-Antwort auf {@code op=reslist} (resources-Array).
     *
     * @throws IOException Antwort enthält keine Ressourcen-Liste
     */
    static ArrayNode parse(String agentJson) throws IOException {
        JsonNode root = MAPPER.readTree(agentJson);
        JsonNode arr;
        if (root != null && root.isArray()) {
            arr = root;
        } else if (root != null && root.isObject() && root.get("resources") != null
                && root.get("resources").isArray()) {
            arr = root.get("resources");
        } else {
            throw new IOException("Agent did not return a resource list "
                    + "(expected: {\"status\":\"ok\",\"resources\":[...]} or [...])");
        }
        return (ArrayNode) arr;
    }
}
