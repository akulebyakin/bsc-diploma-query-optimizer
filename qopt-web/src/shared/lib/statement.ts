/** What a statement works on: "visits by pet_id". Reads the normalized SQL only as far as a short name needs. */
export function describeStatement(sql: string): { table: string | null; by: string | null } {
  const table = /\b(?:from|into|update)\s+([\w."]+)/i.exec(sql)?.[1]?.replace(/"/g, '').split('.').pop();
  const where = /\bwhere\b([\s\S]*)/i.exec(sql)?.[1] ?? '';
  const by = /(?:[\w"]+\.)*"?(\w+)"?\s*(?:=|<|>|\bin\b|\blike\b|\bilike\b|~)/i.exec(where)?.[1];
  return { table: table ?? null, by: by ?? null };
}

/** "insert", "update" or "delete"; null for a read. */
export const writeVerb = (sql: string): string | null =>
  /^\s*(insert|update|delete)\b/i.exec(sql)?.[1]?.toLowerCase() ?? null;
