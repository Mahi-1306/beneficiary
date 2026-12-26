package com.example.beneficiary_system_v2.workflow;

import com.example.beneficiary_system_v2.ai.VoiceTranscriptionClient;
import com.example.beneficiary_system_v2.ai.VoiceTranscriptionResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Citizen voice transcription endpoint integrated into the existing workflow API.
 * Voice output is strictly returned for user review/verification before workflow creation.
 */
@RestController
@RequestMapping("/api/workflows/voice")
public class VoiceWorkflowController {

    private final VoiceTranscriptionClient voiceTranscriptionClient;

    public VoiceWorkflowController(VoiceTranscriptionClient voiceTranscriptionClient) {
        this.voiceTranscriptionClient = voiceTranscriptionClient;
    }

    @PostMapping("/transcribe")
    public VoiceTranscriptionResponse transcribe(
            @RequestParam("audio") MultipartFile audio,
            @RequestParam(value = "language", defaultValue = "auto") String language,
            @RequestParam(value = "translateToEnglish", defaultValue = "true") boolean translateToEnglish
    ) {
        return voiceTranscriptionClient.transcribe(audio, language, translateToEnglish);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException ex) {
        int code = ex.getStatusCode().value();
        HttpStatus resolved = HttpStatus.resolve(code);
        String reason = (ex.getReason() != null && !ex.getReason().isBlank())
                ? ex.getReason()
                : "Speech transcription request could not be completed.";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", code);
        body.put("error", resolved != null ? resolved.getReasonPhrase() : "Error");
        body.put("message", reason);
        body.put("detail", reason);
        return ResponseEntity.status(code).body(body);
    }
}
