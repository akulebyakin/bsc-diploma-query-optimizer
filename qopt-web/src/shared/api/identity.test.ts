import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  forgetNextPage,
  rememberedNextPage,
  rememberNextPage,
  submitSignOutForm,
  takeSignedOutMark,
} from './identity';

describe('identity helpers (ADR 0019)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('keeps the page asked for until it is used, and forgets an empty one', () => {
    rememberNextPage('/projects/1/problems');
    expect(rememberedNextPage()).toBe('/projects/1/problems');
    rememberNextPage(null);
    expect(rememberedNextPage()).toBeNull();
    rememberNextPage('/admin/users');
    forgetNextPage();
    expect(rememberedNextPage()).toBeNull();
  });

  it('submits a hidden POST form to /logout without a _csrf field when there is no CSRF cookie', () => {
    const forms: HTMLFormElement[] = [];
    vi.spyOn(HTMLFormElement.prototype, 'submit').mockImplementation(function (this: HTMLFormElement) {
      forms.push(this);
    });
    submitSignOutForm();
    expect(forms).toHaveLength(1);
    expect(forms[0]!.method).toBe('post');
    expect(new URL(forms[0]!.action).pathname).toBe('/logout');
    expect(forms[0]!.hidden).toBe(true);
    expect(new FormData(forms[0]).has('_csrf')).toBe(false);
  });

  it('marks the sign-out once, for the I-01 notice after the reload', () => {
    vi.spyOn(HTMLFormElement.prototype, 'submit').mockImplementation(() => undefined);
    submitSignOutForm();
    expect(takeSignedOutMark()).toBe(true);
    expect(takeSignedOutMark()).toBe(false);
  });
});
