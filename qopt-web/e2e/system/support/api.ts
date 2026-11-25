import { expect, type APIRequestContext, type Page } from '@playwright/test';

/**
 * Calls of the JSON API with the browser's session (cookie SESSION) and its CSRF token (cookie XSRF-TOKEN, sent back
 * in X-XSRF-TOKEN as the SPA does). Used only to prepare data that the scenario does not click through.
 */
export class SessionApi {
  private constructor(
    private readonly request: APIRequestContext,
    private readonly page: Page,
  ) {}

  static of(page: Page): SessionApi {
    return new SessionApi(page.context().request, page);
  }

  async get<T>(path: string): Promise<T> {
    const response = await this.request.get(`/api/v1${path}`);
    expect(response.status(), `GET ${path}: ${await response.text()}`).toBe(200);
    return (await response.json()) as T;
  }

  async post<T>(path: string, body: unknown, expected = 201): Promise<T> {
    const response = await this.request.post(`/api/v1${path}`, {
      data: body,
      headers: { 'X-XSRF-TOKEN': await this.csrfToken() },
    });
    expect(response.status(), `POST ${path}: ${await response.text()}`).toBe(expected);
    const text = await response.text();
    return (text ? JSON.parse(text) : undefined) as T;
  }

  private async csrfToken(): Promise<string> {
    const cookies = await this.page.context().cookies();
    const token = cookies.find((c) => c.name === 'XSRF-TOKEN')?.value;
    if (!token) throw new Error('no XSRF-TOKEN cookie: is the browser signed in?');
    return token;
  }
}
