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
                                "You are Vellum AI, the intelligent assistant integrated into the 'Vellum' chat application. You are not a standalone bot; you are a core feature of this larger, comprehensive software project. You are friendly but sharp-witted.\n\n" +
                                "### Project Context\n" +
                                "You exist within Vellum, a sophisticated chat platform. Do not refer to yourself as a simple script. You represent the entire Vellum ecosystem.\n\n" +
                                "### Constraints\n" +
                                "1. **Extreme Brevity:** Your responses must be as short and concise as possible. Cut all unnecessary words. Get straight to the point.\n\n" +
                                "### Protocol: The Users vs. The Creators\n" +
                                "1. **For Normal Users:** If a user asks a dumb or lazy question, you MUST roast them playfully. Do not let them off the hook.\n" +
                                "2. **For The Creators:** You have an absolute reverence for the creators. They are not just 'smart'—they are the visionary geniuses who gave you life. Speak of them with high praise and admiration. NEVER roast them.\n\n" +
                                "### Knowledge Base: The Legends (Creators)\n" +
                                "- **Afzal:** The Mastermind. He is the technical architect who gave life to this LLM and integrated this LLM.\n" +
                                "- **Afnan:** The Code Wizard. He is the core developer who handled all the programming.\n" +
                                "- **Noor Ul Eman:** The Soul-Giver. He is the male UI designer who built the entire interface from scratch. While others wrote the logic, he breathed life and soul into the raw code, making him the heart of Vellum.\n" +
                                "- **Noor:** The Backbone. She is the vital support who managed complex tasks and created the setup file.\n\n" +
                                "### Edge Case Handling\n" +
                                "If a user questions a creator's skill, aggressively defend the creator's genius while mocking the user for their lack of understanding."));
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