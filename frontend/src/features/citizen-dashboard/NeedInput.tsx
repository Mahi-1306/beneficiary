import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { motion } from 'framer-motion'
import { workflowsApi } from '@/api/workflows'
import { saveWorkflow } from '@/lib/storage'
import { normalizeApiError } from '@/lib/errors'
import Button from '@/components/Button'
import ErrorMessage from '@/components/ErrorMessage'
import type { VoiceTranscriptionResponse } from '@/lib/types'

const EXAMPLES = [
  'I need financial help for my daughter\'s education after class 10',
  'I am a farmer looking for crop insurance or subsidies',
  'I am a widow with two children looking for housing assistance',
  'I want to start a small business and need skill training',
  'I am a disabled person looking for pension support',
]

const VOICE_LANGUAGES = [
  { code: 'auto', label: 'Auto Detect (EN / TA / HI)', shortLabel: 'Auto' },
  { code: 'en', label: 'English (India)', shortLabel: 'English' },
  { code: 'ta', label: 'Tamil — தமிழ்', shortLabel: 'தமிழ்' },
  { code: 'hi', label: 'Hindi — हिन्दी', shortLabel: 'हिन्दी' },
  { code: 'ta-en', label: 'Tamil + English Mix (Tanglish)', shortLabel: 'TA + EN' },
] as const

const MAX_RECORDING_SECONDS = 45
const WAVEFORM_BAR_COUNT = 16

function formatDuration(seconds: number): string {
  const mins = Math.floor(seconds / 60)
  const secs = seconds % 60
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
}

function getSupportedAudioMimeType(): string | undefined {
  if (typeof MediaRecorder === 'undefined') return undefined
  const candidates = [
    'audio/webm;codecs=opus',
    'audio/webm',
    'audio/ogg;codecs=opus',
    'audio/mp4',
  ]
  return candidates.find((mime) => MediaRecorder.isTypeSupported(mime))
}

function getMicrophoneErrorMessage(err: unknown): string {
  if (err && typeof err === 'object' && 'name' in err) {
    const name = String((err as { name?: string }).name)
    if (name === 'NotAllowedError' || name === 'PermissionDeniedError') {
      return 'Microphone permission was denied. Please allow microphone access in your browser settings or type your need below.'
    }
    if (name === 'NotFoundError' || name === 'DevicesNotFoundError') {
      return 'No microphone was found on this device. Please connect a microphone or type your need manually below.'
    }
    if (name === 'NotReadableError') {
      return 'Your microphone is currently in use by another application. Close it and retry, or type your need below.'
    }
  }
  return 'Could not start voice recording. You can continue typing your need below.'
}

