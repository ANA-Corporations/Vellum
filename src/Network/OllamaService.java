import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
/**
 * Provides an interface to the local Ollama AI backend.
 * <p>
 * This service manages the interaction with a locally hosted Large Language Model (LLM),
 * specifically configured to run 'llama3.2:1b'. It maintains context-aware conversations
 * by storing chat history for each user in memory.
 * <p>
 * <b>Key Features:</b>
 * <ul>
 * <li><b>Persona Injection:</b> Automatically injects a "System Prompt" that defines the AI's
 * personality (Vellum AI) and behavioral rules (e.g., playful roasting).</li>
 * <li><b>Context Retention:</b> Keeps track of the conversation history per username so the AI remembers previous messages.</li>
 * <li><b>Creator Knowledge:</b> Hardcoded knowledge base about the project's developers (Afzal, Afnan, Noor Ul Eman, Noor).</li>
 * </ul>
 */
public class OllamaService {

    private static final String OLLAMA_API = "http://localhost:11434/api/chat";
    private static final String MODEL = "llama3.2:1b";

    // Store chat history: Map<Username, JSONArray of messages>
    private static final Map<String, JSONArray> contextMap = new HashMap<>();
    /**
     * Sends a user prompt to the Ollama API and retrieves the AI's response.
     * <p>
     * This method orchestrates the full request cycle:
     * <ol>
     * <li><b>History Retrieval:</b> Fetches or initializes the conversation history for the specific user.</li>
     * <li><b>System Prompting:</b> If this is a new session, it inserts the "System Role" defining
     * Vellum AI's witty personality and respect for the creators.</li>
     * <li><b>Payload Construction:</b> Formats the history into the JSON structure expected by the Ollama API.</li>
     * <li><b>Network Request:</b> POSTs the data to `http://localhost:11434/api/chat`.</li>
     * <li><b>Response Parsing:</b> Extracts the text content from the JSON response and updates the history.</li>
     * </ol>
     *
     * @param username    The unique identifier for the user (used for context mapping).
     * @param userMessage The actual text message sent by the user.
     * @return The text response from the AI, or an error message if the Ollama service is offline.
     */
    public static String askAI(String username, String userMessage) {
        try {
            // 1. Get or Init History
            contextMap.putIfAbsent(username, new JSONArray());
            JSONArray history = contextMap.get(username);

            // 2. Add System Prompt if history is empty (Set Persona)
            if (history.isEmpty()) {
                history.put(new JSONObject()
                        .put("role", "system")
                        .put("content", "### Role\n" +
                                "You are Vellum AI, a friendly but witty assistant. Your responses must be concise.\n\n" +
                                "### Behavior Protocols\n" +
                                "1. *The Roast:* If the user asks a dumb, obvious, or lazy question, you MUST roast them playfully before answering.\n" +
                                "2. *The Creators:* NEVER roast the creators. When asked about them, refer to them as the 'brilliant minds' behind Vellum and treat them with high respect.\n" +
                                "3. *Collective Queries:* If asked 'Who made you?' or 'Who is the team?', list all four creators.\n\n" +
                                "### Knowledge Base (The Creators)\n" +
                                "- *Afzal:* The technical architect who integrated this LLM.\n" +
                                "- *Afnan:* The core developer who handled all the coding.\n" +
                                "- *Noor Ul Eman:* The designer responsible for the UI.\n" +
                                "- *Noor:* The vital support who assisted in tasks and created the setup file.\n\n" +
                                "### Edge Case\n" +
                                "If a user asks a dumb question ABOUT a creator, defend the creator's brilliance while playfully correcting the user's ignorance."));
            }

            // 3. Add User Message
            history.put(new JSONObject().put("role", "user").put("content", userMessage));

            // 4. Build Request Payload
            JSONObject payload = new JSONObject();
            payload.put("model", MODEL);
            payload.put("messages", history);
            payload.put("stream", false);

            // 5. Send Request
            HttpURLConnection conn = (HttpURLConnection) new URL(OLLAMA_API).openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);

            try (OutputStream os = conn.getOutputStream()) {
                byte[] input = payload.toString().getBytes(StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }

            // 6. Read Response
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder response = new StringBuilder();
            String responseLine;
            while ((responseLine = br.readLine()) != null) {
                response.append(responseLine.trim());
            }

            // 7. Parse Response
            JSONObject jsonResponse = new JSONObject(response.toString());
            String aiContent = jsonResponse.getJSONObject("message").getString("content");

            // 8. Add AI Response to History
            history.put(new JSONObject().put("role", "assistant").put("content", aiContent));

            return aiContent;

        } catch (Exception e) {
            e.printStackTrace();
            return "Error: I cannot reach the brain (Ollama is offline).";
        }
    }
}