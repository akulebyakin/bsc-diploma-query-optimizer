import { describe, expect, it } from 'vitest';
import { dictationErrorText, joinText } from './useDictation';

describe('dictation helpers (ADR 0053)', () => {
  it('joins typed and dictated text with one space', () => {
    expect(joinText('', ' why is it slow ')).toBe('why is it slow');
    expect(joinText('Explain', 'the index')).toBe('Explain the index');
    expect(joinText('Explain ', 'the index')).toBe('Explain the index');
    expect(joinText('Explain', '  ')).toBe('Explain');
  });

  it('says nothing about silence or a stop, and explains a blocked microphone', () => {
    expect(dictationErrorText('no-speech')).toBeNull();
    expect(dictationErrorText('aborted')).toBeNull();
    expect(dictationErrorText('not-allowed')).toMatch(/microphone/);
    expect(dictationErrorText('something-new')).toMatch(/Try again/);
  });
});
