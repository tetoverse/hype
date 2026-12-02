package com.hype.media;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.config.HypeConfig;
import com.hype.live.LiveEvent;

import java.io.BufferedWriter;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Non-blocking Windows TTS service backed by a persistent PowerShell SpeechSynthesizer worker.
 */
public final class TtsService {
    private static final TtsService INSTANCE = new TtsService();
    private static final long FAILURE_BACKOFF_MS = 10_000L;
    private final BlockingQueue<SpeechJob> queue = new ArrayBlockingQueue<>(16);
    private final Object synthLock = new Object();
    private volatile boolean started = false;
    private volatile long nextRetryAtMs = 0L;
    private volatile Process psProcess;
    private volatile BufferedWriter psStdin;

    private record SpeechJob(String text, int rate, int volume) {}

    private TtsService() {}

    public static TtsService get() {
        return INSTANCE;
    }

    private synchronized void ensureWorker() {
        if (started) return;
        started = true;
        Thread worker = new Thread(this::workerLoop, "hype-tts-worker");
        worker.setDaemon(true);
        worker.start();
    }

    public void speakForEvent(LiveEvent event, String customTemplate, boolean bypassCoinsCheck) {
        HypeConfig.SystemConfig sys = ConfigManager.get().config().system;
        if (!sys.ttsEnabled) return;
        if (!bypassCoinsCheck && event != null && event.totalCoins() < sys.ttsMinCoins) return;

        String tpl = (customTemplate != null && !customTemplate.isBlank()) ? customTemplate : sys.ttsTemplate;
        String text = formatTemplate(tpl, event);
        speakRaw(text);
    }

    public void speakRaw(String text) {
        if (text == null || text.isBlank()) return;
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) return;
        if (System.currentTimeMillis() < nextRetryAtMs) return;

        HypeConfig.SystemConfig sys = ConfigManager.get().config().system;
        int maxQ = Math.max(1, Math.min(16, sys.ttsMaxQueue));
        if (queue.size() >= maxQ) return;

        ensureWorker();
        String sanitized = text.replaceAll("[\\r\\n\\t]+", " ").replaceAll("[\"`$]", "").trim();
        if (sanitized.length() > 160) {
            sanitized = sanitized.substring(0, 160);
        }
        if (!sanitized.isEmpty()) {
            queue.offer(new SpeechJob(sanitized, Math.max(-10, Math.min(10, sys.ttsRate)), Math.max(0, Math.min(100, sys.ttsVolume))));
        }
    }

    public static String formatTemplate(String template, LiveEvent event) {
        String tpl = (template == null || template.isBlank()) ? "{user} {count} {gift}" : template;
        if (event == null) return tpl;
        return tpl
            .replace("{user}", event.effectiveName())
            .replace("{gift}", event.giftName() == null ? "" : event.giftName())
            .replace("{count}", String.valueOf(Math.max(1, event.count())))
            .replace("{coins}", String.valueOf(event.totalCoins()))
            .replace("{message}", event.commentText() == null ? "" : event.commentText());
    }

    private void workerLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                SpeechJob job = queue.take();
                if (System.currentTimeMillis() < nextRetryAtMs) {
                    continue;
                }
                sendToSynth(job);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                HypeMod.LOGGER.debug("TTS worker error: {}", e.getMessage());
                nextRetryAtMs = System.currentTimeMillis() + FAILURE_BACKOFF_MS;
                closeSynth();
            }
        }
        closeSynth();
    }

    private void sendToSynth(SpeechJob job) throws Exception {
        synchronized (synthLock) {
            if (psProcess == null || !psProcess.isAlive() || psStdin == null) {
                closeSynth();
                String script =
                    "Add-Type -AssemblyName System.Speech; " +
                    "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                    "$r = [System.IO.StreamReader]::new([Console]::OpenStandardInput(), [System.Text.Encoding]::UTF8); " +
                    "while (($line = $r.ReadLine()) -ne $null) { " +
                    "  $parts = $line.Split('|', 3); " +
                    "  if ($parts.Length -eq 3) { " +
                    "    $s.Rate = [int]$parts[0]; " +
                    "    $s.Volume = [int]$parts[1]; " +
                    "    $s.Speak($parts[2]); " +
                    "  } " +
                    "}";
                psProcess = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", script)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
                psStdin = new BufferedWriter(new OutputStreamWriter(psProcess.getOutputStream(), StandardCharsets.UTF_8));
            }
            psStdin.write(job.rate() + "|" + job.volume() + "|" + job.text());
            psStdin.newLine();
            psStdin.flush();
        }
    }

    public void shutdown() {
        queue.clear();
        nextRetryAtMs = 0L;
        synchronized (synthLock) {
            closeSynth();
        }
    }

    private void closeSynth() {
        synchronized (synthLock) {
            try {
                if (psStdin != null) psStdin.close();
            } catch (Exception ignored) {
            }
            psStdin = null;
            if (psProcess != null) {
                psProcess.destroyForcibly();
                psProcess = null;
            }
        }
    }
}
