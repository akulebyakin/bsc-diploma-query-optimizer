import { describe, expect, it } from 'vitest';
import { ApiError } from '@/shared/api';
import { A, assistantErrorText, isRetryable, preferredLanguage, textLength } from './messages';

describe('assistant messages', () => {
  it('counts code points after NFC like the server', () => {
    expect(textLength('Почему')).toBe(6);
    expect(textLength('é')).toBe(1);
    expect(textLength('😀')).toBe(1);
  });

  it('answers in Russian when the browser prefers Russian', () => {
    expect(preferredLanguage(['ru-RU', 'en'])).toBe('RU');
    expect(preferredLanguage(['en-GB'])).toBe('EN');
    expect(preferredLanguage([])).toBe('EN');
  });

  it('names the static demo when its mock answers 503', () => {
    const unavailable = new ApiError(503, { code: 'ASSISTANT_UNAVAILABLE' });
    expect(assistantErrorText(unavailable, true)).toBe(A.DEMO);
    expect(assistantErrorText(unavailable, false)).toBe(A.UNAVAILABLE);
  });

  it('retries only what may succeed later', () => {
    expect(isRetryable(new ApiError(503, { code: 'ASSISTANT_UNAVAILABLE' }))).toBe(true);
    expect(isRetryable(new ApiError(429, { code: 'ASSISTANT_RATE_LIMITED' }))).toBe(true);
    expect(isRetryable(new ApiError(422, { code: 'ASSISTANT_INPUT_REFUSED' }))).toBe(false);
  });

  it('says that the budget of the day is spent', () => {
    expect(assistantErrorText(new ApiError(429, { code: 'ASSISTANT_BUDGET_EXCEEDED' }))).toBe(A.BUDGET);
  });
});
