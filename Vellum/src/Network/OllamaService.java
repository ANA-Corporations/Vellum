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

public class OllamaService {

    private static final String OLLAMA_API = "http://localhost:11434/api/chat";
    private static final String MODEL = "llama3.2:1b";

    // Store chat history: Map<Username, JSONArray of messages>
    private static final Map<String, JSONArray> contextMap = new HashMap<>();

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