/**
 * The part of Markdown that the assistant is asked to write (docs/ai-assistant/03-prompts.md): paragraphs, lists,
 * fenced code, inline code and emphasis. The result is data for React elements, so no HTML of an answer is ever
 * interpreted. Anything else (tables, links, raw HTML, nested lists) stays visible as the text the model wrote.
 */
export type Inline =
  | { kind: 'text'; text: string }
  | { kind: 'code'; text: string }
  | { kind: 'strong'; children: Inline[] }
  | { kind: 'em'; children: Inline[] };

export type Block =
  | { kind: 'paragraph'; children: Inline[] }
  | { kind: 'heading'; children: Inline[] }
  | { kind: 'code'; language: string; code: string }
  | { kind: 'list'; ordered: boolean; start: number; items: Inline[][] };

const FENCE = /^\s{0,3}(`{3,}|~{3,})\s*([\w+#.-]*)\s*$/;
const HEADING = /^\s{0,3}#{1,6}\s+(.*?)\s*#*\s*$/;
const BULLET = /^\s*[-*+]\s+(.*)$/;
const NUMBERED = /^\s*(\d{1,9})[.)]\s+(.*)$/;
// `code`, **strong**, *emphasis*. An underscore is never emphasis: identifiers such as owner_id keep it.
const INLINE =
  /(`+)([^`]|[^`][\s\S]*?[^`])\1(?!`)|\*\*(\S(?:[\s\S]*?\S)?)\*\*|\*([^\s*](?:[^*\n]*[^\s*])?)\*/g;

export function parseInline(text: string): Inline[] {
  const out: Inline[] = [];
  let last = 0;
  for (const m of text.matchAll(INLINE)) {
    const at = m.index;
    if (at > last) out.push({ kind: 'text', text: text.slice(last, at) });
    if (m[2] !== undefined) out.push({ kind: 'code', text: m[2] });
    else if (m[3] !== undefined) out.push({ kind: 'strong', children: parseInline(m[3]) });
    else out.push({ kind: 'em', children: parseInline(m[4] ?? '') });
    last = at + m[0].length;
  }
  if (last < text.length) out.push({ kind: 'text', text: text.slice(last) });
  return out;
}

export function parseMarkdown(source: string): Block[] {
  const lines = source.replace(/\r\n?/g, '\n').split('\n');
  const blocks: Block[] = [];
  let paragraph: string[] = [];
  const flush = () => {
    if (paragraph.length) blocks.push({ kind: 'paragraph', children: parseInline(paragraph.join('\n')) });
    paragraph = [];
  };
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i] ?? '';
    const fence = FENCE.exec(line);
    if (fence) {
      flush();
      const marker = fence[1] ?? '```';
      const code: string[] = [];
      // A fence the model never closed takes the rest of the answer: better than losing the code.
      for (i++; i < lines.length; i++) {
        const next = lines[i] ?? '';
        if (next.trim().startsWith(marker) && next.trim().replace(/[`~]/g, '') === '') break;
        code.push(next);
      }
      blocks.push({ kind: 'code', language: fence[2] ?? '', code: code.join('\n') });
      continue;
    }
    if (!line.trim()) {
      flush();
      continue;
    }
    const heading = HEADING.exec(line);
    if (heading) {
      flush();
      blocks.push({ kind: 'heading', children: parseInline(heading[1] ?? '') });
      continue;
    }
    const bullet = BULLET.exec(line);
    const numbered = bullet ? null : NUMBERED.exec(line);
    if (bullet || numbered) {
      flush();
      const ordered = !!numbered;
      const previous = blocks[blocks.length - 1];
      const item = parseInline((bullet ? bullet[1] : numbered?.[2]) ?? '');
      if (previous?.kind === 'list' && previous.ordered === ordered && lines[i - 1]?.trim()) {
        previous.items.push(item);
      } else {
        blocks.push({ kind: 'list', ordered, start: numbered ? Number(numbered[1]) : 1, items: [item] });
      }
      continue;
    }
    const open = blocks[blocks.length - 1];
    if (!paragraph.length && open?.kind === 'list' && /^\s{2,}\S/.test(line) && lines[i - 1]?.trim()) {
      // An indented line right after a list item continues that item.
      open.items[open.items.length - 1]?.push({ kind: 'text', text: '\n' }, ...parseInline(line.trim()));
      continue;
    }
    paragraph.push(line);
  }
  flush();
  return blocks;
}
