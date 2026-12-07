import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { AnswerText } from './AnswerText';

describe('AnswerText', () => {
  it('shows a fenced block as code with a copy button and no fence characters', () => {
    render(<AnswerText text={'The statement is:\n```sql\nselect 1\n```\nUse `@BatchSize`.'} />);
    expect(screen.getByLabelText('SQL')).toHaveTextContent('select 1');
    expect(screen.getByRole('button', { name: 'Copy sql' })).toBeInTheDocument();
    expect(screen.getByText('@BatchSize').tagName).toBe('CODE');
    expect(document.body.textContent).not.toContain('`');
  });

  it('shows lists as lists', () => {
    render(<AnswerText text={'- one\n- two\n\n1. first'} />);
    expect(screen.getAllByRole('listitem').map((li) => li.textContent)).toEqual(['one', 'two', 'first']);
  });

  it('shows HTML of an answer as text and creates no element from it', () => {
    render(<AnswerText text={'<img src=x onerror=alert(1)> <script>alert(2)</script>'} />);
    expect(document.querySelector('img, script')).toBeNull();
    expect(screen.getByText(/<img src=x onerror=alert\(1\)>/)).toBeInTheDocument();
  });
});
