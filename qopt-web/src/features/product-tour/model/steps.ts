import { paths } from '@/shared/config/routes';

/** Value of the `data-tour` attribute that marks what a step points at. */
export type TourTarget = 'project' | 'problems' | 'fix-plan' | 'settings' | 'admin' | 'account';

export interface TourStep {
  id: string;
  /** Element to highlight; without one (or when it is not on screen) the card is shown in the middle. */
  target?: TourTarget;
  title: string;
  text: string;
  /** Numbered list under the text (the connection steps). */
  points?: string[];
  /** Link that ends the tour and opens a page. */
  action?: { label: string; to: string };
}

interface StepContext {
  /** Project the navigation points at, or null on an empty platform. */
  projectId: number | null;
  isAdmin: boolean;
}

/**
 * Steps of the first-visit tour (ADR 0057): what the product does, where each section is and how to connect an
 * application. The connection step links to SCR-04 when there is a project, otherwise to the project list.
 */
export function tourSteps({ projectId, isAdmin }: StepContext): TourStep[] {
  const connectAction =
    projectId !== null
      ? { label: 'Open connection steps', to: paths.connection(projectId) }
      : isAdmin
        ? { label: 'Register a project', to: `${paths.projects}?register=1` }
        : undefined;
  const steps: TourStep[] = [
    {
      id: 'welcome',
      title: 'Welcome to Query Optimizer',
      text:
        'It finds slow database queries in your Spring Boot application, suggests a fix and checks the fix on a ' +
        'copy of your data. This tour shows where everything is.',
    },
    {
      id: 'project',
      target: 'project',
      title: 'Your project',
      text: 'Each connected application is a project. Switch between projects here or open the full list.',
    },
    {
      id: 'problems',
      target: 'problems',
      title: 'Problems',
      text:
        'Queries that cost the most time: N+1 queries, full table scans and other patterns. Open one to see ' +
        'where it comes from in the code and to choose a fix.',
    },
    {
      id: 'fix-plan',
      target: 'fix-plan',
      title: 'Fix plan',
      text:
        'The fixes you chose. Test them on a copy of your database, change the code, then check them in the running ' +
        'application. What works moves to Fixed.',
    },
    {
      id: 'agent',
      target: 'account',
      title: 'Your AI agent',
      text: 'Claude Code, Codex or Cursor can work with this platform directly over MCP. Connect it once:',
      points: [
        'Open Account and press New key under "AI agents".',
        'Run the command it shows, or add the address and the key to your agent.',
        'Ask the agent to apply the fixes of the Fix plan. It reports the change by itself.',
      ],
      action: { label: 'Connect an agent', to: paths.profile },
    },
    {
      id: 'connect',
      target: 'settings',
      title: 'Connect your project',
      text:
        projectId !== null || isAdmin
          ? 'The connection steps are in Project settings. In short:'
          : 'An administrator registers the project and gives you its access key. Then:',
      points: [
        'Add the qopt starter dependency for Spring Boot 3 or 4.',
        'Put 4 settings into application.properties: on, access key, platform address, your packages.',
        'Restart the application. Its first queries then appear on the Connection page.',
      ],
      action: connectAction,
    },
  ];
  if (isAdmin) {
    steps.push({
      id: 'admin',
      target: 'admin',
      title: 'Administration',
      text: 'Users and roles, projects and their access keys, and the models of the AI assistant.',
    });
  }
  steps.push({
    id: 'account',
    target: 'account',
    title: 'Your account',
    text: 'Your account, theme and sign out. You can take this tour again from here.',
  });
  return steps;
}
