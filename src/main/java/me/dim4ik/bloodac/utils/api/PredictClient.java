package me.dim4ik.bloodac.utils.api;

import com.google.gson.Gson;
import me.dim4ik.bloodac.BloodAC;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PredictClient {
    private static final String predictUrl = "https://bloodac.space";

    private static final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "BloodAC-Predict");
        t.setDaemon(true);
        return t;
    });
    private static final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .executor(executor)
            .build();
    private static final Gson gson = new Gson();

    private static final long logInterval = 60_000L;
    private static final Map<String, Long> lastLogged = new ConcurrentHashMap<>();

    private static void logError(String key) {
        long now = System.currentTimeMillis();
        boolean[] shouldLog = {false};

        lastLogged.compute(key, (k, last) -> {
            if (last == null || now - last >= logInterval) {
                shouldLog[0] = true;
                return now;
            }
            return last;
        });

        if (shouldLog[0]) {
            BloodAC.getInstance().getLogger().warning(key);
        }
    }

    public static CompletableFuture<Float> predictBlood2Async(float[] inputData, String playerName, boolean isFull) {
        return CompletableFuture.supplyAsync(() -> {
                    Map<String, Object> body = new HashMap<>();
                    body.put("inputData", inputData);
                    body.put("playerName", playerName);
                    body.put("isFull", isFull);
            //        body.put("isTest", true);

                    return HttpRequest.newBuilder()
                            .uri(URI.create(predictUrl + "/predict/blood2"))
                            .timeout(Duration.ofSeconds(3))
                            .header("Content-Type", "application/json")
                            .header("Key", BloodAC.licenseKey)
                            .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
                            .build();
                }, executor)
                .thenCompose(request -> client.sendAsync(request, HttpResponse.BodyHandlers.ofString()))
                .thenApply(PredictClient::parsePrediction)
                .exceptionally(e -> {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    logError(cause.toString());
                    return -1f;
                });
    }

    private static float parsePrediction(HttpResponse<String> response) {
        String responseBody = response.body() == null ? "" : response.body().trim();

        if (responseBody.isEmpty()) {
            logError("Empty response from server (HTTP " + response.statusCode() + ")");
            return -1f;
        }

        try {
            return Float.parseFloat(responseBody);
        } catch (NumberFormatException e) {
            String shortBody = responseBody.length() > 100 ? responseBody.substring(0, 100) : responseBody;
            logError("Bad server response (HTTP " + response.statusCode() + "): " + shortBody);
            return -1f;
        }
    }

    public static void postAsync(String endpoint, Map<String, Object> body) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(predictUrl + endpoint))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .header("Key", BloodAC.licenseKey)
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
                    .build();

            client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .thenAccept(response -> {
                        int code = response.statusCode();
                        if (code < 200 || code >= 300) {
                            String text = response.body() == null ? "" : response.body().trim();
                            if (text.length() > 120) text = text.substring(0, 120);
                            logError("Telemetry " + endpoint + " HTTP " + code + ": " + text);
                        }
                    })
                    .exceptionally(e -> {
                        logError("Telemetry " + endpoint + ": " + e);
                        return null;
                    });
        } catch (Exception e) {
            logError("Telemetry " + endpoint + ": " + e);
        }
    }

    public static String getLatestVersion() {
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("clientVersion", BloodAC.getInstance().getDescription().getVersion());

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(predictUrl + "/api/plugin/version"))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return response.body().trim();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } catch (Exception e) {
            logError(e.toString());
            return "";
        }
    }
}