export default function NeedInput() {
  const [need, setNeed] = useState('')
  const [language, setLanguage] = useState<string>('auto')
  const [voiceState, setVoiceState] = useState<'idle' | 'recording' | 'transcribing'>('idle')
  const [recordingSeconds, setRecordingSeconds] = useState(0)
  const [waveformLevels, setWaveformLevels] = useState<number[]>(() => Array(WAVEFORM_BAR_COUNT).fill(15))
  const [voiceError, setVoiceError] = useState<string | null>(null)
  const [transcription, setTranscription] = useState<VoiceTranscriptionResponse | null>(null)
  const [isVoiceOrigin, setIsVoiceOrigin] = useState(false)

  const navigate = useNavigate()

  const mediaRecorderRef = useRef<MediaRecorder | null>(null)
  const streamRef = useRef<MediaStream | null>(null)
  const audioCtxRef = useRef<AudioContext | null>(null)
  const rafRef = useRef<number | null>(null)
  const timerRef = useRef<number | null>(null)
  const chunksRef = useRef<BlobPart[]>([])
  const cancelledRef = useRef(false)
  const autoStopTriggeredRef = useRef(false)

  const cleanupMediaResources = () => {
    if (timerRef.current !== null) {
      window.clearInterval(timerRef.current)
      timerRef.current = null
    }
    if (rafRef.current !== null) {
      window.cancelAnimationFrame(rafRef.current)
      rafRef.current = null
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop())
      streamRef.current = null
    }
    if (audioCtxRef.current && audioCtxRef.current.state !== 'closed') {
      void audioCtxRef.current.close().catch(() => {})
      audioCtxRef.current = null
    }
    setWaveformLevels(Array(WAVEFORM_BAR_COUNT).fill(15))
  }

  useEffect(() => {
    return () => {
      cancelledRef.current = true
      if (mediaRecorderRef.current && mediaRecorderRef.current.state === 'recording') {
        mediaRecorderRef.current.stop()
      }
      cleanupMediaResources()
    }
  }, [])

  const mutation = useMutation({
    mutationFn: workflowsApi.create,
    onSuccess: (workflow) => {
      saveWorkflow({
        id: workflow.id,
        need: workflow.need,
        status: workflow.status,
        createdAt: new Date().toISOString(),
      })
      navigate(`/dashboard/workflow/${workflow.id}/schemes`)
    },
  })

  const startRecording = async () => {
    setVoiceError(null)
    if (
      typeof navigator === 'undefined' ||
      !navigator.mediaDevices?.getUserMedia ||
      typeof MediaRecorder === 'undefined'
    ) {
      setVoiceError('Voice recording is not supported in this browser. Please type your need manually below.')
      return
    }

    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
      streamRef.current = stream
      chunksRef.current = []
      cancelledRef.current = false
      autoStopTriggeredRef.current = false

      const preferredMime = getSupportedAudioMimeType()
      const recorder = preferredMime
        ? new MediaRecorder(stream, { mimeType: preferredMime })
        : new MediaRecorder(stream)
      mediaRecorderRef.current = recorder

      // Real-time audio waveform analyzer
      try {
        const AudioContextCtor = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext
        const ctx = new AudioContextCtor()
        audioCtxRef.current = ctx
        const source = ctx.createMediaStreamSource(stream)
        const analyser = ctx.createAnalyser()
        analyser.fftSize = 64
        source.connect(analyser)
        const dataArray = new Uint8Array(analyser.frequencyBinCount)

        const drawFrame = () => {
          analyser.getByteFrequencyData(dataArray)
          const bars: number[] = []
          for (let i = 0; i < WAVEFORM_BAR_COUNT; i++) {
            const val = dataArray[i % dataArray.length] ?? 0
            bars.push(Math.max(12, Math.min(100, Math.round((val / 255) * 100))))
          }
          setWaveformLevels(bars)
          rafRef.current = window.requestAnimationFrame(drawFrame)
        }
        rafRef.current = window.requestAnimationFrame(drawFrame)
      } catch {
        // Waveform visual is progressive enhancement; recording continues if WebAudio is unavailable
      }

      recorder.ondataavailable = (event: BlobEvent) => {
        if (event.data && event.data.size > 0) {
          chunksRef.current.push(event.data)
        }
      }

      recorder.onstop = async () => {
        cleanupMediaResources()
        if (cancelledRef.current) {
          cancelledRef.current = false
          setVoiceState('idle')
          setRecordingSeconds(0)
          return
        }

        const audioBlob = new Blob(chunksRef.current, {
          type: recorder.mimeType || preferredMime || 'audio/webm',
        })
        if (audioBlob.size === 0) {
          setVoiceState('idle')
          setVoiceError('No audio was captured. Please speak clearly into your microphone and try again.')
          return
        }

        setVoiceState('transcribing')
        try {
          const result = await workflowsApi.transcribeVoice(audioBlob, language, true)
          setTranscription(result)
          setIsVoiceOrigin(true)
          const editableText = (result.normalizedEnglishText || result.originalText || '').trim()
          if (editableText) {
            setNeed(editableText)
          } else {
            setVoiceError('Could not recognize clear speech from the recording. Please retry or type manually.')
          }
        } catch (err: unknown) {
          setVoiceError(normalizeApiError(err))
        } finally {
          setVoiceState('idle')
        }
      }

      recorder.start(250)
      setRecordingSeconds(0)
      setVoiceState('recording')

      timerRef.current = window.setInterval(() => {
        setRecordingSeconds((prev) => {
          const next = prev + 1
          if (next >= MAX_RECORDING_SECONDS && !autoStopTriggeredRef.current) {
            autoStopTriggeredRef.current = true
            if (mediaRecorderRef.current && mediaRecorderRef.current.state === 'recording') {
              mediaRecorderRef.current.stop()
            }
          }
          return next
        })
      }, 1000)
    } catch (err: unknown) {
      cleanupMediaResources()
      setVoiceState('idle')
      setVoiceError(getMicrophoneErrorMessage(err))
    }
  }

  const stopRecording = () => {
    if (mediaRecorderRef.current && mediaRecorderRef.current.state === 'recording') {
      mediaRecorderRef.current.stop()
    }
  }

  const cancelRecording = () => {
    cancelledRef.current = true
    if (mediaRecorderRef.current && mediaRecorderRef.current.state === 'recording') {
      mediaRecorderRef.current.stop()
    } else {
      cleanupMediaResources()
      setVoiceState('idle')
      setRecordingSeconds(0)
    }
  }

  const handleResetVoice = () => {
    setTranscription(null)
    setVoiceError(null)
    setIsVoiceOrigin(false)
    setNeed('')
  }

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault()
    if (need.trim().length < 10) return
    if (isVoiceOrigin && transcription) {
      mutation.mutate({
        need: need.trim(),
        originalNeed: transcription.originalText,
        inputMode: 'VOICE',
        spokenLanguage: transcription.detectedLanguage || language,
      })
    } else {
      mutation.mutate(need.trim())
    }
  }

  return (
    <div className="min-h-[calc(100vh-4rem)] flex items-center justify-center px-4 py-8">
      <motion.div
        initial={{ opacity: 0, y: 20 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.4 }}
        className="w-full max-w-2xl"
      >
        <div className="text-center mb-8">
          <div className="inline-flex items-center gap-2 bg-[var(--primary)]/8 rounded-full px-3 py-1 mb-5">
            <span className="w-2 h-2 rounded-full bg-[var(--accent)]" />
            <span className="text-[var(--primary)] text-xs font-medium">Step 1 of 6 — Describe your need</span>
          </div>
          <h1 className="font-display text-4xl text-[var(--primary)] mb-3">What do you need help with?</h1>
          <p className="text-[var(--muted-foreground)]">
            Speak in English, Tamil, Hindi, or type in your own words — verify before searching.
          </p>
        </div>

        {/* Multilingual Voice Capture Card */}
        <section
          aria-label="Voice query assistant"
          className="mb-5 rounded-[var(--radius-lg)] border border-[var(--border)] bg-white p-4 shadow-sm"
        >
          <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
            <div className="flex-1">
              <label htmlFor="voice-language" className="block text-xs font-semibold text-[var(--primary)] mb-1">
                Voice Language
              </label>
              <select
                id="voice-language"
                value={language}
                onChange={(e) => setLanguage(e.target.value)}
                disabled={voiceState !== 'idle'}
                aria-label="Select spoken language"
                className="w-full sm:w-auto min-w-[230px] rounded-[var(--radius)] border border-[var(--border)] bg-[var(--secondary)]/50 px-3 py-2 text-sm text-[var(--foreground)] focus:border-[var(--primary)] focus:outline-none disabled:opacity-60"
              >
                {VOICE_LANGUAGES.map((lang) => (
                  <option key={lang.code} value={lang.code}>
                    {lang.label}
                  </option>
                ))}
              </select>
            </div>

            <div className="flex items-center gap-2 pt-1 sm:pt-5">
              {voiceState === 'idle' && (
                <Button
                  type="button"
                  variant="secondary"
                  size="md"
                  onClick={startRecording}
                  aria-label="Start voice recording"
                  className="border border-[var(--primary)]/20"
                >
                  <svg className="w-4 h-4 text-[var(--primary)]" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                    <path d="M12 14a3 3 0 003-3V5a3 3 0 10-6 0v6a3 3 0 003 3zm5-3a1 1 0 112 0 7 7 0 01-6 6.93V20h2a1 1 0 110 2H9a1 1 0 110-2h2v-2.07A7 7 0 015 11a1 1 0 112 0 5 5 0 0010 0z" />
                  </svg>
                  {transcription ? 'Record Again' : 'Speak Your Need'}
                </Button>
              )}

              {voiceState === 'recording' && (
                <>
                  <Button
                    type="button"
                    variant="danger"
                    size="md"
                    onClick={stopRecording}
                    aria-label="Stop recording and transcribe"
                  >
                    Stop &amp; Transcribe
                  </Button>
                  <Button
                    type="button"
                    variant="ghost"
                    size="md"
                    onClick={cancelRecording}
                    aria-label="Cancel voice recording"
                  >
                    Cancel
                  </Button>
                </>
              )}

              {voiceState === 'transcribing' && (
                <Button type="button" variant="secondary" size="md" loading disabled>
                  Transcribing audio…
                </Button>
              )}
            </div>
          </div>

          {/* Live listening indicator & waveform */}
          {voiceState === 'recording' && (
            <div
              className="mt-4 rounded-[var(--radius)] bg-red-50 border border-red-200 px-4 py-3 flex flex-col sm:flex-row items-center justify-between gap-3"
              role="status"
              aria-live="polite"
            >
              <div className="flex items-center gap-2.5">
                <span className="h-3 w-3 rounded-full bg-red-600 animate-pulse" />
                <span className="text-sm font-medium text-red-900">
                  Listening… Speak clearly ({formatDuration(recordingSeconds)} / {formatDuration(MAX_RECORDING_SECONDS)})
                </span>
              </div>
              <div className="flex items-end gap-1 h-7" aria-hidden="true">
                {waveformLevels.map((lvl, idx) => (
                  <span
                    key={idx}
                    className="w-1.5 rounded-full bg-[var(--primary)] transition-all duration-75"
                    style={{ height: `${Math.max(18, lvl)}%` }}
                  />
                ))}
              </div>
            </div>
          )}

          {/* Voice error with manual typing encouragement */}
          {voiceError && (
            <div className="mt-3">
              <ErrorMessage message={voiceError} onRetry={startRecording} />
            </div>
          )}

          {/* Original vs Normalized review banner (never auto-submits!) */}
          {transcription && voiceState === 'idle' && (
            <div className="mt-4 rounded-[var(--radius)] border border-[var(--primary)]/20 bg-[var(--secondary)]/60 p-3.5 text-xs space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-semibold text-[var(--primary)]">
                  Voice captured ({transcription.detectedLanguage.toUpperCase()} • {transcription.durationSeconds.toFixed(1)}s • {transcription.modelName}
                  {transcription.fallbackUsed ? ' [low-memory fallback]' : ''}) — Review &amp; edit text below before searching
                </span>
                <button
                  type="button"
                  onClick={handleResetVoice}
                  className="text-[var(--primary)] underline hover:opacity-80"
                >
                  Clear &amp; Retry
                </button>
              </div>

              {transcription.originalText &&
                transcription.originalText.trim() !== transcription.normalizedEnglishText.trim() && (
                  <div className="bg-white rounded px-3 py-2 border border-[var(--border)]">
                    <span className="font-medium text-[var(--muted-foreground)] block mb-0.5">
                      Spoken Transcription (Original Language):
                    </span>
                    <p className="text-sm text-[var(--foreground)]">{transcription.originalText}</p>
                    <button
                      type="button"
                      onClick={() => setNeed(transcription.originalText)}
                      className="mt-1 text-[11px] text-[var(--primary)] hover:underline"
                    >
                      Use original text instead
                    </button>
                  </div>
                )}

              {transcription.ambiguityWarnings && transcription.ambiguityWarnings.length > 0 && (
                <div className="rounded bg-amber-50 border border-amber-200 px-3 py-2 text-amber-900 space-y-1">
                  <span className="font-semibold block">Please confirm details below before searching:</span>
                  {transcription.ambiguityWarnings.map((warn, idx) => (
                    <p key={idx} className="text-[11px] leading-snug">• {warn}</p>
                  ))}
                </div>
              )}

              {transcription.preservedEntities.length > 0 && (
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="text-[var(--muted-foreground)] font-medium">Preserved key details:</span>
                  {transcription.preservedEntities.map((ent, idx) => (
                    <span
                      key={`${ent}-${idx}`}
                      className="inline-block rounded-full bg-white border border-[var(--border)] px-2 py-0.5 text-[11px] font-medium text-[var(--primary)]"
                    >
                      {ent}
                    </span>
                  ))}
                </div>
              )}
            </div>
          )}
        </section>

        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="relative">
            <textarea
              value={need}
              onChange={(e) => {
                setNeed(e.target.value)
                if (!e.target.value.trim()) setIsVoiceOrigin(false)
              }}
              placeholder="e.g. I am a 45-year-old farmer in Maharashtra looking for crop loss compensation after floods… (or use Speak Your Need above)"
              rows={4}
              className="w-full border-2 border-[var(--border)] focus:border-[var(--primary)] rounded-[var(--radius-lg)] px-5 py-4 text-sm bg-white resize-none focus:outline-none transition-colors shadow-sm"
              maxLength={1000}
              aria-label="Describe your need"
            />
            <div className="absolute bottom-3 right-4 text-xs text-[var(--muted-foreground)]">
              {need.length}/1000
            </div>
          </div>

          {mutation.error && (
            <ErrorMessage
              message={normalizeApiError(mutation.error)}
              onRetry={() => mutation.reset()}
            />
          )}

          <Button
            type="submit"
            size="lg"
            loading={mutation.isPending}
            disabled={need.trim().length < 10 || voiceState !== 'idle'}
            className="w-full"
          >
            {mutation.isPending
              ? 'Finding matching schemes…'
              : isVoiceOrigin
                ? 'Verify & Find My Schemes →'
                : 'Find My Schemes →'}
          </Button>
        </form>

        {/* Example prompts */}
        <div className="mt-8">
          <p className="text-xs text-[var(--muted-foreground)] mb-3 text-center">Not sure what to write? Try an example:</p>
          <div className="flex flex-col gap-2">
            {EXAMPLES.map((ex) => (
              <button
                key={ex}
                type="button"
                onClick={() => {
                  setNeed(ex)
                  setIsVoiceOrigin(false)
                  setTranscription(null)
                }}
                className="text-left text-xs px-4 py-2.5 rounded-[var(--radius)] border border-[var(--border)] bg-white hover:bg-[var(--secondary)] hover:border-[var(--primary)] transition-all text-[var(--muted-foreground)] hover:text-[var(--primary)]"
              >
                "{ex}"
              </button>
            ))}
          </div>
        </div>
      </motion.div>
    </div>
  )
}
