package com.lapline.run.speech;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * System TTS speaker. Requests transient ducking audio focus while speaking so
 * background music is lowered, then abandons it. Utterances requested before the
 * TTS engine finishes initializing are queued and flushed on init.
 */
public final class Speaker implements TextToSpeech.OnInitListener {
    private final Context context;
    private final AudioManager audioManager;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Deque<String> pending = new ArrayDeque<>();
    private TextToSpeech tts;
    private boolean ready;
    private boolean speaking;
    private final java.util.Set<String> activeIds = new java.util.HashSet<>();
    private int focusHolder;
    private String currentUtteranceId;
    private int sequence;

    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> { };

    private final boolean duckEnabled;

    public Speaker(Context context) {
        this(context, true);
    }

    public Speaker(Context context, boolean duckEnabled) {
        this.context = context.getApplicationContext();
        this.duckEnabled = duckEnabled;
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
        this.tts = new TextToSpeech(this.context, this);
    }

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) return;
        int lang = tts.setLanguage(Locale.CHINA);
        ready = lang != TextToSpeech.LANG_MISSING_DATA && lang != TextToSpeech.LANG_NOT_SUPPORTED;
        if (!ready) return;
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                speaking = true;
            }

            @Override
            public void onDone(String utteranceId) {
                finishUtterance(utteranceId);
            }

            @Override
            public void onError(String utteranceId) {
                finishUtterance(utteranceId);
            }
        });
        // onInit runs on the main thread; flush directly so queued speech plays in order.
        flushPending();
    }

    private void finishUtterance(String utteranceId) {
        synchronized (this) {
            activeIds.remove(utteranceId);
            speaking = !activeIds.isEmpty();
        }
        main.postDelayed(() -> {
            synchronized (Speaker.this) {
                if (utteranceId.equals(currentUtteranceId) && activeIds.isEmpty()) abandonFocus();
            }
        }, 300);
    }

    /** True when nothing is queued or being spoken. */
    public synchronized boolean isIdle() {
        return pending.isEmpty() && activeIds.isEmpty();
    }

    public boolean isReady() {
        return ready && tts != null;
    }

    /** Speak a batch: the batch starts fresh (flush), later items in the same batch are queued. */
    public void speakAll(List<String> texts) {
        if (texts == null || texts.isEmpty()) return;
        synchronized (this) {
            if (!isReady()) {
                // keep only the latest batch; stale speech is dropped
                pending.clear();
                for (String t : texts) if (t != null && !t.isEmpty()) pending.addLast(t);
                return;
            }
            pending.clear();
            boolean first = true;
            for (String t : texts) {
                if (t == null || t.isEmpty()) continue;
                speakNow(t, first);
                first = false;
            }
        }
    }

    public void speak(String text) {
        if (text == null || text.isEmpty()) return;
        synchronized (this) {
            if (!isReady()) {
                pending.clear();
                pending.addLast(text);
                return;
            }
            speakNow(text, true);
        }
    }

    private void flushPending() {
        synchronized (this) {
            if (!isReady()) return;
            boolean first = true;
            while (!pending.isEmpty()) {
                String t = pending.pollFirst();
                speakNow(t, first);
                first = false;
            }
        }
    }

    private void speakNow(String text, boolean flush) {
        if (tts == null) return;
        requestDuckFocus();
        sequence++;
        String id = "lapline-" + sequence;
        currentUtteranceId = id;
        if (flush) activeIds.clear();
        activeIds.add(id);
        int mode = flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
        tts.speak(text, mode, null, id);
    }

    private void requestDuckFocus() {
        if (!duckEnabled || audioManager == null) return;
        int result = audioManager.requestAudioFocus(
                focusListener, AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
        if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focusHolder = 1;
    }

    private void abandonFocus() {
        if (focusHolder == 1 && audioManager != null) {
            audioManager.abandonAudioFocus(focusListener);
            focusHolder = 0;
        }
        speaking = false;
    }

    public boolean isSpeaking() {
        return speaking;
    }

    public void shutdown() {
        abandonFocus();
        synchronized (this) {
            pending.clear();
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        ready = false;
    }
}
