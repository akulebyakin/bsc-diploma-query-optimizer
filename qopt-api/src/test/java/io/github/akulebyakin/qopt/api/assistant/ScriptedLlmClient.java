package io.github.akulebyakin.qopt.api.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.akulebyakin.qopt.api.assistant.service.llm.ChatMessage;
import io.github.akulebyakin.qopt.api.assistant.service.llm.Completion;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmClient;
import io.github.akulebyakin.qopt.api.assistant.service.llm.LlmException;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolCall;
import io.github.akulebyakin.qopt.api.assistant.service.llm.ToolSpec;

/**
 * Test double of a chat model (tests only, never in production code). It does not imitate a language model: its
 * answers start with {@value #MARK} and are built by fixed rules from the conversation and the tool results, so tests
 * can check the tool loop, the guards and the sources deterministically. Every request is recorded.
 */
public class ScriptedLlmClient implements LlmClient {

    /** Start of every text answer of the double. */
    public static final String MARK = "Scripted test answer (no language model):";

    private static final Pattern PROBLEM = Pattern.compile("problem (\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUGGESTION = Pattern.compile("suggestion (\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern VERIFICATION = Pattern.compile("verification (\\d+)", Pattern.CASE_INSENSITIVE);

    private final String model;
    private final Function<List<ChatMessage>, Completion> script;
    private final List<List<ChatMessage>> requests = new CopyOnWriteArrayList<>();
    private final List<List<ToolSpec>> offeredTools = new CopyOnWriteArrayList<>();
    private volatile LlmException.Kind failure;

    public ScriptedLlmClient(String model, Function<List<ChatMessage>, Completion> script) {
        this.model = model;
        this.script = script;
    }

    /** The rule-based double used by the integration tests: reads the platform with tools when the user names ids. */
    public static ScriptedLlmClient reading(String model) {
        return new ScriptedLlmClient(model, messages -> rules(model, messages));
    }

    /** Makes every following call fail with this kind; null to answer again. */
    public void failWith(LlmException.Kind kind) {
        this.failure = kind;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public Completion complete(List<ChatMessage> messages, List<ToolSpec> tools) {
        requests.add(List.copyOf(messages));
        offeredTools.add(List.copyOf(tools));
        if (failure != null) {
            throw new LlmException(failure, "scripted failure " + failure);
        }
        Completion completion = script.apply(messages);
        if (tools.isEmpty() && !completion.toolCalls().isEmpty()) {
            return new Completion(model, MARK + " the tool rounds are used up.", List.of(), 10, 5);
        }
        return completion;
    }

    public List<List<ChatMessage>> requests() {
        return requests;
    }

    public List<List<ToolSpec>> offeredTools() {
        return offeredTools;
    }

    static Completion rules(String model, List<ChatMessage> messages) {
        ChatMessage last = messages.getLast();
        boolean russian = messages.getFirst().content().contains("Answer in Russian");
        if (last.role() == ChatMessage.Role.USER) {
            String text = last.content();
            Matcher verification = VERIFICATION.matcher(text);
            if (verification.find()) {
                return call(model, "get_verification_result", "{\"verificationId\":" + verification.group(1) + "}");
            }
            Matcher suggestion = SUGGESTION.matcher(text);
            if (suggestion.find()) {
                return call(model, "get_suggestion", "{\"suggestionId\":" + suggestion.group(1) + "}");
            }
            Matcher problem = PROBLEM.matcher(text);
            if (problem.find()) {
                return call(model, "get_problem", "{\"problemId\":" + problem.group(1) + "}");
            }
            if (text.toLowerCase(java.util.Locale.ROOT).contains("this problem")) {
                return call(model, "get_problem", "{}");
            }
            if (text.toLowerCase(java.util.Locale.ROOT).contains("problems")) {
                return call(model, "list_problems", "{\"limit\":5}");
            }
            return answer(model, (russian ? "[RU] " : "") + "no tool needed for this message.");
        }
        List<String> tools = new ArrayList<>();
        List<String> results = new ArrayList<>();
        for (int i = messages.size() - 1; i >= 0 && messages.get(i).role() == ChatMessage.Role.TOOL; i--) {
            results.addFirst(messages.get(i).content());
        }
        for (ChatMessage m : messages) {
            m.toolCalls().forEach(c -> tools.add(c.name()));
        }
        if (tools.getLast().equals("get_verification_result") && !tools.contains("summarize_plan_change")) {
            Matcher id = Pattern.compile("\"verificationId\":(\\d+)").matcher(results.getFirst());
            if (id.find()) {
                return call(model, "summarize_plan_change", "{\"verificationId\":" + id.group(1) + "}");
            }
        }
        String first = results.getFirst();
        return answer(model, (russian ? "[RU] " : "") + "read " + String.join(", ", tools) + "; first result has "
                + first.length() + " characters" + (first.contains("\"error\"") ? " and an error" : "") + ".");
    }

    static Completion call(String model, String tool, String arguments) {
        return new Completion(model, null, List.of(new ToolCall("call-" + tool, tool, arguments)), 120, 15);
    }

    static Completion answer(String model, String text) {
        return new Completion(model, MARK + " " + text, List.of(), 200, 40);
    }
}
