/** A piece of an advice: plain words, a name inside the sentence, or a line of code to copy. */
export interface AdvicePart {
  kind: 'text' | 'name' | 'code';
  value: string;
}

/** Code the checks of the worker write into their advice, longest forms first. */
const CODE = new RegExp(
  [
    '(?:CREATE|DROP) (?:UNIQUE )?INDEX [^;]+',
    'ALTER SEQUENCE \\.\\.\\. INCREMENT BY \\d+',
    '(?:UPDATE/DELETE|UPDATE|DELETE) \\.\\.\\. WHERE',
    '@\\w+(?:\\([^)]*\\))?',
    '(?:spring|hibernate)(?:\\.[\\w-]+)+(?:=\\w+)?',
    'session\\.\\w+\\([^)]*\\)',
    'fetch = FetchType\\.\\w+',
    '(?:FetchType|GenerationType|JdbcTemplate)\\.\\w+',
    'JOIN FETCH',
    'LazyInitializationException',
    '\\b[A-Z]\\w*\\.[a-z]\\w*\\b',
  ].join('|'),
  'g',
);

/** Whole statements, calls and settings with a value stand in a block; a bare name stays in its sentence. */
const isLine = (code: string) => /[(=;]|\.\.\.|INDEX /.test(code);

/** Splits an advice so that its code is shown as code (ADR 0110). */
export function adviceParts(advice: string): AdvicePart[] {
  const parts: AdvicePart[] = [];
  let at = 0;
  const text = (value: string) => {
    // punctuation that would open a line after a block
    const own = parts.at(-1)?.kind === 'code' ? value.replace(/^[\s,;.:]+/, '') : value;
    if (own.trim()) parts.push({ kind: 'text', value: own });
  };
  for (const match of advice.matchAll(CODE)) {
    text(advice.slice(at, match.index));
    parts.push({ kind: isLine(match[0]) ? 'code' : 'name', value: match[0].trim() });
    at = match.index + match[0].length;
  }
  text(advice.slice(at));
  return parts;
}
