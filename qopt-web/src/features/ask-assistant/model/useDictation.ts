import { useCallback, useEffect, useRef, useState } from 'react';

/** The part of the Web Speech API that dictation uses (not in the TypeScript DOM library). */
interface Alternative {
  transcript: string;
}
interface Result {
  readonly isFinal: boolean;
  readonly length: number;
  [index: number]: Alternative;
}
interface ResultEvent {
  readonly resultIndex: number;
  readonly results: { readonly length: number; [index: number]: Result };
}
interface ErrorEvent {
  readonly error: string;
}
export interface Recognition {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  onresult: ((event: ResultEvent) => void) | null;
  onerror: ((event: ErrorEvent) => void) | null;
  onend: (() => void) | null;
  start: () => void;
  stop: () => void;
  abort: () => void;
}
type RecognitionClass = new () => Recognition;

/** The browser's speech recognition, or null where there is none (Firefox): the dictation button is then hidden. */
export function speechRecognition(): RecognitionClass | null {
  if (typeof window === 'undefined') return null;
  const w = window as unknown as {
    SpeechRecognition?: RecognitionClass;
    webkitSpeechRecognition?: RecognitionClass;
  };
  return w.SpeechRecognition ?? w.webkitSpeechRecognition ?? null;
}

/** What to tell the user about a recognition error; null for errors that need no message (silence, a stop). */
export function dictationErrorText(error: string): string | null {
  if (error === 'not-allowed' || error === 'service-not-allowed')
    return 'Dictation needs access to the microphone. Allow it in the browser and try again.';
  if (error === 'audio-capture') return 'No microphone was found.';
  if (error === 'network')
    return 'Dictation needs a network connection: the browser recognizes speech online.';
  if (error === 'language-not-supported') return 'The browser cannot recognize speech in this language.';
  if (error === 'no-speech' || error === 'aborted') return null;
  return 'Dictation stopped because of an error. Try again.';
}

/** Joins the typed text and the dictated text with one space. */
export function joinText(typed: string, spoken: string): string {
  const s = spoken.trim();
  if (!s) return typed;
  if (!typed.trim()) return s;
  return /\s$/.test(typed) ? typed + s : `${typed} ${s}`;
}

/**
 * Dictation into a text field with the browser's Web Speech API (ADR 0053): no audio goes through the platform; the
 * browser recognizes it (Chrome and Edge send it to their vendor's service). While the user speaks, the field shows the
 * text typed before plus what was recognized so far, interim words included; stop() keeps it.
 */
export function useDictation(text: string, setText: (text: string) => void) {
  const Recognition = speechRecognition();
  const [listening, setListening] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const recognition = useRef<Recognition | null>(null);
  const latest = useRef({ text, setText });
  latest.current = { text, setText };

  /** Stops listening; words still being recognized are added when the browser finishes them. */
  const stop = useCallback(() => {
    recognition.current?.stop();
  }, []);

  /** Stops at once and leaves the field as it is (before sending: nothing must change the text afterwards). */
  const cancel = useCallback(() => {
    const r = recognition.current;
    if (!r) return;
    r.onresult = null;
    r.onend = null;
    r.onerror = null;
    r.abort();
    recognition.current = null;
    setListening(false);
  }, []);

  const start = useCallback(() => {
    if (!Recognition || recognition.current) return;
    const r = new Recognition();
    const typed = latest.current.text;
    let final = '';
    r.lang = navigator.language || 'en-US';
    r.continuous = true;
    r.interimResults = true;
    r.onresult = (event) => {
      // Rebuilt from all results each time: a browser may resend or revise earlier ones.
      let interim = '';
      final = '';
      for (let i = 0; i < event.results.length; i++) {
        const result = event.results[i];
        if (!result) continue;
        const words = result[0]?.transcript ?? '';
        if (result.isFinal) final = joinText(final, words);
        else interim = joinText(interim, words);
      }
      latest.current.setText(joinText(typed, joinText(final, interim)));
    };
    r.onerror = (event) => setError(dictationErrorText(event.error));
    r.onend = () => {
      recognition.current = null;
      setListening(false);
      latest.current.setText(joinText(typed, final));
    };
    setError(null);
    recognition.current = r;
    try {
      r.start();
      setListening(true);
    } catch {
      recognition.current = null;
      setError(dictationErrorText('start'));
    }
  }, [Recognition]);

  useEffect(() => cancel, [cancel]);

  return { supported: Recognition !== null, listening, error, start, stop, cancel };
}
