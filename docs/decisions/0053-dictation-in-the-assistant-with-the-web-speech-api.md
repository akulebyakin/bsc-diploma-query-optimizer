# ADR 0053: Dictation in the assistant with the browser's Web Speech API

- Status: accepted
- Date: 2026-12-17

## Context
Users asked to dictate questions to the AI assistant (ADR 0046) instead of typing them, as in other chat tools. The
question field of the assistant panel is plain text; the server takes text only and must stay as it is.

## Options
| Criterion | Web Speech API in the browser | Transcription through the platform API (`gpt-4o-mini-transcribe`) |
|---|---|---|
| Backend change | none | new endpoint, upload limits, audio handling |
| Cost | free | a fraction of a cent per minute |
| Browsers | Chrome, Edge, Safari; not Firefox | all with `MediaRecorder` |
| Where the audio goes | the browser vendor's recognizer (Chrome: Google) | our API, then OpenAI |
| Effort | hours | about half a day |

## Decision
Use the Web Speech API (`SpeechRecognition`, `webkitSpeechRecognition`) in the panel: a "Dictate" button next to "Send"
writes the recognized words into the question field, after any typed text, interim words included, in the browser's
language. The user reviews and edits the text and sends it as usual; nothing is sent by voice alone. Where the browser
has no speech recognition (Firefox), the button is not shown. `Permissions-Policy` now allows the microphone for this
origin only (`microphone=(self)`); camera and the rest stay off.

## Consequences
- No backend, API or cost change; the feature can ship with the frontend alone.
- In Chrome and Edge the audio goes to the browser vendor's speech service, not through the platform; the platform
  never receives audio. The browser asks for the microphone the first time.
- Firefox users type as before. If dictation must work everywhere or audio must stay with the platform, a server-side
  transcription endpoint can replace the browser recognizer behind the same button.
