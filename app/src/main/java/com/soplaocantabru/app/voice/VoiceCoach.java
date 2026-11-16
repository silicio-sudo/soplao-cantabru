package com.soplaocantabru.app.voice;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Set;

/**
 * Anuncios hablados con la voz del sistema. No necesita internet: usa el motor
 * TTS instalado en el teléfono (normalmente Google TTS con la voz en español).
 */
public final class VoiceCoach {

    private static final int MAX_PENDING = 6;
    private static final long SHUTDOWN_GRACE_MS = 1200;

    private final Context appContext;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> pending = new ArrayDeque<>();
    private final Runnable shutdownTask = this::shutdownNow;

    private TextToSpeech tts;
    private boolean ready;
    private boolean enabled;
    private boolean released;
    private boolean shutdownWhenDone;
    private int utteranceSeq;
    private int queued;

    public VoiceCoach(Context context, boolean enabled) {
        this.appContext = context.getApplicationContext();
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            pending.clear();
            queued = 0;
            if (tts != null) {
                try {
                    tts.stop();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** Encola un anuncio. Si el motor aún se está iniciando, se guarda para después. */
    public void speak(String text) {
        if (!enabled || released || text == null) return;
        String clean = text.trim();
        if (clean.isEmpty()) return;

        ensureInitialized();
        if (!ready) {
            if (pending.size() >= MAX_PENDING) pending.poll();
            pending.add(clean);
            return;
        }
        speakNow(clean);
    }

    public void stop() {
        pending.clear();
        queued = 0;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Permite que termine el anuncio actual y apaga el motor después. Se usa al
     * terminar la actividad para que el resumen final no se corte.
     */
    public void shutdownAfterSpeech(long fallbackMs) {
        shutdownWhenDone = true;
        handler.removeCallbacks(shutdownTask);
        handler.postDelayed(shutdownTask, fallbackMs);
        maybeShutdown();
    }

    public void shutdownNow() {
        if (released) return;
        released = true;
        pending.clear();
        queued = 0;
        handler.removeCallbacks(shutdownTask);
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
        }
        ready = false;
    }

    private void ensureInitialized() {
        if (tts != null || released) return;
        try {
            tts = new TextToSpeech(appContext, this::onInit);
        } catch (Exception ignored) {
            ready = false;
        }
    }

    private void onInit(int status) {
        if (released) {
            if (tts != null) tts.shutdown();
            tts = null;
            return;
        }
        if (status != TextToSpeech.SUCCESS || tts == null) {
            ready = false;
            maybeShutdown();
            return;
        }

        Locale spanish = new Locale("es", "ES");
        int result = tts.setLanguage(spanish);
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            ready = false;
            maybeShutdown();
            return;
        }

        preferOfflineSpanishVoice();
        tts.setSpeechRate(0.97f);
        tts.setPitch(1.0f);
        tts.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build());
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
            }

            @Override
            public void onDone(String utteranceId) {
                handler.post(() -> {
                    if (queued > 0) queued--;
                    maybeShutdown();
                });
            }

            @Override
            public void onError(String utteranceId) {
                handler.post(() -> {
                    if (queued > 0) queued--;
                    maybeShutdown();
                });
            }
        });

        ready = true;
        while (enabled && !released && !pending.isEmpty()) {
            speakNow(pending.poll());
        }
        maybeShutdown();
    }

    /**
     * Si hay varias voces en español, damos prioridad a una instalada en el
     * propio teléfono: responde antes y sigue funcionando sin cobertura.
     */
    private void preferOfflineSpanishVoice() {
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices == null) return;
            Voice best = null;
            for (Voice v : voices) {
                if (v.getLocale() == null || !"es".equals(v.getLocale().getLanguage())) continue;
                boolean offline = !v.isNetworkConnectionRequired();
                if (best == null) {
                    best = v;
                } else if (offline && best.isNetworkConnectionRequired()) {
                    best = v;
                } else if (offline && "ES".equals(v.getLocale().getCountry())
                        && !"ES".equals(best.getLocale().getCountry())) {
                    best = v;
                }
            }
            if (best != null) tts.setVoice(best);
        } catch (Exception ignored) {
        }
    }

    private void speakNow(String text) {
        if (!ready || released || tts == null) return;
        String id = "Soplao Cántabru-" + (++utteranceSeq);
        queued++;
        int result = tts.speak(text, TextToSpeech.QUEUE_ADD, null, id);
        if (result != TextToSpeech.SUCCESS && queued > 0) queued--;
    }

    private void maybeShutdown() {
        if (!shutdownWhenDone || released) return;
        handler.post(() -> {
            if (released || !shutdownWhenDone) return;
            // Si el motor todavía se está iniciando o queda algo en cola, esperamos.
            if (!ready || queued > 0 || !pending.isEmpty()) return;
            handler.removeCallbacks(shutdownTask);
            handler.postDelayed(shutdownTask, SHUTDOWN_GRACE_MS);
        });
    }
}
