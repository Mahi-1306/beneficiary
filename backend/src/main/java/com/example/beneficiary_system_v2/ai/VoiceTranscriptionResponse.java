package com.example.beneficiary_system_v2.ai;

import java.util.List;

/**
 * Typed transcription output from the local FastAPI faster-whisper service.
 * Excludes ASR confidence scores from statutory eligibility workflows.
 */
public record VoiceTranscriptionResponse(
        String originalText,
        String normalizedEnglishText,
        String detectedLanguage,
        String requestedLanguage,
        double durationSeconds,
        double inferenceLatencyMs,
        boolean normalizationApplied,
        String normalizationMethod,
        List<String> preservedEntities,
        boolean needsManualVerification,
        String modelName,
        boolean fallbackUsed,
        List<String> ambiguityWarnings
) {
}
