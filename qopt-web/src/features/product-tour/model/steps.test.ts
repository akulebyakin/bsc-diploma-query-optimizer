import { describe, expect, it } from 'vitest';
import { tourSteps } from './steps';

describe('tourSteps', () => {
  it('ends the connection step with a link to the connection steps of the project', () => {
    const connect = tourSteps({ projectId: 3, isAdmin: false }).find((s) => s.id === 'connect');
    expect(connect?.action).toEqual({
      label: 'Open connection steps',
      to: '/projects/3/settings/connection',
    });
    expect(connect?.points).toHaveLength(3);
  });

  it('shows Administration to an administrator only', () => {
    expect(tourSteps({ projectId: 1, isAdmin: true }).map((s) => s.id)).toContain('admin');
    expect(tourSteps({ projectId: 1, isAdmin: false }).map((s) => s.id)).not.toContain('admin');
  });

  it('sends an administrator without projects to register one', () => {
    const connect = tourSteps({ projectId: null, isAdmin: true }).find((s) => s.id === 'connect');
    expect(connect?.action).toEqual({ label: 'Register a project', to: '/projects?register=1' });
  });

  it('tells other roles without a project that an administrator registers it', () => {
    const connect = tourSteps({ projectId: null, isAdmin: false }).find((s) => s.id === 'connect');
    expect(connect?.action).toBeUndefined();
    expect(connect?.text).toMatch(/administrator registers the project/);
  });
});
