import { describe, expect, it } from 'vitest';
import { safeNextPath } from './safe-next';

describe('safeNextPath', () => {
  it('keeps a path of the application', () => {
    expect(safeNextPath('/projects/1/problems?type=FULL_SCAN')).toBe('/projects/1/problems?type=FULL_SCAN');
  });

  it.each(['https://evil.example', '//evil.example', '/\\evil.example', 'projects', '/x?u=https://a'])(
    'rejects %s',
    (value) => {
      expect(safeNextPath(value)).toBeNull();
    },
  );
});
