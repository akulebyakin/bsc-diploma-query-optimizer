/** What the chat about a problem opens with: an offered question, a suggestion to explain, or the prepared question. */
export interface AssistantRequest {
  question?: string;
  /** Explain this suggestion of the problem instead of the problem itself (ADR 0068). */
  suggestionId?: number;
}
