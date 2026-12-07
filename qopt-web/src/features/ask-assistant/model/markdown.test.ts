import { describe, expect, it } from 'vitest';
import { parseInline, parseMarkdown } from './markdown';

describe('parseMarkdown', () => {
  it('reads the answer of the first production dialog: text, inline code and a fenced SQL block', () => {
    const blocks = parseMarkdown(
      [
        'Problem 3 is an N+1 query (`GET /owners/{ownerId}`), found in `OwnerController.showOwner()`.',
        '',
        'The repeating statement is:',
        '```sql',
        'select v.pet_id from visits v',
        'where v.pet_id=? order by v.visit_date',
        '```',
        'In a sample request, it runs 13 times.',
      ].join('\n'),
    );
    expect(blocks.map((b) => b.kind)).toEqual(['paragraph', 'paragraph', 'code', 'paragraph']);
    expect(blocks[0]).toMatchObject({
      children: [
        { kind: 'text', text: 'Problem 3 is an N+1 query (' },
        { kind: 'code', text: 'GET /owners/{ownerId}' },
        { kind: 'text', text: '), found in ' },
        { kind: 'code', text: 'OwnerController.showOwner()' },
        { kind: 'text', text: '.' },
      ],
    });
    expect(blocks[2]).toEqual({
      kind: 'code',
      language: 'sql',
      code: 'select v.pet_id from visits v\nwhere v.pet_id=? order by v.visit_date',
    });
  });

  it('reads bullet and numbered lists, headings and continued items', () => {
    const blocks = parseMarkdown('## Fix\n- first\n  more\n- **second**\n\n3. three\n4) four');
    expect(blocks).toMatchObject([
      { kind: 'heading', children: [{ kind: 'text', text: 'Fix' }] },
      { kind: 'list', ordered: false, items: [{ length: 3 }, [{ kind: 'strong' }]] },
      { kind: 'list', ordered: true, start: 3, items: [{ length: 1 }, { length: 1 }] },
    ]);
  });

  it('keeps the code of a fence that is never closed', () => {
    expect(parseMarkdown('text\n```\nselect 1')).toEqual([
      { kind: 'paragraph', children: [{ kind: 'text', text: 'text' }] },
      { kind: 'code', language: '', code: 'select 1' },
    ]);
  });

  it('does not read Markdown inside a code block', () => {
    expect(parseMarkdown('```\n- not a list\n**not bold**\n```')).toEqual([
      { kind: 'code', language: '', code: '- not a list\n**not bold**' },
    ]);
  });
});

describe('parseInline', () => {
  it('leaves underscores, single asterisks and HTML as text', () => {
    for (const text of [
      'owner_id and pet_id',
      'select * from owners where a * b',
      '<img src=x onerror=alert(1)>',
    ]) {
      expect(parseInline(text)).toEqual([{ kind: 'text', text }]);
    }
  });

  it('reads strong, emphasis and code, and no emphasis inside code', () => {
    expect(parseInline('**bold `x`** and *soft* and `a*b*c`')).toEqual([
      {
        kind: 'strong',
        children: [
          { kind: 'text', text: 'bold ' },
          { kind: 'code', text: 'x' },
        ],
      },
      { kind: 'text', text: ' and ' },
      { kind: 'em', children: [{ kind: 'text', text: 'soft' }] },
      { kind: 'text', text: ' and ' },
      { kind: 'code', text: 'a*b*c' },
    ]);
  });
});
