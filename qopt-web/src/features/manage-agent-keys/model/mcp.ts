import { env } from '@/shared/config/env';

/** Address of the MCP endpoint (ADR 0063) as an agent on another machine must call it. */
export function mcpUrl(origin: string = window.location.origin): string {
  const base = env.apiBaseUrl.startsWith('http') ? env.apiBaseUrl : `${origin}${env.apiBaseUrl}`;
  return `${base.replace(/\/$/, '')}/mcp`;
}

/** One command that adds the server to Claude Code; other agents take the same URL and header. */
export function claudeCodeCommand(agentKey: string, url: string = mcpUrl()): string {
  return `claude mcp add --transport http qopt ${url} --header "Authorization: Bearer ${agentKey}"`;
}
