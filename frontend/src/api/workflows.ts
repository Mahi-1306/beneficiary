import { get, post, postFormData, getBlob } from './client'
import type {
  Workflow,
  WorkflowDetailsResponse,
  BeneficiaryProfile,
  EligibilityResult,
  DocumentRequirement,
  ApplicationGuidance,
  VoiceTranscriptionResponse,
} from '@/lib/types'

export interface CreateWorkflowInput {
  need: string
  originalNeed?: string
  inputMode?: 'TEXT' | 'VOICE'
  spokenLanguage?: string
}

export const workflowsApi = {
  create: async (input: string | CreateWorkflowInput): Promise<Workflow> => {
    const payload = typeof input === 'string' ? { need: input } : input
    const workflow = await post<Workflow>('/api/workflows', payload)
    return {
      ...workflow,
      need: workflow.rawNeed ?? workflow.need ?? payload.need,
    }
  },

  transcribeVoice: (
    audioBlob: Blob,
    language: string = 'auto',
    translateToEnglish: boolean = true,
  ): Promise<VoiceTranscriptionResponse> => {
    const formData = new FormData()
    const ext = audioBlob.type.includes('ogg')
      ? 'ogg'
      : audioBlob.type.includes('wav')
        ? 'wav'
        : audioBlob.type.includes('mp4')
          ? 'm4a'
          : 'webm'
    formData.append('audio', audioBlob, `voice-query.${ext}`)
    formData.append('language', language)
    formData.append('translateToEnglish', String(translateToEnglish))
    return postFormData<VoiceTranscriptionResponse>('/api/workflows/voice/transcribe', formData)
  },

  get: async (id: number): Promise<Workflow> => {
    const response = await get<WorkflowDetailsResponse>(`/api/workflows/${id}?includeExplanations=true`)
    const workflow = response.workflow ?? {}
    return {
      ...workflow,
      need: workflow.rawNeed ?? workflow.need ?? '',
      recommendedSchemes: response.recommendedSchemes ?? workflow.recommendedSchemes ?? [],
      recommendationExplanations: response.recommendationExplanations ?? workflow.recommendationExplanations ?? [],
      retrievalStatus: response.retrievalStatus ?? null,
      primarySchemes: response.primarySchemes ?? undefined,
      alternativeSchemes: response.alternativeSchemes ?? undefined,
      clarificationQuestions: response.clarificationQuestions ?? [],
      selectedScheme: response.selectedScheme ?? workflow.selectedScheme ?? null,
    }
  },

  getProfile: (workflowId: number) =>
    get<BeneficiaryProfile>(`/api/workflows/${workflowId}/profile`),

  evaluateEligibility: (workflowId: number) =>
    post<EligibilityResult>(`/api/workflows/${workflowId}/eligibility/evaluate`),

  selectScheme: (workflowId: number, schemeId: number) =>
    post<{ workflowId: number; schemeId: number; selected: boolean; status: string }>(`/api/workflows/${workflowId}/schemes/${schemeId}/select`),

  getRequirements: (workflowId: number) =>
    get<DocumentRequirement[]>(`/api/workflows/${workflowId}/requirements`),

  getApplication: (workflowId: number) =>
    get<ApplicationGuidance>(`/api/workflows/${workflowId}/application`),

  downloadPdfReport: (workflowId: number): Promise<Blob> =>
    getBlob(`/api/workflows/${workflowId}/report/pdf`),
}
